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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SwapHoriz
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.network.Sec13fSnapshotResult
import com.example.core.network.SecEdgarClient
import com.example.core.protocol.CompiledSeseMessage
import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.Form13fAndSeseEngine
import com.example.core.protocol.Iso20022SeseType
import com.example.core.protocol.PositionDeltaType
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.StatusPill
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusIndigo
import com.example.ui.theme.StatusIndigoContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import java.util.Locale

internal fun LazyListScope.sec13fAndSeseTabContent(
  sec13fSnapshot: Sec13fSnapshotResult?,
  sec13fError: String?,
  isFetchingSec: Boolean,
  compiledSese: CompiledSeseMessage,
  seseError: String?,
  isBusy: Boolean,
  onFetchSec13f: (String) -> Unit,
  onSealSecDiff: () -> Unit,
  onCompileSese: (
    type: Iso20022SeseType,
    messageId: String,
    cusip9: String,
    quantity: Long,
    deliveringBic: String,
    receivingBic: String,
    settlementDateIso: String,
    statusCode: String,
  ) -> Unit,
  onSaveSeseEnvelope: () -> Unit,
  onSealSeseBlock: () -> Unit,
  onCopyText: (String) -> Unit,
) {
  item {
    SecEdgarLookupCard(
      sec13fSnapshot = sec13fSnapshot,
      sec13fError = sec13fError,
      isFetchingSec = isFetchingSec,
      isBusy = isBusy,
      onFetchSec13f = onFetchSec13f,
      onSealSecDiff = onSealSecDiff,
    )
  }

  if (sec13fSnapshot != null) {
    val diff = sec13fSnapshot.diffResult
    if (diff != null) {
      item {
        Sec13fDiffSummaryCard(diff = diff)
      }
      val highlights = (diff.newPositions.take(4) + diff.exitedPositions.take(4) + diff.changedPositions.take(6))
      if (highlights.isNotEmpty()) {
        items(highlights, key = { "delta_${it.cusip9}_${it.titleOfClass}_${it.deltaType.name}" }) { delta ->
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(delta.issuer, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                  "CUSIP ${delta.cusip9} · ${delta.titleOfClass}",
                  style = MaterialTheme.typography.labelSmall,
                  fontFamily = FontFamily.Monospace,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  "Shares: ${CusipAndQuantEngine.fmtNum(delta.priorShares.toDouble(), 0)} -> ${CusipAndQuantEngine.fmtNum(delta.currentShares.toDouble(), 0)} (${if (delta.shareDelta >= 0) "+" else ""}${CusipAndQuantEngine.fmtNum(delta.shareDelta.toDouble(), 0)})",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
              val (bg, fg) = when (delta.deltaType) {
                PositionDeltaType.NEW, PositionDeltaType.INCREASED -> StatusGreenContainer to StatusGreen
                PositionDeltaType.EXIT, PositionDeltaType.DECREASED -> StatusRedContainer to StatusRed
                PositionDeltaType.UNCHANGED -> StatusIndigoContainer to StatusIndigo
              }
              StatusPill(delta.deltaType.label, bg, fg)
            }
          }
        }
      }
    }

    if (sec13fSnapshot.currentHoldings.isNotEmpty()) {
      item {
        Text(
          "Parsed 13F Information Table (${sec13fSnapshot.currentHoldings.size} holdings · showing top 20)",
          style = MaterialTheme.typography.titleMedium,
        )
      }
      items(
        sec13fSnapshot.currentHoldings.sortedByDescending { it.valueUsdThousands }.take(20),
        key = { "h_${it.cusip9}_${it.titleOfClass}_${it.putCall}_${it.sharesOrPrincipal}" },
      ) { h ->
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(h.nameOfIssuer, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
              StatusPill(
                label = if (h.cusipValid) "CUSIP-9 OK" else "CHECK CUSIP",
                containerColor = if (h.cusipValid) StatusGreenContainer else StatusAmberContainer,
                contentColor = if (h.cusipValid) StatusGreen else StatusAmber,
              )
            }
            Text(
              "CUSIP ${h.cusip9}${h.derivedUsIsin?.let { " · ISIN $it" }.orEmpty()} · ${h.titleOfClass}",
              style = MaterialTheme.typography.labelSmall,
              fontFamily = FontFamily.Monospace,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              "Value: $${CusipAndQuantEngine.fmtNum(h.valueUsdThousands.toDouble(), 0)}k · Qty: ${CusipAndQuantEngine.fmtNum(h.sharesOrPrincipal.toDouble(), 0)} ${h.sharesType}${if (h.putCall.isNotBlank()) " · ${h.putCall}" else ""}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  } else {
    item {
      EmptyStateCard(
        icon = Icons.Outlined.AccountBalance,
        title = "Tokenless SEC EDGAR 13F Gateway Ready",
        body = "Enter a 10-digit SEC CIK (such as Berkshire Hathaway 0001067983 or BlackRock 0001364742) to fetch live Form 13F-HR submissions, parse holdings XML, derive US ISINs, and run Q-o-Q diffing.",
      )
    }
  }

  item {
    Iso20022SeseCompilerCard(
      compiledSese = compiledSese,
      seseError = seseError,
      isBusy = isBusy,
      onCompileSese = onCompileSese,
      onSaveSeseEnvelope = onSaveSeseEnvelope,
      onSealSeseBlock = onSealSeseBlock,
      onCopyText = onCopyText,
    )
  }

  item {
    Text(
      "Protocol Readiness & Compliance Boundary",
      style = MaterialTheme.typography.titleMedium,
    )
  }

  items(Form13fAndSeseEngine.adapterReadinessMatrix, key = { it.id }) { adapter ->
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.medium,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(adapter.railName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
          StatusPill(
            label = adapter.statusLabel,
            containerColor = if (adapter.isLiveTokenless) StatusGreenContainer else StatusAmberContainer,
            contentColor = if (adapter.isLiveTokenless) StatusGreen else StatusAmber,
          )
        }
        Text("Prerequisites: ${adapter.requiredCredentials}", style = MaterialTheme.typography.bodySmall)
        Text(
          adapter.complianceBoundary,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun SecEdgarLookupCard(
  sec13fSnapshot: Sec13fSnapshotResult?,
  sec13fError: String?,
  isFetchingSec: Boolean,
  isBusy: Boolean,
  onFetchSec13f: (String) -> Unit,
  onSealSecDiff: () -> Unit,
) {
  var cikInput by remember { mutableStateOf("0001067983") }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AccountBalance, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text("Tokenless SEC EDGAR 13F Client", style = MaterialTheme.typography.titleMedium)
      }
      Text(
        "Live data.sec.gov JSON + Archives XML parser · Declared User-Agent (${SecEdgarClient.DEFAULT_USER_AGENT}) · <= 8.3 req/s throttle (120 ms pacing).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = cikInput,
          onValueChange = { cikInput = it },
          label = { Text("SEC CIK (e.g., 0001067983)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("sec_cik_input"),
        )
        Button(
          onClick = { onFetchSec13f(cikInput) },
          enabled = !isFetchingSec,
          modifier = Modifier.testTag("fetch_sec_13f_button"),
        ) {
          Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text(if (isFetchingSec) "Sync…" else "Fetch 13F")
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(
          "0001067983" to "Berkshire (1067983)",
          "0001364742" to "BlackRock (1364742)",
          "0000102909" to "Vanguard (102909)",
        ).forEach { (cik, label) ->
          FilterChip(
            selected = cikInput.trimStart('0') == cik.trimStart('0'),
            onClick = {
              cikInput = cik
              onFetchSec13f(cik)
            },
            label = { Text(label) },
          )
        }
      }
      if (sec13fError != null) {
        ErrorBannerCard(sec13fError)
      }
      if (sec13fSnapshot != null) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              "${sec13fSnapshot.summary.entityName} (CIK ${sec13fSnapshot.summary.cik10})",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              "Latest: ${sec13fSnapshot.latestFiling?.filingDate ?: "None"} (${sec13fSnapshot.latestFiling?.accessionNumber ?: "N/A"}) · Prior: ${sec13fSnapshot.priorFiling?.filingDate ?: "None"}",
              style = MaterialTheme.typography.labelSmall,
            )
            if (sec13fSnapshot.diffResult != null) {
              OutlinedButton(
                onClick = onSealSecDiff,
                enabled = !isBusy,
                modifier = Modifier.testTag("seal_13f_diff_button"),
              ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Seal Q-o-Q Diff Digest to Vault")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Sec13fDiffSummaryCard(diff: com.example.core.protocol.Form13fDiffResult) {
  Surface(
    color = StatusIndigoContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        "Q-o-Q 13F Reconciliation (${diff.priorFilingDate} -> ${diff.currentFilingDate})",
        style = MaterialTheme.typography.labelLarge,
        color = StatusIndigo,
        fontWeight = FontWeight.Bold,
      )
      Text(
        "New: ${diff.newPositions.size} · Exited: ${diff.exitedPositions.size} · Adjusted: ${diff.changedPositions.size} · Unchanged: ${diff.unchangedCount}",
        style = MaterialTheme.typography.bodySmall,
      )
      Text(
        "Diff SHA-256: ${diff.diffDigestSha256}",
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
      )
    }
  }
}

@Composable
private fun Iso20022SeseCompilerCard(
  compiledSese: CompiledSeseMessage,
  seseError: String?,
  isBusy: Boolean,
  onCompileSese: (
    type: Iso20022SeseType,
    messageId: String,
    cusip9: String,
    quantity: Long,
    deliveringBic: String,
    receivingBic: String,
    settlementDateIso: String,
    statusCode: String,
  ) -> Unit,
  onSaveSeseEnvelope: () -> Unit,
  onSealSeseBlock: () -> Unit,
  onCopyText: (String) -> Unit,
) {
  var seseType by remember { mutableStateOf(Iso20022SeseType.SESE_023_RECE) }
  var msgId by remember { mutableStateOf("MRD-AAPL-SESE023") }
  var cusip9 by remember { mutableStateOf("037833100") }
  var qty by remember { mutableStateOf("1000") }
  var delivBic by remember { mutableStateOf("BKTRUS33XXX") }
  var recvBic by remember { mutableStateOf("DTCYUS33XXX") }
  var settleDate by remember { mutableStateOf("2027-01-05") }
  var statusCode by remember { mutableStateOf("SETT") }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text("ISO 20022 sese.023 & sese.025 Compiler", style = MaterialTheme.typography.titleMedium)
      }
      Text(
        "CUSIP-9 Mod-10 & US ISIN Luhn-gated settlement instruction (sese.023.001.11) and confirmation (sese.025.001.10) XML builder.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Iso20022SeseType.entries.forEach { t ->
          FilterChip(
            selected = seseType == t,
            onClick = { seseType = t },
            label = { Text(t.label) },
            modifier = Modifier.testTag("sese_type_${t.name.lowercase(Locale.US)}"),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = cusip9,
          onValueChange = { cusip9 = it },
          label = { Text("Valid CUSIP-9") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("sese_cusip_input"),
        )
        OutlinedTextField(
          value = qty,
          onValueChange = { qty = it },
          label = { Text("Unit Qty") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(0.9f),
        )
        OutlinedTextField(
          value = settleDate,
          onValueChange = { settleDate = it },
          label = { Text("Settle Date") },
          singleLine = true,
          modifier = Modifier.weight(1.1f),
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = delivBic,
          onValueChange = { delivBic = it },
          label = { Text("Deliver BIC") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = recvBic,
          onValueChange = { recvBic = it },
          label = { Text("Receive BIC") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = msgId,
          onValueChange = { msgId = it },
          label = { Text("TxId") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        if (seseType == Iso20022SeseType.SESE_025_CONF) {
          listOf("SETT", "PEND").forEach { st ->
            FilterChip(
              selected = statusCode == st,
              onClick = { statusCode = st },
              label = { Text(st) },
            )
          }
        }
        Button(
          onClick = {
            onCompileSese(
              seseType,
              msgId,
              cusip9,
              qty.toLongOrNull() ?: 1000L,
              delivBic,
              recvBic,
              settleDate,
              statusCode,
            )
          },
          modifier = Modifier.testTag("compile_sese_button"),
        ) {
          Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Compile")
        }
      }

      if (seseError != null) {
        ErrorBannerCard(seseError)
      }

      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            StatusPill(compiledSese.messageType.code, StatusIndigoContainer, StatusIndigo)
            StatusPill("ISIN ${compiledSese.derivedIsin}", StatusGreenContainer, StatusGreen)
          }
          Text(compiledSese.schemaNote, style = MaterialTheme.typography.labelSmall, color = StatusGreen)
          Text(
            compiledSese.xmlPayload,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onCopyText(compiledSese.xmlPayload) }) {
              Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.size(4.dp))
              Text("Copy")
            }
            OutlinedButton(onClick = onSaveSeseEnvelope, enabled = !isBusy, modifier = Modifier.testTag("save_sese_envelope_button")) {
              Text("Save Envelope")
            }
            Button(onClick = onSealSeseBlock, enabled = !isBusy, modifier = Modifier.testTag("seal_sese_block_button")) {
              Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.size(4.dp))
              Text("Seal Block")
            }
          }
        }
      }
    }
  }
}
