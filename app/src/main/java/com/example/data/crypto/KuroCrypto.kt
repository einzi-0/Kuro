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

    // ==================== KRV2 SEEKABLE CHUNKED AES-256-GCM VAULT ====================

    const val KRV2_MAGIC = "KRV2"
    const val KRV2_VERSION = 2
    const val KRV2_HEADER_BYTES = 32
    const val KRV2_GCM_TAG_BYTES = 16
    const val KRV2_DEFAULT_CHUNK_SIZE = 256 * 1024 // 256 KiB

    data class Krv2Header(
        val version: Int,
        val chunkSize: Int,
        val baseNonce: ByteArray,
        val plaintextLength: Long
    ) {
        val encryptedChunkStride: Long get() = chunkSize.toLong() + KRV2_GCM_TAG_BYTES.toLong()
        val totalChunks: Long
            get() = if (plaintextLength <= 0L) 0L else (plaintextLength + chunkSize - 1L) / chunkSize
    }

    fun getVaultMasterKeyForChunked(): SecretKey = getOrCreateVaultMasterKey()

    fun buildKrv2Header(chunkSize: Int, baseNonce: ByteArray, plaintextLength: Long): ByteArray {
        require(baseNonce.size == GCM_IV_BYTES) { "Base nonce must be 12 bytes" }
        val buf = java.nio.ByteBuffer.allocate(KRV2_HEADER_BYTES).order(java.nio.ByteOrder.BIG_ENDIAN)
        buf.put(KRV2_MAGIC.toByteArray(Charsets.US_ASCII)) // 0..3
        buf.putInt(KRV2_VERSION)                            // 4..7
        buf.putInt(chunkSize)                               // 8..11
        buf.put(baseNonce)                                  // 12..23
        buf.putLong(plaintextLength)                        // 24..31
        return buf.array()
    }

    fun parseKrv2Header(bytes: ByteArray): Krv2Header? {
        if (bytes.size < KRV2_HEADER_BYTES) return null
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (magic != KRV2_MAGIC) return null
        val buf = java.nio.ByteBuffer.wrap(bytes, 4, KRV2_HEADER_BYTES - 4).order(java.nio.ByteOrder.BIG_ENDIAN)
        val version = buf.int
        val chunkSize = buf.int
        if (version != KRV2_VERSION || chunkSize < 4096 || chunkSize > 4 * 1024 * 1024) return null
        val baseNonce = ByteArray(GCM_IV_BYTES)
        buf.get(baseNonce)
        val plaintextLen = buf.long
        if (plaintextLen < 0L) return null
        return Krv2Header(version, chunkSize, baseNonce, plaintextLen)
    }

    fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val nonce = baseNonce.copyOf()
        for (i in 0 until 8) {
            val shift = (7 - i) * 8
            val idxByte = ((chunkIndex ushr shift) and 0xFF).toInt()
            nonce[4 + i] = (nonce[4 + i].toInt() xor idxByte).toByte()
        }
        return nonce
    }

    private fun buildChunkAad(chunkIndex: Long, chunkSize: Int): ByteArray {
        return java.nio.ByteBuffer.allocate(16).order(java.nio.ByteOrder.BIG_ENDIAN)
            .put(KRV2_MAGIC.toByteArray(Charsets.US_ASCII))
            .putInt(chunkSize)
            .putLong(chunkIndex)
            .array()
    }

    fun encryptKrv2Chunk(
        plainChunk: ByteArray,
        offset: Int,
        length: Int,
        chunkIndex: Long,
        baseNonce: ByteArray,
        chunkSize: Int,
        key: SecretKey
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val nonce = deriveChunkNonce(baseNonce, chunkIndex)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(buildChunkAad(chunkIndex, chunkSize))
        return cipher.doFinal(plainChunk, offset, length)
    }

    fun decryptKrv2Chunk(
        encryptedChunk: ByteArray,
        chunkIndex: Long,
        baseNonce: ByteArray,
        chunkSize: Int,
        key: SecretKey
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val nonce = deriveChunkNonce(baseNonce, chunkIndex)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(buildChunkAad(chunkIndex, chunkSize))
        return cipher.doFinal(encryptedChunk)
    }

    /**
     * Encrypts an arbitrary [InputStream] into a KRV2 seekable chunked file on disk.
     * Returns the parsed [Krv2Header] (including final plaintext byte count) and baseNonce Base64.
     */
    fun encryptStreamToKrv2File(
        input: InputStream,
        destFile: java.io.File,
        chunkSize: Int = KRV2_DEFAULT_CHUNK_SIZE,
        key: SecretKey = getOrCreateVaultMasterKey(),
        onProgress: (writtenPlainBytes: Long) -> Unit = {}
    ): Pair<Krv2Header, String> {
        val baseNonce = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        var totalPlainBytes = 0L
        var chunkIndex = 0L
        java.io.RandomAccessFile(destFile, "rw").use { raf ->
            raf.setLength(0L)
            // Placeholder header, finalized once totalPlainBytes is known
            raf.write(buildKrv2Header(chunkSize, baseNonce, 0L))
            val buffer = ByteArray(chunkSize)
            while (true) {
                var filled = 0
                while (filled < chunkSize) {
                    val r = input.read(buffer, filled, chunkSize - filled)
                    if (r == -1) break
                    filled += r
                }
                if (filled == 0) break
                val encChunk = encryptKrv2Chunk(buffer, 0, filled, chunkIndex, baseNonce, chunkSize, key)
                raf.write(encChunk)
                totalPlainBytes += filled
                chunkIndex++
                onProgress(totalPlainBytes)
                if (filled < chunkSize) break
            }
            raf.seek(0L)
            raf.write(buildKrv2Header(chunkSize, baseNonce, totalPlainBytes))
        }
        val header = Krv2Header(KRV2_VERSION, chunkSize, baseNonce, totalPlainBytes)
        return header to encodeBase64(baseNonce)
    }

    /**
     * Reads [length] decrypted bytes from a KRV2 file starting at plaintext offset [position] in O(1) seek time.
     * Decrypts only the overlapping 256 KiB chunk(s) without ever loading the full file into memory.
     */
    fun readKrv2Range(
        file: java.io.File,
        position: Long,
        length: Int,
        key: SecretKey = getOrCreateVaultMasterKey()
    ): ByteArray {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val headerBytes = ByteArray(KRV2_HEADER_BYTES)
            raf.readFully(headerBytes)
            val header = parseKrv2Header(headerBytes)
                ?: throw java.io.IOException("Invalid KRV2 vault header")
            if (position < 0L || position >= header.plaintextLength || length <= 0) {
                return ByteArray(0)
            }
            val actualLen = minOf(length.toLong(), header.plaintextLength - position).toInt()
            val out = ByteArray(actualLen)
            var outOffset = 0
            var curPos = position
            while (outOffset < actualLen) {
                val chunkIdx = curPos / header.chunkSize
                val offsetInChunk = (curPos % header.chunkSize).toInt()
                val expectedPlainChunkLen = minOf(
                    header.chunkSize.toLong(),
                    header.plaintextLength - chunkIdx * header.chunkSize
                ).toInt()
                val encLen = expectedPlainChunkLen + KRV2_GCM_TAG_BYTES
                val fileOffset = KRV2_HEADER_BYTES.toLong() + chunkIdx * header.encryptedChunkStride
                raf.seek(fileOffset)
                val encBytes = ByteArray(encLen)
                raf.readFully(encBytes)
                val plainChunk = decryptKrv2Chunk(encBytes, chunkIdx, header.baseNonce, header.chunkSize, key)
                val copyLen = minOf(actualLen - outOffset, plainChunk.size - offsetInChunk)
                System.arraycopy(plainChunk, offsetInChunk, out, outOffset, copyLen)
                outOffset += copyLen
                curPos += copyLen
            }
            return out
        }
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

