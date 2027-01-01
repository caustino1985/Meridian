package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.GeminiVaultAiService
import com.example.core.data.AiStreamState
import com.example.core.data.AssetClass
import com.example.core.data.AuditAction
import com.example.core.data.AuditSeverity
import com.example.core.auth.EnterpriseRole
import com.example.core.data.AutoTradeAction
import com.example.core.data.AutoTradeProposalResult
import com.example.core.data.EnterpriseRepository
import com.example.core.data.ExtensionRepository
import com.example.core.data.FinancialInstrument
import com.example.core.data.GeminiVaultRepository
import com.example.core.data.InstrumentLifecycle
import com.example.core.data.ProtocolRepository
import com.example.core.data.ScienceAssimilationRecord
import com.example.core.data.ScienceDomain
import com.example.core.data.ScienceDossierCatalog
import com.example.core.data.SettlementCycle
import com.example.core.data.TicketOrderType
import com.example.core.data.TicketSide
import com.example.core.data.UiState
import com.example.core.data.VaultAutoAccount
import com.example.core.data.VaultRiskGuard
import com.example.core.data.VaultRiskTier
import com.example.core.data.VaultTrancheCode
import com.example.core.network.LiteratureSearchScope
import com.example.core.network.ScienceArticle
import com.example.core.network.ScienceLiteratureClient
import com.example.core.protocol.ProtocolBlock
import com.example.core.protocol.ProtocolBlockStandard
import com.google.firebase.Firebase
import com.google.firebase.ai.type.content
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

private const val TAG = "GeminiVaultViewModel"

data class AutonomousRunStatus(
  val isRunning: Boolean = false,
  val continuousLoopActive: Boolean = true,
  val currentStage: String = "Autonomous Scheduler Ready",
  val completedCycles: Int = 0,
  val lastCycleSummary: String = "Hands-free NIH PubMed / arXiv -> Gemini -> .acct engine active.",
  val cycleLogs: List<String> = emptyList(),
)

class GeminiVaultViewModel(
  private val repository: GeminiVaultRepository,
  private val auditRepository: EnterpriseRepository,
  private val extensionRepository: ExtensionRepository,
  private val protocolRepository: ProtocolRepository,
  private val currentUserId: String,
  private val aiService: GeminiVaultAiService = GeminiVaultAiService(),
  private val literatureClient: ScienceLiteratureClient = ScienceLiteratureClient(),
  private val auth: FirebaseAuth = Firebase.auth,
) : ViewModel() {

  val scienceAssimilationsState: StateFlow<UiState<List<ScienceAssimilationRecord>>> =
    repository.observeScienceAssimilations(currentUserId, isAdmin = false)
      .map<List<ScienceAssimilationRecord>, UiState<List<ScienceAssimilationRecord>>> { UiState.Success(it) }
      .catch { err -> emit(UiState.Error(mapStreamError(err, "Unable to sync assimilated science briefs."))) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

  val vaultAccountsState: StateFlow<UiState<List<VaultAutoAccount>>> =
    repository.observeVaultAutoAccounts(currentUserId, isAdmin = false)
      .map<List<VaultAutoAccount>, UiState<List<VaultAutoAccount>>> { UiState.Success(it) }
      .catch { err -> emit(UiState.Error(mapStreamError(err, "Unable to sync .acct vault policies."))) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

  private val _literatureResults = MutableStateFlow<UiState<List<ScienceArticle>>>(UiState.Success(emptyList()))
  val literatureResults: StateFlow<UiState<List<ScienceArticle>>> = _literatureResults.asStateFlow()

  private val _isSearchingLiterature = MutableStateFlow(false)
  val isSearchingLiterature: StateFlow<Boolean> = _isSearchingLiterature.asStateFlow()

  private val _scienceAiState = MutableStateFlow<AiStreamState<ScienceAssimilationRecord>>(AiStreamState.Idle)
  val scienceAiState: StateFlow<AiStreamState<ScienceAssimilationRecord>> = _scienceAiState.asStateFlow()

  private val _autoTradeAiState = MutableStateFlow<AiStreamState<AutoTradeProposalResult>>(AiStreamState.Idle)
  val autoTradeAiState: StateFlow<AiStreamState<AutoTradeProposalResult>> = _autoTradeAiState.asStateFlow()

  private val _copilotHistory = MutableStateFlow<List<Pair<String, String>>>(emptyList())
  val copilotHistory: StateFlow<List<Pair<String, String>>> = _copilotHistory.asStateFlow()

  private val _copilotAiState = MutableStateFlow<AiStreamState<String>>(AiStreamState.Idle)
  val copilotAiState: StateFlow<AiStreamState<String>> = _copilotAiState.asStateFlow()

  private val _autonomousStatus = MutableStateFlow(AutonomousRunStatus())
  val autonomousStatus: StateFlow<AutonomousRunStatus> = _autonomousStatus.asStateFlow()

  private val _feedback = MutableStateFlow<String?>(null)
  val feedback: StateFlow<String?> = _feedback.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private var autoBootstrapAttempted = false
  private var continuousJob: Job? = null
  private var queryPresetCursor = 0

  fun clearFeedback() {
    _feedback.value = null
  }

  /**
   * Automatically initializes the 4 DYREO .acct vaults when none exist for the signed-in user.
   */
  fun ensureDefaultAccountsInitialized(currentAccounts: List<VaultAutoAccount>) {
    if (autoBootstrapAttempted || currentAccounts.isNotEmpty()) return
    autoBootstrapAttempted = true
    seedDefaultVaultAccounts()
  }

  /**
   * Starts the hands-free continuous AI orchestration loop automatically after login if enabled.
   */
  fun startAutonomousLoopIfEnabled(
    instrumentsProvider: () -> List<FinancialInstrument>,
    blocksProvider: () -> List<ProtocolBlock>,
  ) {
    if (!_autonomousStatus.value.continuousLoopActive || continuousJob?.isActive == true) return
    setContinuousAutonomousMode(
      enabled = true,
      instrumentsProvider = instrumentsProvider,
      blocksProvider = blocksProvider,
    )
  }

  /**
   * Toggles continuous hands-free AI orchestration: periodically queries NIH PubMed & arXiv,
   * assimilates science via Gemini, evaluates every enabled .acct vault, stages Maker-Checker
   * OrderTickets, and seals digests into the SHA-256 Protocol Vault without user intervention.
   */
  fun setContinuousAutonomousMode(
    enabled: Boolean,
    instrumentsProvider: () -> List<FinancialInstrument>,
    blocksProvider: () -> List<ProtocolBlock>,
  ) {
    continuousJob?.cancel()
    continuousJob = null
    if (!enabled) {
      _autonomousStatus.value = _autonomousStatus.value.copy(
        continuousLoopActive = false,
        currentStage = if (_autonomousStatus.value.isRunning) _autonomousStatus.value.currentStage else "Paused by operator",
      )
      return
    }
    _autonomousStatus.value = _autonomousStatus.value.copy(continuousLoopActive = true)
    continuousJob = viewModelScope.launch {
      delay(1_200L)
      while (isActive) {
        executeAutonomousCycleInternal(
          instruments = instrumentsProvider(),
          existingBlocks = blocksProvider(),
        )
        delay(90_000L)
      }
    }
  }

  fun runAutonomousEndToEndCycle(
    instruments: List<FinancialInstrument>,
    existingBlocks: List<ProtocolBlock>,
  ) {
    viewModelScope.launch {
      executeAutonomousCycleInternal(instruments, existingBlocks)
    }
  }

  private fun appendAutoLog(stage: String, message: String) {
    val current = _autonomousStatus.value
    _autonomousStatus.value = current.copy(
      currentStage = stage,
      cycleLogs = (listOf("[$stage] $message") + current.cycleLogs).take(16),
    )
  }

  private suspend fun executeAutonomousCycleInternal(
    instruments: List<FinancialInstrument>,
    existingBlocks: List<ProtocolBlock>,
  ) {
    if (_autonomousStatus.value.isRunning) return
    _autonomousStatus.value = _autonomousStatus.value.copy(isRunning = true)

    try {
      val actor = auth.currentUser?.displayName?.ifBlank { "Meridian AI" } ?: "Meridian AI"

      // Step 1: Ensure .acct accounts exist
      var accounts = (vaultAccountsState.value as? UiState.Success)?.data.orEmpty()
      if (accounts.isEmpty()) {
        appendAutoLog("Bootstrap", "Seeding default DYREO .acct vaults...")
        repository.seedDefaultVaultAccounts(emptyList())
        delay(800L)
        accounts = (vaultAccountsState.value as? UiState.Success)?.data.orEmpty()
      }

      // Step 2: Live fetch from NIH PubMed & arXiv only
      val preset = ScienceDossierCatalog.queryPresets[queryPresetCursor % ScienceDossierCatalog.queryPresets.size]
      queryPresetCursor++
      appendAutoLog("NIH PubMed + arXiv", "Querying \"${preset.searchQuery}\"...")
      _isSearchingLiterature.value = true
      val litResult = literatureClient.searchAuthorizedLiterature(
        query = preset.searchQuery,
        scope = LiteratureSearchScope.BOTH,
        maxPerSource = 2,
      )
      _isSearchingLiterature.value = false

      var currentBriefs = (scienceAssimilationsState.value as? UiState.Success)?.data.orEmpty()
      val topArticle = litResult.getOrNull()?.firstOrNull()
      if (litResult.isSuccess) {
        val articles = litResult.getOrThrow()
        _literatureResults.value = UiState.Success(articles)
        appendAutoLog("NIH PubMed + arXiv", "Retrieved ${articles.size} verified records.")
      } else {
        appendAutoLog("Literature Notice", litResult.exceptionOrNull()?.localizedMessage ?: "No articles fetched; continuing with saved briefs.")
      }

      // Step 3: Autonomous Gemini Science Assimilation of top verified paper
      if (topArticle != null && ScienceLiteratureClient.isAuthorizedScienceArticle(topArticle)) {
        appendAutoLog("Gemini Science", "Assimilating ${topArticle.identifier}...")
        _scienceAiState.value = AiStreamState.Loading
        val (draft, modelUsed) = aiService.streamScienceAssimilation(
          article = topArticle,
          domainHint = preset.domain,
          availableInstruments = instruments,
          availableAccounts = accounts,
          onStreamChunk = { _scienceAiState.value = AiStreamState.Streaming(it) },
        )
        val saveRes = repository.saveScienceAssimilation(
          ownerName = actor,
          sourceExcerpt = topArticle.formattedExcerptForAi,
          draft = draft,
          modelUsed = modelUsed,
        )
        val savedId = saveRes.getOrNull()
        if (savedId != null) {
          val rec = ScienceAssimilationRecord(
            id = savedId,
            ownerId = currentUserId,
            ownerName = actor,
            title = draft.title,
            domainCategory = draft.domainCategory.name,
            sourceExcerpt = topArticle.formattedExcerptForAi,
            assimilatedSummary = draft.assimilatedSummary,
            keyFindings = draft.keyFindings,
            mappedSymbols = draft.mappedSymbols,
            signalBias = draft.signalBias.name,
            confidenceScore = draft.confidenceScore.toLong(),
            recommendedVaultAcct = draft.recommendedVaultAcct,
            modelUsed = modelUsed,
          )
          _scienceAiState.value = AiStreamState.Success(rec, modelUsed)
          currentBriefs = listOf(rec) + currentBriefs
          auditRepository.recordAuditLog(
            actorName = actor,
            action = AuditAction.SCIENCE_ASSIMILATED,
            targetType = "SCIENCE_BRIEF",
            targetId = savedId,
            summary = "Auto-assimilated ${topArticle.identifier} ($modelUsed) -> ${draft.recommendedVaultAcct}",
            severity = AuditSeverity.INFO,
          )
          appendAutoLog("Gemini Science", "Saved ${topArticle.identifier} (${draft.confidenceScore}% conf -> ${draft.recommendedVaultAcct})")
        }
      }

      // Step 4: Evaluate each enabled .acct vault and autonomously stage risk-checked OrderTickets + Vault Seal
      val enabledAccounts = accounts.filter { it.autoTradeEnabled }
      var stagedTicketsCount = 0
      var mutableInstruments = instruments.toMutableList()
      var mutableBlocks = existingBlocks.toMutableList()

      for (acct in enabledAccounts) {
        appendAutoLog("Auto-Trade ${acct.accountCode}", "Evaluating risk cap & science signals...")
        _autoTradeAiState.value = AiStreamState.Loading
        val proposal = aiService.streamAutoTradeEvaluation(
          account = acct,
          assimilatedBriefs = currentBriefs,
          instruments = mutableInstruments,
          onStreamChunk = { _autoTradeAiState.value = AiStreamState.Streaming(it) },
        )
        repository.recordVaultAutoProposal(proposal)
        _autoTradeAiState.value = AiStreamState.Success(proposal, proposal.modelUsed)
        auditRepository.recordAuditLog(
          actorName = actor,
          action = AuditAction.AUTO_TRADE_EVALUATED,
          targetType = "VAULT_ACCT",
          targetId = acct.id,
          summary = "Autonomous ${acct.accountCode}: ${proposal.action.name} ${proposal.symbol}",
          severity = if (proposal.riskCheckPassed) AuditSeverity.INFO else AuditSeverity.WARNING,
        )

        if (proposal.riskCheckPassed && proposal.action != AutoTradeAction.HOLD && proposal.action != AutoTradeAction.NONE) {
          val staged = autoStageTicketAndSeal(
            account = acct,
            proposal = proposal,
            actor = actor,
            instruments = mutableInstruments,
            blocks = mutableBlocks,
          )
          if (staged.first != null) {
            mutableInstruments = staged.second.toMutableList()
            mutableBlocks = staged.third.toMutableList()
            stagedTicketsCount++
            appendAutoLog("Staged & Sealed", "${acct.accountCode}: ${proposal.action.name} ${proposal.quantity} ${proposal.symbol} -> Ticket + Block")
          }
        } else {
          appendAutoLog("Evaluated", "${acct.accountCode}: ${proposal.action.label} (${proposal.riskCheckMessage})")
        }
      }

      val completed = _autonomousStatus.value.completedCycles + 1
      val summary = "Cycle #$completed complete: ${enabledAccounts.size} .acct vaults evaluated, $stagedTicketsCount OrderTickets staged & sealed."
      _autonomousStatus.value = _autonomousStatus.value.copy(
        isRunning = false,
        currentStage = "Idle (Last cycle succeeded)",
        completedCycles = completed,
        lastCycleSummary = summary,
      )
      _feedback.value = summary
    } catch (e: TimeoutCancellationException) {
      val msg = "Autonomous cycle timed out after Gemini fallback."
      Log.e(TAG, msg, e)
      appendAutoLog("Timeout", msg)
      _autonomousStatus.value = _autonomousStatus.value.copy(isRunning = false, currentStage = "Timeout", lastCycleSummary = msg)
    } catch (e: CancellationException) {
      _autonomousStatus.value = _autonomousStatus.value.copy(isRunning = false, currentStage = "Cancelled")
      throw e
    } catch (e: Exception) {
      val msg = e.localizedMessage ?: "Autonomous cycle error."
      Log.e(TAG, "Autonomous cycle failed: $msg", e)
      appendAutoLog("Error", msg)
      _autonomousStatus.value = _autonomousStatus.value.copy(isRunning = false, currentStage = "Error", lastCycleSummary = msg)
      _feedback.value = msg
    }
  }

  private suspend fun autoStageTicketAndSeal(
    account: VaultAutoAccount,
    proposal: AutoTradeProposalResult,
    actor: String,
    instruments: List<FinancialInstrument>,
    blocks: List<ProtocolBlock>,
  ): Triple<String?, List<FinancialInstrument>, List<ProtocolBlock>> {
    var updatedInstruments = instruments
    var targetInstrument = instruments.firstOrNull {
      it.symbol.equals(proposal.symbol, ignoreCase = true)
    }

    if (targetInstrument == null) {
      val cleanSym = proposal.symbol.trim().uppercase(Locale.US).ifBlank { "ADR" }.take(16)
      val instRes = extensionRepository.createInstrument(
        symbol = cleanSym,
        name = "$cleanSym Autonomous Instrument",
        assetClass = AssetClass.EQUITY,
        identifier = "AUTO-$cleanSym",
        venueCode = "XNAS",
        currency = "USD",
        settlementCycle = SettlementCycle.T2,
        custodianLabel = "Meridian Vault Custody",
        notionalLimit = account.baseCapitalUsd,
        initialStatus = InstrumentLifecycle.REVIEW,
        minRole = EnterpriseRole.OPERATOR.name,
        notes = "Auto-registered during hands-free ${account.accountCode} science strategy run.",
      )
      val newInstId = instRes.getOrNull() ?: return Triple(null, updatedInstruments, blocks)
      targetInstrument = FinancialInstrument(
        id = newInstId,
        ownerId = currentUserId,
        allowedUids = listOf(currentUserId),
        symbol = cleanSym,
        name = "$cleanSym Autonomous Instrument",
        venueCode = "XNAS",
        currency = "USD",
      )
      updatedInstruments = listOf(targetInstrument) + updatedInstruments
    }

    val side = when (proposal.action) {
      AutoTradeAction.BUY -> TicketSide.BUY
      AutoTradeAction.SELL -> TicketSide.SELL
      AutoTradeAction.REBALANCE -> TicketSide.REBALANCE
      AutoTradeAction.HEDGE -> TicketSide.HEDGE
      AutoTradeAction.HOLD, AutoTradeAction.NONE -> TicketSide.REBALANCE
    }

    val ticketId = extensionRepository.createOrderTicket(
      ownerName = actor,
      instrument = targetInstrument,
      side = side,
      orderType = TicketOrderType.LIMIT,
      quantity = proposal.quantity,
      referencePrice = proposal.referencePrice,
      counterparty = "Autonomous ${account.accountCode}",
      settlementDate = LocalDate.now().plusDays(2).toString(),
      rationale = "[${account.accountCode} | ${proposal.modelUsed}] ${proposal.rationale}".take(300),
    ).getOrNull() ?: return Triple(null, updatedInstruments, blocks)

    auditRepository.recordAuditLog(
      actorName = actor,
      action = AuditAction.ORDER_TICKET_CREATED,
      targetType = "ORDER_TICKET",
      targetId = ticketId,
      summary = "AI staged ${side.name} ${proposal.quantity} ${targetInstrument.symbol} (${account.accountCode})",
      severity = AuditSeverity.SECURITY,
    )

    val payload = "${account.accountCode}|${proposal.action.name}|${targetInstrument.symbol}|qty=${proposal.quantity}|px=${proposal.referencePrice}|sci=${proposal.scienceCitation}"
    var updatedBlocks = blocks
    protocolRepository.sealProtocolBlock(
      ownerName = actor,
      existingBlocks = blocks,
      eventType = "AUTO_TRADE_TICKET_SEAL",
      standard = ProtocolBlockStandard.DYREO_P2,
      instrumentSymbol = targetInstrument.symbol,
      payloadCanonical = payload,
      summary = "${account.accountCode} ${side.name} ${targetInstrument.symbol} grounded in ${proposal.scienceCitation.take(70)}",
    ).onSuccess { block ->
      updatedBlocks = blocks + block
    }

    return Triple(ticketId, updatedInstruments, updatedBlocks)
  }

  fun searchAuthorizedLiterature(
    query: String,
    scope: LiteratureSearchScope,
  ) {
    viewModelScope.launch {
      _isSearchingLiterature.value = true
      _literatureResults.value = UiState.Loading
      literatureClient.searchAuthorizedLiterature(query, scope)
        .onSuccess { articles ->
          _literatureResults.value = UiState.Success(articles)
          _feedback.value = if (articles.isEmpty()) {
            "No matching NIH PubMed or arXiv records found for \"$query\"."
          } else {
            "Fetched ${articles.size} verified NIH PubMed / arXiv papers."
          }
        }
        .onFailure { err ->
          val msg = err.localizedMessage ?: "Failed querying NIH PubMed / arXiv."
          Log.e(TAG, "Authorized literature lookup failed: $msg", err)
          _literatureResults.value = UiState.Error(msg)
          _feedback.value = msg
        }
      _isSearchingLiterature.value = false
    }
  }

  fun assimilateArticleWithGemini(
    article: ScienceArticle,
    domainHint: ScienceDomain,
    availableInstruments: List<FinancialInstrument>,
    availableAccounts: List<VaultAutoAccount>,
  ) {
    if (!ScienceLiteratureClient.isAuthorizedScienceArticle(article)) {
      _scienceAiState.value = AiStreamState.Error(
        "Source blocked: Knowledge must come strictly from verified NIH PubMed or arXiv records."
      )
      return
    }
    viewModelScope.launch {
      _scienceAiState.value = AiStreamState.Loading
      try {
        val (draft, modelUsed) = aiService.streamScienceAssimilation(
          article = article,
          domainHint = domainHint,
          availableInstruments = availableInstruments,
          availableAccounts = availableAccounts,
          onStreamChunk = { partial ->
            _scienceAiState.value = AiStreamState.Streaming(partial)
          },
        )

        val ownerName = auth.currentUser?.displayName?.ifBlank { "Analyst" } ?: "Analyst"
        val saveRes = repository.saveScienceAssimilation(
          ownerName = ownerName,
          sourceExcerpt = article.formattedExcerptForAi,
          draft = draft,
          modelUsed = modelUsed,
        )

        saveRes.onSuccess { docId ->
          val savedRecord = ScienceAssimilationRecord(
            id = docId,
            ownerId = currentUserId,
            ownerName = ownerName,
            title = draft.title,
            domainCategory = draft.domainCategory.name,
            sourceExcerpt = article.formattedExcerptForAi,
            assimilatedSummary = draft.assimilatedSummary,
            keyFindings = draft.keyFindings,
            mappedSymbols = draft.mappedSymbols,
            signalBias = draft.signalBias.name,
            confidenceScore = draft.confidenceScore.toLong(),
            recommendedVaultAcct = draft.recommendedVaultAcct,
            modelUsed = modelUsed,
          )
          _scienceAiState.value = AiStreamState.Success(savedRecord, modelUsed)
          auditRepository.recordAuditLog(
            actorName = ownerName,
            action = AuditAction.SCIENCE_ASSIMILATED,
            targetType = "SCIENCE_BRIEF",
            targetId = docId,
            summary = "Assimilated ${article.identifier} via $modelUsed -> ${draft.recommendedVaultAcct}",
            severity = AuditSeverity.INFO,
          )
          _feedback.value = "Assimilated ${article.identifier} & saved to Knowledge Vault."
        }.onFailure { err ->
          _scienceAiState.value = AiStreamState.Error(
            err.localizedMessage ?: "Failed persisting scientific synthesis to Firestore."
          )
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Gemini science assimilation timed out after fallback", e)
        _scienceAiState.value = AiStreamState.Error("Gemini assimilation timed out. Please retry.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Gemini science assimilation failed", e)
        _scienceAiState.value = AiStreamState.Error(
          e.localizedMessage ?: "Gemini science assimilation failed."
        )
      }
    }
  }

  fun deleteAssimilation(docId: String) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.deleteScienceAssimilation(docId)
        .onSuccess { _feedback.value = "Removed science brief from library." }
        .onFailure { _feedback.value = it.localizedMessage ?: "Delete failed." }
      _isBusy.value = false
    }
  }

  fun seedDefaultVaultAccounts() {
    val existing = (vaultAccountsState.value as? UiState.Success)?.data.orEmpty()
    viewModelScope.launch {
      _isBusy.value = true
      repository.seedDefaultVaultAccounts(existing)
        .onSuccess { added ->
          if (added > 0) {
            _feedback.value = "Initialized $added DYREO .acct auto-trading vault profiles."
          }
        }
        .onFailure { _feedback.value = it.localizedMessage ?: "Unable to initialize .acct vaults." }
      _isBusy.value = false
    }
  }

  fun createVaultAccount(
    accountCode: String,
    vaultLabel: String,
    trancheCode: VaultTrancheCode,
    baseCapitalUsd: Double,
    riskTier: VaultRiskTier,
    maxOrderNotionalUsd: Double,
    stopDrawdownPct: Double,
    scienceFocus: String,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.createVaultAccount(
        accountCode = accountCode,
        vaultLabel = vaultLabel,
        trancheCode = trancheCode,
        baseCapitalUsd = baseCapitalUsd,
        riskTier = riskTier,
        maxOrderNotionalUsd = maxOrderNotionalUsd,
        stopDrawdownPct = stopDrawdownPct,
        autoTradeEnabled = true,
        scienceFocus = scienceFocus,
      ).onSuccess {
        _feedback.value = "Created vault mandate $accountCode."
      }.onFailure { err ->
        _feedback.value = err.localizedMessage ?: "Failed creating .acct vault."
      }
      _isBusy.value = false
    }
  }

  fun toggleAutoTrade(account: VaultAutoAccount, enabled: Boolean) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.updateVaultPolicy(
        accountId = account.id,
        autoTradeEnabled = enabled,
        riskTier = account.parsedRiskTier,
        maxOrderNotionalUsd = account.maxOrderNotionalUsd,
        stopDrawdownPct = account.stopDrawdownPct,
      ).onSuccess {
        _feedback.value = "${account.accountCode} auto-trading ${if (enabled) "ENABLED" else "PAUSED"}."
      }.onFailure { err ->
        _feedback.value = err.localizedMessage ?: "Unable to update policy."
      }
      _isBusy.value = false
    }
  }

  fun evaluateVaultAutoTradeWithGemini(
    account: VaultAutoAccount,
    briefs: List<ScienceAssimilationRecord>,
    instruments: List<FinancialInstrument>,
  ) {
    viewModelScope.launch {
      _autoTradeAiState.value = AiStreamState.Loading
      try {
        val proposal = aiService.streamAutoTradeEvaluation(
          account = account,
          assimilatedBriefs = briefs,
          instruments = instruments,
          onStreamChunk = { partial ->
            _autoTradeAiState.value = AiStreamState.Streaming(partial)
          },
        )
        repository.recordVaultAutoProposal(proposal)
          .onSuccess {
            val actor = auth.currentUser?.displayName?.ifBlank { "Analyst" } ?: "Analyst"
            auditRepository.recordAuditLog(
              actorName = actor,
              action = AuditAction.AUTO_TRADE_EVALUATED,
              targetType = "VAULT_ACCT",
              targetId = account.id,
              summary = "${account.accountCode}: ${proposal.action.name} ${proposal.symbol} via ${proposal.modelUsed}",
              severity = if (proposal.riskCheckPassed) AuditSeverity.INFO else AuditSeverity.WARNING,
            )
            _autoTradeAiState.value = AiStreamState.Success(proposal, proposal.modelUsed)
            _feedback.value = "${account.accountCode}: Gemini proposed ${proposal.action.label} ${proposal.symbol}."
          }
          .onFailure { err ->
            _autoTradeAiState.value = AiStreamState.Error(
              err.localizedMessage ?: "Failed persisting auto-trade evaluation."
            )
          }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Gemini auto-trade evaluation timed out after fallback", e)
        _autoTradeAiState.value = AiStreamState.Error("Gemini evaluation timed out. Please retry.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Gemini auto-trade evaluation failed", e)
        _autoTradeAiState.value = AiStreamState.Error(
          e.localizedMessage ?: "Gemini auto-trade evaluation failed."
        )
      }
    }
  }

  fun stageProposalAsOrderTicket(
    account: VaultAutoAccount,
    instruments: List<FinancialInstrument>,
    existingBlocks: List<ProtocolBlock>,
  ) {
    val action = account.parsedAction
    if (action == AutoTradeAction.HOLD || action == AutoTradeAction.NONE) {
      _feedback.value = "Proposal action is ${action.label}; no order ticket required."
      return
    }
    val risk = VaultRiskGuard.validateProposalRisk(
      account = account,
      action = action,
      quantity = account.lastProposalQty,
      referencePrice = account.lastProposalPrice,
    )
    if (!risk.passed) {
      _feedback.value = risk.message
      return
    }
    val proposal = AutoTradeProposalResult(
      accountId = account.id,
      accountCode = account.accountCode,
      action = action,
      symbol = account.lastProposalSymbol,
      quantity = account.lastProposalQty,
      referencePrice = account.lastProposalPrice,
      notionalUsd = account.lastProposalNotionalUsd,
      rationale = account.lastProposalRationale,
      scienceCitation = account.lastScienceCitation,
      riskCheckPassed = true,
      riskCheckMessage = risk.message,
      modelUsed = account.lastModelUsed,
    )
    viewModelScope.launch {
      _isBusy.value = true
      val actor = auth.currentUser?.displayName?.ifBlank { "Analyst" } ?: "Analyst"
      val (ticketId, _, _) = autoStageTicketAndSeal(
        account = account,
        proposal = proposal,
        actor = actor,
        instruments = instruments,
        blocks = existingBlocks,
      )
      _feedback.value = if (ticketId != null) {
        "Staged OrderTicket & sealed vault digest for ${account.accountCode}."
      } else {
        "Unable to stage OrderTicket for ${account.accountCode}."
      }
      _isBusy.value = false
    }
  }

  fun deleteVaultAccount(accountId: String) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.deleteVaultAccount(accountId)
        .onSuccess { _feedback.value = "Removed .acct vault policy." }
        .onFailure { _feedback.value = it.localizedMessage ?: "Unable to delete vault." }
      _isBusy.value = false
    }
  }

  fun askCopilot(
    question: String,
    accounts: List<VaultAutoAccount>,
    briefs: List<ScienceAssimilationRecord>,
  ) {
    val cleanQ = question.trim()
    if (cleanQ.length < 2) return
    viewModelScope.launch {
      _copilotAiState.value = AiStreamState.Loading
      val historyContents = _copilotHistory.value.map { (role, text) ->
        content(role) { text(text) }
      }
      try {
        val (reply, usedModel) = aiService.streamCopilotChat(
          history = historyContents,
          question = cleanQ,
          accounts = accounts,
          briefs = briefs,
          onStreamChunk = { partial ->
            _copilotAiState.value = AiStreamState.Streaming(partial)
          },
        )
        _copilotHistory.value = _copilotHistory.value + ("user" to cleanQ) + ("model" to reply)
        _copilotAiState.value = AiStreamState.Success(reply, usedModel)
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Copilot query timed out", e)
        _copilotAiState.value = AiStreamState.Error("Gemini copilot timed out. Please retry.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Copilot query failed", e)
        _copilotAiState.value = AiStreamState.Error(e.localizedMessage ?: "Copilot query failed.")
      }
    }
  }

  private fun mapStreamError(error: Throwable, fallback: String): String {
    if (error is CancellationException) throw error
    val fsErr = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    return fsErr?.localizedMessage ?: error.localizedMessage ?: fallback
  }

  override fun onCleared() {
    continuousJob?.cancel()
    super.onCleared()
  }
}
