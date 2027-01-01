package com.example.core.protocol

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ProtocolBlockStandard(val label: String) {
  FIX_4_4("FIX 4.4"),
  FIX_5_0("FIX 5.0"),
  ISO_20022("ISO 20022"),
  OSIP_DAG("OSI-P DAG"),
  CUSIP_P1("CUSIP P-1"),
  DYREO_P2("DYREO P-2");

  companion object {
    fun fromWire(raw: String?): ProtocolBlockStandard =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: OSIP_DAG
  }
}

enum class EnvelopeProtocol(val label: String) {
  FIX_4_4("FIX 4.4"),
  FIX_5_0("FIX 5.0 / FIXT 1.1"),
  ISO_20022("ISO 20022 (pacs.008)"),
  REST("REST JSON"),
  OSIP_DAG("OSI-P Merkle-DAG");

  companion object {
    fun fromWire(raw: String?): EnvelopeProtocol =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: FIX_4_4
  }
}

@Keep
@IgnoreExtraProperties
data class ProtocolBlock(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val ownerName: String = "",
  val blockIndex: Long = 1L,
  val eventType: String = "",
  val protocolStandard: String = ProtocolBlockStandard.OSIP_DAG.name,
  val instrumentSymbol: String = "",
  val prevHash: String = "",
  val payloadDigest: String = "",
  val blockHash: String = "",
  val summary: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
) {
  val parsedStandard: ProtocolBlockStandard
    get() = ProtocolBlockStandard.fromWire(protocolStandard)
}

@Keep
@IgnoreExtraProperties
data class ProtocolEnvelope(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val instrumentSymbol: String = "",
  val sourceProtocol: String = EnvelopeProtocol.REST.name,
  val targetProtocol: String = EnvelopeProtocol.FIX_4_4.name,
  val wirePayload: String = "",
  val checksumStatus: String = "",
  val cidDigest: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
) {
  val parsedSource: EnvelopeProtocol get() = EnvelopeProtocol.fromWire(sourceProtocol)
  val parsedTarget: EnvelopeProtocol get() = EnvelopeProtocol.fromWire(targetProtocol)
}

// --- P-1 CUSIP Verification & Prospectus Crosswalk ---

data class CusipPositionStep(
  val position: Int,
  val character: Char,
  val baseValue: Int,
  val weight: Int,
  val product: Int,
  val digitSum: Int,
)

data class CusipVerificationResult(
  val normalizedInput: String,
  val base8: String,
  val recordedCheckDigit: Int?,
  val calculatedCheckDigit: Int,
  val totalWeightedDigitSum: Int,
  val matchesRecorded: Boolean,
  val canonicalCusip9: String,
  val steps: List<CusipPositionStep>,
)

data class ProspectusCrosswalkEntry(
  val recordId: String,
  val seriesTitle: String,
  val issuer: String,
  val cusip9: String,
  val recordedCheck: Int,
  val algoCheck: Int,
  val principalUsd: Double,
  val couponRatePct: Double,
  val issueDate: String,
  val maturityDate: String,
  val bankruptcyCase: String,
  val successorEntity: String,
  val successorTicker: String,
  val exchangeRatio: Double,
  val convertedShares: Long,
  val trusteeSuccessor: String,
  val transferAgent: String,
  val depository: String,
  val form13fFileNumber: String,
)

// --- 31-Algorithm Suite (Modules I-X) ---

data class QuantAlgoResult(
  val id: String,
  val module: String,
  val name: String,
  val formula: String,
  val formattedValue: String,
  val rawValue: Double,
  val status: String,
)

data class QuantSuiteOutput(
  val instrumentLabel: String,
  val notionalUsd: Double,
  val couponPct: Double,
  val annualizedVolPct: Double,
  val results: List<QuantAlgoResult>,
  val suiteDigestSha256: String,
)

// --- DYREO Constrained Allocation & MORTAR O(n log m) Triage ---

data class DyreoTranche(
  val code: String,
  val title: String,
  val weightPct: Double,
  val expectedYieldPct: Double,
  val allocatedUsd: Double,
  val statutoryAnchor: String,
)

data class DyreoAllocationSummary(
  val corpusUsd: Double,
  val housingWeightBand: String,
  val weightedYieldPct: Double,
  val opexDragPct: Double,
  val netAnnualIncomeUsd: Double,
  val p3MarylandClaimRef: String,
  val tranches: List<DyreoTranche>,
)

data class MortarPriorityResult(
  val medicalMortalityRiskRm: Double,
  val socioeconomicVulnerabilityRv: Double,
  val waitPenalty: Double,
  val antiStarvationTriggered: Boolean,
  val priorityScore: Double,
  val lshClusterBucket: String,
  val tierLabel: String,
)

data class OsipReportItem(
  val code: String,
  val title: String,
  val function: String,
)

// --- Cross-Protocol Translation & Chain Verification ---

data class TranslatedEnvelopeResult(
  val sourceProtocol: EnvelopeProtocol,
  val targetProtocol: EnvelopeProtocol,
  val instrumentSymbol: String,
  val formattedPayload: String,
  val checksumSummary: String,
  val checksumValid: Boolean,
  val cidDigest: String,
)

data class ChainVerificationReport(
  val totalBlocks: Int,
  val chainIntact: Boolean,
  val brokenBlockIndex: Long?,
  val headHash: String,
  val details: String,
)

// --- Counterparties & Parliament Hub ---

data class CounterpartyContact(
  val id: String,
  val category: String,
  val entityName: String,
  val individualName: String,
  val titleRole: String,
  val email: String,
  val phone: String,
  val address: String,
  val filingNumber: String,
  val referenceDoc: String,
)

data class ParliamentContact(
  val id: String,
  val name: String,
  val house: String,
  val party: String,
  val seat: String,
  val email: String,
  val phone: String,
  val address: String,
  val profileUrl: String,
  val source: String,
)
