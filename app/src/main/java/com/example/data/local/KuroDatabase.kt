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
    val updatedAtMs: Long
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

    @Query("SELECT * FROM local_library_mirror WHERE userId = :userId ORDER BY updatedAtMs DESC")
    fun observeLibrary(userId: String): Flow<List<LocalLibraryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLibraryItems(items: List<LocalLibraryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLibraryItem(item: LocalLibraryEntity)

    @Query("SELECT * FROM local_library_mirror WHERE userId = :userId AND pendingSync = 1")
    suspend fun getPendingLibraryItems(userId: String): List<LocalLibraryEntity>

    @Query("DELETE FROM local_library_mirror WHERE id = :id")
    suspend fun deleteLibraryItem(id: String)
}

@Database(
    entities = [
        CachedMediaEntity::class,
        LocalPlaylistEntity::class,
        LocalLibraryEntity::class,
        R2UploadCheckpointEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class KuroDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao
    abstract fun offlineMirrorDao(): OfflineMirrorDao
    abstract fun r2UploadCheckpointDao(): R2UploadCheckpointDao

    companion object {
        @Volatile
        private var INSTANCE: KuroDatabase? = null

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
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

        fun getInstance(context: Context): KuroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KuroDatabase::class.java,
                    "kuro_offline_vault.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
