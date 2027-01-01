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
import java.util.Locale

/**
 * Firestore-backed repository for Gemini scientific knowledge assimilations
 * (/scienceAssimilations) and per-vault .acct auto-trading mandates (/vaultAutoAccounts).
 */
class GeminiVaultRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google SSO before accessing cloud records.")

  fun observeScienceAssimilations(userId: String, isAdmin: Boolean): Flow<List<ScienceAssimilationRecord>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user science assimilation stream." }
    val query = if (isAdmin) {
      db.collection("scienceAssimilations")
    } else {
      db.collection("scienceAssimilations").whereEqualTo("ownerId", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(ScienceAssimilationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "scienceAssimilations", uid); throw error }
    )
  }

  suspend fun saveScienceAssimilation(
    ownerName: String,
    sourceExcerpt: String,
    draft: ScienceAssimilationDraft,
    modelUsed: String,
  ): Result<String> {
    var path = "scienceAssimilations"
    return try {
      val uid = requireUserId()
      val cleanTitle = draft.title.trim().take(120)
      val cleanExcerpt = sourceExcerpt.trim().take(2000)
      val cleanSummary = draft.assimilatedSummary.trim().take(1600)
      require(cleanTitle.length >= 2) { "Title must be at least 2 characters." }
      require(cleanExcerpt.length >= 2) { "Source excerpt must be at least 2 characters." }
      require(cleanSummary.length >= 2) { "Summary cannot be empty." }

      val ref = db.collection("scienceAssimilations").document()
      path = ref.path
      ref.set(
        mapOf(
          "ownerId" to uid,
          "ownerName" to ownerName.trim().ifBlank { "Analyst" }.take(80),
          "title" to cleanTitle,
          "domainCategory" to draft.domainCategory.name,
          "sourceExcerpt" to cleanExcerpt,
          "assimilatedSummary" to cleanSummary,
          "keyFindings" to draft.keyFindings.take(8).map { it.take(180) },
          "mappedSymbols" to draft.mappedSymbols.take(8).map { it.take(16) },
          "signalBias" to draft.signalBias.name,
          "confidenceScore" to draft.confidenceScore.coerceIn(0, 100),
          "recommendedVaultAcct" to draft.recommendedVaultAcct.trim().ifBlank { "vault-a-tips.acct" }.take(64),
          "modelUsed" to modelUsed.trim().ifBlank { "gemini-4-hydrogen" }.take(64),
          "createdAt" to FieldValue.serverTimestamp(),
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

  suspend fun deleteScienceAssimilation(docId: String): Result<Unit> {
    val path = "scienceAssimilations/$docId"
    return try {
      requireUserId()
      db.collection("scienceAssimilations").document(docId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeVaultAutoAccounts(userId: String, isAdmin: Boolean): Flow<List<VaultAutoAccount>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user vault account stream." }
    val query = if (isAdmin) {
      db.collection("vaultAutoAccounts")
    } else {
      db.collection("vaultAutoAccounts").whereEqualTo("ownerId", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(VaultAutoAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.accountCode }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "vaultAutoAccounts", uid); throw error }
    )
  }

  suspend fun createVaultAccount(
    accountCode: String,
    vaultLabel: String,
    trancheCode: VaultTrancheCode,
    baseCapitalUsd: Double,
    riskTier: VaultRiskTier,
    maxOrderNotionalUsd: Double,
    stopDrawdownPct: Double,
    autoTradeEnabled: Boolean,
    scienceFocus: String,
  ): Result<String> {
    var path = "vaultAutoAccounts"
    return try {
      val uid = requireUserId()
      val normalizedCode = accountCode.trim().lowercase(Locale.US)
        .replace(Regex("[^a-z0-9._\\-]"), "-")
        .let { if (it.endsWith(".acct")) it else "$it.acct" }
        .take(48)
      val cleanLabel = vaultLabel.trim().take(80)
      require(normalizedCode.matches(Regex("^[a-z0-9._\\-]+\\.acct$")) && normalizedCode.length >= 6) {
        "Vault code must use lowercase alphanumeric characters ending in .acct."
      }
      require(cleanLabel.length >= 2) { "Vault label must be at least 2 characters." }
      require(baseCapitalUsd in 100.0..100_000_000_000.0) { "Base capital must be >= $100." }
      require(maxOrderNotionalUsd in 50.0..10_000_000_000.0) { "Max order notional must be >= $50." }
      require(stopDrawdownPct in 1.0..50.0) { "Stop drawdown must be between 1% and 50%." }

      val ref = db.collection("vaultAutoAccounts").document()
      path = ref.path
      ref.set(
        mapOf(
          "ownerId" to uid,
          "accountCode" to normalizedCode,
          "vaultLabel" to cleanLabel,
          "trancheCode" to trancheCode.name,
          "baseCapitalUsd" to baseCapitalUsd,
          "riskTier" to riskTier.name,
          "maxOrderNotionalUsd" to maxOrderNotionalUsd,
          "stopDrawdownPct" to stopDrawdownPct,
          "autoTradeEnabled" to autoTradeEnabled,
          "scienceFocus" to scienceFocus.trim().ifBlank { "Multi-domain institutional synthesis" }.take(80),
          "lastProposalAction" to AutoTradeAction.NONE.name,
          "lastProposalSymbol" to "",
          "lastProposalQty" to 0.0,
          "lastProposalPrice" to 0.0,
          "lastProposalRationale" to "",
          "lastScienceCitation" to "",
          "lastModelUsed" to "",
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

  suspend fun seedDefaultVaultAccounts(existingAccounts: List<VaultAutoAccount>): Result<Int> {
    return try {
      requireUserId()
      val existingCodes = existingAccounts.map { it.accountCode.lowercase(Locale.US) }.toSet()
      var createdCount = 0
      for (preset in VaultAccountTemplates.presets) {
        if (preset.accountCode !in existingCodes) {
          val res = createVaultAccount(
            accountCode = preset.accountCode,
            vaultLabel = preset.vaultLabel,
            trancheCode = preset.trancheCode,
            baseCapitalUsd = preset.baseCapitalUsd,
            riskTier = preset.riskTier,
            maxOrderNotionalUsd = preset.maxOrderNotionalUsd,
            stopDrawdownPct = preset.stopDrawdownPct,
            autoTradeEnabled = true,
            scienceFocus = preset.scienceFocus,
          )
          if (res.isSuccess) createdCount++
        }
      }
      Result.success(createdCount)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun updateVaultPolicy(
    accountId: String,
    autoTradeEnabled: Boolean,
    riskTier: VaultRiskTier,
    maxOrderNotionalUsd: Double,
    stopDrawdownPct: Double,
  ): Result<Unit> {
    val path = "vaultAutoAccounts/$accountId"
    return try {
      requireUserId()
      require(maxOrderNotionalUsd in 50.0..10_000_000_000.0) { "Max order notional out of bounds." }
      require(stopDrawdownPct in 1.0..50.0) { "Stop drawdown must be 1%–50%." }
      db.collection("vaultAutoAccounts").document(accountId).update(
        mapOf(
          "autoTradeEnabled" to autoTradeEnabled,
          "riskTier" to riskTier.name,
          "maxOrderNotionalUsd" to maxOrderNotionalUsd,
          "stopDrawdownPct" to stopDrawdownPct,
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

  suspend fun recordVaultAutoProposal(proposal: AutoTradeProposalResult): Result<Unit> {
    val path = "vaultAutoAccounts/${proposal.accountId}"
    return try {
      requireUserId()
      db.collection("vaultAutoAccounts").document(proposal.accountId).update(
        mapOf(
          "lastProposalAction" to proposal.action.name,
          "lastProposalSymbol" to proposal.symbol.take(16),
          "lastProposalQty" to proposal.quantity.coerceIn(0.0, 1_000_000_000.0),
          "lastProposalPrice" to proposal.referencePrice.coerceIn(0.0, 100_000_000.0),
          "lastProposalRationale" to proposal.rationale.take(500),
          "lastScienceCitation" to proposal.scienceCitation.take(240),
          "lastModelUsed" to proposal.modelUsed.take(64),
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

  suspend fun deleteVaultAccount(accountId: String): Result<Unit> {
    val path = "vaultAutoAccounts/$accountId"
    return try {
      requireUserId()
      db.collection("vaultAutoAccounts").document(accountId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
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
