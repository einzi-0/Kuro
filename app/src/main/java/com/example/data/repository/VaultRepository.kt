package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.example.data.crypto.KuroCrypto
import com.example.data.local.CachedMediaEntity
import com.example.data.local.VaultDao
import com.example.data.model.LibraryItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Manages the AES-256-GCM encrypted local offline media vault.
 * Downloads remote R2/VPS streams (with optional JWT Bearer auth) directly through
 * Keystore-backed AES-256-GCM encryption to app-private files, and serves them back
 * to Media3 via a custom decrypting DataSource.
 */
class VaultRepository(
    private val context: Context,
    private val vaultDao: VaultDao
) {
    private val vaultDir: File by lazy {
        File(context.filesDir, "kuro_encrypted_vault").apply { mkdirs() }
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun observeVaultItems(): Flow<List<CachedMediaEntity>> = vaultDao.observeAllVaultItems()

    suspend fun getVaultItem(itemId: String): CachedMediaEntity? = vaultDao.getById(itemId)

    fun buildVaultUri(itemId: String): String = "kurovault://$itemId"

    suspend fun cacheEncryptedMedia(
        item: LibraryItem,
        jwtToken: String = ""
    ): Result<CachedMediaEntity> = withContext(Dispatchers.IO) {
        val safeId = item.id.ifBlank { item.title.hashCode().toString() }
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val outFile = File(vaultDir, "$safeId.kuroenc")

        try {
            vaultDao.upsert(
                CachedMediaEntity(
                    itemId = safeId,
                    title = item.title,
                    sourceUrl = item.sourceUrl,
                    coverUrl = item.coverUrl,
                    localEncryptedPath = outFile.absolutePath,
                    ivB64 = "",
                    fileSizeBytes = 0L,
                    progress = 0.05f,
                    downloadState = "DOWNLOADING",
                    cachedAtMs = System.currentTimeMillis()
                )
            )

            val inputStream = if (item.sourceUrl.startsWith("content://") || item.sourceUrl.startsWith("file://")) {
                context.contentResolver.openInputStream(Uri.parse(item.sourceUrl))
                    ?: throw IOException("Unable to open local media stream")
            } else {
                val reqBuilder = Request.Builder().url(item.sourceUrl)
                if (jwtToken.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $jwtToken")
                }
                val response = downloadClient.newCall(reqBuilder.build()).execute()
                if (!response.isSuccessful) {
                    response.close()
                    throw IOException("HTTP ${response.code} downloading media for vault")
                }
                response.body?.byteStream() ?: throw IOException("Empty media stream")
            }

            val totalBytesEstimate = 1L
            var writtenBytes = 0L
            val ivB64: String

            inputStream.use { source ->
                FileOutputStream(outFile).use { rawFos ->
                    val (cipherOut, generatedIv) = KuroCrypto.createVaultEncryptStream(rawFos)
                    ivB64 = generatedIv
                    cipherOut.use { encryptedOut ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        var lastProgressEmit = 0L
                        while (source.read(buffer).also { read = it } != -1) {
                            encryptedOut.write(buffer, 0, read)
                            writtenBytes += read
                            val now = System.currentTimeMillis()
                            if (now - lastProgressEmit > 350L) {
                                lastProgressEmit = now
                                val pseudoProgress = (0.1f + (writtenBytes.toFloat() / (writtenBytes + 512_000f)) * 0.85f)
                                    .coerceIn(0.1f, 0.95f)
                                vaultDao.upsert(
                                    CachedMediaEntity(
                                        itemId = safeId,
                                        title = item.title,
                                        sourceUrl = item.sourceUrl,
                                        coverUrl = item.coverUrl,
                                        localEncryptedPath = outFile.absolutePath,
                                        ivB64 = ivB64,
                                        fileSizeBytes = writtenBytes,
                                        progress = pseudoProgress,
                                        downloadState = "DOWNLOADING",
                                        cachedAtMs = now
                                    )
                                )
                            }
                        }
                    }
                }
            }

            val finalEntity = CachedMediaEntity(
                itemId = safeId,
                title = item.title,
                sourceUrl = item.sourceUrl,
                coverUrl = item.coverUrl,
                localEncryptedPath = outFile.absolutePath,
                ivB64 = ivB64,
                fileSizeBytes = maxOf(outFile.length(), writtenBytes, totalBytesEstimate),
                progress = 1f,
                downloadState = "ENCRYPTED",
                cachedAtMs = System.currentTimeMillis()
            )
            vaultDao.upsert(finalEntity)
            Result.success(finalEntity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            outFile.delete()
            vaultDao.upsert(
                CachedMediaEntity(
                    itemId = safeId,
                    title = item.title,
                    sourceUrl = item.sourceUrl,
                    coverUrl = item.coverUrl,
                    localEncryptedPath = "",
                    ivB64 = "",
                    fileSizeBytes = 0L,
                    progress = 0f,
                    downloadState = "FAILED",
                    cachedAtMs = System.currentTimeMillis()
                )
            )
            Result.failure(e)
        }
    }

    suspend fun removeVaultItem(itemId: String) = withContext(Dispatchers.IO) {
        val existing = vaultDao.getById(itemId)
        if (existing != null && existing.localEncryptedPath.isNotBlank()) {
            File(existing.localEncryptedPath).delete()
        }
        vaultDao.deleteById(itemId)
    }

    fun openDecryptedBytesForItem(itemId: String): ByteArray? {
        val meta = kotlinx.coroutines.runBlocking { vaultDao.getById(itemId) } ?: return null
        val file = File(meta.localEncryptedPath)
        if (!file.exists() || meta.ivB64.isBlank()) return null
        return FileInputStream(file).use { fis ->
            KuroCrypto.createVaultDecryptStream(fis, meta.ivB64).use { cis ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var n: Int
                while (cis.read(buf).also { n = it } != -1) {
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }
    }

    /**
     * Custom Media3 DataSource that transparently decrypts `kurovault://<itemId>` streams
     * on-the-fly for seekable offline playback without writing plaintext media to disk.
     */
    @OptIn(UnstableApi::class)
    inner class EncryptedVaultDataSource : BaseDataSource(false) {
        private var currentUri: Uri? = null
        private var decryptedStream: ByteArrayInputStream? = null
        private var bytesRemaining: Long = 0L

        override fun open(dataSpec: DataSpec): Long {
            transferInitializing(dataSpec)
            currentUri = dataSpec.uri
            val itemId = dataSpec.uri.host ?: dataSpec.uri.lastPathSegment
                ?: throw IOException("Missing vault item ID")
            val plainBytes = openDecryptedBytesForItem(itemId)
                ?: throw IOException("Encrypted vault file unavailable or corrupted")

            val startPos = dataSpec.position.toInt().coerceIn(0, plainBytes.size)
            val remaining = plainBytes.size - startPos
            decryptedStream = ByteArrayInputStream(plainBytes, startPos, remaining)
            bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                minOf(dataSpec.length, remaining.toLong())
            } else {
                remaining.toLong()
            }
            transferStarted(dataSpec)
            return bytesRemaining
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
            val toRead = minOf(length.toLong(), bytesRemaining).toInt()
            val read = decryptedStream?.read(buffer, offset, toRead) ?: C.RESULT_END_OF_INPUT
            if (read == -1) return C.RESULT_END_OF_INPUT
            bytesRemaining -= read
            bytesTransferred(read)
            return read
        }

        override fun getUri(): Uri? = currentUri

        override fun close() {
            decryptedStream?.close()
            decryptedStream = null
            currentUri = null
            transferEnded()
        }
    }

    @OptIn(UnstableApi::class)
    fun createDataSourceFactory(): DataSource.Factory = DataSource.Factory { EncryptedVaultDataSource() }
}
