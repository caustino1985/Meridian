package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.data.HousingChecklistCatalog
import com.example.core.data.HousingSituationStatus
import com.example.core.data.HousingSupportPlan
import com.example.core.data.UiState
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.MetricCard
import com.example.core.ui.StatusPill
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import java.util.Locale

private data class OfficialResource(
  val title: String,
  val subtitle: String,
  val url: String,
)

private val publicHousingResources = listOf(
  OfficialResource(
    title = "HUD-Approved Housing Counseling",
    subtitle = "Free foreclosure-prevention advisors (opens hud.gov in browser).",
    url = "https://www.hud.gov/counseling",
  ),
  OfficialResource(
    title = "CFPB Mortgage Relief Guide",
    subtitle = "Forbearance & hardship options explainer (opens consumerfinance.gov).",
    url = "https://www.consumerfinance.gov/housing/",
  ),
  OfficialResource(
    title = "211 Emergency Assistance",
    subtitle = "Local utility, housing, and community bridge resources (opens 211.org).",
    url = "https://www.211.org/",
  ),
)

@Composable
fun HousingAidScreen(
  housingPlanState: UiState<HousingSupportPlan?>,
  isBusy: Boolean,
  onSavePlan: (
    situationStatus: HousingSituationStatus,
    monthlyMortgage: Double,
    monthlyIncome: Double,
    daysUntilDue: Long,
    servicerLabel: String,
    nextActionNote: String,
    completedDocs: List<String>,
    outreachNotes: List<String>,
  ) -> Unit,
) {
  val context = LocalContext.current
  val plan = (housingPlanState as? UiState.Success)?.data ?: HousingSupportPlan()

  var status by remember(plan.situationStatus) { mutableStateOf(plan.parsedStatus) }
  var mortgageText by remember(plan.monthlyMortgage) { mutableStateOf(plan.monthlyMortgage.toInt().toString()) }
  var incomeText by remember(plan.monthlyIncome) { mutableStateOf(plan.monthlyIncome.toInt().toString()) }
  var daysText by remember(plan.daysUntilDue) { mutableStateOf(plan.daysUntilDue.toString()) }
  var servicerText by remember(plan.servicerLabel) { mutableStateOf(plan.servicerLabel) }
  var nextStepText by remember(plan.nextActionNote) { mutableStateOf(plan.nextActionNote) }
  var completedDocs by remember(plan.completedDocs) { mutableStateOf(plan.completedDocs) }
  var outreachNotes by remember(plan.outreachNotes) { mutableStateOf(plan.outreachNotes) }
  var newNoteText by remember { mutableStateOf("") }

  val mortgageVal = mortgageText.toDoubleOrNull() ?: 0.0
  val incomeVal = incomeText.toDoubleOrNull() ?: 0.0
  val daysVal = (daysText.toLongOrNull() ?: 0L).coerceIn(0L, 365L)
  val gap = (mortgageVal - incomeVal).coerceAtLeast(0.0)
  val urgencyLabel = when {
    daysVal <= 7 && gap > 0 -> "URGENT"
    daysVal <= 15 && gap > 0 -> "ATTENTION"
    else -> "STABLE"
  }
  val urgencyColors = when (urgencyLabel) {
    "URGENT" -> StatusRedContainer to StatusRed
    "ATTENTION" -> StatusAmberContainer to StatusAmber
    else -> StatusGreenContainer to StatusGreen
  }

  val persist: (List<String>, List<String>) -> Unit = { docs, notes ->
    onSavePlan(
      status,
      mortgageVal,
      incomeVal,
      daysVal,
      servicerText,
      nextStepText,
      docs,
      notes,
    )
  }

  Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Clear non-transactional & non-government disclosure banner
      item {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer,
          shape = MaterialTheme.shapes.medium,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                "SUPPORT PLANNER · NO PAYMENTS OR CLAIMS PROCESSED",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                "Private checklist to organize hardship steps while awaiting or living on disability income. Meridian is not a bank, lender, or government agency — do not enter account numbers or SSNs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
          }
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Housing Relief Planner", style = MaterialTheme.typography.headlineMedium)
            Text(
              "Foreclosure prevention checklist & outreach log",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          StatusPill(urgencyLabel, urgencyColors.first, urgencyColors.second)
        }
      }

      if (housingPlanState is UiState.Error) {
        item { ErrorBannerCard(housingPlanState.message) }
      }

      // Urgency & Gap Metrics
      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MetricCard(
            label = "EST. MONTHLY GAP",
            value = "$" + String.format(Locale.US, "%,.0f", gap),
            subtitle = "Mortgage minus income",
            icon = Icons.Outlined.Home,
            accentColor = urgencyColors.second,
            modifier = Modifier.weight(1f),
          )
          MetricCard(
            label = "DOCS READY",
            value = "${completedDocs.size}/${HousingChecklistCatalog.defaultItems.size}",
            subtitle = "$daysVal days until due",
            icon = Icons.Outlined.SupportAgent,
            accentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
          )
        }
      }

      // Situation & Budget Planner Form
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your Situation", style = MaterialTheme.typography.titleMedium)
            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              HousingSituationStatus.entries.forEach { option ->
                FilterChip(
                  selected = status == option,
                  onClick = { status = option },
                  label = { Text(option.label) },
                )
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = mortgageText,
                onValueChange = { mortgageText = it },
                label = { Text("Est. Mortgage ($)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("housing_mortgage_input"),
              )
              OutlinedTextField(
                value = incomeText,
                onValueChange = { incomeText = it },
                label = { Text("Monthly Income ($)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("housing_income_input"),
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = daysText,
                onValueChange = { daysText = it },
                label = { Text("Days Until Due") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(0.6f),
              )
              OutlinedTextField(
                value = servicerText,
                onValueChange = { servicerText = it },
                label = { Text("Servicer Name (label only)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
            OutlinedTextField(
              value = nextStepText,
              onValueChange = { nextStepText = it },
              label = { Text("Next Action Reminder") },
              minLines = 2,
              modifier = Modifier.fillMaxWidth(),
            )
            Button(
              onClick = { persist(completedDocs, outreachNotes) },
              enabled = !isBusy,
              modifier = Modifier.fillMaxWidth().testTag("save_housing_plan_button"),
            ) {
              Text("Save Private Plan")
            }
          }
        }
      }

      // Document Readiness Checklist
      item {
        Text("Foreclosure Prevention Checklist", style = MaterialTheme.typography.titleMedium)
      }
      items(HousingChecklistCatalog.defaultItems, key = { it.id }) { item ->
        val checked = completedDocs.contains(item.id)
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              val next = if (checked) completedDocs - item.id else completedDocs + item.id
              completedDocs = next
              persist(next, outreachNotes)
            }
            .testTag("checklist_${item.id}"),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, if (checked) StatusGreen.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = if (checked) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
              contentDescription = if (checked) "Completed" else "Pending",
              tint = if (checked) StatusGreen else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
              Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }

      // Outreach Log
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Support & Counselor Outreach Log", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = newNoteText,
                onValueChange = { newNoteText = it },
                label = { Text("Log call or follow-up note") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("housing_note_input"),
              )
              OutlinedButton(
                onClick = {
                  val clean = newNoteText.trim()
                  if (clean.isNotEmpty()) {
                    val next = (listOf(clean) + outreachNotes).take(20)
                    outreachNotes = next
                    newNoteText = ""
                    persist(completedDocs, next)
                  }
                },
                enabled = newNoteText.isNotBlank() && !isBusy,
                modifier = Modifier.testTag("add_housing_note_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = "Add outreach note")
              }
            }
            if (outreachNotes.isEmpty()) {
              Text(
                "Track forbearance calls, advisor contacts, and follow-up deadlines here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              outreachNotes.forEach { note ->
                Surface(
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  shape = MaterialTheme.shapes.small,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
              }
            }
          }
        }
      }

      // Public Official Resources (zero-permission ACTION_VIEW links)
      item {
        Text("Public Foreclosure-Prevention Resources", style = MaterialTheme.typography.titleMedium)
      }
      items(publicHousingResources, key = { it.url }) { resource ->
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(resource.url)))
              }
            }
            .testTag("external_resource_${resource.title.take(12).lowercase().replace(" ", "_")}"),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(resource.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
              Text(resource.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
              Icons.AutoMirrored.Outlined.OpenInNew,
              contentDescription = "Open resource in browser",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
