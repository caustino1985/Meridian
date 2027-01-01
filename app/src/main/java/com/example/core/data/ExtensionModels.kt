package com.example.core.data

import androidx.annotation.Keep
import com.example.core.auth.EnterpriseRole
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

// --- Financial Instrument Governance Registry ---

enum class AssetClass(val label: String) {
  EQUITY("Equity"),
  FIXED_INCOME("Fixed Income"),
  FX("FX"),
  DERIVATIVE("Derivative"),
  CREDIT_FACILITY("Credit Facility"),
  CUSTOM("Custom");

  companion object {
    fun fromWire(raw: String?): AssetClass =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: CUSTOM
  }
}

enum class SettlementCycle(val label: String) {
  T0("T+0"),
  T1("T+1"),
  T2("T+2"),
  T3("T+3");

  companion object {
    fun fromWire(raw: String?): SettlementCycle =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: T2
  }
}

enum class InstrumentLifecycle(val label: String) {
  DRAFT("Draft"),
  REVIEW("In Review"),
  ACTIVE("Active"),
  SUSPENDED("Suspended"),
  RETIRED("Retired");

  companion object {
    fun fromWire(raw: String?): InstrumentLifecycle =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: DRAFT
  }
}

@Keep
@IgnoreExtraProperties
data class FinancialInstrument(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val allowedUids: List<String> = emptyList(),
  val symbol: String = "",
  val name: String = "",
  val assetClass: String = AssetClass.EQUITY.name,
  val identifier: String = "",
  val venueCode: String = "",
  val currency: String = "USD",
  val settlementCycle: String = SettlementCycle.T2.name,
  val custodianLabel: String = "",
  val notionalLimit: Double = 0.0,
  val lifecycleStatus: String = InstrumentLifecycle.DRAFT.name,
  val minRole: String = EnterpriseRole.OPERATOR.name,
  val notes: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedAssetClass: AssetClass get() = AssetClass.fromWire(assetClass)
  val parsedSettlementCycle: SettlementCycle get() = SettlementCycle.fromWire(settlementCycle)
  val parsedLifecycle: InstrumentLifecycle get() = InstrumentLifecycle.fromWire(lifecycleStatus)
  val parsedMinRole: EnterpriseRole get() = EnterpriseRole.fromWire(minRole)
}

// --- Maker-Checker Order-Intent Tickets ---

enum class TicketSide(val label: String) {
  BUY("Buy"),
  SELL("Sell"),
  REBALANCE("Rebalance"),
  HEDGE("Hedge"),
  SETTLE("Settle");

  companion object {
    fun fromWire(raw: String?): TicketSide =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: BUY
  }
}

enum class TicketOrderType(val label: String) {
  MARKET("Market"),
  LIMIT("Limit"),
  STOP_LIMIT("Stop Limit"),
  TWAP("TWAP"),
  RFQ("RFQ");

  companion object {
    fun fromWire(raw: String?): TicketOrderType =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: LIMIT
  }
}

enum class TicketStatus(val label: String) {
  PENDING_APPROVAL("Pending Approval"),
  APPROVED("Approved"),
  REJECTED("Rejected"),
  CANCELLED("Cancelled"),
  ROUTED_EXTERNALLY("Routed Externally");

  companion object {
    fun fromWire(raw: String?): TicketStatus =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: PENDING_APPROVAL
  }
}

@Keep
@IgnoreExtraProperties
data class OrderTicket(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val ownerName: String = "",
  val instrumentId: String = "",
  val instrumentSymbol: String = "",
  val side: String = TicketSide.BUY.name,
  val orderType: String = TicketOrderType.LIMIT.name,
  val quantity: Double = 0.0,
  val referencePrice: Double = 0.0,
  val notionalValue: Double = 0.0,
  val currency: String = "USD",
  val venueCode: String = "",
  val counterparty: String = "",
  val settlementDate: String = "",
  val status: String = TicketStatus.PENDING_APPROVAL.name,
  val externalRefId: String? = null,
  val reviewerUid: String? = null,
  val reviewerName: String? = null,
  val reviewNote: String? = null,
  val rationale: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedSide: TicketSide get() = TicketSide.fromWire(side)
  val parsedOrderType: TicketOrderType get() = TicketOrderType.fromWire(orderType)
  val parsedStatus: TicketStatus get() = TicketStatus.fromWire(status)
}

// --- Secret-Free External Venue / Gateway Connections ---

enum class VenueProtocol(val label: String) {
  REST("REST / JSON"),
  FIX_4_4("FIX 4.4"),
  FIX_5_0("FIX 5.0"),
  ISO_20022("ISO 20022"),
  GRPC("gRPC / TLS"),
  WEBHOOK("Signed Webhook");

  companion object {
    fun fromWire(raw: String?): VenueProtocol =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: REST
  }
}

enum class VenueEnvironment(val label: String) {
  STAGING("Staging"),
  UAT("UAT"),
  PRODUCTION("Production");

  companion object {
    fun fromWire(raw: String?): VenueEnvironment =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: UAT
  }
}

enum class VenueStatus(val label: String) {
  CONFIGURED("Configured"),
  AWAITING_SECRET("Awaiting Secret"),
  PAUSED("Paused");

  companion object {
    fun fromWire(raw: String?): VenueStatus =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: AWAITING_SECRET
  }
}

@Keep
@IgnoreExtraProperties
data class VenueConnection(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val name: String = "",
  val protocol: String = VenueProtocol.REST.name,
  val environment: String = VenueEnvironment.UAT.name,
  val endpointUrl: String = "",
  val secretKeyAlias: String = "",
  val status: String = VenueStatus.AWAITING_SECRET.name,
  val notes: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedProtocol: VenueProtocol get() = VenueProtocol.fromWire(protocol)
  val parsedEnvironment: VenueEnvironment get() = VenueEnvironment.fromWire(environment)
  val parsedStatus: VenueStatus get() = VenueStatus.fromWire(status)
}

// --- Private Non-Transactional Housing Hardship & Foreclosure-Prevention Planner ---

enum class HousingSituationStatus(val label: String) {
  AWAITING_DECISION("Awaiting Decision"),
  APPROVED_HARDSHIP("Approved Hardship"),
  GRACE_PERIOD("Grace Period"),
  STABILIZED("Stabilized");

  companion object {
    fun fromWire(raw: String?): HousingSituationStatus =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: AWAITING_DECISION
  }
}

data class HousingChecklistItem(
  val id: String,
  val title: String,
  val detail: String,
)

object HousingChecklistCatalog {
  val defaultItems = listOf(
    HousingChecklistItem(
      id = "mortgage_stmt",
      title = "Latest Mortgage Statement",
      detail = "Keep your most recent statement showing servicer contact info and due date.",
    ),
    HousingChecklistItem(
      id = "disability_docs",
      title = "Benefit Status Documentation",
      detail = "Save your pending application receipt or current award letter in a safe folder.",
    ),
    HousingChecklistItem(
      id = "hardship_letter",
      title = "Draft Hardship Explanation",
      detail = "Write a brief 1-page summary explaining income timing and stabilization plan.",
    ),
    HousingChecklistItem(
      id = "income_budget",
      title = "Monthly Income & Expense Sheet",
      detail = "List essential bills so counselors can evaluate forbearance or modification options.",
    ),
    HousingChecklistItem(
      id = "hud_counselor",
      title = "Schedule HUD-Approved Counselor Call",
      detail = "Use the official HUD link below to connect with a free housing advisor.",
    ),
    HousingChecklistItem(
      id = "servicer_contact",
      title = "Request Loss-Mitigation Options",
      detail = "Ask your servicer in writing about forbearance, repayment plans, or deferrals.",
    ),
  )
}

@Keep
@IgnoreExtraProperties
data class HousingSupportPlan(
  @DocumentId val id: String = "",
  val userId: String = "",
  val situationStatus: String = HousingSituationStatus.AWAITING_DECISION.name,
  val monthlyMortgage: Double = 0.0,
  val monthlyIncome: Double = 0.0,
  val daysUntilDue: Long = 0L,
  val servicerLabel: String = "",
  val nextActionNote: String = "",
  val completedDocs: List<String> = emptyList(),
  val outreachNotes: List<String> = emptyList(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedStatus: HousingSituationStatus
    get() = HousingSituationStatus.fromWire(situationStatus)
}
