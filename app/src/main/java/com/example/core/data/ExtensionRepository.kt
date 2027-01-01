package com.example.core.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Real Firestore-backed repository for enterprise financial instrument orchestration:
 * master instrument definitions, maker-checker order-intent tickets, secret-free
 * venue gateway metadata, and private non-transactional housing hardship planning.
 */
class ExtensionRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google SSO before accessing cloud data.")

  // --- Financial Instrument Master Registry ---

  fun observeInstruments(userId: String, isAdmin: Boolean): Flow<List<FinancialInstrument>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user instrument stream." }
    val query = if (isAdmin) {
      db.collection("instruments")
    } else {
      db.collection("instruments").whereArrayContains("allowedUids", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(FinancialInstrument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "instruments", uid); throw error }
    )
  }

  suspend fun createInstrument(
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
    minRole: String,
    notes: String,
  ): Result<String> {
    var path = "instruments"
    return try {
      val uid = requireUserId()
      val cleanSymbol = symbol.trim().uppercase()
      val cleanName = name.trim()
      val cleanVenue = venueCode.trim().uppercase()
      val cleanCurrency = currency.trim().uppercase()
      require(cleanSymbol.length in 2..16) { "Symbol must be 2–16 characters." }
      require(cleanName.length in 2..80) { "Instrument name must be 2–80 characters." }
      require(cleanVenue.length in 2..24) { "Venue code must be 2–24 characters." }
      require(cleanCurrency.length == 3) { "Currency must be a 3-letter ISO code (e.g. USD)." }
      require(notionalLimit in 0.0..1_000_000_000_000.0) { "Notional limit out of bounds." }

      val ref = db.collection("instruments").document()
      path = ref.path
      ref.set(
        mapOf(
          "ownerId" to uid,
          "allowedUids" to listOf(uid),
          "symbol" to cleanSymbol,
          "name" to cleanName,
          "assetClass" to assetClass.name,
          "identifier" to identifier.trim().uppercase().take(32),
          "venueCode" to cleanVenue,
          "currency" to cleanCurrency,
          "settlementCycle" to settlementCycle.name,
          "custodianLabel" to custodianLabel.trim().take(60),
          "notionalLimit" to notionalLimit,
          "lifecycleStatus" to initialStatus.name,
          "minRole" to minRole,
          "notes" to notes.trim().take(300),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(ref.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateInstrumentLifecycle(
    instrumentId: String,
    newStatus: InstrumentLifecycle,
  ): Result<Unit> {
    val path = "instruments/$instrumentId"
    return try {
      requireUserId()
      require(instrumentId.isNotBlank()) { "Instrument ID required." }
      db.collection("instruments").document(instrumentId).update(
        mapOf(
          "lifecycleStatus" to newStatus.name,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteInstrument(instrumentId: String): Result<Unit> {
    val path = "instruments/$instrumentId"
    return try {
      requireUserId()
      db.collection("instruments").document(instrumentId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  // --- Maker-Checker Order-Intent Tickets ---

  fun observeOrderTickets(userId: String, isAdmin: Boolean): Flow<List<OrderTicket>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user order ticket stream." }
    val query = if (isAdmin) {
      db.collection("orderTickets")
    } else {
      db.collection("orderTickets").whereEqualTo("ownerId", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(OrderTicket::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "orderTickets", uid); throw error }
    )
  }

  suspend fun createOrderTicket(
    ownerName: String,
    instrument: FinancialInstrument,
    side: TicketSide,
    orderType: TicketOrderType,
    quantity: Double,
    referencePrice: Double,
    counterparty: String,
    settlementDate: String,
    rationale: String,
  ): Result<String> {
    var path = "orderTickets"
    return try {
      val uid = requireUserId()
      require(quantity > 0.0 && quantity <= 1_000_000_000.0) { "Quantity must be positive." }
      require(referencePrice > 0.0 && referencePrice <= 100_000_000.0) { "Reference price must be positive." }
      val notional = quantity * referencePrice
      require(notional > 0.0 && notional <= 1_000_000_000_000.0) { "Notional value exceeds allowed bound." }

      val ref = db.collection("orderTickets").document()
      path = ref.path
      ref.set(
        mapOf(
          "ownerId" to uid,
          "ownerName" to ownerName.trim().ifBlank { "Operator" }.take(80),
          "instrumentId" to instrument.id,
          "instrumentSymbol" to instrument.symbol,
          "side" to side.name,
          "orderType" to orderType.name,
          "quantity" to quantity,
          "referencePrice" to referencePrice,
          "notionalValue" to notional,
          "currency" to instrument.currency,
          "venueCode" to instrument.venueCode,
          "counterparty" to counterparty.trim().take(80),
          "settlementDate" to settlementDate.trim().take(16),
          "status" to TicketStatus.PENDING_APPROVAL.name,
          "rationale" to rationale.trim().take(300),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(ref.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun cancelOrderTicket(ticketId: String): Result<Unit> {
    val path = "orderTickets/$ticketId"
    return try {
      requireUserId()
      db.collection("orderTickets").document(ticketId).update(
        mapOf(
          "status" to TicketStatus.CANCELLED.name,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun decideOrderTicket(
    ticketId: String,
    reviewerName: String,
    approve: Boolean,
    reviewNote: String,
  ): Result<Unit> {
    val path = "orderTickets/$ticketId"
    return try {
      val uid = requireUserId()
      val nextStatus = if (approve) TicketStatus.APPROVED.name else TicketStatus.REJECTED.name
      db.collection("orderTickets").document(ticketId).update(
        mapOf(
          "status" to nextStatus,
          "reviewerUid" to uid,
          "reviewerName" to reviewerName.trim().ifBlank { "Administrator" }.take(80),
          "reviewNote" to reviewNote.trim().take(300),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun recordExternalRouteRef(
    ticketId: String,
    externalRefId: String,
    note: String,
  ): Result<Unit> {
    val path = "orderTickets/$ticketId"
    return try {
      requireUserId()
      val cleanRef = externalRefId.trim()
      require(cleanRef.length in 2..80) { "External reference ID must be 2–80 characters." }
      db.collection("orderTickets").document(ticketId).update(
        mapOf(
          "status" to TicketStatus.ROUTED_EXTERNALLY.name,
          "externalRefId" to cleanRef,
          "reviewNote" to note.trim().take(300),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  // --- Secret-Free External Venue Gateway Registry ---

  fun observeVenueConnections(userId: String, isAdmin: Boolean): Flow<List<VenueConnection>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user venue gateway stream." }
    val query = if (isAdmin) {
      db.collection("venueConnections")
    } else {
      db.collection("venueConnections").whereEqualTo("ownerId", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(VenueConnection::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "venueConnections", uid); throw error }
    )
  }

  suspend fun createVenueConnection(
    name: String,
    protocol: VenueProtocol,
    environment: VenueEnvironment,
    endpointUrl: String,
    secretKeyAlias: String,
    status: VenueStatus,
    notes: String,
  ): Result<String> {
    var path = "venueConnections"
    return try {
      val uid = requireUserId()
      val cleanName = name.trim()
      val cleanUrl = endpointUrl.trim()
      val cleanAlias = secretKeyAlias.trim().uppercase()
      require(cleanName.length in 2..60) { "Gateway name must be 2–60 characters." }
      require(cleanUrl.startsWith("https://") && !cleanUrl.contains(" ")) {
        "Endpoint must be a valid https:// URL."
      }
      require(cleanAlias.matches(Regex("^[A-Z0-9_]{2,64}$"))) {
        "Secret key alias must use uppercase letters, numbers, and underscores only (no raw secrets)."
      }

      val ref = db.collection("venueConnections").document()
      path = ref.path
      ref.set(
        mapOf(
          "ownerId" to uid,
          "name" to cleanName,
          "protocol" to protocol.name,
          "environment" to environment.name,
          "endpointUrl" to cleanUrl.take(300),
          "secretKeyAlias" to cleanAlias,
          "status" to status.name,
          "notes" to notes.trim().take(240),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(ref.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteVenueConnection(connectionId: String): Result<Unit> {
    val path = "venueConnections/$connectionId"
    return try {
      requireUserId()
      db.collection("venueConnections").document(connectionId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  // --- Housing Hardship Support Planner ---

  fun observeHousingPlan(userId: String): Flow<HousingSupportPlan?> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user housing plan stream." }
    val path = "housingPlans/$uid"
    emitAll(
      db.collection("housingPlans").document(uid)
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(HousingSupportPlan::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          } else {
            null
          }
        }
        .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
    )
  }

  suspend fun ensureHousingPlan(): Result<Unit> {
    val uid = auth.currentUser?.uid ?: "unauthenticated"
    val path = "housingPlans/$uid"
    return try {
      val verifiedUid = requireUserId()
      val ref = db.collection("housingPlans").document(verifiedUid)
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(
          mapOf(
            "userId" to verifiedUid,
            "situationStatus" to HousingSituationStatus.AWAITING_DECISION.name,
            "monthlyMortgage" to 0.0,
            "monthlyIncome" to 0.0,
            "daysUntilDue" to 0L,
            "servicerLabel" to "",
            "nextActionNote" to "",
            "completedDocs" to emptyList<String>(),
            "outreachNotes" to emptyList<String>(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateHousingPlan(
    situationStatus: HousingSituationStatus,
    monthlyMortgage: Double,
    monthlyIncome: Double,
    daysUntilDue: Long,
    servicerLabel: String,
    nextActionNote: String,
    completedDocs: List<String>,
    outreachNotes: List<String>,
  ): Result<Unit> {
    val uid = auth.currentUser?.uid ?: "unauthenticated"
    val path = "housingPlans/$uid"
    return try {
      val verifiedUid = requireUserId()
      require(monthlyMortgage in 0.0..100_000.0) { "Mortgage amount out of bounds." }
      require(monthlyIncome in 0.0..1_000_000.0) { "Income amount out of bounds." }
      require(daysUntilDue in 0L..365L) { "Days until due must be 0–365." }
      db.collection("housingPlans").document(verifiedUid).update(
        mapOf(
          "situationStatus" to situationStatus.name,
          "monthlyMortgage" to monthlyMortgage,
          "monthlyIncome" to monthlyIncome,
          "daysUntilDue" to daysUntilDue,
          "servicerLabel" to servicerLabel.trim().take(80),
          "nextActionNote" to nextActionNote.trim().take(300),
          "completedDocs" to completedDocs.distinct().take(20),
          "outreachNotes" to outreachNotes.take(20).map { it.take(180) },
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  private fun logFlowError(
    error: Throwable,
    operationType: OperationType,
    path: String,
    expectedUid: String,
  ) {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    if (firestoreError == null && error is CancellationException) return
    val root = firestoreError ?: error
    if (auth.currentUser?.uid == expectedUid) {
      handleFirestoreError(root, operationType, path)
    }
  }
}
