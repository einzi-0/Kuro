package com.example.data.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Provides:
 * 1. End-to-End Encryption (AES-256-GCM + PBKDF2-HMAC-SHA256) for Watch Party chat messages.
 * 2. Android Keystore hardware-backed AES-256-GCM encryption for offline vault media files
 *    and locally stored S3/R2/Spaces/B2/MinIO access keys & JWT tokens.
 * 3. Passphrase-protected portable AES-256-GCM backup/restore envelopes for migrating profiles
 *    and encrypted storage configurations across devices.
 */
object KuroCrypto {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val VAULT_KEY_ALIAS = "kuro_vault_aes256_master_key"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val PBKDF2_ITERATIONS = 16000
    private const val BACKUP_PBKDF2_ITERATIONS = 32000
    private const val BACKUP_PREFIX = "KURO_BAK_V1"
    private val secureRandom = SecureRandom()

    fun generateRandomSaltB64(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return encodeBase64(bytes)
    }

    fun deriveRoomKey(roomCode: String, passphrase: String, saltB64: String): SecretKey {
        val salt = try {
            decodeBase64(saltB64)
        } catch (_: Exception) {
            saltB64.toByteArray(Charsets.UTF_8)
        }
        val secretInput = "$roomCode::${passphrase.ifBlank { roomCode }}"
        val spec = PBEKeySpec(secretInput.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encryptChatMessage(plaintext: String, key: SecretKey): Pair<String, String> {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return encodeBase64(ciphertext) to encodeBase64(iv)
    }

    fun decryptChatMessage(ciphertextB64: String, ivB64: String, key: SecretKey): Result<String> {
        return try {
            val ciphertext = decodeBase64(ciphertextB64)
            val iv = decodeBase64(ivB64)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(ciphertext)
            Result.success(String(plainBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Encrypts a JSON backup bundle with a user-chosen passphrase (AES-256-GCM + PBKDF2-SHA256).
     * Pure JCA + Base64 fallback so unit tests run cleanly on JVM without Android Keystore.
     */
    fun encryptBackupPayload(plaintextJson: String, passphrase: String): Result<String> {
        return runCatching {
            require(passphrase.length >= 4) { "Passphrase must be at least 4 characters." }
            val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
            val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
            val key = deriveBackupKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val encrypted = cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
            "$BACKUP_PREFIX:${encodeBase64(salt)}:${encodeBase64(iv)}:${encodeBase64(encrypted)}"
        }
    }

    fun decryptBackupPayload(envelope: String, passphrase: String): Result<String> {
        return runCatching {
            val parts = envelope.trim().split(":")
            require(parts.size == 4 && parts[0] == BACKUP_PREFIX) {
                "Invalid Kuro backup format."
            }
            require(passphrase.isNotEmpty()) { "Enter your backup passphrase." }
            val salt = decodeBase64(parts[1])
            val iv = decodeBase64(parts[2])
            val ciphertext = decodeBase64(parts[3])
            val key = deriveBackupKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }
    }

    private fun deriveBackupKey(passphrase: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, BACKUP_PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun getOrCreateVaultMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(VAULT_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            VAULT_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encryptSecretString(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val key = getOrCreateVaultMasterKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            "${encodeBase64(iv)}:${encodeBase64(encrypted)}"
        } catch (_: Exception) {
            ""
        }
    }

    fun decryptSecretString(payload: String): String {
        if (payload.isEmpty() || !payload.contains(":")) return ""
        return try {
            val parts = payload.split(":", limit = 2)
            val iv = decodeBase64(parts[0])
            val ciphertext = decodeBase64(parts[1])
            val key = getOrCreateVaultMasterKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun createVaultEncryptStream(targetOutput: OutputStream): Pair<CipherOutputStream, String> {
        val key = getOrCreateVaultMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ivB64 = encodeBase64(cipher.iv)
        return CipherOutputStream(targetOutput, cipher) to ivB64
    }

    fun createVaultDecryptStream(sourceInput: InputStream, ivB64: String): CipherInputStream {
        val key = getOrCreateVaultMasterKey()
        val iv = decodeBase64(ivB64)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return CipherInputStream(sourceInput, cipher)
    }

    private fun encodeBase64(bytes: ByteArray): String = try {
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (_: Throwable) {
        java.util.Base64.getEncoder().encodeToString(bytes)
    }

    private fun decodeBase64(text: String): ByteArray = try {
        Base64.decode(text, Base64.DEFAULT)
    } catch (_: Throwable) {
        java.util.Base64.getDecoder().decode(text.trim())
    }
}
