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
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.core.security.EnclaveAttestationResult
import com.example.core.security.EnclaveBackingLevel
import com.example.core.security.HardwareEnclaveReport
import com.example.core.security.I2pProbeStatus
import com.example.core.security.I2pTransportPolicy
import com.example.core.security.I2pTunnelMode
import com.example.core.security.PqcDriverReport
import com.example.core.security.TransportAuditEvent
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

internal fun LazyListScope.i2pPqcTransportTabContent(
  policy: I2pTransportPolicy,
  probeStatus: I2pProbeStatus,
  enclaveReport: HardwareEnclaveReport,
  pqcReport: PqcDriverReport,
  attestation: EnclaveAttestationResult?,
  telemetryEvents: List<TransportAuditEvent>,
  isProbing: Boolean,
  onUpdatePolicy: (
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
  item {
    I2pTunnelPolicyCard(
      policy = policy,
      probeStatus = probeStatus,
      isProbing = isProbing,
      onUpdatePolicy = onUpdatePolicy,
      onProbeI2p = onProbeI2p,
    )
  }

  item {
    HardwareEnclaveAndPqcCard(
      enclaveReport = enclaveReport,
      pqcReport = pqcReport,
      attestation = attestation,
      isProbing = isProbing,
      onRunEnclaveSelfTest = onRunEnclaveSelfTest,
    )
  }

  item {
    Text(
      "Out-of-Vault Transport Telemetry (${telemetryEvents.size})",
      style = MaterialTheme.typography.titleMedium,
    )
  }

  if (telemetryEvents.isEmpty()) {
    item {
      EmptyStateCard(
        icon = Icons.Outlined.Shield,
        title = "No out-of-vault transport events logged yet",
        body = "Probe the local I2P daemon or trigger an external SEC EDGAR / UK Parliament call to inspect TLS 1.3 cipher enforcement, I2P tunnel routing, and StrongBox enclave signatures.",
      )
    }
  } else {
    items(telemetryEvents, key = { it.id }) { ev ->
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
            Text(ev.host, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            StatusPill(
              label = if (ev.allowed) ev.routeTaken else "FAIL-CLOSED BLOCKED",
              containerColor = if (ev.allowed) StatusGreenContainer else StatusRedContainer,
              contentColor = if (ev.allowed) StatusGreen else StatusRed,
            )
          }
          Text(
            "Protocol: ${ev.tlsProtocol} · Cipher: ${ev.cipherSuite} · Enclave Sig: ${ev.enclaveSigPrefix}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
          )
          Text(
            ev.details,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun I2pTunnelPolicyCard(
  policy: I2pTransportPolicy,
  probeStatus: I2pProbeStatus,
  isProbing: Boolean,
  onUpdatePolicy: (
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
) {
  var host by remember(policy.proxyHost) { mutableStateOf(policy.proxyHost) }
  var httpPort by remember(policy.httpProxyPort) { mutableStateOf(policy.httpProxyPort.toString()) }
  var socksPort by remember(policy.socksProxyPort) { mutableStateOf(policy.socksProxyPort.toString()) }
  var samPort by remember(policy.samBridgePort) { mutableStateOf(policy.samBridgePort.toString()) }

  fun pushUpdate(
    enforce: Boolean = policy.enforceI2pOutsideVault,
    mode: I2pTunnelMode = policy.tunnelMode,
    tls13: Boolean = policy.requireTls13Only,
    pqcGate: Boolean = policy.requireNativePqcGate,
    enclaveSig: Boolean = policy.requireEnclaveSigning,
  ) {
    onUpdatePolicy(
      enforce,
      host,
      httpPort.toIntOrNull() ?: 4444,
      socksPort.toIntOrNull() ?: 4447,
      samPort.toIntOrNull() ?: 7656,
      mode,
      tls13,
      pqcGate,
      enclaveSig,
    )
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text("I2P Tunnel & TLS 1.3 Guard (Outside Vault)", style = MaterialTheme.typography.titleMedium)
        }
        StatusPill(
          label = if (probeStatus.anyTunnelOnline) "I2P ONLINE" else if (policy.enforceI2pOutsideVault) "FAIL-CLOSED" else "DIRECT TLS 1.3",
          containerColor = if (probeStatus.anyTunnelOnline) StatusGreenContainer else if (policy.enforceI2pOutsideVault) StatusAmberContainer else StatusIndigoContainer,
          contentColor = if (probeStatus.anyTunnelOnline) StatusGreen else if (policy.enforceI2pOutsideVault) StatusAmber else StatusIndigo,
        )
      }

      Text(
        "All non-vault HTTP connections (SEC EDGAR, UK Parliament) use Tls13OnlySocketFactory (TLSv1.3 only) and route via the local I2P tunnel daemon (4444 HTTP / 4447 SOCKS5 / 7656 SAM v3). Vault storage (Firebase Auth/Firestore) remains isolated inside the credentialed identity boundary.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Enforce I2P-Only Outside Vault (Fail-Closed)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(
          checked = policy.enforceI2pOutsideVault,
          onCheckedChange = { pushUpdate(enforce = it) },
          modifier = Modifier.testTag("toggle_i2p_enforce_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Strict TLS 1.3 Only (Block TLS <= 1.2)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(
          checked = policy.requireTls13Only,
          onCheckedChange = { pushUpdate(tls13 = it) },
          modifier = Modifier.testTag("toggle_tls13_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Require Native OS ML-KEM PQC Gate", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(
          checked = policy.requireNativePqcGate,
          onCheckedChange = { pushUpdate(pqcGate = it) },
          modifier = Modifier.testTag("toggle_pqc_gate_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("StrongBox / Enclave Request Attestation", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(
          checked = policy.requireEnclaveSigning,
          onCheckedChange = { pushUpdate(enclaveSig = it) },
          modifier = Modifier.testTag("toggle_enclave_sig_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        I2pTunnelMode.entries.forEach { mode ->
          FilterChip(
            selected = policy.tunnelMode == mode,
            onClick = { pushUpdate(mode = mode) },
            label = { Text(mode.label) },
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = host,
          onValueChange = { host = it },
          label = { Text("I2P Host") },
          singleLine = true,
          modifier = Modifier.weight(1.2f),
        )
        OutlinedTextField(
          value = httpPort,
          onValueChange = { httpPort = it },
          label = { Text("HTTP") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(0.8f),
        )
        OutlinedTextField(
          value = socksPort,
          onValueChange = { socksPort = it },
          label = { Text("SOCKS5") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(0.8f),
        )
        OutlinedTextField(
          value = samPort,
          onValueChange = { samPort = it },
          label = { Text("SAM") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(0.8f),
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { pushUpdate() }, modifier = Modifier.testTag("apply_i2p_policy_button")) {
          Text("Apply Ports")
        }
        Button(
          onClick = {
            pushUpdate()
            onProbeI2p()
          },
          enabled = !isProbing,
          modifier = Modifier.testTag("probe_i2p_daemon_button"),
        ) {
          Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text(if (isProbing) "Probing…" else "Probe I2P SAM & Tunnels")
        }
      }

      Surface(
        color = if (probeStatus.anyTunnelOnline) StatusGreenContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text(probeStatus.summary, style = MaterialTheme.typography.bodySmall)
          Text(
            "SAM v3.1 (7656): ${if (probeStatus.samBridgeReachable) "OK" else "Offline"} (${probeStatus.samReplyBanner}) · HTTP(4444): ${probeStatus.httpTunnelReachable} · SOCKS5(4447): ${probeStatus.socksTunnelReachable}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
          )
        }
      }
    }
  }
}

@Composable
private fun HardwareEnclaveAndPqcCard(
  enclaveReport: HardwareEnclaveReport,
  pqcReport: PqcDriverReport,
  attestation: EnclaveAttestationResult?,
  isProbing: Boolean,
  onRunEnclaveSelfTest: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text("Secure Enclave / StrongBox & PQC Drivers", style = MaterialTheme.typography.titleMedium)
        }
        val hwGood = enclaveReport.activeBackingLevel == EnclaveBackingLevel.STRONGBOX_HARDWARE ||
          enclaveReport.activeBackingLevel == EnclaveBackingLevel.TRUSTED_ENVIRONMENT_TEE
        StatusPill(
          label = enclaveReport.activeBackingLevel.label,
          containerColor = if (hwGood) StatusGreenContainer else StatusAmberContainer,
          contentColor = if (hwGood) StatusGreen else StatusAmber,
        )
      }

      Text(enclaveReport.hardwareDriverSummary, style = MaterialTheme.typography.bodySmall)
      Text(
        "API ${enclaveReport.apiLevel} · StrongBox Feature=${enclaveReport.strongBoxFeaturePresent} · TEE Feature=${enclaveReport.hardwareKeystoreFeaturePresent} · KeyAlias=${enclaveReport.keyAlias}",
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        "ECDSA P-256 PubKey SHA-256: ${enclaveReport.publicKeyFingerprintSha256}",
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Text("JSSE TLS 1.3 & JCA PQC Driver Probe", style = MaterialTheme.typography.labelLarge)
      Text(
        "Profile: ${pqcReport.activeHybridProfile} · ML-KEM=${pqcReport.nativeMlKemAvailable} · ML-DSA=${pqcReport.nativeMlDsaAvailable} · X25519=${pqcReport.x25519Available}",
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = if (pqcReport.nativeMlKemAvailable) StatusGreen else StatusIndigo,
      )
      Text(pqcReport.driverAdvisory, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (pqcReport.supportedTls13Ciphers.isNotEmpty()) {
        Text(
          "TLS 1.3 Suites: ${pqcReport.supportedTls13Ciphers.joinToString(", ")}",
          style = MaterialTheme.typography.labelSmall,
          fontFamily = FontFamily.Monospace,
        )
      }

      Button(
        onClick = onRunEnclaveSelfTest,
        enabled = !isProbing,
        modifier = Modifier.testTag("run_enclave_pqc_selftest_button"),
      ) {
        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(4.dp))
        Text("Run Enclave ECDSA + HKDF Self-Test")
      }

      if (attestation != null) {
        Surface(
          color = if (attestation.signatureVerified) StatusGreenContainer else StatusRedContainer,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
              "Hardware Signature Verified=${attestation.signatureVerified} (${attestation.signatureHexPreview})",
              style = MaterialTheme.typography.labelMedium,
              color = if (attestation.signatureVerified) StatusGreen else StatusRed,
            )
            Text(
              "HKDF-SHA256 Transcript Binding: ${attestation.hkdfSessionBindingHex}",
              style = MaterialTheme.typography.labelSmall,
              fontFamily = FontFamily.Monospace,
            )
          }
        }
      }
    }
  }
}
