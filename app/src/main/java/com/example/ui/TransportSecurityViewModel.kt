package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.AuditAction
import com.example.core.data.AuditSeverity
import com.example.core.data.EnterpriseRepository
import com.example.core.security.EnclaveAndPqcProvider
import com.example.core.security.EnclaveAttestationResult
import com.example.core.security.HardwareEnclaveReport
import com.example.core.security.I2pProbeStatus
import com.example.core.security.I2pTransportManager
import com.example.core.security.I2pTransportPolicy
import com.example.core.security.I2pTunnelMode
import com.example.core.security.PqcDriverReport
import com.example.core.security.TransportAuditEvent
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TransportSecurityViewModel(
  application: Application,
  private val auditRepository: EnterpriseRepository,
) : AndroidViewModel(application) {

  init {
    I2pTransportManager.initContext(application)
  }

  val policy: StateFlow<I2pTransportPolicy> = I2pTransportManager.policy
  val probeStatus: StateFlow<I2pProbeStatus> = I2pTransportManager.probeStatus
  val telemetryEvents: StateFlow<List<TransportAuditEvent>> = I2pTransportManager.telemetryEvents

  private val _enclaveReport = MutableStateFlow(EnclaveAndPqcProvider.inspectHardwareEnclave(application))
  val enclaveReport: StateFlow<HardwareEnclaveReport> = _enclaveReport.asStateFlow()

  private val _pqcReport = MutableStateFlow(EnclaveAndPqcProvider.inspectPqcAndTlsDrivers())
  val pqcReport: StateFlow<PqcDriverReport> = _pqcReport.asStateFlow()

  private val _attestation = MutableStateFlow<EnclaveAttestationResult?>(null)
  val attestation: StateFlow<EnclaveAttestationResult?> = _attestation.asStateFlow()

  private val _isProbing = MutableStateFlow(false)
  val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

  private val _transportFeedback = MutableStateFlow<String?>(null)
  val transportFeedback: StateFlow<String?> = _transportFeedback.asStateFlow()

  fun clearFeedback() {
    _transportFeedback.value = null
  }

  fun updatePolicy(
    enforceI2p: Boolean,
    proxyHost: String,
    httpPort: Int,
    socksPort: Int,
    samPort: Int,
    tunnelMode: I2pTunnelMode,
    requireTls13: Boolean,
    requireNativePqcGate: Boolean,
    requireEnclaveSig: Boolean,
  ) {
    I2pTransportManager.updatePolicy(
      I2pTransportPolicy(
        enforceI2pOutsideVault = enforceI2p,
        proxyHost = proxyHost,
        httpProxyPort = httpPort,
        socksProxyPort = socksPort,
        samBridgePort = samPort,
        tunnelMode = tunnelMode,
        requireTls13Only = requireTls13,
        requireNativePqcGate = requireNativePqcGate,
        requireEnclaveSigning = requireEnclaveSig,
      )
    )
    _transportFeedback.value = if (enforceI2p) {
      "Out-of-vault connections locked to I2P ${tunnelMode.label} + TLS 1.3."
    } else {
      "Direct TLS 1.3 mode enabled for diagnostics (Enclave=${requireEnclaveSig})."
    }
  }

  fun probeI2pTunnels() {
    viewModelScope.launch {
      _isProbing.value = true
      val res = I2pTransportManager.probeLocalI2pRouter()
      _transportFeedback.value = res.summary
      _isProbing.value = false
    }
  }

  fun runHardwareAndPqcSelfTest() {
    viewModelScope.launch {
      _isProbing.value = true
      val pol = policy.value
      val result = withContext(Dispatchers.Default) {
        EnclaveAndPqcProvider.runSelfTest(
          context = getApplication(),
          targetSummary = "${pol.proxyHost}:${pol.activeTunnelPort}|TLS13=${pol.requireTls13Only}",
        )
      }
      _enclaveReport.value = result.enclaveReport
      _pqcReport.value = result.pqcReport
      _attestation.value = result
      val actor = Firebase.auth.currentUser?.displayName?.ifBlank { null }
        ?: Firebase.auth.currentUser?.email?.substringBefore("@")
        ?: "Enterprise User"
      auditRepository.recordAuditLog(
        actorName = actor,
        action = AuditAction.VAULT_VERIFIED,
        targetType = "HARDWARE_ENCLAVE",
        targetId = result.enclaveReport.keyAlias,
        summary = "Enclave (${result.enclaveReport.activeBackingLevel.label}) ECDSA verified=${result.signatureVerified}; ${result.pqcReport.activeHybridProfile}.",
        severity = AuditSeverity.SECURITY,
      )
      _transportFeedback.value = if (result.signatureVerified) {
        "Hardware Enclave (${result.enclaveReport.activeBackingLevel.label}) & TLS 1.3 self-test passed."
      } else {
        "Hardware attestation returned partial status; review Enclave details."
      }
      _isProbing.value = false
    }
  }
}
