package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.AutoTradeAction
import com.example.core.data.ScienceAssimilationRecord
import com.example.core.data.SignalBias
import com.example.core.data.VaultAutoAccount
import com.example.core.data.VaultRiskGuard
import com.example.core.data.VaultRiskTier
import com.example.core.data.VaultTrancheCode
import com.example.core.network.LiteratureSource
import com.example.core.network.ScienceArticle
import com.example.core.ui.StatusPill
import com.example.ui.AutonomousRunStatus
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusIndigo
import com.example.ui.theme.StatusIndigoContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import java.util.Locale

@Composable
fun AutonomousPipelineBanner(
  status: AutonomousRunStatus,
  onToggleContinuous: (Boolean) -> Unit,
  onRunCycleNow: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.primaryContainer,
    shape = MaterialTheme.shapes.large,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Outlined.AutoAwesome,
            contentDescription = "Autonomous Gemini AI orchestration",
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text(
              "HANDS-FREE NIH PUBMED + arXiv -> GEMINI -> .ACCT ENGINE",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
            Text(
              "Stage: ${status.currentStage} · Cycles: ${status.completedCycles}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text("Auto-Loop", style = MaterialTheme.typography.labelSmall)
          Switch(
            checked = status.continuousLoopActive,
            onCheckedChange = onToggleContinuous,
            modifier = Modifier.testTag("continuous_auto_loop_switch"),
          )
        }
      }
      Text(
        status.lastCycleSummary,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
          onClick = onRunCycleNow,
          enabled = !status.isRunning,
          modifier = Modifier.testTag("run_autonomous_cycle_button"),
        ) {
          if (status.isRunning) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.size(8.dp))
            Text("Running Autonomous Pipeline…")
          } else {
            Icon(Icons.Outlined.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
            Text("Run Full Autonomous Cycle")
          }
        }
      }
    }
  }
}

@Composable
fun VaultAutoAccountCard(
  account: VaultAutoAccount,
  isBusy: Boolean,
  onToggleEnabled: (Boolean) -> Unit,
  onEvaluateWithGemini: () -> Unit,
  onStageTicket: () -> Unit,
  onDelete: () -> Unit,
) {
  val action = account.parsedAction
  val actionColors = when (action) {
    AutoTradeAction.BUY, AutoTradeAction.REBALANCE -> StatusGreenContainer to StatusGreen
    AutoTradeAction.HEDGE -> StatusIndigoContainer to StatusIndigo
    AutoTradeAction.SELL -> StatusRedContainer to StatusRed
    AutoTradeAction.HOLD, AutoTradeAction.NONE -> StatusAmberContainer to StatusAmber
  }
  val riskCheck = remember(account) {
    VaultRiskGuard.validateProposalRisk(
      account = account,
      action = action,
      quantity = account.lastProposalQty,
      referencePrice = account.lastProposalPrice,
    )
  }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("vault_acct_card_${account.accountCode}"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            account.accountCode,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            account.vaultLabel,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Switch(
          checked = account.autoTradeEnabled,
          onCheckedChange = onToggleEnabled,
          enabled = !isBusy,
          modifier = Modifier.testTag("toggle_acct_${account.accountCode}"),
        )
      }

      Text(
        "Cap: $${String.format(Locale.US, "%,.0f", account.baseCapitalUsd)} · Order Max $${String.format(Locale.US, "%,.0f", account.maxOrderNotionalUsd)} · ${account.parsedRiskTier.label} · Stop -${account.stopDrawdownPct}%",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        "Focus: ${account.scienceFocus}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (action != AutoTradeAction.NONE) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (action == AutoTradeAction.HOLD) {
              "Latest AI Decision: HOLD ${account.lastProposalSymbol}"
            } else {
              "Proposal: ${action.label} ${String.format(Locale.US, "%.2f", account.lastProposalQty)} ${account.lastProposalSymbol} @ $${String.format(Locale.US, "%.2f", account.lastProposalPrice)}"
            },
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
          )
          StatusPill(action.label.uppercase(Locale.US), actionColors.first, actionColors.second)
        }
        if (account.lastScienceCitation.isNotBlank()) {
          Text(
            "Science Grounding: ${account.lastScienceCitation}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        if (account.lastProposalRationale.isNotBlank()) {
          Text(
            account.lastProposalRationale,
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Text(
          riskCheck.message + if (account.lastModelUsed.isNotBlank()) " · Model: ${account.lastModelUsed}" else "",
          style = MaterialTheme.typography.labelSmall,
          color = if (riskCheck.passed) StatusGreen else StatusRed,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = onEvaluateWithGemini,
          enabled = !isBusy,
          modifier = Modifier.testTag("eval_acct_${account.accountCode}"),
        ) {
          Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("AI Evaluate")
        }
        if (action != AutoTradeAction.NONE && action != AutoTradeAction.HOLD && riskCheck.passed) {
          OutlinedButton(
            onClick = onStageTicket,
            enabled = !isBusy,
            modifier = Modifier.testTag("stage_acct_${account.accountCode}"),
          ) {
            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text("Stage Ticket")
          }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onDelete, enabled = !isBusy) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete .acct policy")
        }
      }
    }
  }
}

@Composable
fun ScienceArticleSearchResultCard(
  article: ScienceArticle,
  isBusy: Boolean,
  onAssimilate: () -> Unit,
) {
  val sourceColors = if (article.source == LiteratureSource.NIH_PUBMED) {
    StatusGreenContainer to StatusGreen
  } else {
    StatusIndigoContainer to StatusIndigo
  }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("lit_article_${article.identifier}"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            article.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            "${article.identifier} · ${article.authorsSummary} · ${article.venueOrCategory} ${article.publishedDate}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(article.source.label.uppercase(Locale.US), sourceColors.first, sourceColors.second)
      }
      Text(
        article.abstractText,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          article.canonicalUrl,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Button(
          onClick = onAssimilate,
          enabled = !isBusy,
          modifier = Modifier.testTag("assimilate_btn_${article.identifier}"),
        ) {
          Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Assimilate")
        }
      }
    }
  }
}

@Composable
fun ScienceAssimilationCard(
  record: ScienceAssimilationRecord,
  isBusy: Boolean,
  onDelete: () -> Unit,
) {
  val biasColors = when (record.parsedBias) {
    SignalBias.BULLISH -> StatusGreenContainer to StatusGreen
    SignalBias.HEDGED -> StatusIndigoContainer to StatusIndigo
    SignalBias.DEFENSIVE -> StatusRedContainer to StatusRed
    SignalBias.NEUTRAL -> StatusAmberContainer to StatusAmber
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(record.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          Text(
            "${record.parsedDomain.label} · Target: ${record.recommendedVaultAcct} · Confidence ${record.confidenceScore}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        StatusPill(record.parsedBias.label.uppercase(Locale.US), biasColors.first, biasColors.second)
      }
      Text(record.assimilatedSummary, style = MaterialTheme.typography.bodySmall)
      record.keyFindings.take(4).forEach { finding ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
          Icon(Icons.Outlined.Verified, contentDescription = null, tint = StatusGreen, modifier = Modifier.size(14.dp))
          Text(finding, style = MaterialTheme.typography.labelSmall)
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          "Symbols: ${record.mappedSymbols.joinToString(", ").ifBlank { "GENERAL" }} · ${record.modelUsed}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDelete, enabled = !isBusy) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete science brief")
        }
      }
    }
  }
}

@Composable
fun CreateVaultAccountDialog(
  onDismiss: () -> Unit,
  onCreate: (
    accountCode: String,
    vaultLabel: String,
    trancheCode: VaultTrancheCode,
    baseCapitalUsd: Double,
    riskTier: VaultRiskTier,
    maxOrderNotionalUsd: Double,
    stopDrawdownPct: Double,
    scienceFocus: String,
  ) -> Unit,
) {
  var accountCode by remember { mutableStateOf("alpha-science.acct") }
  var vaultLabel by remember { mutableStateOf("NIH/arXiv Quantitative Strategy") }
  var selectedTranche by remember { mutableStateOf(VaultTrancheCode.CUSTOM) }
  var baseCapitalText by remember { mutableStateOf("200000") }
  var maxOrderText by remember { mutableStateOf("25000") }
  var stopDdText by remember { mutableStateOf("6.0") }
  var selectedRisk by remember { mutableStateOf(VaultRiskTier.BALANCED) }
  var scienceFocus by remember { mutableStateOf("NIH PubMed oncology & arXiv quant regimes") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Create Per-Vault .acct Policy") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = accountCode,
          onValueChange = { accountCode = it },
          label = { Text("Account Code (ends in .acct)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("create_acct_code_input"),
        )
        OutlinedTextField(
          value = vaultLabel,
          onValueChange = { vaultLabel = it },
          label = { Text("Vault Label") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          VaultRiskTier.entries.forEach { tier ->
            FilterChip(
              selected = selectedRisk == tier,
              onClick = { selectedRisk = tier },
              label = { Text(tier.label) },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = baseCapitalText,
            onValueChange = { baseCapitalText = it },
            label = { Text("Capital USD") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = maxOrderText,
            onValueChange = { maxOrderText = it },
            label = { Text("Max Order USD") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = stopDdText,
            onValueChange = { stopDdText = it },
            label = { Text("Stop DD %") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = scienceFocus,
            onValueChange = { scienceFocus = it },
            label = { Text("Science Focus") },
            singleLine = true,
            modifier = Modifier.weight(1.4f),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cap = baseCapitalText.toDoubleOrNull()?.coerceAtLeast(100.0) ?: 100_000.0
          val maxOrd = maxOrderText.toDoubleOrNull()?.coerceAtLeast(50.0) ?: 10_000.0
          val stop = stopDdText.toDoubleOrNull()?.coerceIn(1.0, 50.0) ?: 5.0
          onCreate(
            accountCode,
            vaultLabel,
            selectedTranche,
            cap,
            selectedRisk,
            maxOrd,
            stop,
            scienceFocus,
          )
        },
        modifier = Modifier.testTag("confirm_create_acct_button"),
      ) {
        Text("Create .acct")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
