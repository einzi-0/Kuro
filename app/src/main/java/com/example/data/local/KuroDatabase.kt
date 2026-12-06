package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_vault_media")
data class CachedMediaEntity(
    @PrimaryKey val itemId: String,
    val title: String,
    val sourceUrl: String,
    val coverUrl: String,
    val localEncryptedPath: String,
    val ivB64: String,
    val fileSizeBytes: Long,
    val progress: Float,
    val downloadState: String, // "DOWNLOADING", "ENCRYPTED", "FAILED"
    val cachedAtMs: Long
)

@Entity(tableName = "local_playlists_mirror")
data class LocalPlaylistEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val description: String,
    val coverUrl: String,
    val itemIdsCsv: String,
    val collaborative: Boolean,
    val pendingSync: Boolean,
    val updatedAtMs: Long
)

@Entity(tableName = "local_library_mirror")
data class LocalLibraryEntity(
    @PrimaryKey val id: String,
    val userId: String,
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
    val genresCsv: String,
    val mediaKind: String,
    val lastPositionMs: Long,
    val durationMs: Long,
    val pendingSync: Boolean,
    val updatedAtMs: Long,
    val category: String = "Watching",
    val watched: Boolean = false,
    val storageProfileId: String = "",
    val storageObjectKey: String = ""
)

@Entity(tableName = "storage_profiles")
data class StorageProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val providerType: String,
    val endpointUrl: String,
    val region: String,
    val bucketName: String,
    val encryptedAccessKeyId: String,
    val encryptedSecretAccessKey: String,
    val pathStyleEnabled: Boolean,
    val publicCdnBaseUrl: String,
    val presignedUrlExpiryHours: Int,
    val isDefault: Boolean,
    val lastTestedMs: Long,
    val lastLatencyMs: Long,
    val lastTestSummary: String,
    val updatedAtMs: Long
)

@Entity(tableName = "media_bookmarks")
data class MediaBookmarkEntity(
    @PrimaryKey val id: String,
    val mediaId: String,
    val mediaTitle: String,
    val positionMs: Long,
    val note: String,
    val createdAtMs: Long
)

@Entity(tableName = "library_categories")
data class LibraryCategoryEntity(
    @PrimaryKey val name: String,
    val sortOrder: Int,
    val createdAtMs: Long
)

@Entity(tableName = "s3_upload_checkpoints")
data class S3UploadCheckpointEntity(
    @PrimaryKey val checkpointId: String,
    val profileId: String,
    val bucketName: String,
    val objectKey: String,
    val uploadId: String,
    val contentUri: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val partSizeBytes: Long,
    val totalParts: Int,
    val completedPartsEncoded: String, // "1:etag1;2:etag2"
    val status: String, // "ACTIVE", "PAUSED", "COMPLETED", "FAILED"
    val updatedAtMs: Long
)

@Entity(tableName = "cloud_updates_feed")
data class CloudUpdateEntity(
    @PrimaryKey val id: String,
    val storageProfileId: String,
    val providerBadge: String,
    val objectKey: String,
    val seriesTitle: String,
    val displayName: String,
    val episodeNumber: Int,
    val resolution: String,
    val coverUrl: String,
    val sizeBytes: Long,
    val discoveredAtMs: Long,
    val importedToLibrary: Boolean = false
)

@Entity(tableName = "cached_chapters")
data class CachedChapterEntity(
    @PrimaryKey val mediaKey: String,
    val chaptersEncoded: String, // serialized entries: startMs|endMs|type|source|title per line
    val updatedAtMs: Long
)

@Entity(tableName = "danmaku_comments")
data class DanmakuCommentEntity(
    @PrimaryKey val id: String,
    val mediaKey: String,
    val senderName: String,
    val text: String,
    val timeMs: Long,
    val colorArgb: Long,
    val mode: String,
    val createdAtMs: Long
)

@Dao
interface VaultDao {
    @Query("SELECT * FROM cached_vault_media ORDER BY cachedAtMs DESC")
    fun observeAllVaultItems(): Flow<List<CachedMediaEntity>>

    @Query("SELECT * FROM cached_vault_media WHERE itemId = :itemId LIMIT 1")
    suspend fun getById(itemId: String): CachedMediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CachedMediaEntity)

    @Query("DELETE FROM cached_vault_media WHERE itemId = :itemId")
    suspend fun deleteById(itemId: String)
}

@Dao
interface OfflineMirrorDao {
    @Query("SELECT * FROM local_playlists_mirror ORDER BY updatedAtMs DESC")
    fun observeAllPlaylists(): Flow<List<LocalPlaylistEntity>>

    @Query("SELECT * FROM local_playlists_mirror WHERE userId = :userId ORDER BY updatedAtMs DESC")
    fun observePlaylists(userId: String): Flow<List<LocalPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(items: List<LocalPlaylistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(item: LocalPlaylistEntity)

    @Query("SELECT * FROM local_playlists_mirror WHERE userId = :userId AND pendingSync = 1")
    suspend fun getPendingPlaylists(userId: String): List<LocalPlaylistEntity>

    @Query("DELETE FROM local_playlists_mirror WHERE id = :id")
    suspend fun deletePlaylist(id: String)

    @Query("SELECT * FROM local_library_mirror ORDER BY updatedAtMs DESC")
    fun observeAllLibrary(): Flow<List<LocalLibraryEntity>>

    @Query("SELECT * FROM local_library_mirror WHERE userId = :userId ORDER BY updatedAtMs DESC")
    fun observeLibrary(userId: String): Flow<List<LocalLibraryEntity>>

    @Query("SELECT * FROM local_library_mirror WHERE id = :id LIMIT 1")
    suspend fun getLibraryItemById(id: String): LocalLibraryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLibraryItems(items: List<LocalLibraryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLibraryItem(item: LocalLibraryEntity)

    @Query("UPDATE local_library_mirror SET lastPositionMs = :positionMs, durationMs = :durationMs, watched = :watched, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateProgress(id: String, positionMs: Long, durationMs: Long, watched: Boolean, updatedAtMs: Long)

    @Query("UPDATE local_library_mirror SET watched = :watched, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setWatched(id: String, watched: Boolean, updatedAtMs: Long)

    @Query("UPDATE local_library_mirror SET category = :category, updatedAtMs = :updatedAtMs WHERE LOWER(title) = LOWER(:title)")
    suspend fun setCategoryForTitle(title: String, category: String, updatedAtMs: Long)

    @Query("SELECT * FROM local_library_mirror WHERE userId = :userId AND pendingSync = 1")
    suspend fun getPendingLibraryItems(userId: String): List<LocalLibraryEntity>

    @Query("DELETE FROM local_library_mirror WHERE id = :id")
    suspend fun deleteLibraryItem(id: String)
}

@Dao
interface StorageProfileDao {
    @Query("SELECT * FROM storage_profiles ORDER BY isDefault DESC, updatedAtMs DESC")
    fun observeAll(): Flow<List<StorageProfileEntity>>

    @Query("SELECT * FROM storage_profiles ORDER BY isDefault DESC, updatedAtMs DESC")
    suspend fun getAll(): List<StorageProfileEntity>

    @Query("SELECT * FROM storage_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): StorageProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: StorageProfileEntity)

    @Query("UPDATE storage_profiles SET isDefault = 0")
    suspend fun clearDefaultFlag()

    @Query("UPDATE storage_profiles SET isDefault = 1 WHERE id = :id")
    suspend fun setDefaultById(id: String)

    @Query("DELETE FROM storage_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM media_bookmarks ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<MediaBookmarkEntity>>

    @Query("SELECT * FROM media_bookmarks WHERE mediaId = :mediaId ORDER BY positionMs ASC")
    fun observeForMedia(mediaId: String): Flow<List<MediaBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: MediaBookmarkEntity)

    @Query("DELETE FROM media_bookmarks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM library_categories ORDER BY sortOrder ASC, createdAtMs ASC")
    fun observeAll(): Flow<List<LibraryCategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: LibraryCategoryEntity)

    @Query("DELETE FROM library_categories WHERE name = :name")
    suspend fun deleteByName(name: String)
}

@Dao
interface S3UploadCheckpointDao {
    @Query("SELECT * FROM s3_upload_checkpoints WHERE checkpointId = :id LIMIT 1")
    suspend fun getById(id: String): S3UploadCheckpointEntity?

    @Query("SELECT * FROM s3_upload_checkpoints ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<S3UploadCheckpointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: S3UploadCheckpointEntity)

    @Query("DELETE FROM s3_upload_checkpoints WHERE checkpointId = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CloudUpdatesDao {
    @Query("SELECT * FROM cloud_updates_feed ORDER BY discoveredAtMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<CloudUpdateEntity>>

    @Query("SELECT * FROM cloud_updates_feed WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CloudUpdateEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNew(items: List<CloudUpdateEntity>)

    @Query("UPDATE cloud_updates_feed SET importedToLibrary = 1 WHERE id = :id")
    suspend fun markImported(id: String)

    @Query("DELETE FROM cloud_updates_feed WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM cloud_updates_feed")
    suspend fun clearAll()
}

@Dao
interface CachedChaptersDao {
    @Query("SELECT * FROM cached_chapters WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getForMedia(mediaKey: String): CachedChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedChapterEntity)
}

@Dao
interface DanmakuDao {
    @Query("SELECT * FROM danmaku_comments WHERE mediaKey = :mediaKey ORDER BY timeMs ASC")
    fun observeForMedia(mediaKey: String): Flow<List<DanmakuCommentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DanmakuCommentEntity)

    @Query("DELETE FROM danmaku_comments WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [
        CachedMediaEntity::class,
        LocalPlaylistEntity::class,
        LocalLibraryEntity::class,
        R2UploadCheckpointEntity::class,
        StorageProfileEntity::class,
        MediaBookmarkEntity::class,
        LibraryCategoryEntity::class,
        S3UploadCheckpointEntity::class,
        CloudUpdateEntity::class,
        CachedChapterEntity::class,
        DanmakuCommentEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class KuroDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao
    abstract fun offlineMirrorDao(): OfflineMirrorDao
    abstract fun r2UploadCheckpointDao(): R2UploadCheckpointDao
    abstract fun storageProfileDao(): StorageProfileDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun categoryDao(): CategoryDao
    abstract fun s3UploadCheckpointDao(): S3UploadCheckpointDao
    abstract fun cloudUpdatesDao(): CloudUpdatesDao
    abstract fun cachedChaptersDao(): CachedChaptersDao
    abstract fun danmakuDao(): DanmakuDao

    companion object {
        @Volatile
        private var INSTANCE: KuroDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `r2_upload_checkpoints` (
                        `roomCode` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `uploadId` TEXT NOT NULL,
                        `contentUri` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `partSizeBytes` INTEGER NOT NULL,
                        `totalParts` INTEGER NOT NULL,
                        `completedPartsEncoded` TEXT NOT NULL,
                        `expiresAtMs` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`roomCode`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `local_library_mirror` ADD COLUMN `category` TEXT NOT NULL DEFAULT 'Watching'")
                db.execSQL("ALTER TABLE `local_library_mirror` ADD COLUMN `watched` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `local_library_mirror` ADD COLUMN `storageProfileId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `local_library_mirror` ADD COLUMN `storageObjectKey` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `storage_profiles` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `providerType` TEXT NOT NULL,
                        `endpointUrl` TEXT NOT NULL,
                        `region` TEXT NOT NULL,
                        `bucketName` TEXT NOT NULL,
                        `encryptedAccessKeyId` TEXT NOT NULL,
                        `encryptedSecretAccessKey` TEXT NOT NULL,
                        `pathStyleEnabled` INTEGER NOT NULL,
                        `publicCdnBaseUrl` TEXT NOT NULL,
                        `presignedUrlExpiryHours` INTEGER NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `lastTestedMs` INTEGER NOT NULL,
                        `lastLatencyMs` INTEGER NOT NULL,
                        `lastTestSummary` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_bookmarks` (
                        `id` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `mediaTitle` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `library_categories` (
                        `name` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`name`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `s3_upload_checkpoints` (
                        `checkpointId` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `bucketName` TEXT NOT NULL,
                        `objectKey` TEXT NOT NULL,
                        `uploadId` TEXT NOT NULL,
                        `contentUri` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `partSizeBytes` INTEGER NOT NULL,
                        `totalParts` INTEGER NOT NULL,
                        `completedPartsEncoded` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`checkpointId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cloud_updates_feed` (
                        `id` TEXT NOT NULL,
                        `storageProfileId` TEXT NOT NULL,
                        `providerBadge` TEXT NOT NULL,
                        `objectKey` TEXT NOT NULL,
                        `seriesTitle` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        `resolution` TEXT NOT NULL,
                        `coverUrl` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `discoveredAtMs` INTEGER NOT NULL,
                        `importedToLibrary` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_chapters` (
                        `mediaKey` TEXT NOT NULL,
                        `chaptersEncoded` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `danmaku_comments` (
                        `id` TEXT NOT NULL,
                        `mediaKey` TEXT NOT NULL,
                        `senderName` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `timeMs` INTEGER NOT NULL,
                        `colorArgb` INTEGER NOT NULL,
                        `mode` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): KuroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KuroDatabase::class.java,
                    "kuro_offline_vault.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

