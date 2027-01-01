package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.auth.EnterprisePermission
import com.example.core.auth.EnterpriseRole
import com.example.core.auth.RbacPolicy
import com.example.core.data.UiState
import com.example.core.data.UserProfile
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.RoleBadge
import com.example.core.ui.UserInitialAvatar
import com.example.ui.theme.StatusGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessScreen(
  currentUserId: String,
  activeRole: EnterpriseRole,
  profileState: UiState<UserProfile?>,
  directoryState: UiState<List<UserProfile>>,
  isBusy: Boolean,
  onUpdateMemberRole: (UserProfile, EnterpriseRole, String, () -> Unit) -> Unit,
  onUpdateMyDepartment: (String) -> Unit,
  onRequestElevation: (EnterpriseRole) -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  var editMember by remember { mutableStateOf<UserProfile?>(null) }
  var showDeptSheet by remember { mutableStateOf(false) }

  val myProfile = (profileState as? UiState.Success)?.data
  val members = (directoryState as? UiState.Success)?.data.orEmpty()
  val isAdmin = activeRole == EnterpriseRole.ADMIN

  Column(
    modifier = Modifier
      .fillMaxSize()
      .widthIn(max = 840.dp)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column {
      Text("Identity & RBAC", style = MaterialTheme.typography.headlineMedium)
      Text(
        text = "Centralized permission matrix and directory governance",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    PrimaryTabRow(
      selectedTabIndex = selectedTab,
      containerColor = MaterialTheme.colorScheme.surface,
      modifier = Modifier.clip(MaterialTheme.shapes.medium),
    ) {
      Tab(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        text = { Text("Role Matrix") },
        modifier = Modifier.testTag("tab_rbac_matrix"),
      )
      Tab(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        text = { Text("Directory") },
        modifier = Modifier.testTag("tab_rbac_directory"),
      )
    }

    if (selectedTab == 0) {
      RbacMatrixList(activeRole = activeRole, onRequestElevation = onRequestElevation)
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (myProfile != null) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = MaterialTheme.shapes.large,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  UserInitialAvatar(name = myProfile.displayName)
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "${myProfile.displayName} (You)",
                      style = MaterialTheme.typography.titleMedium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "${myProfile.email} · ${myProfile.department}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  RoleBadge(role = activeRole)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  OutlinedButton(
                    onClick = { showDeptSheet = true },
                    modifier = Modifier.weight(1f).testTag("edit_my_department_button"),
                  ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Department")
                  }
                  if (activeRole != EnterpriseRole.ADMIN) {
                    val nextRole = when (activeRole) {
                      EnterpriseRole.VIEWER -> EnterpriseRole.OPERATOR
                      EnterpriseRole.OPERATOR -> EnterpriseRole.MANAGER
                      else -> EnterpriseRole.ADMIN
                    }
                    Button(
                      onClick = { onRequestElevation(nextRole) },
                      modifier = Modifier.weight(1f).testTag("request_role_upgrade_button"),
                    ) {
                      Text("Request ${nextRole.name}")
                    }
                  }
                }
              }
            }
          }
        }

        if (!isAdmin) {
          item {
            EmptyStateCard(
              icon = Icons.Outlined.Group,
              title = stringResource(R.string.empty_directory_title),
              body = stringResource(R.string.empty_directory_body),
            )
          }
        } else {
          if (directoryState is UiState.Error) {
            item { ErrorBannerCard(message = directoryState.message) }
          }
          items(members.filter { it.userId != currentUserId }, key = { it.userId }) { member ->
            Card(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { editMember = member }
                .testTag("directory_member_${member.userId}"),
              shape = MaterialTheme.shapes.large,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                UserInitialAvatar(name = member.displayName, size = 40.dp)
                Column(modifier = Modifier.weight(1f)) {
                  Text(member.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                  Text(
                    "${member.email} · ${member.department}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                RoleBadge(role = member.parsedRole)
              }
            }
          }
        }
      }
    }
  }

  editMember?.let { member ->
    EditMemberRoleSheet(
      member = member,
      isBusy = isBusy,
      onDismiss = { editMember = null },
      onSave = { newRole, dept ->
        onUpdateMemberRole(member, newRole, dept) { editMember = null }
      },
    )
  }

  if (showDeptSheet && myProfile != null) {
    var dept by remember(myProfile.department) { mutableStateOf(myProfile.department) }
    ModalBottomSheet(onDismissRequest = { showDeptSheet = false }, containerColor = MaterialTheme.colorScheme.surface) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("Update Department", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
          value = dept,
          onValueChange = { dept = it },
          label = { Text("Department / Business Unit") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedButton(onClick = { showDeptSheet = false }, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.action_cancel))
          }
          Button(
            onClick = {
              onUpdateMyDepartment(dept)
              showDeptSheet = false
            },
            enabled = dept.trim().isNotEmpty() && !isBusy,
            modifier = Modifier.weight(1f),
          ) {
            Text(stringResource(R.string.action_save))
          }
        }
      }
    }
  }
}

@Composable
private fun RbacMatrixList(
  activeRole: EnterpriseRole,
  onRequestElevation: (EnterpriseRole) -> Unit,
) {
  val grouped = remember { EnterprisePermission.entries.groupBy { it.category } }
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
              Text("Your Active Role", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(activeRole.displayLabel, style = MaterialTheme.typography.titleMedium)
            }
          }
          RoleBadge(role = activeRole)
        }
      }
    }

    // Column Header Legend
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "PERMISSION",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        listOf("ADM", "MGR", "OPR", "VWR").forEach { code ->
          Text(
            text = code,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.size(width = 38.dp, height = 18.dp),
          )
        }
      }
    }

    grouped.forEach { (category, permissions) ->
      item(key = "cat_$category") {
        Card(
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Text(
              text = category.uppercase(),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(bottom = 8.dp),
            )
            permissions.forEachIndexed { index, permission ->
              if (index > 0) {
                HorizontalDivider(
                  color = MaterialTheme.colorScheme.outlineVariant,
                  modifier = Modifier.padding(vertical = 8.dp),
                )
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                  Text(permission.label, style = MaterialTheme.typography.titleSmall)
                  Text(
                    permission.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                EnterpriseRole.entries.forEach { role ->
                  val granted = RbacPolicy.hasPermission(role, permission)
                  Box(
                    modifier = Modifier.size(width = 38.dp, height = 28.dp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = if (granted) Icons.Outlined.CheckCircle else Icons.Outlined.RemoveCircleOutline,
                      contentDescription = stringResource(
                        if (granted) R.string.cd_permission_granted else R.string.cd_permission_denied
                      ),
                      tint = if (granted) StatusGreen else MaterialTheme.colorScheme.outline,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }

    if (activeRole != EnterpriseRole.ADMIN) {
      item {
        OutlinedButton(
          onClick = { onRequestElevation(EnterpriseRole.MANAGER) },
          modifier = Modifier.fillMaxWidth().testTag("matrix_request_elevation"),
        ) {
          Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.size(6.dp))
          Text("Request Role Elevation")
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditMemberRoleSheet(
  member: UserProfile,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onSave: (EnterpriseRole, String) -> Unit,
) {
  var selectedRole by remember(member.userId) { mutableStateOf(member.parsedRole) }
  var department by remember(member.userId) { mutableStateOf(member.department) }

  ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text("Assign RBAC Role", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      Text(
        "${member.displayName} · ${member.email}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        EnterpriseRole.entries.forEach { role ->
          FilterChip(
            selected = selectedRole == role,
            onClick = { selectedRole = role },
            label = { Text(role.name) },
          )
        }
      }
      Text(
        selectedRole.summary,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerLow)
          .padding(10.dp),
      )
      OutlinedTextField(
        value = department,
        onValueChange = { department = it },
        label = { Text("Department") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
          Text(stringResource(R.string.action_cancel))
        }
        Button(
          onClick = { onSave(selectedRole, department) },
          enabled = !isBusy,
          modifier = Modifier.weight(1f).testTag("save_member_role_button"),
        ) {
          Text(stringResource(R.string.action_save))
        }
      }
    }
  }
}
