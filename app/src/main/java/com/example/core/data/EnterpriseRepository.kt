package com.example.core.data

import android.content.Context
import com.example.R
import com.example.core.auth.EnterpriseRole
import com.example.core.auth.RbacPolicy
import com.example.core.auth.SsoAuthManager
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Single source of truth for Meridian cloud persistence.
 * Always receives a FirebaseFirestore instance targeting R.string.firestore_database_id.
 */
class EnterpriseRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {

  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google SSO before accessing cloud data.")

  fun isBootstrappedAdmin(user: FirebaseUser? = auth.currentUser): Boolean =
    user != null && user.isEmailVerified && user.email == RbacPolicy.BOOTSTRAPPED_ADMIN_EMAIL

  /**
   * Synchronizes the signed-in user's SSO profile and masked token fingerprint on session start.
   * Never elevates role unless the verified Firebase Auth token matches the bootstrapped admin.
   */
  suspend fun syncUserProfileOnSignIn(
    user: FirebaseUser,
    tokenFingerprint: String?,
  ): Result<UserProfile> {
    val path = "users/${user.uid}"
    return try {
      val uid = requireUserId()
      check(uid == user.uid) { "Authenticated user mismatch during profile sync." }

      val docRef = db.collection("users").document(uid)
      val existing = docRef.get().await()
      val provider = SsoAuthManager.resolveSsoProvider(user)
      val safeDisplayName = (user.displayName ?: user.email?.substringBefore("@") ?: "Enterprise User")
        .trim()
        .take(80)
        .ifBlank { "Enterprise User" }
      val safeEmail = (user.email ?: "user@meridian.local").trim().take(120)
      val safePhotoUrl = user.photoUrl?.toString()?.take(500)
      val safeFingerprint = tokenFingerprint?.take(64)

      if (!existing.exists()) {
        val initialRole = if (isBootstrappedAdmin(user)) EnterpriseRole.ADMIN else EnterpriseRole.VIEWER
        val payload = buildMap<String, Any> {
          put("userId", uid)
          put("displayName", safeDisplayName)
          put("email", safeEmail)
          put("role", initialRole.name)
          put("department", if (initialRole == EnterpriseRole.ADMIN) "Executive" else "Operations")
          put("ssoProvider", provider.take(40))
          safePhotoUrl?.let { put("photoUrl", it) }
          safeFingerprint?.let { put("tokenFingerprint", it) }
          put("lastSignInAt", FieldValue.serverTimestamp())
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(payload).await()
      } else {
        val updatePayload = buildMap<String, Any> {
          put("displayName", safeDisplayName)
          put("ssoProvider", provider.take(40))
          safePhotoUrl?.let { put("photoUrl", it) }
          safeFingerprint?.let { put("tokenFingerprint", it) }
          put("lastSignInAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.update(updatePayload).await()
      }

      val fresh = docRef.get().await()
        .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        ?: UserProfile(
          id = uid,
          userId = uid,
          displayName = safeDisplayName,
          email = safeEmail,
          role = if (isBootstrappedAdmin(user)) EnterpriseRole.ADMIN.name else EnterpriseRole.VIEWER.name,
          ssoProvider = provider,
          tokenFingerprint = safeFingerprint,
        )
      Result.success(fresh)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeMyProfile(userId: String): Flow<UserProfile?> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user profile stream." }
    val path = "users/$uid"
    emitAll(
      db.collection("users").document(uid)
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          } else {
            null
          }
        }
        .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
    )
  }

  fun observeAllUsers(isAdmin: Boolean): Flow<List<UserProfile>> = flow {
    val uid = requireUserId()
    if (!isAdmin) {
      emit(emptyList())
      return@flow
    }
    val path = "users"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.parsedRole.rank }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
    )
  }

  suspend fun updateMyDepartment(department: String): Result<Unit> {
    val uid = auth.currentUser?.uid ?: "unauthenticated"
    val path = "users/$uid"
    return try {
      val verifiedUid = requireUserId()
      val cleanDept = department.trim()
      require(cleanDept.length in 1..60) { "Department must be between 1 and 60 characters." }
      db.collection("users").document(verifiedUid).update(
        mapOf(
          "department" to cleanDept,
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

  suspend fun updateMemberRole(
    targetUid: String,
    targetName: String,
    newRole: EnterpriseRole,
    department: String,
    actorName: String,
  ): Result<Unit> {
    val path = "users/$targetUid"
    return try {
      val actorUid = requireUserId()
      require(targetUid.isNotBlank()) { "Target user ID is required." }
      val cleanDept = department.trim().take(60).ifBlank { "General" }
      require(targetUid != actorUid || newRole == EnterpriseRole.ADMIN) {
        "Administrators cannot demote their own account."
      }

      db.collection("users").document(targetUid).update(
        mapOf(
          "role" to newRole.name,
          "department" to cleanDept,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()

      // Sync trusted /admins registry if caller is the bootstrapped admin
      if (isBootstrappedAdmin() && targetUid != actorUid) {
        val adminDoc = db.collection("admins").document(targetUid)
        if (newRole == EnterpriseRole.ADMIN) {
          adminDoc.set(
            mapOf(
              "userId" to targetUid,
              "grantedBy" to actorUid,
              "createdAt" to FieldValue.serverTimestamp(),
            )
          ).await()
        } else {
          try {
            adminDoc.delete().await()
          } catch (_: Exception) {
            // Document may not exist when demoting a non-admin role.
          }
        }
      }

      recordAuditLog(
        actorName = actorName,
        action = AuditAction.ROLE_UPDATED,
        targetType = "USER",
        targetId = targetUid,
        summary = "Assigned ${newRole.displayLabel} role to $targetName ($cleanDept).",
        severity = AuditSeverity.SECURITY,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  fun observeModules(userId: String, isAdmin: Boolean): Flow<List<EnterpriseModule>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user module query." }
    val query = if (isAdmin) {
      db.collection("modules")
    } else {
      db.collection("modules").whereArrayContains("allowedUids", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(EnterpriseModule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "modules", uid); throw error }
    )
  }

  suspend fun createModule(
    name: String,
    code: String,
    category: ModuleCategory,
    description: String,
    minRole: EnterpriseRole,
    status: ModuleStatus,
    version: String,
    permissionScope: String,
    actorName: String,
  ): Result<String> {
    var path = "modules"
    return try {
      val uid = requireUserId()
      val cleanName = name.trim()
      val cleanCode = code.trim().uppercase().replace(" ", "-")
      val cleanDesc = description.trim().take(300)
      val cleanVersion = version.trim().ifBlank { "1.0.0" }.take(20)
      val cleanScope = permissionScope.trim().ifBlank { "MODULES_VIEW" }.take(40)
      require(cleanName.length in 2..60) { "Module name must be 2–60 characters." }
      require(cleanCode.length in 2..20) { "Module code must be 2–20 characters." }

      val docRef = db.collection("modules").document()
      path = docRef.path
      val payload = mapOf(
        "ownerId" to uid,
        "allowedUids" to listOf(uid),
        "name" to cleanName,
        "code" to cleanCode,
        "category" to category.name,
        "description" to cleanDesc,
        "minRole" to minRole.name,
        "status" to status.name,
        "version" to cleanVersion,
        "permissionScope" to cleanScope,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      docRef.set(payload).await()

      recordAuditLog(
        actorName = actorName,
        action = AuditAction.MODULE_CREATED,
        targetType = "MODULE",
        targetId = docRef.id,
        summary = "Registered $cleanName ($cleanCode) requiring ${minRole.displayLabel}.",
        severity = AuditSeverity.INFO,
      )
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateModuleStatus(
    moduleId: String,
    moduleName: String,
    newStatus: ModuleStatus,
    newMinRole: EnterpriseRole,
    actorName: String,
  ): Result<Unit> {
    val path = "modules/$moduleId"
    return try {
      requireUserId()
      require(moduleId.isNotBlank()) { "Module ID cannot be blank." }
      db.collection("modules").document(moduleId).update(
        mapOf(
          "status" to newStatus.name,
          "minRole" to newMinRole.name,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      recordAuditLog(
        actorName = actorName,
        action = AuditAction.MODULE_UPDATED,
        targetType = "MODULE",
        targetId = moduleId,
        summary = "Set $moduleName to ${newStatus.label} (min role: ${newMinRole.displayLabel}).",
        severity = AuditSeverity.INFO,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteModule(
    moduleId: String,
    moduleName: String,
    actorName: String,
  ): Result<Unit> {
    val path = "modules/$moduleId"
    return try {
      requireUserId()
      require(moduleId.isNotBlank()) { "Module ID cannot be blank." }
      db.collection("modules").document(moduleId).delete().await()
      recordAuditLog(
        actorName = actorName,
        action = AuditAction.MODULE_DELETED,
        targetType = "MODULE",
        targetId = moduleId,
        summary = "Removed module $moduleName from unified suite.",
        severity = AuditSeverity.WARNING,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeWorkflows(userId: String, isAdmin: Boolean): Flow<List<WorkflowItem>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user workflow query." }
    val query = if (isAdmin) {
      db.collection("workflows")
    } else {
      db.collection("workflows").whereEqualTo("ownerId", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(WorkflowItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "workflows", uid); throw error }
    )
  }

  suspend fun createWorkflow(
    ownerName: String,
    moduleId: String,
    moduleName: String,
    title: String,
    description: String,
    requestType: WorkflowType,
    requestedRole: EnterpriseRole?,
    priority: WorkflowPriority,
  ): Result<String> {
    var path = "workflows"
    return try {
      val uid = requireUserId()
      val cleanTitle = title.trim()
      val cleanDesc = description.trim().take(500)
      val cleanModuleName = moduleName.trim().ifBlank { "Global Platform" }.take(60)
      val cleanOwner = ownerName.trim().ifBlank { "Enterprise User" }.take(80)
      require(cleanTitle.length in 3..100) { "Title must be 3–100 characters." }

      val docRef = db.collection("workflows").document()
      path = docRef.path
      val payload = buildMap<String, Any> {
        put("ownerId", uid)
        put("ownerName", cleanOwner)
        put("moduleId", moduleId.take(128))
        put("moduleName", cleanModuleName)
        put("title", cleanTitle)
        put("description", cleanDesc)
        put("requestType", requestType.name)
        requestedRole?.let { put("requestedRole", it.name) }
        put("priority", priority.name)
        put("status", WorkflowStatus.PENDING.name)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      docRef.set(payload).await()

      recordAuditLog(
        actorName = cleanOwner,
        action = if (requestType == WorkflowType.ACCESS_REQUEST) AuditAction.ACCESS_REQUESTED else AuditAction.WORKFLOW_CREATED,
        targetType = "WORKFLOW",
        targetId = docRef.id,
        summary = "${requestType.label}: $cleanTitle ($cleanModuleName).",
        severity = if (requestType == WorkflowType.ACCESS_REQUEST) AuditSeverity.SECURITY else AuditSeverity.INFO,
      )
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun decideWorkflow(
    workflow: WorkflowItem,
    decision: WorkflowStatus,
    reviewerName: String,
    reviewNote: String,
  ): Result<Unit> {
    val path = "workflows/${workflow.id}"
    return try {
      val reviewerUid = requireUserId()
      require(decision == WorkflowStatus.APPROVED || decision == WorkflowStatus.REJECTED) {
        "Decision must be APPROVED or REJECTED."
      }
      require(workflow.id.isNotBlank()) { "Workflow ID cannot be blank." }
      val cleanNote = reviewNote.trim().take(300)
      val cleanReviewer = reviewerName.trim().ifBlank { "Administrator" }.take(80)

      db.collection("workflows").document(workflow.id).update(
        mapOf(
          "status" to decision.name,
          "reviewerUid" to reviewerUid,
          "reviewerName" to cleanReviewer,
          "reviewNote" to cleanNote,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()

      recordAuditLog(
        actorName = cleanReviewer,
        action = if (decision == WorkflowStatus.APPROVED) AuditAction.WORKFLOW_APPROVED else AuditAction.WORKFLOW_REJECTED,
        targetType = "WORKFLOW",
        targetId = workflow.id,
        summary = "${decision.label} '${workflow.title}'${if (cleanNote.isNotBlank()) ": $cleanNote" else "."}",
        severity = AuditSeverity.SECURITY,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteWorkflow(workflowId: String): Result<Unit> {
    val path = "workflows/$workflowId"
    return try {
      requireUserId()
      require(workflowId.isNotBlank()) { "Workflow ID cannot be blank." }
      db.collection("workflows").document(workflowId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeAuditLogs(userId: String, isAdmin: Boolean): Flow<List<AuditLog>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user audit log query." }
    val query = if (isAdmin) {
      db.collection("auditLogs")
    } else {
      db.collection("auditLogs").whereEqualTo("actorUid", uid)
    }
    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, "auditLogs", uid); throw error }
    )
  }

  suspend fun recordAuditLog(
    actorName: String,
    action: AuditAction,
    targetType: String,
    targetId: String,
    summary: String,
    severity: AuditSeverity,
  ): Result<Unit> {
    var path = "auditLogs"
    return try {
      val uid = requireUserId()
      val docRef = db.collection("auditLogs").document()
      path = docRef.path
      val payload = mapOf(
        "actorUid" to uid,
        "actorName" to actorName.trim().ifBlank { "Enterprise User" }.take(80),
        "action" to action.name,
        "targetType" to targetType.trim().ifBlank { "SYSTEM" }.take(40),
        "targetId" to targetId.trim().ifBlank { uid }.take(128),
        "summary" to summary.trim().ifBlank { action.label }.take(240),
        "severity" to severity.name,
        "createdAt" to FieldValue.serverTimestamp(),
      )
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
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
