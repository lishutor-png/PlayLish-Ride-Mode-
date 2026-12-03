package com.example.vault

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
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
 * Cryptographic manager for Hidden Music Vault.
 *
 * - Protects Vault metadata and credential payloads with AES-256-GCM via Android Keystore.
 * - Hashes fallback PINs with PBKDF2WithHmacSHA256 + per-user random salt (never plaintext).
 * - Compares PIN digests in constant time and tracks brute-force cooldowns.
 */
class VaultCryptoManager(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "playlish_vault_master_key_v1"
        private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        private const val PAYLOAD_VERSION: Byte = 1

        private const val PBKDF2_ITERATIONS = 100_000
        private const val SALT_BYTES = 16
        private const val HASH_BITS = 256
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L
    }

    data class PinHashRecord(
        val saltBase64: String,
        val hashBase64: String,
        val iterations: Int = PBKDF2_ITERATIONS,
        val failedAttempts: Int = 0,
        val lockoutUntilEpochMs: Long = 0L
    )

    sealed class PinVerificationResult {
        data object Success : PinVerificationResult()
        data class InvalidPin(val remainingAttempts: Int) : PinVerificationResult()
        data class LockedOut(val remainingSeconds: Long) : PinVerificationResult()
        data object NotConfigured : PinVerificationResult()
    }

    private val privateDir: File by lazy {
        File(context.filesDir, "vault_private").apply {
            if (!exists()) mkdirs()
        }
    }

    private val secureRandom = SecureRandom()

    val isUsingHardwareKeystore: Boolean
        get() = try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER)
            ks.load(null)
            true
        } catch (_: Throwable) {
            false
        }

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length in 4..8 && pin.all { it.isDigit() }
    }

    fun createPinRecord(pin: String): PinHashRecord {
        require(isValidPinFormat(pin)) { "PIN harus 4 hingga 8 digit angka." }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val hash = derivePinHash(pin, salt, PBKDF2_ITERATIONS)
        return PinHashRecord(
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            hashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
            iterations = PBKDF2_ITERATIONS,
            failedAttempts = 0,
            lockoutUntilEpochMs = 0L
        )
    }

    fun verifyPin(
        candidatePin: String,
        stored: PinHashRecord?,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<PinVerificationResult, PinHashRecord?> {
        if (stored == null) return PinVerificationResult.NotConfigured to null

        if (stored.lockoutUntilEpochMs > nowEpochMs) {
            val remainSec = ((stored.lockoutUntilEpochMs - nowEpochMs + 999L) / 1000L).coerceAtLeast(1L)
            return PinVerificationResult.LockedOut(remainSec) to stored
        }

        if (!isValidPinFormat(candidatePin)) {
            val updated = recordFailure(stored, nowEpochMs)
            return if (updated.lockoutUntilEpochMs > nowEpochMs) {
                val remainSec = ((updated.lockoutUntilEpochMs - nowEpochMs + 999L) / 1000L).coerceAtLeast(1L)
                PinVerificationResult.LockedOut(remainSec) to updated
            } else {
                PinVerificationResult.InvalidPin((MAX_FAILED_ATTEMPTS - updated.failedAttempts).coerceAtLeast(0)) to updated
            }
        }

        val salt = Base64.decode(stored.saltBase64, Base64.NO_WRAP)
        val expectedHash = Base64.decode(stored.hashBase64, Base64.NO_WRAP)
        val actualHash = derivePinHash(candidatePin, salt, stored.iterations)

        val matched = MessageDigest.isEqual(expectedHash, actualHash)
        actualHash.fill(0)

        return if (matched) {
            val resetRecord = stored.copy(failedAttempts = 0, lockoutUntilEpochMs = 0L)
            PinVerificationResult.Success to resetRecord
        } else {
            val updated = recordFailure(stored, nowEpochMs)
            if (updated.lockoutUntilEpochMs > nowEpochMs) {
                val remainSec = ((updated.lockoutUntilEpochMs - nowEpochMs + 999L) / 1000L).coerceAtLeast(1L)
                PinVerificationResult.LockedOut(remainSec) to updated
            } else {
                PinVerificationResult.InvalidPin((MAX_FAILED_ATTEMPTS - updated.failedAttempts).coerceAtLeast(0)) to updated
            }
        }
    }

    private fun recordFailure(stored: PinHashRecord, nowEpochMs: Long): PinHashRecord {
        val nextAttempts = stored.failedAttempts + 1
        return if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
            stored.copy(
                failedAttempts = 0,
                lockoutUntilEpochMs = nowEpochMs + LOCKOUT_DURATION_MS
            )
        } else {
            stored.copy(failedAttempts = nextAttempts)
        }
    }

    private fun derivePinHash(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = pin.toCharArray()
        return try {
            val spec = PBEKeySpec(chars, salt, iterations, HASH_BITS)
            val factory = try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            } catch (_: Throwable) {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            }
            factory.generateSecret(spec).encoded
        } finally {
            chars.fill('\u0000')
        }
    }

    fun encrypt(plaintext: ByteArray): ByteArray {
        val secretKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        require(iv.size == GCM_IV_BYTES) { "Invalid GCM IV length: ${iv.size}" }
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteArray(1 + iv.size + ciphertext.size)
        out[0] = PAYLOAD_VERSION
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(ciphertext, 0, out, 1 + iv.size, ciphertext.size)
        return out
    }

    fun decrypt(payload: ByteArray): ByteArray? {
        if (payload.size <= 1 + GCM_IV_BYTES) return null
        if (payload[0] != PAYLOAD_VERSION) return null
        return try {
            val iv = payload.copyOfRange(1, 1 + GCM_IV_BYTES)
            val ciphertext = payload.copyOfRange(1 + GCM_IV_BYTES, payload.size)
            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Throwable) {
            null
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        // Primary: Android Keystore hardware/platform-backed key
        try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val builder = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // Keep usable across device lock/unlock while still keystore-bound
                builder.setUnlockedDeviceRequired(false)
            }
            keyGen.init(builder.build())
            return keyGen.generateKey()
        } catch (_: Throwable) {
            // Fallback for local JVM / Robolectric environments where AndroidKeyStore provider is absent
            return getOrCreatePrivateLocalKey()
        }
    }

    private fun getOrCreatePrivateLocalKey(): SecretKey {
        val keyFile = File(privateDir, ".vault_local_key")
        if (keyFile.exists() && keyFile.length() == 32L) {
            val raw = keyFile.readBytes()
            if (raw.size == 32) {
                return SecretKeySpec(raw, "AES")
            }
        }
        val keyBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        keyFile.writeBytes(keyBytes)
        return SecretKeySpec(keyBytes, "AES")
    }
}
