package com.example

import com.example.core.security.EnclaveAndPqcProvider
import com.example.core.security.I2pTransportManager
import com.example.core.security.I2pTransportPolicy
import com.example.core.security.I2pTunnelMode
import com.example.core.security.Tls13OnlySocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.TlsVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets

class I2pAndEnclaveTransportTest {

  @Test
  fun enclaveSelfTest_executesEcdsaSignVerifyAndHkdfSha256() {
    val result = EnclaveAndPqcProvider.runSelfTest(
      context = null,
      targetSummary = "127.0.0.1:4444|TLS13=true",
    )
    assertTrue(result.signatureVerified)
    assertEquals(64, result.transcriptDigestHex.length)
    assertEquals(64, result.hkdfSessionBindingHex.length)
    assertTrue(result.pqcReport.tls13Supported)
    assertTrue(result.pqcReport.supportedTls13Ciphers.any { it.contains("TLS_AES_") || it.contains("CHACHA20") })

    val hkdf1 = EnclaveAndPqcProvider.hkdfSha256(
      ikm = "seed".toByteArray(),
      salt = "salt".toByteArray(),
      info = "info".toByteArray(),
      length = 32,
    )
    val hkdf2 = EnclaveAndPqcProvider.hkdfSha256(
      ikm = "seed".toByteArray(),
      salt = "salt".toByteArray(),
      info = "info".toByteArray(),
      length = 32,
    )
    assertEquals(32, hkdf1.size)
    assertTrue(hkdf1.contentEquals(hkdf2))
  }

  @Test
  fun tls13OnlySpec_forbidsLegacyTlsVersions() {
    val spec = Tls13OnlySocketFactory.STRICT_TLS13_SPEC
    val tlsVersions = spec.tlsVersions.orEmpty()
    assertEquals(listOf(TlsVersion.TLS_1_3), tlsVersions)
  }

  @Test
  fun guardedOkHttpClient_failsClosedWhenI2pDaemonOffline_andRejectsCleartext() {
    // Pick an unused ephemeral port by opening and immediately closing a ServerSocket
    val unusedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }

    val policy = I2pTransportPolicy(
      enforceI2pOutsideVault = true,
      proxyHost = "127.0.0.1",
      httpProxyPort = unusedPort,
      socksProxyPort = unusedPort,
      samBridgePort = unusedPort,
      tunnelMode = I2pTunnelMode.HTTP_PROXY_4444,
      requireTls13Only = true,
      requireNativePqcGate = false,
      requireEnclaveSigning = false,
    )
    val client = I2pTransportManager.buildGuardedOkHttpClient(policyProvider = { policy })

    val cleartextErr = runCatching {
      client.newCall(Request.Builder().url("http://data.sec.gov/submissions/CIK0001067983.json").build()).execute()
    }.exceptionOrNull()
    assertTrue(cleartextErr is IOException)
    assertTrue(cleartextErr?.message?.contains("FAIL-CLOSED TLS 1.3 POLICY") == true)

    val noDaemonErr = runCatching {
      client.newCall(Request.Builder().url("https://data.sec.gov/submissions/CIK0001067983.json").build()).execute()
    }.exceptionOrNull()
    assertTrue(noDaemonErr is IOException)
    assertTrue(noDaemonErr?.message?.contains("FAIL-CLOSED I2P TUNNEL") == true)
  }

  @Test
  fun probeLocalI2pRouter_detectsLiveSamV3AndTunnelLoopbackServer() = runBlocking {
    val samServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    val httpTunnelServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    val socksTunnelServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))

    val samJob = launch(Dispatchers.IO) {
      samServer.accept().use { sock ->
        val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine().orEmpty()
        val reply = if (line.startsWith("HELLO VERSION")) {
          "HELLO REPLY RESULT=OK VERSION=3.1\n"
        } else {
          "HELLO REPLY RESULT=I2P_ERROR\n"
        }
        sock.getOutputStream().write(reply.toByteArray(StandardCharsets.US_ASCII))
        sock.getOutputStream().flush()
      }
    }
    val httpJob = launch(Dispatchers.IO) { runCatching { httpTunnelServer.accept().close() } }
    val socksJob = launch(Dispatchers.IO) { runCatching { socksTunnelServer.accept().close() } }

    try {
      val probe = I2pTransportManager.probeLocalI2pRouter(
        timeoutMs = 1500,
        customPolicy = I2pTransportPolicy(
          proxyHost = "127.0.0.1",
          httpProxyPort = httpTunnelServer.localPort,
          socksProxyPort = socksTunnelServer.localPort,
          samBridgePort = samServer.localPort,
        ),
      )
      assertTrue(probe.samBridgeReachable)
      assertTrue(probe.samReplyBanner.contains("RESULT=OK"))
      assertTrue(probe.httpTunnelReachable)
      assertTrue(probe.socksTunnelReachable)
      assertTrue(probe.anyTunnelOnline)
    } finally {
      samJob.cancel()
      httpJob.cancel()
      socksJob.cancel()
      runCatching { samServer.close() }
      runCatching { httpTunnelServer.close() }
      runCatching { socksTunnelServer.close() }
    }
  }
}
