package com.example.data.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.KuroDatabase
import com.example.data.network.AniListApi
import com.example.data.repository.StorageProfileRepository
import com.example.data.s3.CloudAutoIndexer
import com.example.data.s3.UniversalS3Client
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job that checks configured S3/R2 buckets for new episodes
 * and populates Kuro's Updates feed automatically in the background.
 */
class CloudIndexerWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = KuroDatabase.getInstance(applicationContext)
        val profileRepo = StorageProfileRepository(db.storageProfileDao())
        val profiles = profileRepo.getAllProfiles()
        if (profiles.none { it.isConfiguredForS3 }) {
            return Result.success()
        }
        val indexer = CloudAutoIndexer(
            s3Client = UniversalS3Client(),
            aniListApi = AniListApi(),
            cloudUpdatesDao = db.cloudUpdatesDao(),
            offlineMirrorDao = db.offlineMirrorDao()
        )
        indexer.scanProfiles(profiles)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "kuro_cloud_auto_indexer"

        fun setPeriodicIndexingEnabled(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<CloudIndexerWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }
}
