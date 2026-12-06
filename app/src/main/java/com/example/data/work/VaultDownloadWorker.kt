package com.example.data.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.example.data.local.KuroDatabase
import com.example.data.model.LibraryItem
import com.example.data.repository.VaultRepository

/**
 * WorkManager background worker for KRV2 encrypted offline Vault downloads.
 * Respects user Wi-Fi-only constraints and updates Room progress rows continuously.
 */
class VaultDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getString(KEY_ITEM_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        val title = inputData.getString(KEY_TITLE).orEmpty().ifBlank { "Vault Media" }
        val sourceUrl = inputData.getString(KEY_SOURCE_URL).orEmpty()
        val coverUrl = inputData.getString(KEY_COVER_URL).orEmpty()
        val jwtToken = inputData.getString(KEY_JWT_TOKEN).orEmpty()

        if (sourceUrl.isBlank()) return Result.failure()

        val db = KuroDatabase.getInstance(applicationContext)
        val repo = VaultRepository(applicationContext, db.vaultDao())
        val item = LibraryItem(
            id = itemId,
            title = title,
            sourceUrl = sourceUrl,
            coverUrl = coverUrl
        )

        val outcome = repo.cacheEncryptedMedia(item = item, jwtToken = jwtToken)
        return if (outcome.isSuccess) {
            Result.success()
        } else {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_ITEM_ID = "item_id"
        const val KEY_TITLE = "title"
        const val KEY_SOURCE_URL = "source_url"
        const val KEY_COVER_URL = "cover_url"
        const val KEY_JWT_TOKEN = "jwt_token"

        fun uniqueWorkName(itemId: String): String = "kuro_vault_dl_$itemId"

        fun buildInputData(item: LibraryItem, jwtToken: String = ""): Data = Data.Builder()
            .putString(KEY_ITEM_ID, item.id.ifBlank { item.title.hashCode().toString() })
            .putString(KEY_TITLE, item.title)
            .putString(KEY_SOURCE_URL, item.sourceUrl)
            .putString(KEY_COVER_URL, item.coverUrl)
            .putString(KEY_JWT_TOKEN, jwtToken)
            .build()
    }
}
