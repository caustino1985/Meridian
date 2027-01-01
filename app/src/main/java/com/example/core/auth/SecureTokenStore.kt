package com.example.core.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private val Context.secureVaultDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "meridian_secure_vault"
)

data class StoredSessionSnapshot(
  val uid: String,
  val ssoProvider: String,
  val tokenFingerprint: String,
  val issuedAtEpochMs: Long,
  val expiresAtEpochMs: Long,
  val cachedRole: EnterpriseRole,
  val cipherSpec: String,
  val isIntegrityVerified: Boolean,
) {
  val isExpired: Boolean
    get() = expiresAtEpochMs <= System.currentTimeMillis()
}

sealed interface VaultOperationResult<out T> {
  data class Success<T>(val data: T) : VaultOperationResult<T>
  data class Failure(val reason: String) : VaultOperationResult<Nothing>
}

/**
 * Hardware-backed encrypted token vault using Android Keystore (AES-256-GCM)
 * paired with Preferences DataStore. Plaintext tokens are never persisted to disk
 * or emitted to logs.
 */
class SecureTokenStore(private val context: Context) {

  private val appContext = context.applicationContext

  suspend fun storeSession(
    uid: String,
    idToken: String,
    ssoProvider: String,
    issuedAtEpochMs: Long,
    expiresAtEpochMs: Long,
    role: EnterpriseRole,
  ): VaultOperationResult<StoredSessionSnapshot> = withContext(Dispatchers.IO) {
    try {
      require(uid.isNotBlank()) { "Cannot store token for blank UID." }
      require(idToken.isNotBlank()) { "Cannot encrypt blank ID token." }

      val secretKey = getOrCreateKey()
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, secretKey)
      val iv = cipher.iv
      val cipherBytes = cipher.doFinal(idToken.toByteArray(StandardCharsets.UTF_8))

      val fingerprint = computeMaskedFingerprint(idToken)
      val encodedCipher = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
      val encodedIv = Base64.encodeToString(iv, Base64.NO_WRAP)

      appContext.secureVaultDataStore.edit { prefs ->
        prefs[KEY_UID] = uid
        prefs[KEY_TOKEN_CIPHERTEXT] = encodedCipher
        prefs[KEY_TOKEN_IV] = encodedIv
        prefs[KEY_TOKEN_FINGERPRINT] = fingerprint
        prefs[KEY_SSO_PROVIDER] = ssoProvider
        prefs[KEY_ISSUED_AT_MS] = issuedAtEpochMs
        prefs[KEY_EXPIRES_AT_MS] = expiresAtEpochMs
        prefs[KEY_CACHED_ROLE] = role.name
      }

      VaultOperationResult.Success(
        StoredSessionSnapshot(
          uid = uid,
          ssoProvider = ssoProvider,
          tokenFingerprint = fingerprint,
          issuedAtEpochMs = issuedAtEpochMs,
          expiresAtEpochMs = expiresAtEpochMs,
          cachedRole = role,
          cipherSpec = CIPHER_LABEL,
          isIntegrityVerified = true,
        )
      )
    } catch (e: Exception) {
      VaultOperationResult.Failure(e.localizedMessage ?: "Failed to encrypt SSO token in Keystore.")
    }
  }

  suspend fun readSessionSnapshot(): StoredSessionSnapshot? = withContext(Dispatchers.IO) {
    val prefs = appContext.secureVaultDataStore.data.first()
    val uid = prefs[KEY_UID] ?: return@withContext null
    val fingerprint = prefs[KEY_TOKEN_FINGERPRINT] ?: return@withContext null
    StoredSessionSnapshot(
      uid = uid,
      ssoProvider = prefs[KEY_SSO_PROVIDER] ?: "google.com",
      tokenFingerprint = fingerprint,
      issuedAtEpochMs = prefs[KEY_ISSUED_AT_MS] ?: 0L,
      expiresAtEpochMs = prefs[KEY_EXPIRES_AT_MS] ?: 0L,
      cachedRole = EnterpriseRole.fromWire(prefs[KEY_CACHED_ROLE]),
      cipherSpec = CIPHER_LABEL,
      isIntegrityVerified = !prefs[KEY_TOKEN_CIPHERTEXT].isNullOrBlank() &&
        !prefs[KEY_TOKEN_IV].isNullOrBlank(),
    )
  }

  /**
   * Decrypts the stored token strictly in memory to verify GCM authentication tag
   * integrity and matching SHA-256 fingerprint, then discards the decrypted bytes.
   */
  suspend fun verifyIntegrity(expectedUid: String): VaultOperationResult<Boolean> =
    withContext(Dispatchers.IO) {
      try {
        val prefs = appContext.secureVaultDataStore.data.first()
        val storedUid = prefs[KEY_UID]
          ?: return@withContext VaultOperationResult.Failure("No encrypted token stored in vault.")
        if (storedUid != expectedUid) {
          return@withContext VaultOperationResult.Failure("Vault session UID mismatch detected.")
        }
        val cipherB64 = prefs[KEY_TOKEN_CIPHERTEXT]
          ?: return@withContext VaultOperationResult.Failure("Missing token ciphertext.")
        val ivB64 = prefs[KEY_TOKEN_IV]
          ?: return@withContext VaultOperationResult.Failure("Missing encryption IV.")
        val expectedFingerprint = prefs[KEY_TOKEN_FINGERPRINT].orEmpty()

        val secretKey = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_BITS, Base64.decode(ivB64, Base64.NO_WRAP))
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        val plainBytes = cipher.doFinal(Base64.decode(cipherB64, Base64.NO_WRAP))
        val computed = computeMaskedFingerprint(String(plainBytes, StandardCharsets.UTF_8))
        plainBytes.fill(0)

        if (computed == expectedFingerprint) {
          VaultOperationResult.Success(true)
        } else {
          VaultOperationResult.Failure("GCM token fingerprint verification failed.")
        }
      } catch (e: Exception) {
        VaultOperationResult.Failure(e.localizedMessage ?: "Vault integrity check failed.")
      }
    }

  suspend fun clearVault() = withContext(Dispatchers.IO) {
    appContext.secureVaultDataStore.edit { prefs ->
      prefs.clear()
    }
  }

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null)
    if (existing is SecretKey) return existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .setRandomizedEncryptionRequired(true)
      .build()
    generator.init(spec)
    return generator.generateKey()
  }

  companion object {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "meridian_sso_token_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    const val CIPHER_LABEL = "Android Keystore · AES-256-GCM"

    private val KEY_UID = stringPreferencesKey("vault_uid")
    private val KEY_TOKEN_CIPHERTEXT = stringPreferencesKey("vault_token_ciphertext")
    private val KEY_TOKEN_IV = stringPreferencesKey("vault_token_iv")
    private val KEY_TOKEN_FINGERPRINT = stringPreferencesKey("vault_token_fingerprint")
    private val KEY_SSO_PROVIDER = stringPreferencesKey("vault_sso_provider")
    private val KEY_ISSUED_AT_MS = longPreferencesKey("vault_issued_at_ms")
    private val KEY_EXPIRES_AT_MS = longPreferencesKey("vault_expires_at_ms")
    private val KEY_CACHED_ROLE = stringPreferencesKey("vault_cached_role")

    fun computeMaskedFingerprint(token: String): String {
      val digest = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray(StandardCharsets.UTF_8))
      val hex = digest.joinToString("") { "%02x".format(it) }
      return "sha256:${hex.take(12)}…${hex.takeLast(6)}"
    }
  }
}
