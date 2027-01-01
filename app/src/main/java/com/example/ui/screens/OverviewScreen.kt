package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.auth.EnterprisePermission
import com.example.core.auth.EnterpriseRole
import com.example.core.auth.RbacPolicy
import com.example.core.auth.StoredSessionSnapshot
import com.example.core.data.AuditLog
import com.example.core.data.AuditSeverity
import com.example.core.data.EnterpriseModule
import com.example.core.data.UiState
import com.example.core.data.UserProfile
import com.example.core.data.WorkflowItem
import com.example.core.data.WorkflowStatus
import com.example.core.ui.AsyncHeroImage
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.MetricCard
import com.example.core.ui.RoleBadge
import com.example.core.ui.SectionHeader
import com.example.core.ui.formatTimestampShort
import com.example.ui.theme.Navy950
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusIndigo
import com.example.ui.theme.Teal400

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(
  profileState: UiState<UserProfile?>,
  activeRole: EnterpriseRole,
  tokenSnapshot: StoredSessionSnapshot?,
  modulesState: UiState<List<EnterpriseModule>>,
  workflowsState: UiState<List<WorkflowItem>>,
  auditLogsState: UiState<List<AuditLog>>,
  onNavigateOrchestration: () -> Unit,
  onNavigateProtocol: () -> Unit,
  onNavigateAiVault: () -> Unit,
  onNavigateHousing: () -> Unit,
  onNavigateModules: () -> Unit,
  onNavigateWorkflows: () -> Unit,
  onNavigateAccess: () -> Unit,
  onNavigateSecurity: () -> Unit,
  onRefreshToken: () -> Unit,
) {
  var showArchitectureSheet by remember { mutableStateOf(false) }

  val profile = (profileState as? UiState.Success)?.data
  val modules = (modulesState as? UiState.Success)?.data.orEmpty()
  val workflows = (workflowsState as? UiState.Success)?.data.orEmpty()
  val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()
  val pendingWorkflows = workflows.count { it.parsedStatus == WorkflowStatus.PENDING }
  val permissionCount = RbacPolicy.permissionsFor(activeRole).size
  val displayName = profile?.displayName?.ifBlank { "Executive" } ?: "Executive"

  Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Hero Banner
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.extraLarge,
          elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(190.dp),
          ) {
            AsyncHeroImage(
              drawableRes = R.drawable.img_suite_hero_1798764666546,
              contentDescription = stringResource(R.string.cd_suite_hero),
              modifier = Modifier.fillMaxSize(),
            )
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(
                  Brush.horizontalGradient(
                    colors = listOf(
                      Navy950.copy(alpha = 0.90f),
                      Navy950.copy(alpha = 0.62f),
                      Navy950.copy(alpha = 0.30f),
                    )
                  )
                )
            )
            Column(
              modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
              verticalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Surface(
                  color = Teal400.copy(alpha = 0.18f),
                  shape = RoundedCornerShape(999.dp),
                  border = BorderStroke(1.dp, Teal400.copy(alpha = 0.45f)),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      Icons.Outlined.VerifiedUser,
                      contentDescription = null,
                      tint = Teal400,
                      modifier = Modifier.size(13.dp),
                    )
                    Text(
                      text = "SSO VERIFIED",
                      style = MaterialTheme.typography.labelSmall,
                      color = Teal400,
                    )
                  }
                }
                RoleBadge(role = activeRole)
              }

              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "Welcome back, $displayName",
                  style = MaterialTheme.typography.headlineMedium,
                  color = PureWhite,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${profile?.department ?: "Enterprise"} · $permissionCount active RBAC permissions",
                  style = MaterialTheme.typography.bodyMedium,
                  color = PureWhite.copy(alpha = 0.8f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      // Surface any upstream errors clearly
      if (modulesState is UiState.Error) {
        item { ErrorBannerCard(message = modulesState.message) }
      }
      if (workflowsState is UiState.Error) {
        item { ErrorBannerCard(message = workflowsState.message) }
      }

      // KPI 2x2 Grid
      item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
              label = "MERGED MODULES",
              value = modules.size.toString(),
              subtitle = "${modules.count { it.status == "ONLINE" }} online",
              icon = Icons.Outlined.Apps,
              accentColor = MaterialTheme.colorScheme.primary,
              modifier = Modifier
                .weight(1f)
                .clickable(onClick = onNavigateModules)
                .testTag("metric_modules_card"),
            )
            MetricCard(
              label = "PENDING APPROVALS",
              value = pendingWorkflows.toString(),
              subtitle = "${workflows.size} total requests",
              icon = Icons.Outlined.AssignmentTurnedIn,
              accentColor = StatusAmber,
              modifier = Modifier
                .weight(1f)
                .clickable(onClick = onNavigateWorkflows)
                .testTag("metric_workflows_card"),
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
              label = "RBAC PERMISSIONS",
              value = "$permissionCount/${EnterprisePermission.entries.size}",
              subtitle = activeRole.displayLabel,
              icon = Icons.Outlined.Security,
              accentColor = StatusIndigo,
              modifier = Modifier
                .weight(1f)
                .clickable(onClick = onNavigateAccess)
                .testTag("metric_rbac_card"),
            )
            MetricCard(
              label = "TOKEN VAULT",
              value = when {
                tokenSnapshot == null -> "Pending"
                tokenSnapshot.isExpired -> "Expired"
                else -> "Encrypted"
              },
              subtitle = "AES-256-GCM",
              icon = Icons.Outlined.Key,
              accentColor = if (tokenSnapshot != null && !tokenSnapshot.isExpired) StatusGreen else StatusAmber,
              modifier = Modifier
                .weight(1f)
                .clickable(onClick = onNavigateSecurity)
                .testTag("metric_vault_card"),
            )
          }
        }
      }

      // Quick Actions
      item {
        SectionHeader(title = "Featured Workspaces")
      }
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          QuickActionTile(
            icon = Icons.Outlined.AccountBalance,
            label = "Instruments",
            subtitle = "Order orchestration",
            onClick = onNavigateOrchestration,
            modifier = Modifier
              .weight(1f)
              .testTag("quick_action_orchestration"),
          )
          QuickActionTile(
            icon = Icons.Outlined.AccountTree,
            label = "Protocol Hub",
            subtitle = "FIX / CUSIP / OSI-P",
            onClick = onNavigateProtocol,
            modifier = Modifier
              .weight(1f)
              .testTag("quick_action_protocol"),
          )
          QuickActionTile(
            icon = Icons.Outlined.Home,
            label = "Housing Relief",
            subtitle = "Hardship planner",
            onClick = onNavigateHousing,
            modifier = Modifier
              .weight(1f)
              .testTag("quick_action_housing"),
          )
        }
      }
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          QuickActionTile(
            icon = Icons.Outlined.Science,
            label = "Science & AI Engine",
            subtitle = "NIH PubMed / arXiv · .acct Auto-Trade",
            onClick = onNavigateAiVault,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("quick_action_ai_vault"),
          )
        }
      }
      item {
        SectionHeader(title = "Enterprise Controls")
      }
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          QuickActionTile(
            icon = Icons.Outlined.Apps,
            label = "Modules",
            subtitle = "Open registry",
            onClick = onNavigateModules,
            modifier = Modifier
              .weight(1f)
              .testTag("quick_action_modules"),
          )
          QuickActionTile(
            icon = Icons.Outlined.AssignmentTurnedIn,
            label = "Workflows",
            subtitle = "Approvals",
            onClick = onNavigateWorkflows,
            modifier = Modifier
              .weight(1f)
              .testTag("quick_action_workflows"),
          )
          QuickActionTile(
            icon = Icons.Outlined.AccountTree,
            label = "Blueprint",
            subtitle = "Module map",
            onClick = { showArchitectureSheet = true },
            modifier = Modifier
              .weight(1f)
              .testTag("quick_action_architecture"),
          )
        }
      }

      // Recent Security & Activity Feed
      item {
        SectionHeader(
          title = "Recent Audit Activity",
          actionLabel = "View Vault",
          onActionClick = onNavigateSecurity,
        )
      }

      if (auditLogs.isEmpty()) {
        item {
          EmptyStateCard(
            icon = Icons.Outlined.History,
            title = stringResource(R.string.empty_audit_title),
            body = stringResource(R.string.empty_audit_body),
          )
        }
      } else {
        items(auditLogs.take(5), key = { it.id }) { log ->
          AuditLogRow(log = log)
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showArchitectureSheet) {
    ModalBottomSheet(
      onDismissRequest = { showArchitectureSheet = false },
      containerColor = MaterialTheme.colorScheme.surface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Outlined.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Modular MVVM Blueprint", style = MaterialTheme.typography.titleLarge)
          }
          TextButton(onClick = { showArchitectureSheet = false }) {
            Text(stringResource(R.string.action_close))
          }
        }
        ArchitectureLayerCard(
          layer = ":app (Shell & Navigation)",
          detail = "Adaptive NavigationBar / NavigationRail host, root auth gate, DI wiring.",
        )
        ArchitectureLayerCard(
          layer = ":core:auth & :core:security",
          detail = "Credential Manager SSO, Android Keystore AES-256-GCM vault, RBAC policy engine.",
        )
        ArchitectureLayerCard(
          layer = ":core:data & :core:ui",
          detail = "Firestore repositories, immutable audit logs, Meridian design system & components.",
        )
        ArchitectureLayerCard(
          layer = ":feature:* (Merged Apps)",
          detail = "overview, modules, workflows, access, security — plus plug-in slots for legacy apps.",
        )
      }
    }
  }
}

@Composable
private fun QuickActionTile(
  icon: ImageVector,
  label: String,
  subtitle: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier.clickable(onClick = onClick),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

@Composable
fun AuditLogRow(log: AuditLog) {
  val accent: Color = when (log.parsedSeverity) {
    AuditSeverity.SECURITY -> StatusIndigo
    AuditSeverity.WARNING -> StatusAmber
    AuditSeverity.INFO -> MaterialTheme.colorScheme.primary
  }
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .size(8.dp)
          .clip(RoundedCornerShape(999.dp))
          .background(accent),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = log.parsedAction.label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
          )
          Text(
            text = formatTimestampShort(log.createdAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = log.summary,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ArchitectureLayerCard(layer: String, detail: String) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(text = layer, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
      Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
