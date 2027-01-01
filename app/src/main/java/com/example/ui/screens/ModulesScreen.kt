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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.core.data.EnterpriseModule
import com.example.core.data.ModuleCategory
import com.example.core.data.ModuleStatus
import com.example.core.data.UiState
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.ModuleStatusPill
import com.example.core.ui.RequirePermissionGate
import com.example.core.ui.RoleBadge
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesScreen(
  activeRole: EnterpriseRole,
  modulesState: UiState<List<EnterpriseModule>>,
  isBusy: Boolean,
  onRegisterModule: (
    name: String,
    code: String,
    category: ModuleCategory,
    description: String,
    minRole: EnterpriseRole,
    status: ModuleStatus,
    version: String,
    permissionScope: String,
    onDone: () -> Unit,
  ) -> Unit,
  onUpdateModule: (EnterpriseModule, ModuleStatus, EnterpriseRole, () -> Unit) -> Unit,
  onDeleteModule: (EnterpriseModule, () -> Unit) -> Unit,
  onRequestElevation: (EnterpriseRole) -> Unit,
) {
  var searchQuery by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf<ModuleCategory?>(null) }
  var showRegisterSheet by remember { mutableStateOf(false) }
  var selectedModule by remember { mutableStateOf<EnterpriseModule?>(null) }

  val allModules = (modulesState as? UiState.Success)?.data.orEmpty()
  val filtered = remember(allModules, searchQuery, selectedCategory) {
    allModules.filter { mod ->
      val matchesCat = selectedCategory == null || mod.parsedCategory == selectedCategory
      val matchesQuery = searchQuery.isBlank() ||
        mod.name.contains(searchQuery, ignoreCase = true) ||
        mod.code.contains(searchQuery, ignoreCase = true) ||
        mod.description.contains(searchQuery, ignoreCase = true)
      matchesCat && matchesQuery
    }
  }
  val canRegister = RbacPolicy.hasPermission(activeRole, EnterprisePermission.MODULES_REGISTER)
  val canManage = RbacPolicy.hasPermission(activeRole, EnterprisePermission.MODULES_MANAGE)

  Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text("Merged Modules", style = MaterialTheme.typography.headlineMedium)
            Text(
              text = "Unified registry of integrated enterprise apps",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (canRegister) {
            Button(
              onClick = { showRegisterSheet = true },
              modifier = Modifier.testTag("register_module_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.size(6.dp))
              Text("Add")
            }
          }
        }
      }

      if (!canRegister) {
        item {
          RequirePermissionGate(
            userRole = activeRole,
            permission = EnterprisePermission.MODULES_REGISTER,
            onRequestElevation = onRequestElevation,
          ) {}
        }
      }

      item {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("search_modules_input"),
          placeholder = { Text(stringResource(R.string.cd_search_modules)) },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }) {
                Icon(Icons.Outlined.Clear, contentDescription = stringResource(R.string.cd_clear_search))
              }
            }
          },
          singleLine = true,
          shape = MaterialTheme.shapes.medium,
        )
      }

      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = selectedCategory == null,
            onClick = { selectedCategory = null },
            label = { Text("All") },
            modifier = Modifier.testTag("filter_cat_all"),
          )
          ModuleCategory.entries.forEach { category ->
            FilterChip(
              selected = selectedCategory == category,
              onClick = { selectedCategory = if (selectedCategory == category) null else category },
              label = { Text(category.label) },
              modifier = Modifier.testTag("filter_cat_${category.name.lowercase()}"),
            )
          }
        }
      }

      if (modulesState is UiState.Error) {
        item { ErrorBannerCard(message = modulesState.message) }
      }

      if (filtered.isEmpty() && modulesState is UiState.Success) {
        item {
          EmptyStateCard(
            icon = Icons.Outlined.Apps,
            title = stringResource(R.string.empty_modules_title),
            body = stringResource(R.string.empty_modules_body),
            actionLabel = if (canRegister) stringResource(R.string.action_register_module) else null,
            onAction = if (canRegister) { { showRegisterSheet = true } } else null,
          )
        }
      } else {
        items(filtered, key = { it.id }) { module ->
          val hasAccess = RbacPolicy.canAccessModule(activeRole, module.parsedMinRole)
          ModuleCard(
            module = module,
            hasAccess = hasAccess,
            onClick = { selectedModule = module },
          )
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showRegisterSheet) {
    RegisterModuleSheet(
      isBusy = isBusy,
      onDismiss = { showRegisterSheet = false },
      onSubmit = { name, code, category, desc, minRole, status, version, scope ->
        onRegisterModule(name, code, category, desc, minRole, status, version, scope) {
          showRegisterSheet = false
        }
      },
    )
  }

  selectedModule?.let { module ->
    ModuleDetailSheet(
      module = module,
      activeRole = activeRole,
      canManage = canManage,
      isBusy = isBusy,
      onDismiss = { selectedModule = null },
      onUpdate = { newStatus, newMinRole ->
        onUpdateModule(module, newStatus, newMinRole) { selectedModule = null }
      },
      onDelete = {
        onDeleteModule(module) { selectedModule = null }
      },
      onRequestElevation = {
        onRequestElevation(module.parsedMinRole)
        selectedModule = null
      },
    )
  }
}

@Composable
private fun ModuleCard(
  module: EnterpriseModule,
  hasAccess: Boolean,
  onClick: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag("module_card_${module.code.lowercase()}"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
              if (hasAccess) MaterialTheme.colorScheme.primaryContainer else StatusAmberContainer
            ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (hasAccess) module.parsedCategory.icon() else Icons.Outlined.Lock,
            contentDescription = if (hasAccess) null else stringResource(R.string.cd_locked_module),
            tint = if (hasAccess) MaterialTheme.colorScheme.primary else StatusAmber,
            modifier = Modifier.size(22.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = module.name,
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Text(
              text = module.code,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = "${module.parsedCategory.label} · v${module.version}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        ModuleStatusPill(status = module.parsedStatus)
      }

      if (module.description.isNotBlank()) {
        Text(
          text = module.description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "Min role:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          RoleBadge(role = module.parsedMinRole)
        }
        Text(
          text = module.permissionScope,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegisterModuleSheet(
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (String, String, ModuleCategory, String, EnterpriseRole, ModuleStatus, String, String) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var code by remember { mutableStateOf("") }
  var description by remember { mutableStateOf("") }
  var version by remember { mutableStateOf("1.0.0") }
  var scope by remember { mutableStateOf("MODULES_VIEW") }
  var category by remember { mutableStateOf(ModuleCategory.OPERATIONS) }
  var minRole by remember { mutableStateOf(EnterpriseRole.OPERATOR) }
  var status by remember { mutableStateOf(ModuleStatus.ONLINE) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text("Register Enterprise Module", style = MaterialTheme.typography.titleLarge)
      Text(
        "Connect a merged app feature and define its minimum RBAC access level.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Module Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("module_name_input"),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = code,
          onValueChange = { code = it.uppercase() },
          label = { Text("Code (e.g. CRM-01)") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("module_code_input"),
        )
        OutlinedTextField(
          value = version,
          onValueChange = { version = it },
          label = { Text("Version") },
          singleLine = true,
          modifier = Modifier.weight(0.7f),
        )
      }
      OutlinedTextField(
        value = description,
        onValueChange = { description = it },
        label = { Text("Merged Capabilities") },
        minLines = 2,
        maxLines = 4,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = scope,
        onValueChange = { scope = it.uppercase() },
        label = { Text("Permission Scope") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Text("Category", style = MaterialTheme.typography.labelLarge)
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ModuleCategory.entries.forEach { cat ->
          FilterChip(
            selected = category == cat,
            onClick = { category = cat },
            label = { Text(cat.label) },
          )
        }
      }
      Text("Minimum Required Role", style = MaterialTheme.typography.labelLarge)
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        EnterpriseRole.entries.forEach { role ->
          FilterChip(
            selected = minRole == role,
            onClick = { minRole = role },
            label = { Text(role.name) },
          )
        }
      }
      Text("Initial Status", style = MaterialTheme.typography.labelLarge)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModuleStatus.entries.forEach { st ->
          FilterChip(
            selected = status == st,
            onClick = { status = st },
            label = { Text(st.label) },
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
          Text(stringResource(R.string.action_cancel))
        }
        Button(
          onClick = { onSubmit(name, code, category, description, minRole, status, version, scope) },
          enabled = !isBusy && name.trim().length >= 2 && code.trim().length >= 2,
          modifier = Modifier.weight(1f).testTag("submit_register_module"),
        ) {
          Text(stringResource(R.string.action_save))
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModuleDetailSheet(
  module: EnterpriseModule,
  activeRole: EnterpriseRole,
  canManage: Boolean,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onUpdate: (ModuleStatus, EnterpriseRole) -> Unit,
  onDelete: () -> Unit,
  onRequestElevation: () -> Unit,
) {
  val hasAccess = RbacPolicy.canAccessModule(activeRole, module.parsedMinRole)
  var status by remember(module.id) { mutableStateOf(module.parsedStatus) }
  var minRole by remember(module.id) { mutableStateOf(module.parsedMinRole) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(module.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
          Text(
            "${module.code} · ${module.parsedCategory.label} · v${module.version}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        ModuleStatusPill(status = module.parsedStatus)
      }

      if (module.description.isNotBlank()) {
        Text(module.description, style = MaterialTheme.typography.bodyMedium)
      }

      if (!hasAccess) {
        Surface(
          color = StatusAmberContainer,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = StatusAmber)
            Column(modifier = Modifier.weight(1f)) {
              Text("Requires ${module.parsedMinRole.displayLabel}", style = MaterialTheme.typography.titleSmall, color = StatusAmber)
              Text("Request role elevation to unlock this module.", style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onRequestElevation) {
              Text("Request")
            }
          }
        }
      }

      if (canManage) {
        Text("Update Status", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ModuleStatus.entries.forEach { st ->
            FilterChip(
              selected = status == st,
              onClick = { status = st },
              label = { Text(st.label) },
            )
          }
        }
        Text("Minimum Required Role", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          EnterpriseRole.entries.forEach { role ->
            FilterChip(
              selected = minRole == role,
              onClick = { minRole = role },
              label = { Text(role.name) },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedButton(
            onClick = onDelete,
            enabled = !isBusy,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.weight(1f).testTag("delete_module_button"),
          ) {
            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(4.dp))
            Text(stringResource(R.string.action_delete))
          }
          Button(
            onClick = { onUpdate(status, minRole) },
            enabled = !isBusy,
            modifier = Modifier.weight(1f).testTag("save_module_changes"),
          ) {
            Text(stringResource(R.string.action_save))
          }
        }
      }
    }
  }
}

private fun ModuleCategory.icon(): ImageVector = when (this) {
  ModuleCategory.OPERATIONS -> Icons.Outlined.SettingsSuggest
  ModuleCategory.FINANCE -> Icons.Outlined.AccountBalance
  ModuleCategory.ANALYTICS -> Icons.Outlined.Analytics
  ModuleCategory.PEOPLE -> Icons.Outlined.Groups
  ModuleCategory.SECURITY -> Icons.Outlined.Security
  ModuleCategory.CUSTOM -> Icons.Outlined.Extension
}
