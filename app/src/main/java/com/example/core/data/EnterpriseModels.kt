package com.example.core.data

import androidx.annotation.Keep
import com.example.core.auth.EnterpriseRole
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

enum class ModuleCategory(val label: String) {
  OPERATIONS("Operations"),
  FINANCE("Finance"),
  ANALYTICS("Analytics"),
  PEOPLE("People"),
  SECURITY("Security"),
  CUSTOM("Custom");

  companion object {
    fun fromWire(raw: String?): ModuleCategory =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: CUSTOM
  }
}

enum class ModuleStatus(val label: String) {
  ONLINE("Online"),
  MAINTENANCE("Maintenance"),
  DRAFT("Draft");

  companion object {
    fun fromWire(raw: String?): ModuleStatus =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: DRAFT
  }
}

enum class WorkflowType(val label: String) {
  ACCESS_REQUEST("Access Request"),
  CHANGE_REQUEST("Change Request"),
  INCIDENT("Incident"),
  DEPLOYMENT("Deployment");

  companion object {
    fun fromWire(raw: String?): WorkflowType =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: CHANGE_REQUEST
  }
}

enum class WorkflowPriority(val label: String) {
  LOW("Low"),
  MEDIUM("Medium"),
  HIGH("High"),
  CRITICAL("Critical");

  companion object {
    fun fromWire(raw: String?): WorkflowPriority =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: MEDIUM
  }
}

enum class WorkflowStatus(val label: String) {
  PENDING("Pending"),
  APPROVED("Approved"),
  REJECTED("Rejected");

  companion object {
    fun fromWire(raw: String?): WorkflowStatus =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: PENDING
  }
}

enum class AuditAction(val label: String) {
  SSO_SIGN_IN("SSO Sign-In"),
  SSO_SIGN_OUT("SSO Sign-Out"),
  TOKEN_REFRESH("Token Refresh"),
  VAULT_VERIFIED("Vault Verified"),
  ROLE_UPDATED("Role Updated"),
  MODULE_CREATED("Module Registered"),
  MODULE_UPDATED("Module Updated"),
  MODULE_DELETED("Module Removed"),
  WORKFLOW_CREATED("Workflow Created"),
  WORKFLOW_APPROVED("Workflow Approved"),
  WORKFLOW_REJECTED("Workflow Rejected"),
  ACCESS_REQUESTED("Access Requested"),
  INSTRUMENT_CREATED("Instrument Registered"),
  INSTRUMENT_UPDATED("Instrument Updated"),
  ORDER_TICKET_CREATED("Order Ticket Submitted"),
  ORDER_TICKET_APPROVED("Order Ticket Approved"),
  ORDER_TICKET_REJECTED("Order Ticket Rejected"),
  ORDER_TICKET_ROUTED("Order Routed Externally"),
  VENUE_CONFIGURED("Venue Gateway Updated"),
  HOUSING_PLAN_UPDATED("Housing Plan Updated"),
  PROTOCOL_BLOCK_SEALED("Protocol Vault Block Sealed"),
  PROTOCOL_ENVELOPE_TRANSLATED("Protocol Envelope Translated"),
  CUSIP_VERIFIED("CUSIP Mod-10 Verified"),
  SCIENCE_ASSIMILATED("Science Knowledge Assimilated"),
  AUTO_TRADE_EVALUATED("Vault Auto-Trade Evaluated");

  companion object {
    fun fromWire(raw: String?): AuditAction =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: SSO_SIGN_IN
  }
}

enum class AuditSeverity(val label: String) {
  INFO("Info"),
  WARNING("Warning"),
  SECURITY("Security");

  companion object {
    fun fromWire(raw: String?): AuditSeverity =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: INFO
  }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val displayName: String = "",
  val email: String = "",
  val role: String = EnterpriseRole.VIEWER.name,
  val department: String = "General",
  val ssoProvider: String = "google.com",
  val photoUrl: String? = null,
  val tokenFingerprint: String? = null,
  @ServerTimestamp val lastSignInAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedRole: EnterpriseRole
    get() = EnterpriseRole.fromWire(role)
}

@Keep
@IgnoreExtraProperties
data class EnterpriseModule(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val allowedUids: List<String> = emptyList(),
  val name: String = "",
  val code: String = "",
  val category: String = ModuleCategory.CUSTOM.name,
  val description: String = "",
  val minRole: String = EnterpriseRole.VIEWER.name,
  val status: String = ModuleStatus.DRAFT.name,
  val version: String = "1.0.0",
  val permissionScope: String = "MODULES_VIEW",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedCategory: ModuleCategory
    get() = ModuleCategory.fromWire(category)
  val parsedStatus: ModuleStatus
    get() = ModuleStatus.fromWire(status)
  val parsedMinRole: EnterpriseRole
    get() = EnterpriseRole.fromWire(minRole)
}

@Keep
@IgnoreExtraProperties
data class WorkflowItem(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val ownerName: String = "",
  val moduleId: String = "",
  val moduleName: String = "",
  val title: String = "",
  val description: String = "",
  val requestType: String = WorkflowType.CHANGE_REQUEST.name,
  val requestedRole: String? = null,
  val priority: String = WorkflowPriority.MEDIUM.name,
  val status: String = WorkflowStatus.PENDING.name,
  val reviewerUid: String? = null,
  val reviewerName: String? = null,
  val reviewNote: String? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedType: WorkflowType
    get() = WorkflowType.fromWire(requestType)
  val parsedPriority: WorkflowPriority
    get() = WorkflowPriority.fromWire(priority)
  val parsedStatus: WorkflowStatus
    get() = WorkflowStatus.fromWire(status)
  val parsedRequestedRole: EnterpriseRole?
    get() = requestedRole?.let { EnterpriseRole.fromWire(it) }
}

@Keep
@IgnoreExtraProperties
data class AuditLog(
  @DocumentId val id: String = "",
  val actorUid: String = "",
  val actorName: String = "",
  val action: String = AuditAction.SSO_SIGN_IN.name,
  val targetType: String = "SESSION",
  val targetId: String = "",
  val summary: String = "",
  val severity: String = AuditSeverity.INFO.name,
  @ServerTimestamp val createdAt: Timestamp? = null,
) {
  val parsedAction: AuditAction
    get() = AuditAction.fromWire(action)
  val parsedSeverity: AuditSeverity
    get() = AuditSeverity.fromWire(severity)
}
