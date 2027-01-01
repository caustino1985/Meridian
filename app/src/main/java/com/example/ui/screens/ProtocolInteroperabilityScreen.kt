package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.data.CounterpartyManifestCatalog
import com.example.core.data.FinancialInstrument
import com.example.core.data.UiState
import com.example.core.network.Sec13fSnapshotResult
import com.example.core.protocol.ChainVerificationReport
import com.example.core.protocol.CompiledSeseMessage
import com.example.core.protocol.CusipVerificationResult
import com.example.core.protocol.DyreoAllocationSummary
import com.example.core.protocol.EnvelopeProtocol
import com.example.core.protocol.Iso20022SeseType
import com.example.core.protocol.MortarPriorityResult
import com.example.core.protocol.ParliamentContact
import com.example.core.protocol.ProtocolBlock
import com.example.core.protocol.ProtocolEnvelope
import com.example.core.protocol.QuantSuiteOutput
import com.example.core.protocol.TranslatedEnvelopeResult
import com.example.core.security.EnclaveAttestationResult
import com.example.core.security.HardwareEnclaveReport
import com.example.core.security.I2pProbeStatus
import com.example.core.security.I2pTransportPolicy
import com.example.core.security.I2pTunnelMode
import com.example.core.security.PqcDriverReport
import com.example.core.security.TransportAuditEvent
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.MetricCard
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusIndigo

@Composable
fun ProtocolInteroperabilityScreen(
  instrumentsState: UiState<List<FinancialInstrument>>,
  protocolBlocksState: UiState<List<ProtocolBlock>>,
  protocolEnvelopesState: UiState<List<ProtocolEnvelope>>,
  translatedEnvelope: TranslatedEnvelopeResult,
  customFixValidation: Pair<Boolean, String>?,
  cusipResult: CusipVerificationResult,
  cusipError: String?,
  quantSuite: QuantSuiteOutput,
  dyreoAllocation: DyreoAllocationSummary,
  mortarResult: MortarPriorityResult,
  chainReport: ChainVerificationReport?,
  parliamentContacts: List<ParliamentContact>,
  sec13fSnapshot: Sec13fSnapshotResult?,
  sec13fError: String?,
  isFetchingSec: Boolean,
  compiledSese: CompiledSeseMessage,
  seseError: String?,
  i2pPolicy: I2pTransportPolicy,
  i2pProbeStatus: I2pProbeStatus,
  enclaveReport: HardwareEnclaveReport,
  pqcReport: PqcDriverReport,
  enclaveAttestation: EnclaveAttestationResult?,
  transportEvents: List<TransportAuditEvent>,
  isProbingTransport: Boolean,
  isBusy: Boolean,
  isFetchingParliament: Boolean,
  onNavigateBack: () -> Unit,
  onTranslateWire: (
    source: EnvelopeProtocol, target: EnvelopeProtocol, symbol: String, cusipOrId: String,
    sideLabel: String, quantity: Double, price: Double, currency: String,
    venueCode: String, counterparty: String,
  ) -> Unit,
  onValidateCustomFix: (String) -> Unit,
  onSaveEnvelope: () -> Unit,
  onSealEnvelopeBlock: () -> Unit,
  onDeleteEnvelope: (String) -> Unit,
  onVerifyCusip: (String) -> Unit,
  onRunQuant: (label: String, principalUsd: Double, couponPct: Double, volPct: Double) -> Unit,
  onSealQuantBlock: () -> Unit,
  onUpdateDyreo: (corpusUsd: Double, housingPct: Double) -> Unit,
  onSealDyreoBlock: () -> Unit,
  onEvaluateMortar: (charlson: Int, age: Int, adi: Int, uninsured: Boolean, daysWaiting: Int) -> Unit,
  onVerifyChain: () -> Unit,
  onSearchParliament: (query: String, houseFilter: Int?) -> Unit,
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
  onUpdateI2pPolicy: (
    enforceI2p: Boolean,
    proxyHost: String,
    httpPort: Int,
    socksPort: Int,
    samPort: Int,
    tunnelMode: I2pTunnelMode,
    requireTls13: Boolean,
    requireNativePqcGate: Boolean,
    requireEnclaveSig: Boolean,
  ) -> Unit,
  onProbeI2p: () -> Unit,
  onRunEnclaveSelfTest: () -> Unit,
) {
  BackHandler(onBack = onNavigateBack)
  val context = LocalContext.current
  var selectedTab by remember { mutableIntStateOf(0) }

  val instruments = (instrumentsState as? UiState.Success)?.data.orEmpty()
  val blocks = (protocolBlocksState as? UiState.Success)?.data.orEmpty()
  val envelopes = (protocolEnvelopesState as? UiState.Success)?.data.orEmpty()

  val copyText: (String) -> Unit = { text ->
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("Meridian Protocol Payload", text))
  }

  val shareText: (String, String) -> Unit = { subject, body ->
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, subject)
      putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(intent, subject))
  }

  Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 860.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("protocol_back_button"),
          ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to Overview")
          }
          Column(modifier = Modifier.weight(1f)) {
            Text("Protocol Interoperability Hub", style = MaterialTheme.typography.titleLarge)
            Text(
              "FIX 4.4/5.0 · ISO 20022 · CUSIP P-1 · 31 Algos · OSI-P Vault",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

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
            Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(
              "Deterministic wire translation, CUSIP P-1, 31 algos, and ${if (i2pPolicy.enforceI2pOutsideVault) "I2P Fail-Closed" else "Direct"} TLS 1.3 + ${enclaveReport.activeBackingLevel.label} out-of-vault guard.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
      }

      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          MetricCard(
            label = "VAULT BLOCKS",
            value = blocks.size.toString(),
            subtitle = if (chainReport?.chainIntact == false) "Check chain" else "SHA-256 anchored",
            icon = Icons.Outlined.Lock,
            accentColor = StatusIndigo,
            modifier = Modifier.weight(1f),
          )
          MetricCard(
            label = "WIRE ENVELOPES",
            value = envelopes.size.toString(),
            subtitle = "31 quant algos ready",
            icon = Icons.Outlined.Hub,
            accentColor = StatusGreen,
            modifier = Modifier.weight(1f),
          )
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(
            "Wire & FIX",
            "CUSIP & 31-Algo",
            "OSI-P & DYREO",
            "13F & Parliament",
            "SEC 13F & sese.023",
            "I2P · TLS 1.3 · PQC",
          ).forEachIndexed { idx, label ->
            FilterChip(
              selected = selectedTab == idx,
              onClick = { selectedTab = idx },
              label = { Text(label) },
              modifier = Modifier.testTag("protocol_tab_$idx"),
            )
          }
        }
      }

      if (protocolBlocksState is UiState.Error) {
        item { ErrorBannerCard(protocolBlocksState.message) }
      }
      if (protocolEnvelopesState is UiState.Error) {
        item { ErrorBannerCard(protocolEnvelopesState.message) }
      }

      when (selectedTab) {
        0 -> wireProtocolTabContent(
          instruments = instruments,
          translated = translatedEnvelope,
          savedEnvelopes = envelopes,
          customFixValidation = customFixValidation,
          isBusy = isBusy,
          onTranslate = onTranslateWire,
          onValidateCustomFix = onValidateCustomFix,
          onSaveEnvelope = onSaveEnvelope,
          onSealEnvelopeBlock = onSealEnvelopeBlock,
          onDeleteEnvelope = onDeleteEnvelope,
          onCopyText = copyText,
        )

        1 -> cusipAndQuantTabContent(
          cusipResult = cusipResult,
          cusipError = cusipError,
          quantSuite = quantSuite,
          isBusy = isBusy,
          onVerifyCusip = onVerifyCusip,
          onRunQuant = onRunQuant,
          onSealQuantVault = onSealQuantBlock,
          onExportMarkdown = {
            shareText(
              "Meridian 31-Algorithm & Vault Export",
              CounterpartyManifestCatalog.exportProtocolBriefMarkdown(quantSuite, blocks),
            )
          },
        )

        2 -> osipDyreoMortarTabContent(
          dyreoAllocation = dyreoAllocation,
          mortarResult = mortarResult,
          blocks = blocks,
          chainReport = chainReport,
          isBusy = isBusy,
          onUpdateDyreo = onUpdateDyreo,
          onSealDyreoBlock = onSealDyreoBlock,
          onEvaluateMortar = onEvaluateMortar,
          onVerifyChain = onVerifyChain,
        )

        3 -> counterpartiesAndParliamentTabContent(
          parliamentContacts = parliamentContacts,
          isFetchingParliament = isFetchingParliament,
          onSearchParliament = onSearchParliament,
          onExportCsv = {
            shareText(
              "SEC 13F & Counterparty Manifest CSV",
              CounterpartyManifestCatalog.exportCounterpartiesCsv(CounterpartyManifestCatalog.sec13fCounterparties),
            )
          },
        )

        4 -> sec13fAndSeseTabContent(
          sec13fSnapshot = sec13fSnapshot,
          sec13fError = sec13fError,
          isFetchingSec = isFetchingSec,
          compiledSese = compiledSese,
          seseError = seseError,
          isBusy = isBusy,
          onFetchSec13f = onFetchSec13f,
          onSealSecDiff = onSealSecDiff,
          onCompileSese = onCompileSese,
          onSaveSeseEnvelope = onSaveSeseEnvelope,
          onSealSeseBlock = onSealSeseBlock,
          onCopyText = copyText,
        )

        else -> i2pPqcTransportTabContent(
          policy = i2pPolicy,
          probeStatus = i2pProbeStatus,
          enclaveReport = enclaveReport,
          pqcReport = pqcReport,
          attestation = enclaveAttestation,
          telemetryEvents = transportEvents,
          isProbing = isProbingTransport,
          onUpdatePolicy = onUpdateI2pPolicy,
          onProbeI2p = onProbeI2p,
          onRunEnclaveSelfTest = onRunEnclaveSelfTest,
        )
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
