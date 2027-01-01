package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.auth.EnterprisePermission
import com.example.core.auth.EnterpriseRole
import com.example.core.auth.RbacPolicy
import com.example.core.data.EnterpriseModule
import com.example.core.data.UiState
import com.example.core.data.WorkflowItem
import com.example.core.data.WorkflowPriority
import com.example.core.data.WorkflowStatus
import com.example.core.data.WorkflowType
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.PriorityBadge
import com.example.core.ui.RoleBadge
import com.example.core.ui.WorkflowStatusPill
import com.example.core.ui.formatTimestampShort
import com.example.ui.theme.StatusGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkflowsScreen(
  currentUserId: String,
  activeRole: EnterpriseRole,
  modulesState: UiState<List<EnterpriseModule>>,
  workflowsState: UiState<List<WorkflowItem>>,
  isBusy: Boolean,
  onCreateWorkflow: (
    moduleId: String,
    moduleName: String,
    title: String,
    description: String,
    requestType: WorkflowType,
    requestedRole: EnterpriseRole?,
    priority: WorkflowPriority,
    onDone: () -> Unit,
  ) -> Unit,
  onDecideWorkflow: (WorkflowItem, WorkflowStatus, String, () -> Unit) -> Unit,
  onDeleteWorkflow: (WorkflowItem) -> Unit,
) {
  var statusFilter by remember { mutableStateOf<WorkflowStatus?>(null) }
  var showCreateSheet by remember { mutableStateOf(false) }
  var reviewTarget by remember { mutableStateOf<Pair<WorkflowItem, WorkflowStatus>?>(null) }

  val workflows = (workflowsState as? UiState.Success)?.data.orEmpty()
  val modules = (modulesState as? UiState.Success)?.data.orEmpty()
  val filtered = remember(workflows, statusFilter) {
    if (statusFilter == null) workflows else workflows.filter { it.parsedStatus == statusFilter }
  }
  val canApprove = RbacPolicy.hasPermission(activeRole, EnterprisePermission.WORKFLOWS_APPROVE)
  val canCreate = RbacPolicy.hasPermission(activeRole, EnterprisePermission.WORKFLOWS_CREATE) ||
    activeRole == EnterpriseRole.VIEWER // Viewers can still submit ACCESS_REQUESTs!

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
            Text("Workflows & Approvals", style = MaterialTheme.typography.headlineMedium)
            Text(
              text = "Cross-module requests, incidents & role elevations",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (canCreate) {
            Button(
              onClick = { showCreateSheet = true },
              modifier = Modifier.testTag("new_workflow_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.size(4.dp))
              Text("New")
            }
          }
        }
      }

      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = statusFilter == null,
            onClick = { statusFilter = null },
            label = { Text("All (${workflows.size})") },
          )
          WorkflowStatus.entries.forEach { st ->
            val count = workflows.count { it.parsedStatus == st }
            FilterChip(
              selected = statusFilter == st,
              onClick = { statusFilter = if (statusFilter == st) null else st },
              label = { Text("${st.label} ($count)") },
            )
          }
        }
      }

      if (workflowsState is UiState.Error) {
        item { ErrorBannerCard(message = workflowsState.message) }
      }

      if (filtered.isEmpty() && workflowsState is UiState.Success) {
        item {
          EmptyStateCard(
            icon = Icons.Outlined.AssignmentTurnedIn,
            title = stringResource(R.string.empty_workflows_title),
            body = stringResource(R.string.empty_workflows_body),
            actionLabel = stringResource(R.string.action_new_workflow),
            onAction = { showCreateSheet = true },
          )
        }
      } else {
        items(filtered, key = { it.id }) { workflow ->
          WorkflowCard(
            workflow = workflow,
            canApprove = canApprove && workflow.parsedStatus == WorkflowStatus.PENDING &&
              workflow.ownerId != currentUserId,
            canDelete = (workflow.ownerId == currentUserId && workflow.parsedStatus == WorkflowStatus.PENDING) ||
              activeRole == EnterpriseRole.ADMIN,
            onApprove = { reviewTarget = workflow to WorkflowStatus.APPROVED },
            onReject = { reviewTarget = workflow to WorkflowStatus.REJECTED },
            onDelete = { onDeleteWorkflow(workflow) },
          )
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showCreateSheet) {
    CreateWorkflowSheet(
      activeRole = activeRole,
      modules = modules,
      isBusy = isBusy,
      onDismiss = { showCreateSheet = false },
      onSubmit = { modId, modName, title, desc, type, reqRole, priority ->
        onCreateWorkflow(modId, modName, title, desc, type, reqRole, priority) {
          showCreateSheet = false
        }
      },
    )
  }

  reviewTarget?.let { (workflow, decision) ->
    ReviewDecisionSheet(
      workflow = workflow,
      decision = decision,
      isBusy = isBusy,
      onDismiss = { reviewTarget = null },
      onConfirm = { note ->
        onDecideWorkflow(workflow, decision, note) { reviewTarget = null }
      },
    )
  }
}

@Composable
private fun WorkflowCard(
  workflow: WorkflowItem,
  canApprove: Boolean,
  canDelete: Boolean,
  onApprove: () -> Unit,
  onReject: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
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
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PriorityBadge(priority = workflow.parsedPriority)
          Text(
            text = workflow.parsedType.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        WorkflowStatusPill(status = workflow.parsedStatus)
      }

      Text(
        text = workflow.title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (workflow.description.isNotBlank()) {
        Text(
          text = workflow.description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "${workflow.ownerName} · ${workflow.moduleName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = formatTimestampShort(workflow.createdAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        workflow.parsedRequestedRole?.let { RoleBadge(role = it) }
        if (canDelete) {
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_workflow_${workflow.id}"),
          ) {
            Icon(
              Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.action_delete),
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      if (!workflow.reviewerName.isNullOrBlank()) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Reviewed by ${workflow.reviewerName}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (!workflow.reviewNote.isNullOrBlank()) {
              Text(
                text = workflow.reviewNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (canApprove) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onReject,
            modifier = Modifier.weight(1f).testTag("reject_workflow_${workflow.id}"),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
          ) {
            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text(stringResource(R.string.action_reject))
          }
          Button(
            onClick = onApprove,
            modifier = Modifier.weight(1f).testTag("approve_workflow_${workflow.id}"),
            colors = ButtonDefaults.buttonColors(containerColor = StatusGreen),
          ) {
            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text(stringResource(R.string.action_approve))
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateWorkflowSheet(
  activeRole: EnterpriseRole,
  modules: List<EnterpriseModule>,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (String, String, String, String, WorkflowType, EnterpriseRole?, WorkflowPriority) -> Unit,
) {
  var title by remember { mutableStateOf("") }
  var description by remember { mutableStateOf("") }
  var requestType by remember {
    mutableStateOf(
      if (activeRole == EnterpriseRole.VIEWER) WorkflowType.ACCESS_REQUEST else WorkflowType.CHANGE_REQUEST
    )
  }
  var requestedRole by remember { mutableStateOf(EnterpriseRole.OPERATOR) }
  var priority by remember { mutableStateOf(WorkflowPriority.MEDIUM) }
  var selectedModule by remember { mutableStateOf<EnterpriseModule?>(null) }

  ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text("New Workflow Request", style = MaterialTheme.typography.titleLarge)
      Text("Type", style = MaterialTheme.typography.labelLarge)
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WorkflowType.entries.forEach { t ->
          FilterChip(
            selected = requestType == t,
            onClick = { requestType = t },
            label = { Text(t.label) },
          )
        }
      }

      if (requestType == WorkflowType.ACCESS_REQUEST) {
        Text("Requested Role", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          EnterpriseRole.entries.filter { it != EnterpriseRole.VIEWER }.forEach { r ->
            FilterChip(
              selected = requestedRole == r,
              onClick = { requestedRole = r },
              label = { Text(r.name) },
            )
          }
        }
      }

      if (modules.isNotEmpty()) {
        Text("Target Module", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = selectedModule == null,
            onClick = { selectedModule = null },
            label = { Text("Global Platform") },
          )
          modules.forEach { mod ->
            FilterChip(
              selected = selectedModule?.id == mod.id,
              onClick = { selectedModule = mod },
              label = { Text(mod.name) },
            )
          }
        }
      }

      OutlinedTextField(
        value = title,
        onValueChange = { title = it },
        label = { Text("Request Title") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("workflow_title_input"),
      )
      OutlinedTextField(
        value = description,
        onValueChange = { description = it },
        label = { Text("Justification / Details") },
        minLines = 2,
        maxLines = 4,
        modifier = Modifier.fillMaxWidth(),
      )
      Text("Priority", style = MaterialTheme.typography.labelLarge)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorkflowPriority.entries.forEach { p ->
          FilterChip(
            selected = priority == p,
            onClick = { priority = p },
            label = { Text(p.label) },
          )
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
          Text(stringResource(R.string.action_cancel))
        }
        Button(
          onClick = {
            onSubmit(
              selectedModule?.id.orEmpty(),
              selectedModule?.name ?: "Identity & RBAC",
              title,
              description,
              requestType,
              if (requestType == WorkflowType.ACCESS_REQUEST) requestedRole else null,
              priority,
            )
          },
          enabled = !isBusy && title.trim().length >= 3,
          modifier = Modifier.weight(1f).testTag("submit_workflow_button"),
        ) {
          Text(stringResource(R.string.action_submit))
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewDecisionSheet(
  workflow: WorkflowItem,
  decision: WorkflowStatus,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var note by remember { mutableStateOf("") }
  ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "${decision.label} Request",
        style = MaterialTheme.typography.titleLarge,
      )
      Text(
        text = workflow.title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedTextField(
        value = note,
        onValueChange = { note = it },
        label = { Text("Reviewer Note (recorded in Audit Log)") },
        minLines = 2,
        modifier = Modifier.fillMaxWidth().testTag("review_note_input"),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
          Text(stringResource(R.string.action_cancel))
        }
        Button(
          onClick = { onConfirm(note) },
          enabled = !isBusy,
          modifier = Modifier.weight(1f).testTag("confirm_review_decision"),
          colors = ButtonDefaults.buttonColors(
            containerColor = if (decision == WorkflowStatus.APPROVED) StatusGreen else MaterialTheme.colorScheme.error,
          ),
        ) {
          Text(decision.label)
        }
      }
    }
  }
}
