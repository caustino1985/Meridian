package com.example.core.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface AiStreamState<out T> {
  data object Idle : AiStreamState<Nothing>
  data object Loading : AiStreamState<Nothing>
  data class Streaming(val partialText: String) : AiStreamState<Nothing>
  data class Success<T>(val data: T, val modelUsed: String) : AiStreamState<T>
  data class Error(val message: String) : AiStreamState<Nothing>
}

enum class ScienceDomain(val label: String) {
  NUCLEAR_ENERGY("Nuclear Energy"),
  PHARMACOLOGY("Pharmacology"),
  STRUCTURAL_ENG("Structural Engineering"),
  CLINICAL_TRIAGE("Clinical Triage"),
  QUANT_SYSTEMS("Quant Systems"),
  GENERAL_SCIENCE("General Science");

  companion object {
    fun fromWire(raw: String?): ScienceDomain =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: GENERAL_SCIENCE
  }
}

enum class SignalBias(val label: String) {
  BULLISH("Bullish"),
  NEUTRAL("Neutral"),
  HEDGED("Hedged"),
  DEFENSIVE("Defensive");

  companion object {
    fun fromWire(raw: String?): SignalBias =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: NEUTRAL
  }
}

enum class VaultTrancheCode(val label: String, val accountCodeDefault: String) {
  SUB_ACCT_A("Sub-Acct A · Sovereign Anchor", "vault-a-tips.acct"),
  SUB_ACCT_B("Sub-Acct B · Housing NOI", "vault-b-housing.acct"),
  SUB_ACCT_C("Sub-Acct C · Clean Baseload", "vault-c-baseload.acct"),
  SUB_ACCT_D("Sub-Acct D · Liquidity Reserve", "vault-d-reserve.acct"),
  CUSTOM("Custom Vault Tranche", "custom-alpha.acct");

  companion object {
    fun fromWire(raw: String?): VaultTrancheCode =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: CUSTOM
  }
}

enum class VaultRiskTier(val label: String, val maxSingleOrderPct: Double) {
  CONSERVATIVE("Conservative", 0.12),
  BALANCED("Balanced", 0.25),
  TACTICAL("Tactical", 0.40);

  companion object {
    fun fromWire(raw: String?): VaultRiskTier =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: BALANCED
  }
}

enum class AutoTradeAction(val label: String) {
  NONE("None"),
  BUY("Buy"),
  SELL("Sell"),
  REBALANCE("Rebalance"),
  HEDGE("Hedge"),
  HOLD("Hold");

  companion object {
    fun fromWire(raw: String?): AutoTradeAction =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: HOLD
  }
}

@Keep
@IgnoreExtraProperties
data class ScienceAssimilationRecord(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val ownerName: String = "",
  val title: String = "",
  val domainCategory: String = ScienceDomain.GENERAL_SCIENCE.name,
  val sourceExcerpt: String = "",
  val assimilatedSummary: String = "",
  val keyFindings: List<String> = emptyList(),
  val mappedSymbols: List<String> = emptyList(),
  val signalBias: String = SignalBias.NEUTRAL.name,
  val confidenceScore: Long = 0L,
  val recommendedVaultAcct: String = "vault-a-tips.acct",
  val modelUsed: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
) {
  val parsedDomain: ScienceDomain get() = ScienceDomain.fromWire(domainCategory)
  val parsedBias: SignalBias get() = SignalBias.fromWire(signalBias)
}

@Keep
@IgnoreExtraProperties
data class VaultAutoAccount(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val accountCode: String = "",
  val vaultLabel: String = "",
  val trancheCode: String = VaultTrancheCode.SUB_ACCT_A.name,
  val baseCapitalUsd: Double = 250_000.0,
  val riskTier: String = VaultRiskTier.BALANCED.name,
  val maxOrderNotionalUsd: Double = 25_000.0,
  val stopDrawdownPct: Double = 5.0,
  val autoTradeEnabled: Boolean = true,
  val scienceFocus: String = "",
  val lastProposalAction: String = AutoTradeAction.NONE.name,
  val lastProposalSymbol: String = "",
  val lastProposalQty: Double = 0.0,
  val lastProposalPrice: Double = 0.0,
  val lastProposalRationale: String = "",
  val lastScienceCitation: String = "",
  val lastModelUsed: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedTranche: VaultTrancheCode get() = VaultTrancheCode.fromWire(trancheCode)
  val parsedRiskTier: VaultRiskTier get() = VaultRiskTier.fromWire(riskTier)
  val parsedAction: AutoTradeAction get() = AutoTradeAction.fromWire(lastProposalAction)
  val lastProposalNotionalUsd: Double get() = lastProposalQty * lastProposalPrice
}

data class ScienceAssimilationDraft(
  val title: String,
  val domainCategory: ScienceDomain,
  val assimilatedSummary: String,
  val keyFindings: List<String>,
  val mappedSymbols: List<String>,
  val signalBias: SignalBias,
  val confidenceScore: Int,
  val recommendedVaultAcct: String,
)

data class AutoTradeProposalResult(
  val accountId: String,
  val accountCode: String,
  val action: AutoTradeAction,
  val symbol: String,
  val quantity: Double,
  val referencePrice: Double,
  val notionalUsd: Double,
  val rationale: String,
  val scienceCitation: String,
  val riskCheckPassed: Boolean,
  val riskCheckMessage: String,
  val modelUsed: String,
)

data class ScienceQueryPreset(
  val id: String,
  val label: String,
  val searchQuery: String,
  val domain: ScienceDomain,
)

object ScienceDossierCatalog {
  val queryPresets = listOf(
    ScienceQueryPreset(
      id = "haleu_swu",
      label = "HALEU / Nuclear Baseload",
      searchQuery = "uranium enrichment cascade thermal",
      domain = ScienceDomain.NUCLEAR_ENERGY,
    ),
    ScienceQueryPreset(
      id = "mortar_charlson",
      label = "Charlson Clinical Triage",
      searchQuery = "Charlson comorbidity ICU mortality telemetry",
      domain = ScienceDomain.CLINICAL_TRIAGE,
    ),
    ScienceQueryPreset(
      id = "structural_masonry",
      label = "Structural Thermal Mass",
      searchQuery = "hydronic heat recovery building thermal mass",
      domain = ScienceDomain.STRUCTURAL_ENG,
    ),
    ScienceQueryPreset(
      id = "quant_kalman",
      label = "Kalman Regime Filtering",
      searchQuery = "Kalman filter portfolio covariance regime",
      domain = ScienceDomain.QUANT_SYSTEMS,
    ),
  )
}

object VaultAccountTemplates {
  data class DefaultVaultSpec(
    val accountCode: String,
    val vaultLabel: String,
    val trancheCode: VaultTrancheCode,
    val baseCapitalUsd: Double,
    val riskTier: VaultRiskTier,
    val maxOrderNotionalUsd: Double,
    val stopDrawdownPct: Double,
    val scienceFocus: String,
  )

  val presets = listOf(
    DefaultVaultSpec(
      accountCode = "vault-a-tips.acct",
      vaultLabel = "TIPS Sovereign Inflation Anchor",
      trancheCode = VaultTrancheCode.SUB_ACCT_A,
      baseCapitalUsd = 450_000.0,
      riskTier = VaultRiskTier.CONSERVATIVE,
      maxOrderNotionalUsd = 45_000.0,
      stopDrawdownPct = 4.0,
      scienceFocus = "Sovereign duration, macro inflation hedges & clinical demand trends",
    ),
    DefaultVaultSpec(
      accountCode = "vault-b-housing.acct",
      vaultLabel = "Municipal Housing NOI Stabilization",
      trancheCode = VaultTrancheCode.SUB_ACCT_B,
      baseCapitalUsd = 320_000.0,
      riskTier = VaultRiskTier.CONSERVATIVE,
      maxOrderNotionalUsd = 32_000.0,
      stopDrawdownPct = 5.0,
      scienceFocus = "Structural building science & municipal occupancy resilience",
    ),
    DefaultVaultSpec(
      accountCode = "vault-c-baseload.acct",
      vaultLabel = "Nuclear LEU Clean Baseload Growth",
      trancheCode = VaultTrancheCode.SUB_ACCT_C,
      baseCapitalUsd = 280_000.0,
      riskTier = VaultRiskTier.TACTICAL,
      maxOrderNotionalUsd = 55_000.0,
      stopDrawdownPct = 9.0,
      scienceFocus = "HALEU fuel enrichment cascades & grid baseload engineering",
    ),
    DefaultVaultSpec(
      accountCode = "vault-d-reserve.acct",
      vaultLabel = "Perpetual Quant Reserve Engine",
      trancheCode = VaultTrancheCode.SUB_ACCT_D,
      baseCapitalUsd = 180_000.0,
      riskTier = VaultRiskTier.BALANCED,
      maxOrderNotionalUsd = 30_000.0,
      stopDrawdownPct = 6.0,
      scienceFocus = "Kalman regime filtering, arbitrage & multi-domain cross-hedges",
    ),
  )
}

object VaultRiskGuard {
  data class RiskEvaluation(
    val passed: Boolean,
    val message: String,
    val effectiveNotionalUsd: Double,
  )

  fun validateProposalRisk(
    account: VaultAutoAccount,
    action: AutoTradeAction,
    quantity: Double,
    referencePrice: Double,
  ): RiskEvaluation {
    if (!account.autoTradeEnabled && action != AutoTradeAction.HOLD && action != AutoTradeAction.NONE) {
      return RiskEvaluation(
        passed = false,
        message = "Auto-trading policy is paused for ${account.accountCode}. Enable policy or hold position.",
        effectiveNotionalUsd = 0.0,
      )
    }
    if (action == AutoTradeAction.HOLD || action == AutoTradeAction.NONE) {
      return RiskEvaluation(
        passed = true,
        message = "No capital deployment required (${action.label}).",
        effectiveNotionalUsd = 0.0,
      )
    }
    if (quantity <= 0.0 || referencePrice <= 0.0) {
      return RiskEvaluation(
        passed = false,
        message = "Quantity and reference price must be positive for ${action.label}.",
        effectiveNotionalUsd = 0.0,
      )
    }
    val notional = quantity * referencePrice
    val tierCap = account.baseCapitalUsd * account.parsedRiskTier.maxSingleOrderPct
    val effectiveCap = minOf(account.maxOrderNotionalUsd, tierCap)
    return if (notional > effectiveCap) {
      RiskEvaluation(
        passed = false,
        message = "Proposed notional $${"%,.2f".format(notional)} exceeds ${account.accountCode} cap $${"%,.2f".format(effectiveCap)}.",
        effectiveNotionalUsd = notional,
      )
    } else {
      RiskEvaluation(
        passed = true,
        message = "Within ${account.accountCode} cap ($${"%,.2f".format(notional)} <= $${"%,.2f".format(effectiveCap)}, DD ${account.stopDrawdownPct}%).",
        effectiveNotionalUsd = notional,
      )
    }
  }
}
