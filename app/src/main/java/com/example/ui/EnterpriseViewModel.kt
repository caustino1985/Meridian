package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.auth.EnterprisePermission
import com.example.core.auth.EnterpriseRole
import com.example.core.auth.RbacPolicy
import com.example.core.auth.SecureTokenStore
import com.example.core.auth.SsoAuthManager
import com.example.core.auth.StoredSessionSnapshot
import com.example.core.auth.VaultOperationResult
import com.example.core.data.AuditAction
import com.example.core.data.AuditLog
import com.example.core.data.AuditSeverity
import com.example.core.data.EnterpriseModule
import com.example.core.data.EnterpriseRepository
import com.example.core.data.ModuleCategory
import com.example.core.data.ModuleStatus
import com.example.core.data.UiState
import com.example.core.data.UserProfile
import com.example.core.data.WorkflowItem
import com.example.core.data.WorkflowPriority
import com.example.core.data.WorkflowStatus
import com.example.core.data.WorkflowType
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
import kotlinx.coroutines.tasks.await

data class EnterpriseBannerMessage(
  val text: String,
  val isError: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class EnterpriseViewModel(
  private val repository: EnterpriseRepository,
  private val tokenStore: SecureTokenStore,
  val currentUserId: String,
  private val auth: FirebaseAuth = Firebase.auth,
) : ViewModel() {

  private val _tokenSnapshot = MutableStateFlow<StoredSessionSnapshot?>(null)
  val tokenSnapshot: StateFlow<StoredSessionSnapshot?> = _tokenSnapshot.asStateFlow()

  private val _vaultStatusMessage = MutableStateFlow<String?>(null)
  val vaultStatusMessage: StateFlow<String?> = _vaultStatusMessage.asStateFlow()

  private val _bannerMessage = MutableStateFlow<EnterpriseBannerMessage?>(null)
  val bannerMessage: StateFlow<EnterpriseBannerMessage?> = _bannerMessage.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  val profileState: StateFlow<UiState<UserProfile?>> =
    repository.observeMyProfile(currentUserId)
      .asUiState("Failed to load enterprise profile")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  private val isAdminFlow: Flow<Boolean> =
    profileState
      .map { state ->
        val profileRole = (state as? UiState.Success)?.data?.parsedRole
        profileRole == EnterpriseRole.ADMIN || repository.isBootstrappedAdmin(auth.currentUser)
      }
      .distinctUntilChanged()

  val activeRole: StateFlow<EnterpriseRole> =
    profileState
      .map { state ->
        val profile = (state as? UiState.Success)?.data
        when {
          profile != null -> profile.parsedRole
          repository.isBootstrappedAdmin(auth.currentUser) -> EnterpriseRole.ADMIN
          else -> EnterpriseRole.VIEWER
        }
      }
      .stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        if (repository.isBootstrappedAdmin(auth.currentUser)) EnterpriseRole.ADMIN else EnterpriseRole.VIEWER,
      )

  val modulesState: StateFlow<UiState<List<EnterpriseModule>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> repository.observeModules(currentUserId, isAdmin) }
      .asUiState("Failed to observe enterprise modules")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val workflowsState: StateFlow<UiState<List<WorkflowItem>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> repository.observeWorkflows(currentUserId, isAdmin) }
      .asUiState("Failed to observe workflow queue")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val auditLogsState: StateFlow<UiState<List<AuditLog>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> repository.observeAuditLogs(currentUserId, isAdmin) }
      .asUiState("Failed to observe audit trail")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val directoryState: StateFlow<UiState<List<UserProfile>>> =
    isAdminFlow
      .flatMapLatest { isAdmin -> repository.observeAllUsers(isAdmin) }
      .asUiState("Failed to observe directory")
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  init {
    bootstrapSession()
  }

  private fun bootstrapSession() {
    viewModelScope.launch {
      val user = auth.currentUser ?: return@launch
      _tokenSnapshot.value = tokenStore.readSessionSnapshot()

      // Encrypt current Firebase SSO ID token into Android Keystore vault
      val fingerprint = captureAndStoreIdToken(forceRefresh = false)

      // Synchronize Firestore SSO identity profile (never self-assigns privileged role)
      val syncResult = repository.syncUserProfileOnSignIn(user, fingerprint)
      syncResult.onSuccess { syncedProfile ->
        // Re-cache latest authoritative role in encrypted vault snapshot
        val currentSnap = _tokenSnapshot.value
        if (currentSnap != null && currentSnap.cachedRole != syncedProfile.parsedRole) {
          captureAndStoreIdToken(forceRefresh = false, roleOverride = syncedProfile.parsedRole)
        }
        repository.recordAuditLog(
          actorName = syncedProfile.displayName,
          action = AuditAction.SSO_SIGN_IN,
          targetType = "SESSION",
          targetId = user.uid,
          summary = "Authenticated via ${syncedProfile.ssoProvider} SSO (${syncedProfile.parsedRole.displayLabel}).",
          severity = AuditSeverity.INFO,
        )
      }.onFailure { err ->
        emitBanner(err.localizedMessage ?: "Unable to sync user profile.", isError = true)
      }
    }
  }

  private suspend fun captureAndStoreIdToken(
    forceRefresh: Boolean,
    roleOverride: EnterpriseRole? = null,
  ): String? {
    val user = auth.currentUser ?: return null
    return try {
      val tokenResult = user.getIdToken(forceRefresh).await()
      val rawToken = tokenResult.token ?: return null
      val issuedAt = tokenResult.issuedAtTimestamp * 1000L
      val expiresAt = tokenResult.expirationTimestamp * 1000L
      val role = roleOverride ?: activeRole.value
      val provider = SsoAuthManager.resolveSsoProvider(user)

      when (
        val stored = tokenStore.storeSession(
          uid = user.uid,
          idToken = rawToken,
          ssoProvider = provider,
          issuedAtEpochMs = issuedAt,
          expiresAtEpochMs = expiresAt,
          role = role,
        )
      ) {
        is VaultOperationResult.Success -> {
          _tokenSnapshot.value = stored.data
          _vaultStatusMessage.value = "Token encrypted in Android Keystore."
          stored.data.tokenFingerprint
        }
        is VaultOperationResult.Failure -> {
          _vaultStatusMessage.value = stored.reason
          null
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      _vaultStatusMessage.value = e.localizedMessage ?: "Failed to refresh SSO token."
      null
    }
  }

  private fun currentActorName(): String {
    val profile = (profileState.value as? UiState.Success)?.data
    return profile?.displayName?.takeIf { it.isNotBlank() }
      ?: auth.currentUser?.displayName
      ?: auth.currentUser?.email?.substringBefore("@")
      ?: "Enterprise User"
  }

  fun dismissBanner() {
    _bannerMessage.value = null
  }

  private fun emitBanner(text: String, isError: Boolean = false) {
    _bannerMessage.value = EnterpriseBannerMessage(text = text, isError = isError)
  }

  fun refreshSsoToken() {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      val fingerprint = captureAndStoreIdToken(forceRefresh = true)
      val user = auth.currentUser
      if (fingerprint != null && user != null) {
        repository.syncUserProfileOnSignIn(user, fingerprint)
        repository.recordAuditLog(
          actorName = currentActorName(),
          action = AuditAction.TOKEN_REFRESH,
          targetType = "TOKEN_VAULT",
          targetId = user.uid,
          summary = "Rotated and re-encrypted SSO ID token ($fingerprint).",
          severity = AuditSeverity.SECURITY,
        )
        emitBanner("SSO token refreshed and re-encrypted in Keystore.")
      } else {
        emitBanner("Could not refresh SSO token. Verify connectivity.", isError = true)
      }
      _isBusy.value = false
    }
  }

  fun verifyTokenVault() {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      when (val result = tokenStore.verifyIntegrity(currentUserId)) {
        is VaultOperationResult.Success -> {
          _vaultStatusMessage.value = "AES-256-GCM integrity verified — signature intact."
          repository.recordAuditLog(
            actorName = currentActorName(),
            action = AuditAction.VAULT_VERIFIED,
            targetType = "TOKEN_VAULT",
            targetId = currentUserId,
            summary = "Hardware-backed AES-256-GCM token integrity check passed.",
            severity = AuditSeverity.INFO,
          )
          emitBanner("Vault integrity verified.")
        }
        is VaultOperationResult.Failure -> {
          _vaultStatusMessage.value = result.reason
          emitBanner(result.reason, isError = true)
        }
      }
      _isBusy.value = false
    }
  }

  fun registerModule(
    name: String,
    code: String,
    category: ModuleCategory,
    description: String,
    minRole: EnterpriseRole,
    status: ModuleStatus,
    version: String,
    permissionScope: String,
    onDone: () -> Unit = {},
  ) {
    if (!RbacPolicy.hasPermission(activeRole.value, EnterprisePermission.MODULES_REGISTER)) {
      emitBanner("Your role cannot register modules.", isError = true)
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      repository.createModule(
        name = name,
        code = code,
        category = category,
        description = description,
        minRole = minRole,
        status = status,
        version = version,
        permissionScope = permissionScope,
        actorName = currentActorName(),
      ).onSuccess {
        emitBanner("Module \"$name\" registered in Meridian.")
        onDone()
      }.onFailure { err ->
        emitBanner(err.localizedMessage ?: "Failed to register module.", isError = true)
      }
      _isBusy.value = false
    }
  }

  fun updateModule(
    module: EnterpriseModule,
    newStatus: ModuleStatus,
    newMinRole: EnterpriseRole,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.updateModuleStatus(
        moduleId = module.id,
        moduleName = module.name,
        newStatus = newStatus,
        newMinRole = newMinRole,
        actorName = currentActorName(),
      ).onSuccess {
        emitBanner("Updated ${module.name} to ${newStatus.label}.")
        onDone()
      }.onFailure { err ->
        emitBanner(err.localizedMessage ?: "Failed to update module.", isError = true)
      }
      _isBusy.value = false
    }
  }

  fun deleteModule(module: EnterpriseModule, onDone: () -> Unit = {}) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.deleteModule(module.id, module.name, currentActorName())
        .onSuccess {
          emitBanner("Removed ${module.name}.")
          onDone()
        }
        .onFailure { err ->
          emitBanner(err.localizedMessage ?: "Failed to remove module.", isError = true)
        }
      _isBusy.value = false
    }
  }

  fun createWorkflow(
    moduleId: String,
    moduleName: String,
    title: String,
    description: String,
    requestType: WorkflowType,
    requestedRole: EnterpriseRole?,
    priority: WorkflowPriority,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.createWorkflow(
        ownerName = currentActorName(),
        moduleId = moduleId,
        moduleName = moduleName,
        title = title,
        description = description,
        requestType = requestType,
        requestedRole = requestedRole,
        priority = priority,
      ).onSuccess {
        emitBanner("Submitted ${requestType.label}.")
        onDone()
      }.onFailure { err ->
        emitBanner(err.localizedMessage ?: "Failed to submit workflow.", isError = true)
      }
      _isBusy.value = false
    }
  }

  fun requestRoleElevation(
    targetRole: EnterpriseRole,
    reason: String = "Requesting elevated access to collaborate across merged enterprise modules.",
  ) {
    createWorkflow(
      moduleId = "",
      moduleName = "Identity & RBAC",
      title = "Request ${targetRole.displayLabel} Role",
      description = reason,
      requestType = WorkflowType.ACCESS_REQUEST,
      requestedRole = targetRole,
      priority = WorkflowPriority.HIGH,
    )
  }

  fun decideWorkflow(
    workflow: WorkflowItem,
    decision: WorkflowStatus,
    note: String,
    onDone: () -> Unit = {},
  ) {
    if (!RbacPolicy.hasPermission(activeRole.value, EnterprisePermission.WORKFLOWS_APPROVE)) {
      emitBanner("Approval permission required.", isError = true)
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      repository.decideWorkflow(workflow, decision, currentActorName(), note)
        .onSuccess {
          // If an Admin approves an ACCESS_REQUEST with a requested role, apply it safely
          val requested = workflow.parsedRequestedRole
          if (decision == WorkflowStatus.APPROVED &&
            workflow.parsedType == WorkflowType.ACCESS_REQUEST &&
            requested != null &&
            activeRole.value == EnterpriseRole.ADMIN &&
            workflow.ownerId != currentUserId
          ) {
            repository.updateMemberRole(
              targetUid = workflow.ownerId,
              targetName = workflow.ownerName,
              newRole = requested,
              department = "Enterprise",
              actorName = currentActorName(),
            )
          }
          emitBanner("Request ${decision.label.lowercase()}.")
          onDone()
        }
        .onFailure { err ->
          emitBanner(err.localizedMessage ?: "Failed to update request status.", isError = true)
        }
      _isBusy.value = false
    }
  }

  fun deleteWorkflow(workflow: WorkflowItem) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.deleteWorkflow(workflow.id)
        .onSuccess { emitBanner("Request deleted.") }
        .onFailure { err -> emitBanner(err.localizedMessage ?: "Cannot delete request.", isError = true) }
      _isBusy.value = false
    }
  }

  fun updateMemberRole(
    member: UserProfile,
    newRole: EnterpriseRole,
    department: String,
    onDone: () -> Unit = {},
  ) {
    if (activeRole.value != EnterpriseRole.ADMIN) {
      emitBanner("Only administrators can reassign roles.", isError = true)
      return
    }
    viewModelScope.launch {
      _isBusy.value = true
      repository.updateMemberRole(
        targetUid = member.userId,
        targetName = member.displayName,
        newRole = newRole,
        department = department,
        actorName = currentActorName(),
      ).onSuccess {
        emitBanner("Updated ${member.displayName} to ${newRole.displayLabel}.")
        onDone()
      }.onFailure { err ->
        emitBanner(err.localizedMessage ?: "Failed to update member role.", isError = true)
      }
      _isBusy.value = false
    }
  }

  fun updateMyDepartment(department: String) {
    viewModelScope.launch {
      _isBusy.value = true
      repository.updateMyDepartment(department)
        .onSuccess { emitBanner("Department updated.") }
        .onFailure { err -> emitBanner(err.localizedMessage ?: "Failed to update department.", isError = true) }
      _isBusy.value = false
    }
  }

  private fun <T> Flow<T>.asUiState(fallbackMessage: String): Flow<UiState<T>> =
    this.map<T, UiState<T>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
          .filterIsInstance<FirebaseFirestoreException>()
          .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        emit(UiState.Error(root.localizedMessage ?: fallbackMessage))
      }

  private companion object {
    const val STOP_TIMEOUT_MS = 5000L
  }
}
