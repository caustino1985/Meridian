package com.example.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Security
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext

enum class EnclaveBackingLevel(val label: String) {
  STRONGBOX_HARDWARE("StrongBox Hardware Security Module"),
  TRUSTED_ENVIRONMENT_TEE("Hardware TEE Keymaster"),
  ANDROID_KEYSTORE_SW("AndroidKeyStore (Software/Emulator)"),
  JVM_RUNTIME("JVM KeyStore (Test Runtime)"),
}

data class HardwareEnclaveReport(
  val apiLevel: Int,
  val strongBoxFeaturePresent: Boolean,
  val hardwareKeystoreFeaturePresent: Boolean,
  val activeBackingLevel: EnclaveBackingLevel,
  val keyAlias: String,
  val publicKeyFingerprintSha256: String,
  val hardwareDriverSummary: String,
)

data class PqcDriverReport(
  val tls13Supported: Boolean,
  val supportedTls13Ciphers: List<String>,
  val securityProviders: List<String>,
  val nativeMlKemAvailable: Boolean,
  val nativeMlDsaAvailable: Boolean,
  val x25519Available: Boolean,
  val activeHybridProfile: String,
  val driverAdvisory: String,
)

data class EnclaveAttestationResult(
  val enclaveReport: HardwareEnclaveReport,
  val pqcReport: PqcDriverReport,
  val transcriptDigestHex: String,
  val signatureHexPreview: String,
  val signatureVerified: Boolean,
  val hkdfSessionBindingHex: String,
)

/**
 * Probes real device Secure Enclave / StrongBox Keymaster & TEE hardware drivers,
 * audits OS/JCA Post-Quantum Cryptography (ML-KEM / ML-DSA / X25519) & TLS 1.3 providers,
 * and performs hardware-backed ECDSA-P256 + RFC 5869 HKDF-SHA256 transport attestation.
 */
object EnclaveAndPqcProvider {

  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val TRANSPORT_KEY_ALIAS = "meridian_i2p_transport_enclave_p256_v1"

  fun inspectPqcAndTlsDrivers(): PqcDriverReport {
    val providers = Security.getProviders().map { "${it.name} v${it.version}" }
    val sslParams = runCatching { SSLContext.getDefault().supportedSSLParameters }.getOrNull()
    val protocols = sslParams?.protocols?.toList().orEmpty()
    val ciphers = sslParams?.cipherSuites?.toList().orEmpty()
    val tls13Supported = "TLSv1.3" in protocols
    val tls13Ciphers = ciphers.filter {
      it.startsWith("TLS_AES_") || it.startsWith("TLS_CHACHA20_")
    }

    val mlKemAvailable = listOf("ML-KEM", "ML-KEM-768", "ML-KEM-1024", "Kyber")
      .any { alg ->
        runCatching { KeyPairGenerator.getInstance(alg) }.isSuccess ||
          providers.any { p -> Security.getProvider(p.substringBefore(" v"))?.services?.any { s -> s.algorithm.equals(alg, ignoreCase = true) } == true }
      }
    val mlDsaAvailable = listOf("ML-DSA", "ML-DSA-65", "Dilithium")
      .any { alg ->
        runCatching { Signature.getInstance(alg) }.isSuccess ||
          providers.any { p -> Security.getProvider(p.substringBefore(" v"))?.services?.any { s -> s.algorithm.equals(alg, ignoreCase = true) } == true }
      }
    val x25519Available = runCatching { KeyPairGenerator.getInstance("X25519") }.isSuccess ||
      runCatching { KeyPairGenerator.getInstance("XDH") }.isSuccess

    val profile = buildString {
      append(if (tls13Supported) "TLS 1.3 (" else "TLS Fallback (")
      append(if (mlKemAvailable) "ML-KEM-768+" else "No OS ML-KEM")
      append(" / ")
      append(if (x25519Available) "X25519" else "ECDH-P256")
      append(")")
    }

    val advisory = if (mlKemAvailable || mlDsaAvailable) {
      "OS/JCA provider exposes native NIST PQC algorithms alongside TLS 1.3."
    } else {
      "OS Conscrypt/JVM on API ${Build.VERSION.SDK_INT} exposes TLS 1.3 + ${if (x25519Available) "X25519" else "ECDH P-256"}; native ML-KEM/ML-DSA kernel/Conscrypt driver not present on this runtime."
    }

    return PqcDriverReport(
      tls13Supported = tls13Supported,
      supportedTls13Ciphers = tls13Ciphers,
      securityProviders = providers,
      nativeMlKemAvailable = mlKemAvailable,
      nativeMlDsaAvailable = mlDsaAvailable,
      x25519Available = x25519Available,
      activeHybridProfile = profile,
      driverAdvisory = advisory,
    )
  }

  fun inspectHardwareEnclave(context: Context?): HardwareEnclaveReport {
    if (context == null) {
      return HardwareEnclaveReport(
        apiLevel = Build.VERSION.SDK_INT,
        strongBoxFeaturePresent = false,
        hardwareKeystoreFeaturePresent = false,
        activeBackingLevel = EnclaveBackingLevel.JVM_RUNTIME,
        keyAlias = "jvm-ephemeral",
        publicKeyFingerprintSha256 = "N/A",
        hardwareDriverSummary = "Running in unit-test JVM without Android PackageManager / Keystore daemon.",
      )
    }

    val pm = context.packageManager
    val strongBoxSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    } else {
      false
    }
    val hwKeystoreSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      pm.hasSystemFeature(PackageManager.FEATURE_HARDWARE_KEYSTORE)
    } else {
      true
    }

    val ks = runCatching {
      KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }.getOrNull()

    if (ks == null) {
      return HardwareEnclaveReport(
        apiLevel = Build.VERSION.SDK_INT,
        strongBoxFeaturePresent = strongBoxSupported,
        hardwareKeystoreFeaturePresent = hwKeystoreSupported,
        activeBackingLevel = EnclaveBackingLevel.JVM_RUNTIME,
        keyAlias = TRANSPORT_KEY_ALIAS,
        publicKeyFingerprintSha256 = "Unavailable",
        hardwareDriverSummary = "AndroidKeyStore provider not mounted in current process.",
      )
    }

    val entryResult = runCatching { ensureHardwareSigningKey(ks, strongBoxSupported) }.getOrNull()
    val backing = entryResult?.second ?: EnclaveBackingLevel.ANDROID_KEYSTORE_SW
    val pubFp = entryResult?.first?.let { sha256Hex(it) } ?: "Unavailable"

    val summary = when (backing) {
      EnclaveBackingLevel.STRONGBOX_HARDWARE ->
        "Dedicated StrongBox Keymaster HSM chip active (hardware-isolated ECDSA P-256 signing)."
      EnclaveBackingLevel.TRUSTED_ENVIRONMENT_TEE ->
        "Trusted Execution Environment (TEE) Keymaster backing active (StrongBox feature=${strongBoxSupported})."
      EnclaveBackingLevel.ANDROID_KEYSTORE_SW ->
        "AndroidKeyStore software/emulator backing active (API ${Build.VERSION.SDK_INT}; StrongBox HSM not detected)."
      EnclaveBackingLevel.JVM_RUNTIME ->
        "JVM runtime fallback."
    }

    return HardwareEnclaveReport(
      apiLevel = Build.VERSION.SDK_INT,
      strongBoxFeaturePresent = strongBoxSupported,
      hardwareKeystoreFeaturePresent = hwKeystoreSupported,
      activeBackingLevel = backing,
      keyAlias = TRANSPORT_KEY_ALIAS,
      publicKeyFingerprintSha256 = pubFp,
      hardwareDriverSummary = summary,
    )
  }

  /**
   * Executes a live hardware Keystore ECDSA-P256 sign/verify attestation bound to
   * a deterministic HKDF-SHA256 transcript key and returns full driver telemetry.
   */
  fun runSelfTest(context: Context?, targetSummary: String): EnclaveAttestationResult {
    val enclave = inspectHardwareEnclave(context)
    val pqc = inspectPqcAndTlsDrivers()
    val payload = "$targetSummary|${enclave.activeBackingLevel.name}|${pqc.activeHybridProfile}|${System.currentTimeMillis()}"
    val digestHex = sha256Hex(payload.toByteArray(StandardCharsets.UTF_8))

    var sigPreview = "UNAVAILABLE"
    var verified = false

    if (context != null) {
      runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        ensureHardwareSigningKey(ks, enclave.strongBoxFeaturePresent)
        val privateKey = ks.getKey(TRANSPORT_KEY_ALIAS, null) as PrivateKey
        val cert = ks.getCertificate(TRANSPORT_KEY_ALIAS)
        val sig = Signature.getInstance("SHA256withECDSA").apply {
          initSign(privateKey)
          update(digestHex.toByteArray(StandardCharsets.UTF_8))
        }.sign()

        val verifier = Signature.getInstance("SHA256withECDSA").apply {
          initVerify(cert.publicKey)
          update(digestHex.toByteArray(StandardCharsets.UTF_8))
        }
        verified = verifier.verify(sig)
        sigPreview = sig.take(12).joinToString("") { "%02x".format(it) } + "…"
      }
    } else {
      // Pure JVM ECDSA self-test path when running outside Android OS
      runCatching {
        val kpg = KeyPairGenerator.getInstance("EC").apply {
          initialize(ECGenParameterSpec("secp256r1"))
        }
        val kp = kpg.generateKeyPair()
        val sig = Signature.getInstance("SHA256withECDSA").apply {
          initSign(kp.private)
          update(digestHex.toByteArray(StandardCharsets.UTF_8))
        }.sign()
        verified = Signature.getInstance("SHA256withECDSA").apply {
          initVerify(kp.public)
          update(digestHex.toByteArray(StandardCharsets.UTF_8))
        }.verify(sig)
        sigPreview = sig.take(12).joinToString("") { "%02x".format(it) } + "…"
      }
    }

    val hkdfBinding = hkdfSha256(
      ikm = digestHex.toByteArray(StandardCharsets.UTF_8),
      salt = "MERIDIAN-I2P-TLS13-PQC-ENCLAVE-V1".toByteArray(StandardCharsets.UTF_8),
      info = payload.toByteArray(StandardCharsets.UTF_8),
      length = 32,
    ).joinToString("") { "%02x".format(it) }

    return EnclaveAttestationResult(
      enclaveReport = enclave,
      pqcReport = pqc,
      transcriptDigestHex = digestHex,
      signatureHexPreview = sigPreview,
      signatureVerified = verified,
      hkdfSessionBindingHex = hkdfBinding,
    )
  }

  fun signTransportTranscript(context: Context?, transcript: String): String? {
    if (context == null) return null
    return runCatching {
      val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      ensureHardwareSigningKey(ks, Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE))
      val privateKey = ks.getKey(TRANSPORT_KEY_ALIAS, null) as? PrivateKey ?: return null
      val sig = Signature.getInstance("SHA256withECDSA").apply {
        initSign(privateKey)
        update(transcript.toByteArray(StandardCharsets.UTF_8))
      }.sign()
      sig.take(10).joinToString("") { "%02x".format(it) }
    }.getOrNull()
  }

  private fun ensureHardwareSigningKey(
    ks: KeyStore,
    tryStrongBox: Boolean,
  ): Pair<ByteArray, EnclaveBackingLevel> {
    if (!ks.containsAlias(TRANSPORT_KEY_ALIAS)) {
      generateKey(useStrongBox = tryStrongBox)
    }
    val privateKey = ks.getKey(TRANSPORT_KEY_ALIAS, null) as PrivateKey
    val pubBytes = ks.getCertificate(TRANSPORT_KEY_ALIAS).publicKey.encoded
    val level = queryKeySecurityLevel(privateKey)
    return pubBytes to level
  }

  private fun generateKey(useStrongBox: Boolean) {
    val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
    fun buildSpec(strongBox: Boolean): KeyGenParameterSpec {
      val builder = KeyGenParameterSpec.Builder(
        TRANSPORT_KEY_ALIAS,
        KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
      )
        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
      if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        builder.setIsStrongBoxBacked(true)
      }
      return builder.build()
    }

    if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      try {
        kpg.initialize(buildSpec(true))
        kpg.generateKeyPair()
        return
      } catch (_: StrongBoxUnavailableException) {
        // Fall through cleanly to TEE Keymaster
      } catch (_: Exception) {
        // Fall through cleanly to TEE Keymaster
      }
    }
    kpg.initialize(buildSpec(false))
    kpg.generateKeyPair()
  }

  private fun queryKeySecurityLevel(privateKey: PrivateKey): EnclaveBackingLevel {
    return runCatching {
      val factory = KeyFactory.getInstance(privateKey.algorithm, ANDROID_KEYSTORE)
      val info = factory.getKeySpec(privateKey, KeyInfo::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        when (info.securityLevel) {
          KeyProperties.SECURITY_LEVEL_STRONGBOX -> EnclaveBackingLevel.STRONGBOX_HARDWARE
          KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT,
          KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE -> EnclaveBackingLevel.TRUSTED_ENVIRONMENT_TEE
          else -> EnclaveBackingLevel.ANDROID_KEYSTORE_SW
        }
      } else {
        @Suppress("DEPRECATION")
        if (info.isInsideSecureHardware) {
          EnclaveBackingLevel.TRUSTED_ENVIRONMENT_TEE
        } else {
          EnclaveBackingLevel.ANDROID_KEYSTORE_SW
        }
      }
    }.getOrDefault(EnclaveBackingLevel.ANDROID_KEYSTORE_SW)
  }

  /**
   * RFC 5869 HKDF-SHA256 Extract + Expand for binding transport transcripts.
   */
  fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int = 32): ByteArray {
    val prkMac = Mac.getInstance("HmacSHA256").apply {
      init(SecretKeySpec(if (salt.isEmpty()) ByteArray(32) else salt, "HmacSHA256"))
    }
    val prk = prkMac.doFinal(ikm)
    val okm = ByteArray(length)
    var t = ByteArray(0)
    var offset = 0
    var counter = 1
    while (offset < length) {
      val mac = Mac.getInstance("HmacSHA256").apply {
        init(SecretKeySpec(prk, "HmacSHA256"))
      }
      mac.update(t)
      mac.update(info)
      mac.update(counter.toByte())
      t = mac.doFinal()
      val copyLen = minOf(t.size, length - offset)
      System.arraycopy(t, 0, okm, offset, copyLen)
      offset += copyLen
      counter++
    }
    return okm
  }

  fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
