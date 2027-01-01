package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.auth.EnterpriseRole
import com.example.core.data.AuditAction
import com.example.core.data.AuditSeverity
import com.example.core.data.CounterpartyManifestCatalog
import com.example.core.data.EnterpriseRepository
import com.example.core.data.ProtocolRepository
import com.example.core.data.UiState
import com.example.core.network.UkParliamentClient
import com.example.core.protocol.ChainVerificationReport
import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.CusipVerificationResult
import com.example.core.protocol.DyreoAllocationSummary
import com.example.core.protocol.EnvelopeProtocol
import com.example.core.protocol.MortarPriorityResult
import com.example.core.protocol.ParliamentContact
import com.example.core.protocol.ProtocolBlock
import com.example.core.protocol.ProtocolBlockStandard
import com.example.core.protocol.ProtocolEnvelope
import com.example.core.protocol.QuantSuiteOutput
import com.example.core.protocol.TranslatedEnvelopeResult
import com.example.core.protocol.WireProtocolEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ProtocolViewModel(
  private val protocolRepository: ProtocolRepository,
  private val auditRepository: EnterpriseRepository,
  private val parliamentClient: UkParliamentClient = UkParliamentClient(),
  val currentUserId: String,
  private val auth: FirebaseAuth = Firebase.auth,
) : ViewModel() {

  private val _feedback = MutableStateFlow<String?>(null)
  val feedback: StateFlow<String?> = _feedback.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val isAdminFlow: Flow<Boolean> =
    auditRepository.observeMyProfile(currentUserId)
      .map { it?.parsedRole == EnterpriseRole.ADMIN || auditRepository.isBootstrappedAdmin(auth.currentUser) }
      .catch { emit(auditRepository.isBootstrappedAdmin(auth.currentUser)) }
      .distinctUntilChanged()

  val protocolBlocksState: StateFlow<UiState<List<ProtocolBlock>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> protocolRepository.observeProtocolBlocks(currentUserId, isAdmin) }
      .asUiState("Failed to load protocol vault ledger")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val protocolEnvelopesState: StateFlow<UiState<List<ProtocolEnvelope>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> protocolRepository.observeProtocolEnvelopes(currentUserId, isAdmin) }
      .asUiState("Failed to load protocol wire envelopes")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  // --- Wire Translation & Validation ---
  private val _translatedEnvelope = MutableStateFlow(
    WireProtocolEngine.translateProtocolEnvelope(
      sourceProtocol = EnvelopeProtocol.REST,
      targetProtocol = EnvelopeProtocol.FIX_5_0,
      symbol = "LEU",
      cusipOrId = "917300AA1",
      sideLabel = "BUY",
      quantity = 1000.0,
      price = 52.40,
      currency = "USD",
      venueCode = "XNYS",
      counterparty = "BNY Mellon DTC #0901",
    )
  )
  val translatedEnvelope: StateFlow<TranslatedEnvelopeResult> = _translatedEnvelope.asStateFlow()

  private val _customFixValidation = MutableStateFlow<Pair<Boolean, String>?>(null)
  val customFixValidation: StateFlow<Pair<Boolean, String>?> = _customFixValidation.asStateFlow()

  // --- CUSIP P-1 & 31-Algorithm Engine ---
  private val _cusipResult = MutableStateFlow(CusipAndQuantEngine.verifyCusip("917300AA1"))
  val cusipResult: StateFlow<CusipVerificationResult> = _cusipResult.asStateFlow()

  private val _cusipError = MutableStateFlow<String?>(null)
  val cusipError: StateFlow<String?> = _cusipError.asStateFlow()

  private val _quantSuite = MutableStateFlow(
    CusipAndQuantEngine.runAll31Algorithms(
      instrumentLabel = "USEC 917300AA1 -> LEU",
      principalUsd = 350_000_000.0,
      couponRatePct = 6.625,
      annualizedVolPct = 24.0,
    )
  )
  val quantSuite: StateFlow<QuantSuiteOutput> = _quantSuite.asStateFlow()

  // --- DYREO, MORTAR & Vault Chain Verification ---
  private val _dyreoAllocation = MutableStateFlow(CusipAndQuantEngine.computeDyreoAllocation())
  val dyreoAllocation: StateFlow<DyreoAllocationSummary> = _dyreoAllocation.asStateFlow()

  private val _mortarResult = MutableStateFlow(
    CusipAndQuantEngine.computeMortarPriority(
      charlsonIndex = 8,
      ageYears = 62,
      areaDeprivationIndex = 84,
      uninsured = true,
      daysWaiting = 240,
    )
  )
  val mortarResult: StateFlow<MortarPriorityResult> = _mortarResult.asStateFlow()

  private val _chainReport = MutableStateFlow<ChainVerificationReport?>(null)
  val chainReport: StateFlow<ChainVerificationReport?> = _chainReport.asStateFlow()

  // --- Live UK Parliament Hub ---
  private val _parliamentContacts = MutableStateFlow(CounterpartyManifestCatalog.ukParliamentBaseline)
  val parliamentContacts: StateFlow<List<ParliamentContact>> = _parliamentContacts.asStateFlow()

  private val _isFetchingParliament = MutableStateFlow(false)
  val isFetchingParliament: StateFlow<Boolean> = _isFetchingParliament.asStateFlow()

  fun clearFeedback() {
    _feedback.value = null
  }

  private fun actorName(): String =
    auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
      ?: auth.currentUser?.email?.substringBefore("@")
      ?: "Enterprise User"

  fun translateWireMessage(
    source: EnvelopeProtocol,
    target: EnvelopeProtocol,
    symbol: String,
    cusipOrId: String,
    sideLabel: String,
    quantity: Double,
    price: Double,
    currency: String,
    venueCode: String,
    counterparty: String,
  ) {
    val headCid = (protocolBlocksState.value as? UiState.Success)?.data?.lastOrNull()?.blockHash
      ?: CusipAndQuantEngine.GENESIS_HASH
    _translatedEnvelope.value = WireProtocolEngine.translateProtocolEnvelope(
      sourceProtocol = source,
      targetProtocol = target,
      symbol = symbol,
      cusipOrId = cusipOrId,
      sideLabel = sideLabel,
      quantity = quantity,
      price = price,
      currency = currency,
      venueCode = venueCode,
      counterparty = counterparty,
      prevCid = headCid,
    )
    _feedback.value = "Translated ${symbol.uppercase()} to ${target.label}."
  }

  fun validateCustomFixPayload(fixText: String) {
    _customFixValidation.value = WireProtocolEngine.validateFixMessage(fixText)
  }

  fun saveTranslatedEnvelope() {
    val current = _translatedEnvelope.value
    viewModelScope.launch {
      _isBusy.value = true
      protocolRepository.saveProtocolEnvelope(
        instrumentSymbol = current.instrumentSymbol,
        sourceProtocol = current.sourceProtocol,
        targetProtocol = current.targetProtocol,
        wirePayload = current.formattedPayload,
        checksumStatus = current.checksumSummary,
        cidDigest = current.cidDigest,
      ).onSuccess { id ->
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = AuditAction.PROTOCOL_ENVELOPE_TRANSLATED,
          targetType = "PROTOCOL_ENVELOPE",
          targetId = id,
          summary = "Saved ${current.sourceProtocol.label} -> ${current.targetProtocol.label} envelope for ${current.instrumentSymbol}.",
          severity = AuditSeverity.INFO,
        )
        _feedback.value = "Protocol envelope saved to Firestore."
      }.onFailure {
        _feedback.value = it.localizedMessage ?: "Failed to save protocol envelope."
      }
      _isBusy.value = false
    }
  }

  fun deleteEnvelope(envelopeId: String) {
    viewModelScope.launch {
      _isBusy.value = true
      protocolRepository.deleteProtocolEnvelope(envelopeId)
        .onSuccess { _feedback.value = "Envelope removed." }
        .onFailure { _feedback.value = it.localizedMessage ?: "Failed to remove envelope." }
      _isBusy.value = false
    }
  }

  fun verifyCusip(rawCusip: String) {
    runCatching { CusipAndQuantEngine.verifyCusip(rawCusip) }
      .onSuccess { result ->
        _cusipError.value = null
        _cusipResult.value = result
        viewModelScope.launch {
          auditRepository.recordAuditLog(
            actorName = actorName(),
            action = AuditAction.CUSIP_VERIFIED,
            targetType = "CUSIP",
            targetId = result.canonicalCusip9,
            summary = "P-1 Mod-10 check on ${result.normalizedInput}: expected=${result.calculatedCheckDigit}, recorded=${result.recordedCheckDigit ?: "N/A"}.",
            severity = AuditSeverity.INFO,
          )
        }
      }
      .onFailure { err ->
        _cusipError.value = err.localizedMessage ?: "Invalid CUSIP format."
      }
  }

  fun execute31Algorithms(
    label: String,
    principalUsd: Double,
    couponPct: Double,
    volPct: Double,
  ) {
    _quantSuite.value = CusipAndQuantEngine.runAll31Algorithms(
      instrumentLabel = label.ifBlank { "MERIDIAN-CUSTOM" },
      principalUsd = principalUsd,
      couponRatePct = couponPct,
      annualizedVolPct = volPct,
    )
    _feedback.value = "Executed 31 algorithms for ${label.ifBlank { "Custom" }}."
  }

  fun sealQuantSuiteBlock() {
    val suite = _quantSuite.value
    val blocks = (protocolBlocksState.value as? UiState.Success)?.data.orEmpty()
    val payload = "${suite.instrumentLabel}|${suite.notionalUsd}|${suite.couponPct}|${suite.suiteDigestSha256}"
    sealBlockInternal(
      existingBlocks = blocks,
      eventType = "QUANT_31_EXECUTION",
      standard = ProtocolBlockStandard.CUSIP_P1,
      symbol = suite.instrumentLabel.take(16),
      payloadCanonical = payload,
      summary = "31-Algo digest ${suite.suiteDigestSha256.take(12)} for ${suite.instrumentLabel}.",
    )
  }

  fun updateDyreoAllocation(corpusUsd: Double, housingPct: Double) {
    val remaining = 100.0 - housingPct.coerceIn(40.0, 50.0)
    val microgrid = remaining * 0.42
    val tips = remaining * 0.44
    _dyreoAllocation.value = CusipAndQuantEngine.computeDyreoAllocation(
      corpusUsd = corpusUsd,
      housingPct = housingPct,
      microgridBaseloadPct = microgrid,
      sovereignTipsPct = tips,
    )
  }

  fun sealDyreoBlock() {
    val dyreo = _dyreoAllocation.value
    val blocks = (protocolBlocksState.value as? UiState.Success)?.data.orEmpty()
    val payload = dyreo.tranches.joinToString("|") { "${it.code}:${it.weightPct}:${it.allocatedUsd}" }
    sealBlockInternal(
      existingBlocks = blocks,
      eventType = "DYREO_P2_REBALANCE",
      standard = ProtocolBlockStandard.DYREO_P2,
      symbol = "DYREO-ADR",
      payloadCanonical = payload,
      summary = "DYREO 4-account allocation (${dyreo.housingWeightBand}), ${dyreo.p3MarylandClaimRef}.",
    )
  }

  fun evaluateMortar(charlson: Int, age: Int, adi: Int, uninsured: Boolean, daysWaiting: Int) {
    _mortarResult.value = CusipAndQuantEngine.computeMortarPriority(
      charlsonIndex = charlson,
      ageYears = age,
      areaDeprivationIndex = adi,
      uninsured = uninsured,
      daysWaiting = daysWaiting,
    )
  }

  fun verifyLedgerChain() {
    val blocks = (protocolBlocksState.value as? UiState.Success)?.data.orEmpty()
    val report = WireProtocolEngine.verifyProtocolChain(blocks)
    _chainReport.value = report
    _feedback.value = report.details
  }

  fun sealWireEnvelopeBlock() {
    val env = _translatedEnvelope.value
    val blocks = (protocolBlocksState.value as? UiState.Success)?.data.orEmpty()
    val std = when (env.targetProtocol) {
      EnvelopeProtocol.FIX_4_4 -> ProtocolBlockStandard.FIX_4_4
      EnvelopeProtocol.FIX_5_0 -> ProtocolBlockStandard.FIX_5_0
      EnvelopeProtocol.ISO_20022 -> ProtocolBlockStandard.ISO_20022
      else -> ProtocolBlockStandard.OSIP_DAG
    }
    sealBlockInternal(
      existingBlocks = blocks,
      eventType = "WIRE_ATTESTATION",
      standard = std,
      symbol = env.instrumentSymbol,
      payloadCanonical = env.formattedPayload,
      summary = "Sealed ${env.targetProtocol.label} envelope CID ${env.cidDigest.take(12)} for ${env.instrumentSymbol}.",
    )
  }

  private fun sealBlockInternal(
    existingBlocks: List<ProtocolBlock>,
    eventType: String,
    standard: ProtocolBlockStandard,
    symbol: String,
    payloadCanonical: String,
    summary: String,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      protocolRepository.sealProtocolBlock(
        ownerName = actorName(),
        existingBlocks = existingBlocks,
        eventType = eventType,
        standard = standard,
        instrumentSymbol = symbol,
        payloadCanonical = payloadCanonical,
        summary = summary,
      ).onSuccess { block ->
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = AuditAction.PROTOCOL_BLOCK_SEALED,
          targetType = "PROTOCOL_BLOCK",
          targetId = block.id,
          summary = "Sealed block #${block.blockIndex} [${standard.label}] ${block.blockHash.take(12)}.",
          severity = AuditSeverity.SECURITY,
        )
        _chainReport.value = WireProtocolEngine.verifyProtocolChain(existingBlocks + block)
        _feedback.value = "Sealed SHA-256 Block #${block.blockIndex}."
      }.onFailure {
        _feedback.value = it.localizedMessage ?: "Failed to seal protocol block."
      }
      _isBusy.value = false
    }
  }

  fun fetchLiveParliament(query: String, houseFilter: Int?) {
    viewModelScope.launch {
      _isFetchingParliament.value = true
      parliamentClient.lookupByQuery(query = query, houseFilter = houseFilter)
        .onSuccess { liveList ->
          val merged = (liveList + CounterpartyManifestCatalog.ukParliamentBaseline)
            .distinctBy { it.id }
          _parliamentContacts.value = merged
          _feedback.value = if (liveList.isEmpty()) {
            "No new live Parliament records matched \"$query\"; institutional baselines shown."
          } else {
            "Fetched ${liveList.size} live record(s) from members-api.parliament.uk."
          }
        }
        .onFailure { err ->
          _feedback.value = "UK Parliament API notice: ${err.localizedMessage ?: "offline/timeout"}."
        }
      _isFetchingParliament.value = false
    }
  }

  private fun <T> Flow<T>.asUiState(fallback: String): Flow<UiState<T>> =
    this.map<T, UiState<T>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
          .filterIsInstance<FirebaseFirestoreException>()
          .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        emit(UiState.Error((firestoreError ?: error).localizedMessage ?: fallback))
      }
}
