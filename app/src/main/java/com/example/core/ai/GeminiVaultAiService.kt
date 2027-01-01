package com.example.core.ai

import android.util.Log
import com.example.core.data.AutoTradeAction
import com.example.core.data.AutoTradeProposalResult
import com.example.core.data.FinancialInstrument
import com.example.core.data.ScienceAssimilationDraft
import com.example.core.data.ScienceAssimilationRecord
import com.example.core.data.ScienceDomain
import com.example.core.data.SignalBias
import com.example.core.data.VaultAutoAccount
import com.example.core.data.VaultRiskGuard
import com.example.core.network.ScienceArticle
import com.example.core.network.ScienceLiteratureClient
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiVaultAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
  "unavailable",
  "overloaded",
  "high demand",
  "resource exhausted",
  "resource_exhausted",
  "quota",
  "rate limit",
  "too many requests",
  "deadline exceeded",
)

/**
 * Firebase AI Logic client powering Meridian's Scientific Knowledge Assimilation
 * and per-vault (.acct) Autonomous Trading Policy Synthesizer.
 * Uses App Check attestation with no client API key and transparent error reporting.
 */
class GeminiVaultAiService {

  private val scienceSchema = Schema.obj(
    properties = mapOf(
      "title" to Schema.string(description = "Concise title of assimilated scientific research"),
      "domainCategory" to Schema.enumeration(
        values = ScienceDomain.entries.map { it.name },
        description = "Canonical science domain category",
      ),
      "assimilatedSummary" to Schema.string(description = "Executive synthesis connecting scientific findings to asset fundamentals and vault implications"),
      "keyFindings" to Schema.array(
        items = Schema.string(),
        description = "3 to 5 crisp quantitative findings extracted from the input",
      ),
      "mappedSymbols" to Schema.array(
        items = Schema.string(),
        description = "Up to 4 ticker symbols impacted (e.g. LEU, ADR, ADX, TIPS)",
      ),
      "signalBias" to Schema.enumeration(
        values = SignalBias.entries.map { it.name },
        description = "Directional or defensive portfolio signal implied by the research",
      ),
      "confidenceScore" to Schema.integer(description = "Integer confidence between 0 and 100"),
      "recommendedVaultAcct" to Schema.string(description = "Recommended vault .acct code such as vault-a-tips.acct, vault-b-housing.acct, vault-c-baseload.acct, or vault-d-reserve.acct"),
    ),
  )

  private val autoTradeSchema = Schema.obj(
    properties = mapOf(
      "action" to Schema.enumeration(
        values = listOf("BUY", "SELL", "REBALANCE", "HEDGE", "HOLD"),
        description = "Recommended order intent or HOLD for the .acct vault",
      ),
      "symbol" to Schema.string(description = "Target instrument ticker symbol (e.g. ADR, ADX, LEU, TIPS)"),
      "quantity" to Schema.double(description = "Proposed share or unit quantity (>= 0; 0 if HOLD)"),
      "referencePrice" to Schema.double(description = "Reference unit price in USD (> 0)"),
      "rationale" to Schema.string(description = "Audit-ready quantitative explanation citing risk bounds and science signals"),
      "scienceCitation" to Schema.string(description = "Title or key metric from the assimilated science brief driving this decision"),
    ),
  )

  private fun scienceConfig(level: ThinkingLevel) = generationConfig {
    responseMimeType = "application/json"
    responseSchema = scienceSchema
    maxOutputTokens = 4096
    thinkingConfig = thinkingConfig {
      thinkingLevel = level
    }
  }

  private fun autoTradeConfig(level: ThinkingLevel) = generationConfig {
    responseMimeType = "application/json"
    responseSchema = autoTradeSchema
    maxOutputTokens = 4096
    thinkingConfig = thinkingConfig {
      thinkingLevel = level
    }
  }

  private fun textConfig(level: ThinkingLevel) = generationConfig {
    maxOutputTokens = 4096
    thinkingConfig = thinkingConfig {
      thinkingLevel = level
    }
  }

  private val scienceSystemInstruction = content {
    text(
      "You are Meridian's Principal Scientific Assimilation Engine. Source scientific knowledge EXCLUSIVELY from the provided NIH PubMed (PMID) and/or arXiv (arXiv ID) abstracts. Reject or ignore external claims not grounded in the provided NIH PubMed / arXiv records, and explicitly cite each PMID or arXiv ID inside assimilatedSummary and keyFindings. Never output markdown.",
    )
  }

  private val autoTradeSystemInstruction = content {
    text(
      "You are Meridian's Quantitative Auto-Trading Strategist for individual .acct vaults. Evaluate the target .acct risk tier, capital, single-order cap, drawdown stop, and ONLY the provided NIH PubMed / arXiv assimilated science briefs to propose a disciplined maker-checker order intent (or HOLD if paused or unaligned). Cite the supporting PMID or arXiv ID inside scienceCitation.",
    )
  }

  private val copilotSystemInstruction = content {
    text(
      "You are Meridian's Scientific & Quantitative Vault Analyst. Answer concisely using ONLY facts grounded in the stored NIH PubMed / arXiv science briefs and per-vault .acct policies provided in context.",
    )
  }

  private val primaryScienceModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = PRIMARY_MODEL,
      generationConfig = scienceConfig(ThinkingLevel.LOW),
      systemInstruction = scienceSystemInstruction,
    )
  }

  private val fallbackScienceModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = FALLBACK_MODEL,
      generationConfig = scienceConfig(ThinkingLevel.MINIMAL),
      systemInstruction = scienceSystemInstruction,
    )
  }

  private val primaryAutoTradeModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = PRIMARY_MODEL,
      generationConfig = autoTradeConfig(ThinkingLevel.LOW),
      systemInstruction = autoTradeSystemInstruction,
    )
  }

  private val fallbackAutoTradeModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = FALLBACK_MODEL,
      generationConfig = autoTradeConfig(ThinkingLevel.MINIMAL),
      systemInstruction = autoTradeSystemInstruction,
    )
  }

  private val primaryCopilotModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = PRIMARY_MODEL,
      generationConfig = textConfig(ThinkingLevel.LOW),
      systemInstruction = copilotSystemInstruction,
    )
  }

  private val fallbackCopilotModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = FALLBACK_MODEL,
      generationConfig = textConfig(ThinkingLevel.MINIMAL),
      systemInstruction = copilotSystemInstruction,
    )
  }

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) {
      return true
    }
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  private suspend fun <T> runWithFallback(
    primary: GenerativeModel,
    fallback: GenerativeModel,
    block: suspend (model: GenerativeModel, modelName: String) -> T,
  ): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL) }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary model $PRIMARY_MODEL timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) {
        throw e
      }
      Log.w(TAG, "Primary model $PRIMARY_MODEL hit transient error; failing over to $FALLBACK_MODEL", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
  }

  suspend fun streamScienceAssimilation(
    article: ScienceArticle,
    domainHint: ScienceDomain,
    availableInstruments: List<FinancialInstrument>,
    availableAccounts: List<VaultAutoAccount>,
    onStreamChunk: (String) -> Unit,
  ): Pair<ScienceAssimilationDraft, String> {
    require(ScienceLiteratureClient.isAuthorizedScienceArticle(article)) {
      "Knowledge source rejected: only verified NIH PubMed (PMID) or arXiv papers are allowed."
    }

    val symbolsContext = availableInstruments.joinToString(", ") {
      "${it.symbol} (${it.name}, ${it.assetClass})"
    }.ifBlank { "ADR, ADX, LEU, TIPS, US10Y" }
    val acctsContext = availableAccounts.joinToString(", ") {
      "${it.accountCode} [${it.scienceFocus}]"
    }.ifBlank { "vault-a-tips.acct, vault-b-housing.acct, vault-c-baseload.acct, vault-d-reserve.acct" }

    val prompt = buildString {
      appendLine("Assimilate this verified ${article.source.label} scientific paper into Meridian's knowledge base.")
      appendLine("Source Identifier: ${article.identifier}")
      appendLine("Canonical URL: ${article.canonicalUrl}")
      appendLine("Authors: ${article.authorsSummary}")
      appendLine("Venue / Category: ${article.venueOrCategory} (${article.publishedDate})")
      appendLine("Domain Hint: ${domainHint.name}")
      appendLine("Known Registered Symbols: $symbolsContext")
      appendLine("Known Vault .acct Targets: $acctsContext")
      appendLine("Include [${article.identifier}] at the start of title and cite it inside assimilatedSummary.")
      appendLine("Verified Title: ${article.title}")
      appendLine("Verified Abstract:")
      appendLine(article.abstractText.trim().take(1800))
    }

    val (rawJson, usedModel) = runWithFallback(primaryScienceModel, fallbackScienceModel) { model, modelName ->
      val buffer = StringBuilder()
      model.generateContentStream(prompt).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) {
          buffer.append(delta)
          onStreamChunk(buffer.toString())
        }
      }
      buffer.toString() to modelName
    }

    require(rawJson.isNotBlank()) { "Gemini returned an empty scientific synthesis payload." }
    val draft = parseScienceAssimilationJson(
      rawJson = rawJson,
      fallbackTitle = "[${article.identifier}] ${article.title}".take(120),
      fallbackDomain = domainHint,
    )
    val citedTitle = if (draft.title.contains(article.identifier, ignoreCase = true)) {
      draft.title
    } else {
      "[${article.identifier}] ${draft.title}".take(120)
    }
    return draft.copy(title = citedTitle) to usedModel
  }

  suspend fun streamAutoTradeEvaluation(
    account: VaultAutoAccount,
    assimilatedBriefs: List<ScienceAssimilationRecord>,
    instruments: List<FinancialInstrument>,
    onStreamChunk: (String) -> Unit,
  ): AutoTradeProposalResult {
    val effectiveSingleOrderCap = minOf(
      account.maxOrderNotionalUsd,
      account.baseCapitalUsd * account.parsedRiskTier.maxSingleOrderPct,
    )
    val briefsSummary = if (assimilatedBriefs.isEmpty()) {
      "No assimilated science briefs stored yet; favor defensive risk posture or HOLD unless clearly aligned with vault focus."
    } else {
      assimilatedBriefs.take(5).joinToString("\n") { rec ->
        "- [${rec.domainCategory} | ${rec.signalBias} | ${rec.confidenceScore}% | target ${rec.recommendedVaultAcct}] ${rec.title}: ${rec.assimilatedSummary} (Symbols: ${rec.mappedSymbols.joinToString(",")})"
      }
    }
    val instSummary = if (instruments.isEmpty()) {
      "Standard universe: ADR ($48.50), ADX ($22.40), LEU ($74.20), TIPS ($106.80)"
    } else {
      instruments.take(12).joinToString("; ") {
        "${it.symbol} (${it.name}, limit=${it.notionalLimit} ${it.currency}, status=${it.lifecycleStatus})"
      }
    }

    val prompt = buildString {
      appendLine("Evaluate autonomous trading policy for vault account: ${account.accountCode} (${account.vaultLabel}).")
      appendLine("Tranche: ${account.trancheCode} | Risk Tier: ${account.riskTier} | Auto-Trade Enabled: ${account.autoTradeEnabled}")
      appendLine("Base Capital USD: ${account.baseCapitalUsd} | Single-Order Hard Cap USD: $effectiveSingleOrderCap | Stop Drawdown %: ${account.stopDrawdownPct}")
      appendLine("Vault Science Focus: ${account.scienceFocus}")
      appendLine("Previous Proposal: ${account.lastProposalAction} ${account.lastProposalSymbol} qty=${account.lastProposalQty}")
      appendLine("Registered Financial Instruments:")
      appendLine(instSummary)
      appendLine("Assimilated Science Knowledge Briefs:")
      appendLine(briefsSummary)
      appendLine("Respect the single-order hard cap ($effectiveSingleOrderCap USD). If autoTradeEnabled is false, recommend HOLD.")
    }

    val (rawJson, usedModel) = runWithFallback(primaryAutoTradeModel, fallbackAutoTradeModel) { model, modelName ->
      val buffer = StringBuilder()
      model.generateContentStream(prompt).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) {
          buffer.append(delta)
          onStreamChunk(buffer.toString())
        }
      }
      buffer.toString() to modelName
    }

    require(rawJson.isNotBlank()) { "Gemini returned an empty auto-trading proposal." }
    return parseAutoTradeProposalJson(
      rawJson = rawJson,
      account = account,
      modelUsed = usedModel,
    )
  }

  suspend fun streamCopilotChat(
    history: List<Content>,
    question: String,
    accounts: List<VaultAutoAccount>,
    briefs: List<ScienceAssimilationRecord>,
    onStreamChunk: (String) -> Unit,
  ): Pair<String, String> {
    val contextHeader = buildString {
      appendLine("Active .acct Vaults (${accounts.size}):")
      accounts.take(6).forEach { acct ->
        appendLine("* ${acct.accountCode} (${acct.riskTier}, enabled=${acct.autoTradeEnabled}, cap=$${acct.maxOrderNotionalUsd}, last=${acct.lastProposalAction} ${acct.lastProposalSymbol})")
      }
      appendLine("Assimilated Science Library (${briefs.size}):")
      briefs.take(6).forEach { sci ->
        appendLine("* ${sci.title} [${sci.signalBias}, ${sci.confidenceScore}% -> ${sci.recommendedVaultAcct}]: ${sci.keyFindings.take(2).joinToString("; ")}")
      }
      appendLine("User Question: ${question.trim()}")
    }

    val (replyText, usedModel) = runWithFallback(primaryCopilotModel, fallbackCopilotModel) { model, modelName ->
      val chat = model.startChat(history = history)
      val buffer = StringBuilder()
      chat.sendMessageStream(contextHeader).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) {
          buffer.append(delta)
          onStreamChunk(buffer.toString())
        }
      }
      buffer.toString() to modelName
    }

    require(replyText.isNotBlank()) { "Gemini returned an empty response." }
    return replyText to usedModel
  }

  companion object {
    fun parseScienceAssimilationJson(
      rawJson: String,
      fallbackTitle: String = "Scientific Knowledge Synthesis",
      fallbackDomain: ScienceDomain = ScienceDomain.GENERAL_SCIENCE,
    ): ScienceAssimilationDraft {
      val json = JSONObject(rawJson)
      val title = json.optString("title", fallbackTitle).trim().ifBlank { fallbackTitle }.take(120)
      val domain = ScienceDomain.fromWire(json.optString("domainCategory", fallbackDomain.name))
      val summary = json.optString("assimilatedSummary", "").trim()
        .ifBlank { "Assimilated structured scientific findings." }
        .take(1600)

      val findingsArr = json.optJSONArray("keyFindings")
      val findings = if (findingsArr != null) {
        (0 until findingsArr.length())
          .mapNotNull { idx -> findingsArr.optString(idx)?.trim()?.takeIf { it.isNotEmpty() } }
          .take(8)
      } else {
        emptyList()
      }

      val symbolsArr = json.optJSONArray("mappedSymbols")
      val symbols = if (symbolsArr != null) {
        (0 until symbolsArr.length())
          .mapNotNull { idx -> symbolsArr.optString(idx)?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } }
          .distinct()
          .take(8)
      } else {
        emptyList()
      }

      val bias = SignalBias.fromWire(json.optString("signalBias", SignalBias.NEUTRAL.name))
      val confidence = json.optInt("confidenceScore", 70).coerceIn(0, 100)
      val recommendedAcct = json.optString("recommendedVaultAcct", "vault-a-tips.acct")
        .trim()
        .lowercase()
        .let { if (it.endsWith(".acct")) it else "$it.acct" }
        .take(64)

      return ScienceAssimilationDraft(
        title = title,
        domainCategory = domain,
        assimilatedSummary = summary,
        keyFindings = findings,
        mappedSymbols = symbols,
        signalBias = bias,
        confidenceScore = confidence,
        recommendedVaultAcct = recommendedAcct,
      )
    }

    fun parseAutoTradeProposalJson(
      rawJson: String,
      account: VaultAutoAccount,
      modelUsed: String,
    ): AutoTradeProposalResult {
      val json = JSONObject(rawJson)
      val action = AutoTradeAction.fromWire(json.optString("action", AutoTradeAction.HOLD.name))
      val symbol = json.optString("symbol", "ADR").trim().uppercase().ifBlank { "ADR" }.take(16)
      val qty = json.optDouble("quantity", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
      val price = json.optDouble("referencePrice", 1.0).let { if (it.isNaN() || it <= 0.0) 1.0 else it }
      val rationale = json.optString("rationale", "Risk-bounded Gemini evaluation.")
        .trim()
        .ifBlank { "Risk-bounded Gemini evaluation." }
        .take(500)
      val citation = json.optString("scienceCitation", account.scienceFocus)
        .trim()
        .ifBlank { account.scienceFocus }
        .take(240)

      val riskEval = VaultRiskGuard.validateProposalRisk(
        account = account,
        action = action,
        quantity = qty,
        referencePrice = price,
      )

      return AutoTradeProposalResult(
        accountId = account.id,
        accountCode = account.accountCode,
        action = action,
        symbol = symbol,
        quantity = qty,
        referencePrice = price,
        notionalUsd = qty * price,
        rationale = rationale,
        scienceCitation = citation,
        riskCheckPassed = riskEval.passed,
        riskCheckMessage = riskEval.message,
        modelUsed = modelUsed,
      )
    }
  }
}
