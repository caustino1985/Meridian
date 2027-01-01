package com.example.core.auth

/**
 * Canonical enterprise RBAC roles aligned 1:1 with Firestore security rules.
 * Ordered from highest privilege (ADMIN) to lowest privilege (VIEWER).
 */
enum class EnterpriseRole(
  val rank: Int,
  val displayLabel: String,
  val summary: String,
) {
  ADMIN(
    rank = 4,
    displayLabel = "Administrator",
    summary = "Full platform governance, role management, approvals, and audit access.",
  ),
  MANAGER(
    rank = 3,
    displayLabel = "Manager",
    summary = "Registers modules, manages workflows, and reviews operational requests.",
  ),
  OPERATOR(
    rank = 2,
    displayLabel = "Operator",
    summary = "Creates workflow requests and operates assigned merged modules.",
  ),
  VIEWER(
    rank = 1,
    displayLabel = "Viewer",
    summary = "Read-only access to permitted modules and personal session diagnostics.",
  );

  companion object {
    fun fromWire(raw: String?): EnterpriseRole =
      entries.firstOrNull { it.name == raw?.uppercase() } ?: VIEWER
  }
}

/**
 * Fine-grained permission matrix enforced across every merged Meridian module.
 */
enum class EnterprisePermission(
  val category: String,
  val label: String,
  val description: String,
) {
  MODULES_VIEW("Modules", "View Modules", "Launch and inspect authorized merged app modules."),
  MODULES_REGISTER("Modules", "Register Modules", "Onboard previous apps into the unified suite."),
  MODULES_MANAGE("Modules", "Manage Modules", "Change status, minimum role, or remove modules."),
  WORKFLOWS_VIEW("Workflows", "View Workflows", "Browse submitted requests and approval states."),
  WORKFLOWS_CREATE("Workflows", "Create Requests", "Submit change requests, deployments, or incidents."),
  WORKFLOWS_APPROVE("Workflows", "Approve / Reject", "Decide pending approvals across the suite."),
  WORKFLOWS_DELETE("Workflows", "Delete Any Request", "Remove completed or obsolete workflow records."),
  DIRECTORY_VIEW("Identity", "View Directory", "Inspect the organization SSO user directory."),
  DIRECTORY_EDIT_ROLES("Identity", "Assign Roles", "Promote, demote, and update member RBAC roles."),
  AUDIT_VIEW("Security", "View Org Audit Log", "Review organization-wide immutable audit events."),
  SECURITY_MANAGE_TOKENS("Security", "Manage Token Vault", "Refresh and verify hardware-encrypted SSO tokens."),
}

/**
 * Centralized zero-trust RBAC policy engine used by UI gates, ViewModels, and repositories.
 */
object RbacPolicy {

  const val BOOTSTRAPPED_ADMIN_EMAIL = "bizcaustin@gmail.com"

  private val permissionMap: Map<EnterpriseRole, Set<EnterprisePermission>> = mapOf(
    EnterpriseRole.ADMIN to EnterprisePermission.entries.toSet(),
    EnterpriseRole.MANAGER to setOf(
      EnterprisePermission.MODULES_VIEW,
      EnterprisePermission.MODULES_REGISTER,
      EnterprisePermission.MODULES_MANAGE,
      EnterprisePermission.WORKFLOWS_VIEW,
      EnterprisePermission.WORKFLOWS_CREATE,
      EnterprisePermission.WORKFLOWS_APPROVE,
      EnterprisePermission.SECURITY_MANAGE_TOKENS,
    ),
    EnterpriseRole.OPERATOR to setOf(
      EnterprisePermission.MODULES_VIEW,
      EnterprisePermission.MODULES_REGISTER,
      EnterprisePermission.WORKFLOWS_VIEW,
      EnterprisePermission.WORKFLOWS_CREATE,
      EnterprisePermission.SECURITY_MANAGE_TOKENS,
    ),
    EnterpriseRole.VIEWER to setOf(
      EnterprisePermission.MODULES_VIEW,
      EnterprisePermission.WORKFLOWS_VIEW,
      EnterprisePermission.SECURITY_MANAGE_TOKENS,
    ),
  )

  fun permissionsFor(role: EnterpriseRole): Set<EnterprisePermission> =
    permissionMap[role].orEmpty()

  fun hasPermission(role: EnterpriseRole, permission: EnterprisePermission): Boolean =
    permissionMap[role]?.contains(permission) == true

  fun canAccessModule(userRole: EnterpriseRole, requiredRole: EnterpriseRole): Boolean =
    userRole.rank >= requiredRole.rank

  fun minimumRoleFor(permission: EnterprisePermission): EnterpriseRole =
    EnterpriseRole.entries
      .sortedBy { it.rank }
      .firstOrNull { hasPermission(it, permission) }
      ?: EnterpriseRole.ADMIN
}
