package com.example.core.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.CipherSuite
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.TlsVersion
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.SocketAddress
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

enum class I2pTunnelMode(val label: String) {
  HTTP_PROXY_4444("I2P HTTP Outproxy (4444)"),
  SOCKS5_4447("I2P SOCKS5 Tunnel (4447)"),
}

data class I2pTransportPolicy(
  val enforceI2pOutsideVault: Boolean = true,
  val proxyHost: String = "127.0.0.1",
  val httpProxyPort: Int = 4444,
  val socksProxyPort: Int = 4447,
  val samBridgePort: Int = 7656,
  val tunnelMode: I2pTunnelMode = I2pTunnelMode.HTTP_PROXY_4444,
  val requireTls13Only: Boolean = true,
  val requireNativePqcGate: Boolean = false,
  val requireEnclaveSigning: Boolean = true,
) {
  val activeTunnelPort: Int
    get() = if (tunnelMode == I2pTunnelMode.SOCKS5_4447) socksProxyPort else httpProxyPort
}

data class I2pProbeStatus(
  val checkedAtEpochMs: Long = 0L,
  val samBridgeReachable: Boolean = false,
  val samReplyBanner: String = "Not probed yet",
  val httpTunnelReachable: Boolean = false,
  val socksTunnelReachable: Boolean = false,
  val summary: String = "Probe loopback I2P router ports (7656 SAM, 4444 HTTP, 4447 SOCKS5) before external tunnel traffic.",
) {
  val anyTunnelOnline: Boolean get() = httpTunnelReachable || socksTunnelReachable
}

data class TransportAuditEvent(
  val id: Long,
  val timestampMs: Long,
  val host: String,
  val routeTaken: String,
  val tlsProtocol: String,
  val cipherSuite: String,
  val enclaveSigPrefix: String,
  val allowed: Boolean,
  val details: String,
)

/**
 * Custom SSLSocketFactory enforcing strict TLS 1.3-only sockets on all outbound
 * non-vault connections, blocking TLS 1.2 or older protocol downgrades.
 */
class Tls13OnlySocketFactory(
  private val delegate: SSLSocketFactory,
) : SSLSocketFactory() {

  override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
  override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

  override fun createSocket(): Socket = enforceTls13(delegate.createSocket())
  override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
    enforceTls13(delegate.createSocket(s, host, port, autoClose))
  override fun createSocket(host: String?, port: Int): Socket =
    enforceTls13(delegate.createSocket(host, port))
  override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
    enforceTls13(delegate.createSocket(host, port, localHost, localPort))
  override fun createSocket(host: InetAddress?, port: Int): Socket =
    enforceTls13(delegate.createSocket(host, port))
  override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
    enforceTls13(delegate.createSocket(address, port, localAddress, localPort))

  private fun enforceTls13(socket: Socket): Socket {
    if (socket is SSLSocket) {
      val supported = socket.supportedProtocols.toSet()
      if ("TLSv1.3" !in supported) {
        throw IOException("TLS 1.3 not supported by runtime JSSE provider (supported=$supported).")
      }
      socket.enabledProtocols = arrayOf("TLSv1.3")
      val preferredCiphers = TLS_13_CIPHER_NAMES.filter { it in socket.supportedCipherSuites }
      if (preferredCiphers.isNotEmpty()) {
        socket.enabledCipherSuites = preferredCiphers.toTypedArray()
      }
    }
    return socket
  }

  companion object {
    val TLS_13_CIPHER_NAMES = listOf(
      "TLS_AES_256_GCM_SHA384",
      "TLS_CHACHA20_POLY1305_SHA256",
      "TLS_AES_128_GCM_SHA256",
    )

    val STRICT_TLS13_SPEC: ConnectionSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
      .tlsVersions(TlsVersion.TLS_1_3)
      .cipherSuites(
        CipherSuite.TLS_AES_256_GCM_SHA384,
        CipherSuite.TLS_CHACHA20_POLY1305_SHA256,
        CipherSuite.TLS_AES_128_GCM_SHA256,
      )
      .build()
  }
}

/**
 * Process-wide fail-closed transport guard for all connections OUTSIDE of Firebase Vault storage
 * (e.g. SEC EDGAR and UK Parliament external HTTP clients).
 */
object I2pTransportManager {

  @Volatile
  private var appContext: Context? = null

  private val _policy = MutableStateFlow(I2pTransportPolicy())
  val policy: StateFlow<I2pTransportPolicy> = _policy.asStateFlow()

  private val _probeStatus = MutableStateFlow(I2pProbeStatus())
  val probeStatus: StateFlow<I2pProbeStatus> = _probeStatus.asStateFlow()

  private val _telemetryEvents = MutableStateFlow<List<TransportAuditEvent>>(emptyList())
  val telemetryEvents: StateFlow<List<TransportAuditEvent>> = _telemetryEvents.asStateFlow()

  fun initContext(context: Context) {
    appContext = context.applicationContext
  }

  fun updatePolicy(updated: I2pTransportPolicy) {
    val sanitizedPort = updated.httpProxyPort.coerceIn(1, 65535)
    val sanitizedSocks = updated.socksProxyPort.coerceIn(1, 65535)
    val sanitizedSam = updated.samBridgePort.coerceIn(1, 65535)
    _policy.value = updated.copy(
      proxyHost = updated.proxyHost.trim().ifBlank { "127.0.0.1" },
      httpProxyPort = sanitizedPort,
      socksProxyPort = sanitizedSocks,
      samBridgePort = sanitizedSam,
    )
  }

  /**
   * Probes the local I2P router SAM v3.1 bridge (`HELLO VERSION MIN=3.1 MAX=3.3`)
   * and tunnel proxies (HTTP 4444 & SOCKS5 4447) over real TCP loopback sockets.
   */
  suspend fun probeLocalI2pRouter(
    timeoutMs: Int = 900,
    customPolicy: I2pTransportPolicy = _policy.value,
  ): I2pProbeStatus = withContext(Dispatchers.IO) {
    val host = customPolicy.proxyHost
    val samResult = runCatching {
      Socket().use { s ->
        s.connect(InetSocketAddress(host, customPolicy.samBridgePort), timeoutMs)
        s.soTimeout = timeoutMs
        s.getOutputStream().write("HELLO VERSION MIN=3.1 MAX=3.3\n".toByteArray(StandardCharsets.US_ASCII))
        s.getOutputStream().flush()
        val line = BufferedReader(InputStreamReader(s.getInputStream())).readLine().orEmpty()
        line.contains("RESULT=OK", ignoreCase = true) to line.ifBlank { "SAM connected" }
      }
    }.getOrElse { false to (it.localizedMessage ?: "SAM offline") }

    val httpOk = testTcpPort(host, customPolicy.httpProxyPort, timeoutMs)
    val socksOk = testTcpPort(host, customPolicy.socksProxyPort, timeoutMs)

    val summary = when {
      samResult.first && (httpOk || socksOk) ->
        "I2P Router ONLINE on $host (SAM v3 OK · HTTP=$httpOk · SOCKS5=$socksOk)."
      httpOk || socksOk ->
        "I2P Tunnel port reachable on $host (HTTP=$httpOk · SOCKS5=$socksOk; SAM=${samResult.second})."
      else ->
        "FAIL-CLOSED: No I2P router listening on $host:${customPolicy.activeTunnelPort}. Start i2pd / I2P Android before external non-vault fetches."
    }

    val status = I2pProbeStatus(
      checkedAtEpochMs = System.currentTimeMillis(),
      samBridgeReachable = samResult.first,
      samReplyBanner = samResult.second,
      httpTunnelReachable = httpOk,
      socksTunnelReachable = socksOk,
      summary = summary,
    )
    _probeStatus.value = status
    recordEvent(
      TransportAuditEvent(
        id = System.nanoTime(),
        timestampMs = System.currentTimeMillis(),
        host = "$host:${customPolicy.activeTunnelPort}",
        routeTaken = "I2P_LOOPBACK_PROBE",
        tlsProtocol = if (customPolicy.requireTls13Only) "TLSv1.3 Policy" else "Mixed",
        cipherSuite = if (httpOk || socksOk) "Tunnel Reachable" else "Daemon Offline",
        enclaveSigPrefix = EnclaveAndPqcProvider.signTransportTranscript(appContext, summary) ?: "N/A",
        allowed = httpOk || socksOk,
        details = summary,
      )
    )
    status
  }

  private fun testTcpPort(host: String, port: Int, timeoutMs: Int): Boolean =
    runCatching {
      Socket().use { s ->
        s.connect(InetSocketAddress(host, port), timeoutMs)
        true
      }
    }.getOrDefault(false)

  /**
   * Builds an OkHttpClient for all OUT-OF-VAULT connections that:
   * 1. Enforces strict TLS 1.3-only sockets + ConnectionSpec.
   * 2. Routes exclusively through the configured I2P Tunnel Proxy (never clearnet) when enforced.
   * 3. Checks fail-closed native PQC gate if enabled.
   * 4. Attests outbound request transcripts using Secure Enclave / StrongBox ECDSA-P256.
   */
  fun buildGuardedOkHttpClient(
    policyProvider: () -> I2pTransportPolicy = { _policy.value },
    connectTimeoutSec: Long = 14L,
    readTimeoutSec: Long = 20L,
    extraInterceptors: List<Interceptor> = emptyList(),
  ): OkHttpClient {
    val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
      init(null as KeyStore?)
    }
    val trustManager = tmf.trustManagers.first { it is X509TrustManager } as X509TrustManager
    val sslContext = SSLContext.getInstance("TLSv1.3").apply { init(null, arrayOf(trustManager), null) }
    val strictFactory = Tls13OnlySocketFactory(sslContext.socketFactory)

    val dynamicProxySelector = object : ProxySelector() {
      override fun select(uri: URI?): List<Proxy> {
        val current = policyProvider()
        if (!current.enforceI2pOutsideVault) {
          return listOf(Proxy.NO_PROXY)
        }
        val type = when (current.tunnelMode) {
          I2pTunnelMode.HTTP_PROXY_4444 -> Proxy.Type.HTTP
          I2pTunnelMode.SOCKS5_4447 -> Proxy.Type.SOCKS
        }
        return listOf(Proxy(type, InetSocketAddress(current.proxyHost, current.activeTunnelPort)))
      }

      override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
        val current = policyProvider()
        recordEvent(
          TransportAuditEvent(
            id = System.nanoTime(),
            timestampMs = System.currentTimeMillis(),
            host = uri?.host ?: "unknown",
            routeTaken = "I2P_${current.tunnelMode.name}",
            tlsProtocol = "TLSv1.3",
            cipherSuite = "FAILED",
            enclaveSigPrefix = "N/A",
            allowed = false,
            details = "I2P tunnel connection failed at $sa: ${ioe?.localizedMessage ?: "refused"}",
          )
        )
      }
    }

    val guardInterceptor = Interceptor { chain ->
      val req = chain.request()
      val current = policyProvider()
      val pqcReport = EnclaveAndPqcProvider.inspectPqcAndTlsDrivers()

      if (current.requireNativePqcGate && !pqcReport.nativeMlKemAvailable) {
        val reason = "FAIL-CLOSED PQC GATE: OS/JCA lacks native ML-KEM driver (${pqcReport.activeHybridProfile})."
        recordEvent(
          TransportAuditEvent(
            id = System.nanoTime(),
            timestampMs = System.currentTimeMillis(),
            host = req.url.host,
            routeTaken = "BLOCKED_PQC_GATE",
            tlsProtocol = "TLSv1.3",
            cipherSuite = "BLOCKED",
            enclaveSigPrefix = "N/A",
            allowed = false,
            details = reason,
          )
        )
        throw IOException(reason)
      }

      if (current.enforceI2pOutsideVault && req.url.scheme != "https") {
        val reason = "FAIL-CLOSED TLS 1.3 POLICY: Cleartext scheme '${req.url.scheme}' rejected outside vault."
        recordEvent(
          TransportAuditEvent(
            id = System.nanoTime(),
            timestampMs = System.currentTimeMillis(),
            host = req.url.host,
            routeTaken = "BLOCKED_CLEARTEXT",
            tlsProtocol = "NONE",
            cipherSuite = "REJECTED",
            enclaveSigPrefix = "N/A",
            allowed = false,
            details = reason,
          )
        )
        throw IOException(reason)
      }

      if (current.enforceI2pOutsideVault && !testTcpPort(current.proxyHost, current.activeTunnelPort, 700)) {
        val reason = "FAIL-CLOSED I2P TUNNEL: No local I2P daemon reachable at ${current.proxyHost}:${current.activeTunnelPort} (${current.tunnelMode.label}). Clearnet bypass prohibited."
        recordEvent(
          TransportAuditEvent(
            id = System.nanoTime(),
            timestampMs = System.currentTimeMillis(),
            host = req.url.host,
            routeTaken = "BLOCKED_NO_I2P_DAEMON",
            tlsProtocol = "TLSv1.3",
            cipherSuite = "ABORTED",
            enclaveSigPrefix = "N/A",
            allowed = false,
            details = reason,
          )
        )
        throw IOException(reason)
      }

      val sigPrefix = if (current.requireEnclaveSigning) {
        EnclaveAndPqcProvider.signTransportTranscript(
          appContext,
          "${req.method}|${req.url.host}|${System.currentTimeMillis()}",
        ) ?: "SW-UNAVAILABLE"
      } else {
        "SKIPPED"
      }

      val response: Response = chain.proceed(req)
      val handshake = response.handshake
      val negotiatedTls = handshake?.tlsVersion?.javaName ?: "UNKNOWN"
      val negotiatedCipher = handshake?.cipherSuite?.javaName ?: "UNKNOWN"

      if (current.requireTls13Only && handshake != null && handshake.tlsVersion != TlsVersion.TLS_1_3) {
        response.close()
        val reason = "FAIL-CLOSED TLS 1.3 DOWNGRADE BLOCKED: Peer negotiated $negotiatedTls."
        recordEvent(
          TransportAuditEvent(
            id = System.nanoTime(),
            timestampMs = System.currentTimeMillis(),
            host = req.url.host,
            routeTaken = "BLOCKED_TLS_DOWNGRADE",
            tlsProtocol = negotiatedTls,
            cipherSuite = negotiatedCipher,
            enclaveSigPrefix = sigPrefix,
            allowed = false,
            details = reason,
          )
        )
        throw IOException(reason)
      }

      recordEvent(
        TransportAuditEvent(
          id = System.nanoTime(),
          timestampMs = System.currentTimeMillis(),
          host = req.url.host,
          routeTaken = if (current.enforceI2pOutsideVault) "I2P -> ${current.proxyHost}:${current.activeTunnelPort}" else "DIRECT_TLS13_OVERRIDE",
          tlsProtocol = negotiatedTls,
          cipherSuite = negotiatedCipher,
          enclaveSigPrefix = sigPrefix,
          allowed = true,
          details = "HTTP ${response.code} · $negotiatedTls / $negotiatedCipher",
        )
      )
      response
    }

    return OkHttpClient.Builder()
      .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
      .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
      .proxySelector(dynamicProxySelector)
      .sslSocketFactory(strictFactory, trustManager)
      .connectionSpecs(listOf(Tls13OnlySocketFactory.STRICT_TLS13_SPEC))
      .apply {
        extraInterceptors.forEach { addInterceptor(it) }
      }
      .addInterceptor(guardInterceptor)
      .build()
  }

  private fun recordEvent(event: TransportAuditEvent) {
    val updated = (listOf(event) + _telemetryEvents.value).take(25)
    _telemetryEvents.value = updated
  }
}
