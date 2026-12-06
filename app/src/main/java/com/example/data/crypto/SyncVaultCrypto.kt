package com.example.data.crypto

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JCA Cross-Platform Zero-Login Passphrase Sync Cryptography (Kuro Sync Protocol v1).
 *
 * Designed so Android, Windows, Linux, and Web clients derive the exact same:
 * - `vaultId` (`sync_<32 lowercase hex chars>`)
 * - `aesKeyBytes` (32-byte AES-256-GCM content key)
 * - `writeProof` (64 lowercase hex chars presented on every write)
 * - `writeTokenHash` (standard Base64 of SHA-256(UTF-8(writeProof)), stored immutably on the vault manifest
 *    and verified server-side in Firestore Security Rules via `hashing.sha256(incoming().writeProof).toBase64()`)
 *
 * Zero Android Keystore dependency inside this file so JVM tests and multiplatform specs match bit-for-bit.
 */
object SyncVaultCrypto {
    const val PROTOCOL_SCHEMA_VERSION = 1
    const val PBKDF2_ITERATIONS = 100_000
    const val GCM_IV_BYTES = 12
    const val GCM_TAG_BITS = 128

    const val SALT_VAULT_ID = "kuro-sync-v1-id"
    const val SALT_AES_KEY = "kuro-sync-v1-aes"
    const val SALT_WRITE_PROOF = "kuro-sync-v1-proof"

    private const val PASSPHRASE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()

    data class SyncVaultKeys(
        val normalizedPassphrase: String,
        val vaultId: String,
        val aesKeyBytes: ByteArray,
        val writeProof: String,
        val writeTokenHash: String
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SyncVaultKeys) return false
            return normalizedPassphrase == other.normalizedPassphrase &&
                vaultId == other.vaultId &&
                aesKeyBytes.contentEquals(other.aesKeyBytes) &&
                writeProof == other.writeProof &&
                writeTokenHash == other.writeTokenHash
        }

        override fun hashCode(): Int {
            var result = normalizedPassphrase.hashCode()
            result = 31 * result + vaultId.hashCode()
            result = 31 * result + aesKeyBytes.contentHashCode()
            result = 31 * result + writeProof.hashCode()
            result = 31 * result + writeTokenHash.hashCode()
            return result
        }
    }

    data class EncryptedSyncEnvelope(
        val ciphertextB64: String,
        val ivB64: String
    )

    data class SyncLibraryRecord(
        val id: String,
        val title: String,
        val rawFilename: String,
        val sourceUrl: String,
        val sourceType: String,
        val releaseGroup: String,
        val resolution: String,
        val episodeNumber: Int,
        val anilistId: Int,
        val coverUrl: String,
        val bannerUrl: String,
        val synopsis: String,
        val genres: List<String>,
        val mediaKind: String,
        val category: String,
        val watched: Boolean,
        val lastPositionMs: Long,
        val durationMs: Long,
        val updatedAtMs: Long,
        val deleted: Boolean = false
    )

    data class SyncProgressRecord(
        val mediaId: String,
        val title: String,
        val positionMs: Long,
        val durationMs: Long,
        val completed: Boolean,
        val updatedAtMs: Long,
        val deleted: Boolean = false
    )

    data class SyncBookmarkRecord(
        val id: String,
        val mediaId: String,
        val mediaTitle: String,
        val positionMs: Long,
        val note: String,
        val createdAtMs: Long,
        val updatedAtMs: Long,
        val deleted: Boolean = false
    )

    /**
     * Generates a human-readable 80-bit entropy passphrase in `KURO-XXXX-XXXX-XXXX-XXXX` format.
     */
    fun generateSyncPassphrase(): String {
        val groups = List(4) {
            buildString(4) {
                repeat(4) {
                    append(PASSPHRASE_ALPHABET[secureRandom.nextInt(PASSPHRASE_ALPHABET.length)])
                }
            }
        }
        return "KURO-${groups.joinToString("-")}"
    }

    fun normalizePassphrase(raw: String): String = raw.trim()

    fun deriveVaultKeys(passphrase: String): SyncVaultKeys {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.length >= 8) { "Sync passphrase must be at least 8 characters." }

        val idBytes = pbkdf2Sha256(normalized, SALT_VAULT_ID.toByteArray(Charsets.UTF_8), 16)
        val aesKeyBytes = pbkdf2Sha256(normalized, SALT_AES_KEY.toByteArray(Charsets.UTF_8), 32)
        val proofBytes = pbkdf2Sha256(normalized, SALT_WRITE_PROOF.toByteArray(Charsets.UTF_8), 32)

        val vaultId = "sync_${toLowerHex(idBytes)}"
        val writeProof = toLowerHex(proofBytes)
        val sha256Proof = MessageDigest.getInstance("SHA-256")
            .digest(writeProof.toByteArray(Charsets.UTF_8))
        val writeTokenHash = toLowerHex(sha256Proof)

        return SyncVaultKeys(
            normalizedPassphrase = normalized,
            vaultId = vaultId,
            aesKeyBytes = aesKeyBytes,
            writeProof = writeProof,
            writeTokenHash = writeTokenHash
        )
    }

    fun encryptEnvelope(plaintextJson: String, aesKeyBytes: ByteArray): EncryptedSyncEnvelope {
        require(aesKeyBytes.size == 32) { "AES-256 key must be 32 bytes." }
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKeyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
        return EncryptedSyncEnvelope(
            ciphertextB64 = encodeBase64(ciphertext),
            ivB64 = encodeBase64(iv)
        )
    }

    fun decryptEnvelope(ciphertextB64: String, ivB64: String, aesKeyBytes: ByteArray): Result<String> {
        return runCatching {
            require(aesKeyBytes.size == 32) { "AES-256 key must be 32 bytes." }
            val ciphertext = decodeBase64(ciphertextB64)
            val iv = decodeBase64(ivB64)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKeyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }
    }

    /**
     * Strips device-local Android/filesystem URIs (`content://`, `file://`) so future Windows,
     * Linux, or Web clients never receive unresolvable device-private paths.
     */
    fun sanitizeMediaUrlForCrossPlatform(rawUrl: String): String {
        val trimmed = rawUrl.trim().take(4096)
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        if (lower.startsWith("content://") || lower.startsWith("file://")) {
            return ""
        }
        return trimmed
    }

    /**
     * Produces a deterministic, Firestore-safe document ID (`<prefix>_<24 hex chars>`).
     */
    fun stableDocKey(prefix: String, rawId: String): String {
        val cleanPrefix = prefix.replace(Regex("[^a-zA-Z0-9]"), "").lowercase().ifBlank { "doc" }.take(8)
        val digest = MessageDigest.getInstance("SHA-256").digest(rawId.trim().toByteArray(Charsets.UTF_8))
        return "${cleanPrefix}_${toLowerHex(digest).take(24)}"
    }

    /**
     * Deterministic Last-Write-Wins (LWW) merge for playback progress across devices.
     * On exact timestamp ties, prefers completed status or further playback position.
     */
    fun mergeProgressLww(local: SyncProgressRecord?, remote: SyncProgressRecord): SyncProgressRecord {
        if (local == null) return remote
        return when {
            remote.updatedAtMs > local.updatedAtMs -> remote
            local.updatedAtMs > remote.updatedAtMs -> local
            else -> {
                if (remote.deleted != local.deleted) {
                    if (remote.deleted) remote else local
                } else if (remote.completed && !local.completed) {
                    remote
                } else if (remote.positionMs > local.positionMs) {
                    remote
                } else {
                    local
                }
            }
        }
    }

    /**
     * Deterministic LWW merge for library metadata records. Preserves local `content://` or `file://`
     * URI when remote record carries a sanitized blank URL so local playback isn't broken by remote metadata updates.
     */
    fun mergeLibraryLww(local: SyncLibraryRecord?, remote: SyncLibraryRecord): SyncLibraryRecord {
        if (local == null) return remote
        val winner = if (remote.updatedAtMs >= local.updatedAtMs) remote else local
        if (winner.deleted) return winner
        val preservedSourceUrl = winner.sourceUrl.ifBlank { local.sourceUrl }
        val preservedPosition = maxOf(winner.lastPositionMs, if (winner.updatedAtMs == local.updatedAtMs) local.lastPositionMs else winner.lastPositionMs)
        return winner.copy(
            sourceUrl = preservedSourceUrl,
            lastPositionMs = preservedPosition
        )
    }

    /**
     * Deterministic LWW merge for bookmarks with tombstone deletion support.
     */
    fun mergeBookmarkLww(local: SyncBookmarkRecord?, remote: SyncBookmarkRecord): SyncBookmarkRecord {
        if (local == null) return remote
        return if (remote.updatedAtMs >= local.updatedAtMs) remote else local
    }

    private fun pbkdf2Sha256(passphrase: String, salt: ByteArray, outputBytes: Int): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, outputBytes * 8)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun toLowerHex(bytes: ByteArray): String {
        val hex = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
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
