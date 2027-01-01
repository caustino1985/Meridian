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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.core.data.FinancialInstrument
import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.CusipVerificationResult
import com.example.core.protocol.EnvelopeProtocol
import com.example.core.protocol.ProtocolEnvelope
import com.example.core.protocol.QuantSuiteOutput
import com.example.core.protocol.TranslatedEnvelopeResult
import com.example.core.ui.EmptyStateCard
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

internal fun LazyListScope.wireProtocolTabContent(
  instruments: List<FinancialInstrument>,
  translated: TranslatedEnvelopeResult,
  savedEnvelopes: List<ProtocolEnvelope>,
  customFixValidation: Pair<Boolean, String>?,
  isBusy: Boolean,
  onTranslate: (
    source: EnvelopeProtocol, target: EnvelopeProtocol, symbol: String, cusipOrId: String,
    sideLabel: String, quantity: Double, price: Double, currency: String,
    venueCode: String, counterparty: String,
  ) -> Unit,
  onValidateCustomFix: (String) -> Unit,
  onSaveEnvelope: () -> Unit,
  onSealEnvelopeBlock: () -> Unit,
  onDeleteEnvelope: (String) -> Unit,
  onCopyText: (String) -> Unit,
) {
  item {
    WireTranslatorCard(
      instruments = instruments,
      translated = translated,
      customFixValidation = customFixValidation,
      isBusy = isBusy,
      onTranslate = onTranslate,
      onValidateCustomFix = onValidateCustomFix,
      onSaveEnvelope = onSaveEnvelope,
      onSealEnvelopeBlock = onSealEnvelopeBlock,
      onCopyText = onCopyText,
    )
  }

  item {
    Text(
      "Persisted Wire Envelopes (${savedEnvelopes.size})",
      style = MaterialTheme.typography.titleMedium,
    )
  }

  if (savedEnvelopes.isEmpty()) {
    item {
      EmptyStateCard(
        icon = Icons.Outlined.SwapHoriz,
        title = "No protocol envelopes saved yet",
        body = "Translate an instrument intent above and tap Save Envelope to persist a tamper-evident FIX, ISO 20022, or OSI-P wire frame.",
      )
    }
  } else {
    items(savedEnvelopes, key = { it.id }) { env ->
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
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                "${env.instrumentSymbol} · ${env.parsedSource.label} → ${env.parsedTarget.label}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                env.checksumStatus,
                style = MaterialTheme.typography.labelSmall,
                color = StatusGreen,
              )
            }
            IconButton(onClick = { onCopyText(env.wirePayload) }) {
              Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy envelope payload")
            }
            IconButton(onClick = { onDeleteEnvelope(env.id) }, enabled = !isBusy) {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove saved envelope")
            }
          }
          Text(
            "CID: ${env.cidDigest.take(24)}…",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            env.wirePayload.take(240) + if (env.wirePayload.length > 240) "…" else "",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
          )
        }
      }
    }
  }
}

@Composable
private fun WireTranslatorCard(
  instruments: List<FinancialInstrument>,
  translated: TranslatedEnvelopeResult,
  customFixValidation: Pair<Boolean, String>?,
  isBusy: Boolean,
  onTranslate: (
    source: EnvelopeProtocol, target: EnvelopeProtocol, symbol: String, cusipOrId: String,
    sideLabel: String, quantity: Double, price: Double, currency: String,
    venueCode: String, counterparty: String,
  ) -> Unit,
  onValidateCustomFix: (String) -> Unit,
  onSaveEnvelope: () -> Unit,
  onSealEnvelopeBlock: () -> Unit,
  onCopyText: (String) -> Unit,
) {
  var sourceProto by remember { mutableStateOf(EnvelopeProtocol.REST) }
  var targetProto by remember { mutableStateOf(EnvelopeProtocol.FIX_5_0) }
  var symbol by remember { mutableStateOf("LEU") }
  var cusip by remember { mutableStateOf("917300AA1") }
  var side by remember { mutableStateOf("BUY") }
  var qtyText by remember { mutableStateOf("1000") }
  var priceText by remember { mutableStateOf("52.40") }
  var venue by remember { mutableStateOf("XNYS") }
  var counterparty by remember { mutableStateOf("BNY Mellon DTC #0901") }
  var customFix by remember { mutableStateOf("") }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Cross-Protocol Wire Translator", style = MaterialTheme.typography.titleMedium)
      Text(
        "Convert instrument intents across FIX 4.4, FIX 5.0 (FIXT.1.1), ISO 20022 (pacs.008 XML), REST JSON, and OSI-P Merkle-DAG with exact tag 9 BodyLength & tag 10 Mod-256 CheckSum.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (instruments.isNotEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          instruments.take(5).forEach { inst ->
            FilterChip(
              selected = symbol.equals(inst.symbol, ignoreCase = true),
              onClick = {
                symbol = inst.symbol
                if (inst.identifier.isNotBlank()) cusip = inst.identifier
                venue = inst.venueCode.ifBlank { "XNYS" }
              },
              label = { Text("Load ${inst.symbol}") },
            )
          }
        }
      }

      Text("Target Wire Standard", style = MaterialTheme.typography.labelMedium)
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        EnvelopeProtocol.entries.forEach { proto ->
          FilterChip(
            selected = targetProto == proto,
            onClick = { targetProto = proto },
            label = { Text(proto.label) },
            modifier = Modifier.testTag("target_proto_${proto.name.lowercase(Locale.US)}"),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = symbol,
          onValueChange = { symbol = it },
          label = { Text("Symbol") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = cusip,
          onValueChange = { cusip = it },
          label = { Text("CUSIP / ISIN") },
          singleLine = true,
          modifier = Modifier.weight(1.3f),
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = qtyText,
          onValueChange = { qtyText = it },
          label = { Text("Quantity") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = priceText,
          onValueChange = { priceText = it },
          label = { Text("Ref Price") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = venue,
          onValueChange = { venue = it },
          label = { Text("MIC") },
          singleLine = true,
          modifier = Modifier.weight(0.8f),
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("BUY", "SELL", "SETTLE").forEach { s ->
          FilterChip(
            selected = side == s,
            onClick = { side = s },
            label = { Text(s) },
          )
        }
        Spacer(Modifier.weight(1f))
        Button(
          onClick = {
            onTranslate(
              sourceProto,
              targetProto,
              symbol,
              cusip,
              side,
              qtyText.toDoubleOrNull() ?: 100.0,
              priceText.toDoubleOrNull() ?: 50.0,
              "USD",
              venue,
              counterparty,
            )
          },
          modifier = Modifier.testTag("translate_protocol_button"),
        ) {
          Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Translate")
        }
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
            StatusPill(
              label = translated.targetProtocol.label,
              containerColor = StatusIndigoContainer,
              contentColor = StatusIndigo,
            )
            StatusPill(
              label = if (translated.checksumValid) "VERIFIED" else "CHECK ERROR",
              containerColor = if (translated.checksumValid) StatusGreenContainer else StatusRedContainer,
              contentColor = if (translated.checksumValid) StatusGreen else StatusRed,
            )
          }
          Text(translated.checksumSummary, style = MaterialTheme.typography.labelSmall, color = StatusGreen)
          Text(
            translated.formattedPayload,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
          )
          Text(
            "OSI-P CID: ${translated.cidDigest}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onCopyText(translated.formattedPayload) }) {
              Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.size(4.dp))
              Text("Copy")
            }
            OutlinedButton(onClick = onSaveEnvelope, enabled = !isBusy, modifier = Modifier.testTag("save_envelope_button")) {
              Text("Save Envelope")
            }
            Button(onClick = onSealEnvelopeBlock, enabled = !isBusy, modifier = Modifier.testTag("seal_wire_block_button")) {
              Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.size(4.dp))
              Text("Seal Block")
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Text("Inbound FIX Frame Inspector (Tag 9 / Tag 10)", style = MaterialTheme.typography.labelMedium)
      OutlinedTextField(
        value = customFix,
        onValueChange = { customFix = it },
        label = { Text("Paste pipe-delimited FIX 4.4 / 5.0 message") },
        singleLine = false,
        maxLines = 3,
        modifier = Modifier.fillMaxWidth().testTag("custom_fix_input"),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
          onClick = {
            customFix = translated.formattedPayload
            onValidateCustomFix(translated.formattedPayload)
          },
        ) {
          Text("Load Generated")
        }
        Button(
          onClick = { onValidateCustomFix(customFix) },
          enabled = customFix.isNotBlank(),
          modifier = Modifier.testTag("validate_fix_button"),
        ) {
          Icon(Icons.Outlined.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Verify CheckSum")
        }
      }
      customFixValidation?.let { (ok, msg) ->
        Text(
          msg,
          style = MaterialTheme.typography.labelSmall,
          color = if (ok) StatusGreen else StatusRed,
        )
      }
    }
  }
}

internal fun LazyListScope.cusipAndQuantTabContent(
  cusipResult: CusipVerificationResult,
  cusipError: String?,
  quantSuite: QuantSuiteOutput,
  isBusy: Boolean,
  onVerifyCusip: (String) -> Unit,
  onRunQuant: (label: String, principalUsd: Double, couponPct: Double, volPct: Double) -> Unit,
  onSealQuantVault: () -> Unit,
  onExportMarkdown: () -> Unit,
) {
  item {
    CusipNormalizerCard(
      cusipResult = cusipResult,
      cusipError = cusipError,
      onVerifyCusip = onVerifyCusip,
    )
  }

  item {
    Text("1999 USEC Prospectus -> Centrus (LEU) Crosswalk", style = MaterialTheme.typography.titleMedium)
  }

  items(CusipAndQuantEngine.prospectusCrosswalk, key = { it.recordId }) { row ->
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
            Text(row.seriesTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
              "CUSIP ${row.cusip9} · Due ${row.maturityDate} · ${row.bankruptcyCase}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          StatusPill(
            label = "REC ${row.recordedCheck} / MOD-10 ${row.algoCheck}",
            containerColor = StatusAmberContainer,
            contentColor = StatusAmber,
          )
        }
        Text(
          "Principal ${CusipAndQuantEngine.fmtUsd(row.principalUsd)} @ ${row.couponRatePct}% -> ${CusipAndQuantEngine.fmtNum(row.convertedShares.toDouble(), 0)} ${row.successorTicker} shares (Ratio ${row.exchangeRatio})",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          "Trustee: ${row.trusteeSuccessor} · Agent: ${row.transferAgent} · 13F: ${row.form13fFileNumber}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = {
          onVerifyCusip(row.cusip9)
          onRunQuant(row.recordId, row.principalUsd, row.couponRatePct, 24.0)
        }) {
          Text("Load Series into P-1 & 31-Algo Engine")
        }
      }
    }
  }

  item {
    QuantRunnerHeaderCard(
      quantSuite = quantSuite,
      isBusy = isBusy,
      onRunQuant = onRunQuant,
      onSealQuantVault = onSealQuantVault,
      onExportMarkdown = onExportMarkdown,
    )
  }

  items(quantSuite.results, key = { it.id }) { algo ->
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
          Text(
            "${algo.id} · ${algo.name}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            "${algo.module} · ${algo.formula}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            algo.formattedValue,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontFamily = FontFamily.Monospace,
          )
          Text(algo.status, style = MaterialTheme.typography.labelSmall, color = StatusGreen)
        }
      }
    }
  }
}

@Composable
private fun CusipNormalizerCard(
  cusipResult: CusipVerificationResult,
  cusipError: String?,
  onVerifyCusip: (String) -> Unit,
) {
  var cusipInput by remember { mutableStateOf(cusipResult.normalizedInput) }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Algorithm P-1 · CUSIP Mod-10 Normalizer", style = MaterialTheme.typography.titleMedium)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = cusipInput,
          onValueChange = { cusipInput = it },
          label = { Text("8 or 9-char CUSIP") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("cusip_input_field"),
        )
        Button(
          onClick = { onVerifyCusip(cusipInput) },
          modifier = Modifier.testTag("verify_cusip_button"),
        ) {
          Text("Verify")
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("917300AA1", "917300AB9", "037833100").forEach { preset ->
          FilterChip(
            selected = cusipResult.normalizedInput == preset,
            onClick = {
              cusipInput = preset
              onVerifyCusip(preset)
            },
            label = { Text(preset) },
          )
        }
      }
      if (cusipError != null) {
        Text(cusipError, style = MaterialTheme.typography.bodySmall, color = StatusRed)
      } else {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                "Canonical: ${cusipResult.canonicalCusip9}",
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
              )
              StatusPill(
                label = if (cusipResult.matchesRecorded) "EXACT MATCH" else "RECONCILED (${cusipResult.recordedCheckDigit} -> ${cusipResult.calculatedCheckDigit})",
                containerColor = if (cusipResult.matchesRecorded) StatusGreenContainer else StatusAmberContainer,
                contentColor = if (cusipResult.matchesRecorded) StatusGreen else StatusAmber,
              )
            }
            Text(
              "Base8: ${cusipResult.base8} · Weighted Digit Sum: ${cusipResult.totalWeightedDigitSum} · Mod-10 Remainder: ${cusipResult.totalWeightedDigitSum % 10} · Calc Check: ${cusipResult.calculatedCheckDigit}",
              style = MaterialTheme.typography.bodySmall,
            )
            val derivedIsin = remember(cusipResult.canonicalCusip9) {
              runCatching {
                com.example.core.protocol.Form13fAndSeseEngine.cusipToIsin(cusipResult.canonicalCusip9)
              }.getOrNull()
            }
            if (derivedIsin != null) {
              Text(
                "Derived US ISIN (Canonical): $derivedIsin",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = StatusGreen,
              )
            }
            Text(
              cusipResult.steps.joinToString(" | ") { "${it.character}(${it.baseValue}×${it.weight}=${it.product}->${it.digitSum})" },
              style = MaterialTheme.typography.labelSmall,
              fontFamily = FontFamily.Monospace,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun QuantRunnerHeaderCard(
  quantSuite: QuantSuiteOutput,
  isBusy: Boolean,
  onRunQuant: (label: String, principalUsd: Double, couponPct: Double, volPct: Double) -> Unit,
  onSealQuantVault: () -> Unit,
  onExportMarkdown: () -> Unit,
) {
  var notionalText by remember { mutableStateOf(quantSuite.notionalUsd.toLong().toString()) }
  var couponText by remember { mutableStateOf(quantSuite.couponPct.toString()) }
  var volText by remember { mutableStateOf(quantSuite.annualizedVolPct.toString()) }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text("31-Algorithm Suite (Modules I–X)", style = MaterialTheme.typography.titleMedium)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = notionalText,
          onValueChange = { notionalText = it },
          label = { Text("Par USD") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1.3f),
        )
        OutlinedTextField(
          value = couponText,
          onValueChange = { couponText = it },
          label = { Text("Coupon %") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(0.9f),
        )
        OutlinedTextField(
          value = volText,
          onValueChange = { volText = it },
          label = { Text("Vol %") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(0.8f),
        )
      }
      Text(
        "SHA-256 Suite Digest: ${quantSuite.suiteDigestSha256}",
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.primary,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = {
            onRunQuant(
              quantSuite.instrumentLabel,
              notionalText.toDoubleOrNull() ?: 350_000_000.0,
              couponText.toDoubleOrNull() ?: 6.625,
              volText.toDoubleOrNull() ?: 24.0,
            )
          },
          modifier = Modifier.testTag("run_31_algos_button"),
        ) {
          Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Execute All 31")
        }
        OutlinedButton(onClick = onSealQuantVault, enabled = !isBusy, modifier = Modifier.testTag("seal_quant_vault_button")) {
          Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Seal")
        }
        OutlinedButton(onClick = onExportMarkdown) {
          Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Export")
        }
      }
    }
  }
}
