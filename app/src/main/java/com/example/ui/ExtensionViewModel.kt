package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.auth.EnterpriseRole
import com.example.core.data.AssetClass
import com.example.core.data.AuditAction
import com.example.core.data.AuditSeverity
import com.example.core.data.EnterpriseRepository
import com.example.core.data.ExtensionRepository
import com.example.core.data.FinancialInstrument
import com.example.core.data.HousingSituationStatus
import com.example.core.data.HousingSupportPlan
import com.example.core.data.InstrumentLifecycle
import com.example.core.data.OrderTicket
import com.example.core.data.SettlementCycle
import com.example.core.data.TicketOrderType
import com.example.core.data.TicketSide
import com.example.core.data.UiState
import com.example.core.data.VenueConnection
import com.example.core.data.VenueEnvironment
import com.example.core.data.VenueProtocol
import com.example.core.data.VenueStatus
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

/**
 * ViewModel for real Firestore-backed enterprise financial instrument orchestration
 * (no simulated market feeds, demo credits, or pretend fills) and private housing
 * hardship planning.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExtensionViewModel(
  private val extensionRepository: ExtensionRepository,
  private val auditRepository: EnterpriseRepository,
  val currentUserId: String,
  private val auth: FirebaseAuth = Firebase.auth,
) : ViewModel() {

  private val _feedbackMessage = MutableStateFlow<String?>(null)
  val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val isAdminFlow: Flow<Boolean> =
    auditRepository.observeMyProfile(currentUserId)
      .map { profile ->
        profile?.parsedRole == EnterpriseRole.ADMIN || auditRepository.isBootstrappedAdmin(auth.currentUser)
      }
      .catch { emit(auditRepository.isBootstrappedAdmin(auth.currentUser)) }
      .distinctUntilChanged()

  val instrumentsState: StateFlow<UiState<List<FinancialInstrument>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> extensionRepository.observeInstruments(currentUserId, isAdmin) }
      .asUiState("Failed to load financial instruments")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val orderTicketsState: StateFlow<UiState<List<OrderTicket>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> extensionRepository.observeOrderTickets(currentUserId, isAdmin) }
      .asUiState("Failed to load order tickets")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val venueConnectionsState: StateFlow<UiState<List<VenueConnection>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> extensionRepository.observeVenueConnections(currentUserId, isAdmin) }
      .asUiState("Failed to load venue gateways")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val housingPlanState: StateFlow<UiState<HousingSupportPlan?>> =
    extensionRepository.observeHousingPlan(currentUserId)
      .asUiState("Failed to load housing support plan")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  init {
    viewModelScope.launch {
      extensionRepository.ensureHousingPlan()
    }
  }

  fun clearFeedback() {
    _feedbackMessage.value = null
  }

  private fun actorName(): String =
    auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
      ?: auth.currentUser?.email?.substringBefore("@")
      ?: "Enterprise User"

  // --- Instrument Registry Actions ---

  fun registerInstrument(
    symbol: String,
    name: String,
    assetClass: AssetClass,
    identifier: String,
    venueCode: String,
    currency: String,
    settlementCycle: SettlementCycle,
    custodianLabel: String,
    notionalLimit: Double,
    initialStatus: InstrumentLifecycle,
    minRole: EnterpriseRole,
    notes: String,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.createInstrument(
        symbol = symbol,
        name = name,
        assetClass = assetClass,
        identifier = identifier,
        venueCode = venueCode,
        currency = currency,
        settlementCycle = settlementCycle,
        custodianLabel = custodianLabel,
        notionalLimit = notionalLimit,
        initialStatus = initialStatus,
        minRole = minRole.name,
        notes = notes,
      ).onSuccess { id ->
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = AuditAction.INSTRUMENT_CREATED,
          targetType = "INSTRUMENT",
          targetId = id,
          summary = "Registered instrument ${symbol.trim().uppercase()} (${assetClass.label}, ${venueCode.trim().uppercase()}).",
          severity = AuditSeverity.INFO,
        )
        _feedbackMessage.value = "Instrument ${symbol.trim().uppercase()} registered."
      }.onFailure {
        _feedbackMessage.value = it.localizedMessage ?: "Could not register instrument."
      }
      _isBusy.value = false
    }
  }

  fun transitionInstrumentStatus(instrument: FinancialInstrument, newStatus: InstrumentLifecycle) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.updateInstrumentLifecycle(instrument.id, newStatus)
        .onSuccess {
          auditRepository.recordAuditLog(
            actorName = actorName(),
            action = AuditAction.INSTRUMENT_UPDATED,
            targetType = "INSTRUMENT",
            targetId = instrument.id,
            summary = "Transitioned ${instrument.symbol} lifecycle to ${newStatus.label}.",
            severity = AuditSeverity.INFO,
          )
          _feedbackMessage.value = "${instrument.symbol} moved to ${newStatus.label}."
        }
        .onFailure {
          _feedbackMessage.value = it.localizedMessage ?: "Failed to update instrument status."
        }
      _isBusy.value = false
    }
  }

  fun deleteInstrument(instrument: FinancialInstrument) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.deleteInstrument(instrument.id)
        .onSuccess {
          auditRepository.recordAuditLog(
            actorName = actorName(),
            action = AuditAction.INSTRUMENT_UPDATED,
            targetType = "INSTRUMENT",
            targetId = instrument.id,
            summary = "Removed draft instrument ${instrument.symbol}.",
            severity = AuditSeverity.WARNING,
          )
          _feedbackMessage.value = "Removed ${instrument.symbol}."
        }
        .onFailure {
          _feedbackMessage.value = it.localizedMessage ?: "Failed to remove instrument."
        }
      _isBusy.value = false
    }
  }

  // --- Maker-Checker Order Ticket Actions ---

  fun submitOrderTicket(
    instrument: FinancialInstrument,
    side: TicketSide,
    orderType: TicketOrderType,
    quantity: Double,
    referencePrice: Double,
    counterparty: String,
    settlementDate: String,
    rationale: String,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.createOrderTicket(
        ownerName = actorName(),
        instrument = instrument,
        side = side,
        orderType = orderType,
        quantity = quantity,
        referencePrice = referencePrice,
        counterparty = counterparty,
        settlementDate = settlementDate,
        rationale = rationale,
      ).onSuccess { id ->
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = AuditAction.ORDER_TICKET_CREATED,
          targetType = "ORDER_TICKET",
          targetId = id,
          summary = "Submitted ${side.label} ticket for $quantity ${instrument.symbol} (Pending Approval).",
          severity = AuditSeverity.INFO,
        )
        _feedbackMessage.value = "Order ticket submitted for checker approval."
      }.onFailure {
        _feedbackMessage.value = it.localizedMessage ?: "Failed to submit order ticket."
      }
      _isBusy.value = false
    }
  }

  fun cancelOrderTicket(ticket: OrderTicket) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.cancelOrderTicket(ticket.id)
        .onSuccess { _feedbackMessage.value = "Order ticket cancelled." }
        .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Failed to cancel ticket." }
      _isBusy.value = false
    }
  }

  fun decideOrderTicket(ticket: OrderTicket, approve: Boolean, reviewNote: String) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.decideOrderTicket(
        ticketId = ticket.id,
        reviewerName = actorName(),
        approve = approve,
        reviewNote = reviewNote,
      ).onSuccess {
        val action = if (approve) AuditAction.ORDER_TICKET_APPROVED else AuditAction.ORDER_TICKET_REJECTED
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = action,
          targetType = "ORDER_TICKET",
          targetId = ticket.id,
          summary = "${if (approve) "Approved" else "Rejected"} ${ticket.side} ${ticket.instrumentSymbol} ticket.",
          severity = AuditSeverity.SECURITY,
        )
        _feedbackMessage.value = if (approve) "Ticket approved for external routing." else "Ticket rejected."
      }.onFailure {
        _feedbackMessage.value = it.localizedMessage ?: "Failed to record decision."
      }
      _isBusy.value = false
    }
  }

  fun markTicketRoutedExternally(ticket: OrderTicket, externalRefId: String, note: String) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.recordExternalRouteRef(
        ticketId = ticket.id,
        externalRefId = externalRefId,
        note = note,
      ).onSuccess {
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = AuditAction.ORDER_TICKET_ROUTED,
          targetType = "ORDER_TICKET",
          targetId = ticket.id,
          summary = "Recorded external venue ref ${externalRefId.trim()} for ${ticket.instrumentSymbol}.",
          severity = AuditSeverity.SECURITY,
        )
        _feedbackMessage.value = "External routing reference recorded."
      }.onFailure {
        _feedbackMessage.value = it.localizedMessage ?: "Failed to record external reference."
      }
      _isBusy.value = false
    }
  }

  // --- Venue Gateway Metadata Actions ---

  fun registerVenueConnection(
    name: String,
    protocol: VenueProtocol,
    environment: VenueEnvironment,
    endpointUrl: String,
    secretKeyAlias: String,
    status: VenueStatus,
    notes: String,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.createVenueConnection(
        name = name,
        protocol = protocol,
        environment = environment,
        endpointUrl = endpointUrl,
        secretKeyAlias = secretKeyAlias,
        status = status,
        notes = notes,
      ).onSuccess { id ->
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = AuditAction.VENUE_CONFIGURED,
          targetType = "VENUE",
          targetId = id,
          summary = "Configured ${environment.label} ${protocol.label} gateway metadata: ${name.trim()}.",
          severity = AuditSeverity.SECURITY,
        )
        _feedbackMessage.value = "Venue gateway registered (secret alias stored only)."
      }.onFailure {
        _feedbackMessage.value = it.localizedMessage ?: "Failed to register venue gateway."
      }
      _isBusy.value = false
    }
  }

  fun deleteVenueConnection(connection: VenueConnection) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.deleteVenueConnection(connection.id)
        .onSuccess { _feedbackMessage.value = "Removed gateway ${connection.name}." }
        .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Failed to remove gateway." }
      _isBusy.value = false
    }
  }

  // --- Housing Support Plan ---

  fun saveHousingPlan(
    situationStatus: HousingSituationStatus,
    monthlyMortgage: Double,
    monthlyIncome: Double,
    daysUntilDue: Long,
    servicerLabel: String,
    nextActionNote: String,
    completedDocs: List<String>,
    outreachNotes: List<String>,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      extensionRepository.updateHousingPlan(
        situationStatus = situationStatus,
        monthlyMortgage = monthlyMortgage,
        monthlyIncome = monthlyIncome,
        daysUntilDue = daysUntilDue,
        servicerLabel = servicerLabel,
        nextActionNote = nextActionNote,
        completedDocs = completedDocs,
        outreachNotes = outreachNotes,
      ).onSuccess {
        auditRepository.recordAuditLog(
          actorName = actorName(),
          action = AuditAction.HOUSING_PLAN_UPDATED,
          targetType = "HOUSING_PLAN",
          targetId = currentUserId,
          summary = "Updated private housing support plan (${situationStatus.label}).",
          severity = AuditSeverity.INFO,
        )
        _feedbackMessage.value = "Housing support plan saved privately."
      }.onFailure {
        _feedbackMessage.value = it.localizedMessage ?: "Could not save housing plan."
      }
      _isBusy.value = false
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
