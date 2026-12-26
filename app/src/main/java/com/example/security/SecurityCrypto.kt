package com.example.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic helper for A-Dailer App Lock PIN hashing and Android Keystore-backed AES-GCM
 * protection of local private vault records.
 *
 * PINs are never stored in plain text or logged; verification uses PBKDF2WithHmacSHA256 with a
 * random 16-byte salt and constant-time digest comparison.
 */
object SecurityCrypto {
  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val VAULT_KEY_ALIAS = "adailer_private_vault_aes_v1"
  private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
  private const val GCM_TAG_BITS = 128
  private const val GCM_IV_BYTES = 12
  private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
  private const val PBKDF2_ITERATIONS = 100_000
  private const val PBKDF2_KEY_BITS = 256
  private const val SALT_BYTES = 16

  private val secureRandom = SecureRandom()

  // Used strictly in local JVM/Robolectric unit tests where AndroidKeyStore does not exist.
  @Volatile private var testFallbackKey: SecretKey? = null

  data class HashedPin(val saltBase64: String, val hashBase64: String)

  fun hashPin(pin: String): HashedPin {
    val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
    val hash = derivePinDigest(pin.toCharArray(), salt)
    return HashedPin(
      saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
      hashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
    )
  }

  fun verifyPin(pin: String, saltBase64: String, expectedHashBase64: String): Boolean {
    if (pin.isEmpty() || saltBase64.isBlank() || expectedHashBase64.isBlank()) return false
    return try {
      val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
      val expected = Base64.decode(expectedHashBase64, Base64.NO_WRAP)
      val actual = derivePinDigest(pin.toCharArray(), salt)
      MessageDigest.isEqual(actual, expected)
    } catch (_: Throwable) {
      false
    }
  }

  private fun derivePinDigest(chars: CharArray, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
    return try {
      SecretKeyFactory.getInstance(PBKDF2_ALGO).generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  /**
   * Produces a non-reversible lookup token for normalized phone numbers (using the last 10 digits
   * when long enough) so call logs/notifications can mask private callers without storing plaintext
   * private numbers in unencrypted Room columns.
   */
  fun blindPhoneHash(normalizedOrRaw: String): String {
    val digits = normalizedOrRaw.filter { it.isDigit() }
    val key = if (digits.length >= 10) digits.takeLast(10) else digits
    if (key.isEmpty()) return ""
    val digest = MessageDigest.getInstance("SHA-256").digest("ADailerPrivate:$key".toByteArray())
    return Base64.encodeToString(digest, Base64.NO_WRAP)
  }

  fun encryptVaultText(plaintext: String): String {
    val key = getOrCreateVaultKey()
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
    cipher.init(Cipher.ENCRYPT_MODE, key)
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
    val combined = ByteArray(iv.size + ciphertext.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  fun decryptVaultText(encoded: String): String? {
    if (encoded.isBlank()) return null
    return try {
      val combined = Base64.decode(encoded, Base64.NO_WRAP)
      if (combined.size <= GCM_IV_BYTES) return null
      val iv = combined.copyOfRange(0, GCM_IV_BYTES)
      val ciphertext = combined.copyOfRange(GCM_IV_BYTES, combined.size)
      val key = getOrCreateVaultKey()
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
      String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    } catch (_: Throwable) {
      null
    }
  }

  private fun getOrCreateVaultKey(): SecretKey {
    try {
      val ks = KeyStore.getInstance(KEYSTORE_PROVIDER)
      ks.load(null)
      val existing = ks.getKey(VAULT_KEY_ALIAS, null) as? SecretKey
      if (existing != null) return existing

      val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
      val spec =
        KeyGenParameterSpec.Builder(
            VAULT_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
          )
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
          .build()
      keyGenerator.init(spec)
      return keyGenerator.generateKey()
    } catch (t: Throwable) {
      if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true) || Build.FINGERPRINT.isNullOrBlank()) {
        return testFallbackKey
          ?: ByteArray(32).let { bytes ->
            secureRandom.nextBytes(bytes)
            SecretKeySpec(bytes, "AES").also { testFallbackKey = it }
          }
      }
      throw IllegalStateException("Android Keystore unavailable for vault encryption.", t)
    }
  }
}
