package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.auth.EnterpriseRole
import com.example.core.auth.StoredSessionSnapshot
import com.example.core.data.AuditLog
import com.example.core.data.UiState
import com.example.core.data.UserProfile
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.RoleBadge
import com.example.core.ui.SectionHeader
import com.example.core.ui.StatusPill
import com.example.core.ui.UserInitialAvatar
import com.example.core.ui.formatEpochShort
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer

@Composable
fun SecurityScreen(
  profileState: UiState<UserProfile?>,
  activeRole: EnterpriseRole,
  userEmail: String,
  userUid: String,
  isEmailVerified: Boolean,
  tokenSnapshot: StoredSessionSnapshot?,
  vaultStatusMessage: String?,
  auditLogsState: UiState<List<AuditLog>>,
  isBusy: Boolean,
  onRefreshToken: () -> Unit,
  onVerifyVault: () -> Unit,
  onSignOut: () -> Unit,
) {
  val profile = (profileState as? UiState.Success)?.data
  val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()
  val displayName = profile?.displayName?.ifBlank { "Enterprise User" } ?: "Enterprise User"

  Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Column {
          Text("Security & Token Vault", style = MaterialTheme.typography.headlineMedium)
          Text(
            text = "SSO session integrity, hardware encryption & audit ledger",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Active SSO Session Card
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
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
                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.security_sso_session_title), style = MaterialTheme.typography.titleMedium)
              }
              StatusPill(
                label = if (isEmailVerified) "VERIFIED" else "UNVERIFIED",
                containerColor = if (isEmailVerified) StatusGreenContainer else StatusAmberContainer,
                contentColor = if (isEmailVerified) StatusGreen else StatusAmber,
              )
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              UserInitialAvatar(name = displayName, size = 48.dp)
              Column(modifier = Modifier.weight(1f)) {
                Text(displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                  userEmail.ifBlank { profile?.email.orEmpty() },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              RoleBadge(role = activeRole)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            KeyValueRow("SSO Provider", tokenSnapshot?.ssoProvider ?: profile?.ssoProvider ?: "google.com")
            KeyValueRow("Subject UID", userUid.take(18) + "…")
            KeyValueRow("Department", profile?.department ?: "General")
          }
        }
      }

      // Encrypted Token Vault Diagnostics Card
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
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
                Icon(Icons.Outlined.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.security_vault_title), style = MaterialTheme.typography.titleMedium)
              }
              StatusPill(
                label = when {
                  tokenSnapshot == null -> "EMPTY"
                  tokenSnapshot.isExpired -> "EXPIRED"
                  else -> "SEALED"
                },
                containerColor = if (tokenSnapshot != null && !tokenSnapshot.isExpired) StatusGreenContainer else StatusAmberContainer,
                contentColor = if (tokenSnapshot != null && !tokenSnapshot.isExpired) StatusGreen else StatusAmber,
              )
            }

            KeyValueRow("Cipher", tokenSnapshot?.cipherSpec ?: stringResource(R.string.security_vault_cipher))
            KeyValueRow("Fingerprint", tokenSnapshot?.tokenFingerprint ?: "Pending encryption…")
            KeyValueRow("Issued At", formatEpochShort(tokenSnapshot?.issuedAtEpochMs ?: 0L))
            KeyValueRow("Expires At", formatEpochShort(tokenSnapshot?.expiresAtEpochMs ?: 0L))
            KeyValueRow("Cached Role", tokenSnapshot?.cachedRole?.name ?: activeRole.name)

            if (!vaultStatusMessage.isNullOrBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(10.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(Icons.Outlined.Shield, contentDescription = null, tint = StatusGreen, modifier = Modifier.size(16.dp))
                  Text(vaultStatusMessage, style = MaterialTheme.typography.bodySmall)
                }
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedButton(
                onClick = onVerifyVault,
                enabled = !isBusy,
                modifier = Modifier.weight(1f).testTag("verify_vault_button"),
              ) {
                Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Verify", maxLines = 1)
              }
              Button(
                onClick = onRefreshToken,
                enabled = !isBusy,
                modifier = Modifier.weight(1f).testTag("refresh_token_button"),
              ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Refresh", maxLines = 1)
              }
            }

            OutlinedButton(
              onClick = onSignOut,
              modifier = Modifier.fillMaxWidth().testTag("sign_out_button"),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
            ) {
              Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.size(6.dp))
              Text(stringResource(R.string.action_sign_out))
            }
          }
        }
      }

      // Immutable Audit Trail
      item {
        SectionHeader(title = stringResource(R.string.security_audit_title))
      }

      if (auditLogsState is UiState.Error) {
        item { ErrorBannerCard(message = auditLogsState.message) }
      }

      if (auditLogs.isEmpty() && auditLogsState is UiState.Success) {
        item {
          EmptyStateCard(
            icon = Icons.Outlined.History,
            title = stringResource(R.string.empty_audit_title),
            body = stringResource(R.string.empty_audit_body),
          )
        }
      } else {
        items(auditLogs, key = { it.id }) { log ->
          AuditLogRow(log = log)
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}

@Composable
private fun KeyValueRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
