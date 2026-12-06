package com.example.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream

@Immutable
data class WorkspaceSummary(
    val treeUriString: String = "",
    val displayName: String = "",
    val librarySeriesCount: Int = 0,
    val totalMediaFiles: Int = 0,
    val backupCount: Int = 0,
    val transcodeCount: Int = 0
)

@Immutable
data class ScannedMediaFile(
    val uriString: String,
    val fileName: String,
    val seriesFolderName: String,
    val isAudio: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

@Immutable
data class WorkspaceBackupFile(
    val uriString: String,
    val fileName: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

/**
 * SAF-backed Kuro Workspace Folder Manager (zero broad storage permissions).
 *
 * Stores all non-confidential media assets cleanly inside the user's chosen root folder:
 * - `library/{series_folder}/{episode_filename}`
 * - `downloads/`
 * - `transcodes/`
 * - `backups/` (encrypted `.kurobackup` archives; never writes raw API keys, S3 secrets, or sync passphrases!)
 */
class KuroFolderManager(private val context: Context) {

    companion object {
        const val DIR_LIBRARY = "library"
        const val DIR_DOWNLOADS = "downloads"
        const val DIR_TRANSCODES = "transcodes"
        const val DIR_BACKUPS = "backups"

        private val VIDEO_EXTENSIONS = setOf(
            "mkv", "mp4", "webm", "mov", "avi", "m4v", "ts", "m2ts", "flv", "3gp"
        )
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "flac", "wav", "opus", "m4a", "ogg", "aac"
        )

        fun sanitizePathSegment(raw: String, fallback: String = "Series"): String {
            val cleaned = raw.trim()
                .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
                .replace(Regex("\\s+"), " ")
                .trim('.', ' ')
                .take(72)
            return cleaned.ifBlank { fallback }
        }

        fun buildEpisodeRelativePath(seriesFolder: String, episodeFileName: String): String {
            val safeSeries = sanitizePathSegment(seriesFolder, "General")
            val safeFile = sanitizePathSegment(episodeFileName, "episode.mkv")
            return "$DIR_LIBRARY/$safeSeries/$safeFile"
        }

        fun isSupportedMediaFilename(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext in VIDEO_EXTENSIONS || ext in AUDIO_EXTENSIONS
        }

        fun isAudioFilename(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext in AUDIO_EXTENSIONS
        }
    }

    fun persistTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
    }

    fun ensureWorkspaceStructure(treeUri: Uri): Result<WorkspaceSummary> = runCatching {
        persistTreePermission(treeUri)
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Unable to open selected folder.")
        val libDir = root.findFile(DIR_LIBRARY)?.takeIf { it.isDirectory }
            ?: root.createDirectory(DIR_LIBRARY)
        root.findFile(DIR_DOWNLOADS)?.takeIf { it.isDirectory }
            ?: root.createDirectory(DIR_DOWNLOADS)
        val transcodeDir = root.findFile(DIR_TRANSCODES)?.takeIf { it.isDirectory }
            ?: root.createDirectory(DIR_TRANSCODES)
        val backupDir = root.findFile(DIR_BACKUPS)?.takeIf { it.isDirectory }
            ?: root.createDirectory(DIR_BACKUPS)

        val libChildren = libDir?.listFiles().orEmpty()
        val seriesDirs = libChildren.count { it.isDirectory }
        val mediaFiles = scanDirectoryRecursive(root, maxDepth = 4)
        val backups = backupDir?.listFiles().orEmpty().count { !it.isDirectory && (it.name?.endsWith(".kurobackup") == true) }
        val transcodes = transcodeDir?.listFiles().orEmpty().count { !it.isDirectory && isSupportedMediaFilename(it.name.orEmpty()) }

        WorkspaceSummary(
            treeUriString = treeUri.toString(),
            displayName = root.name ?: treeUri.lastPathSegment ?: "Kuro Workspace",
            librarySeriesCount = seriesDirs,
            totalMediaFiles = mediaFiles.size,
            backupCount = backups,
            transcodeCount = transcodes
        )
    }

    fun inspectWorkspace(treeUriString: String): WorkspaceSummary {
        if (treeUriString.isBlank()) return WorkspaceSummary()
        return runCatching {
            val uri = Uri.parse(treeUriString)
            val root = DocumentFile.fromTreeUri(context, uri) ?: return WorkspaceSummary()
            val libDir = root.findFile(DIR_LIBRARY)?.takeIf { it.isDirectory }
            val transcodeDir = root.findFile(DIR_TRANSCODES)?.takeIf { it.isDirectory }
            val backupDir = root.findFile(DIR_BACKUPS)?.takeIf { it.isDirectory }
            val mediaFiles = scanDirectoryRecursive(root, maxDepth = 4)
            WorkspaceSummary(
                treeUriString = treeUriString,
                displayName = root.name ?: "Kuro Workspace",
                librarySeriesCount = libDir?.listFiles().orEmpty().count { it.isDirectory },
                totalMediaFiles = mediaFiles.size,
                backupCount = backupDir?.listFiles().orEmpty().count { !it.isDirectory && (it.name?.endsWith(".kurobackup") == true) },
                transcodeCount = transcodeDir?.listFiles().orEmpty().count { !it.isDirectory && isSupportedMediaFilename(it.name.orEmpty()) }
            )
        }.getOrDefault(WorkspaceSummary(treeUriString = treeUriString, displayName = "Kuro Workspace"))
    }

    /**
     * Scans any user-picked SAF folder (or the configured Kuro Workspace folder) recursively
     * and tags each media file with its parent folder as the series grouping hint (`library/{series}/{ep}`).
     */
    fun scanFolderForMedia(treeUri: Uri, maxDepth: Int = 4): List<ScannedMediaFile> {
        persistTreePermission(treeUri)
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        return scanDirectoryRecursive(root, maxDepth = maxDepth)
    }

    private fun scanDirectoryRecursive(
        dir: DocumentFile,
        maxDepth: Int,
        depth: Int = 0,
        parentSeriesHint: String = ""
    ): List<ScannedMediaFile> {
        if (depth > maxDepth || !dir.isDirectory) return emptyList()
        val results = mutableListOf<ScannedMediaFile>()
        val dirName = dir.name.orEmpty()
        val effectiveSeriesHint = when {
            dirName.equals(DIR_LIBRARY, ignoreCase = true) ||
                dirName.equals(DIR_DOWNLOADS, ignoreCase = true) ||
                dirName.equals(DIR_TRANSCODES, ignoreCase = true) -> parentSeriesHint
            dirName.equals(DIR_BACKUPS, ignoreCase = true) -> return emptyList()
            depth > 0 && dirName.isNotBlank() -> dirName
            else -> parentSeriesHint
        }

        for (child in dir.listFiles()) {
            val childName = child.name.orEmpty()
            if (child.isDirectory) {
                if (!childName.startsWith(".") && !childName.equals(DIR_BACKUPS, ignoreCase = true)) {
                    results.addAll(
                        scanDirectoryRecursive(
                            dir = child,
                            maxDepth = maxDepth,
                            depth = depth + 1,
                            parentSeriesHint = effectiveSeriesHint.ifBlank { childName }
                        )
                    )
                }
            } else if (isSupportedMediaFilename(childName)) {
                results.add(
                    ScannedMediaFile(
                        uriString = child.uri.toString(),
                        fileName = childName,
                        seriesFolderName = effectiveSeriesHint,
                        isAudio = isAudioFilename(childName),
                        sizeBytes = child.length().coerceAtLeast(0L),
                        lastModifiedMs = child.lastModified().coerceAtLeast(0L)
                    )
                )
            }
        }
        return results
    }

    /**
     * Saves a media stream into `<workspace>/library/{seriesFolder}/{episodeFileName}`.
     */
    fun copyStreamIntoLibraryFolder(
        treeUri: Uri,
        seriesFolder: String,
        episodeFileName: String,
        mimeType: String,
        inputStream: InputStream
    ): Result<Uri> = runCatching {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Workspace folder not accessible.")
        val libDir = root.findFile(DIR_LIBRARY)?.takeIf { it.isDirectory }
            ?: root.createDirectory(DIR_LIBRARY)
            ?: error("Could not create library directory.")
        val safeSeries = sanitizePathSegment(seriesFolder, "General")
        val seriesDir = libDir.findFile(safeSeries)?.takeIf { it.isDirectory }
            ?: libDir.createDirectory(safeSeries)
            ?: error("Could not create series directory.")
        val safeFile = sanitizePathSegment(episodeFileName, "episode.mkv")
        seriesDir.findFile(safeFile)?.delete()
        val outDoc = seriesDir.createFile(mimeType, safeFile)
            ?: error("Could not create destination episode file.")
        context.contentResolver.openOutputStream(outDoc.uri)?.use { out ->
            inputStream.copyTo(out, bufferSize = 64 * 1024)
        } ?: error("Could not write destination episode file.")
        outDoc.uri
    }

    /**
     * Creates a destination document inside `<workspace>/transcodes/{fileName}` for pre-transcoding output.
     */
    fun createTranscodeDocument(treeUri: Uri, fileName: String, mimeType: String = "video/mp4"): Result<Uri> = runCatching {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Workspace folder not accessible.")
        val transDir = root.findFile(DIR_TRANSCODES)?.takeIf { it.isDirectory }
            ?: root.createDirectory(DIR_TRANSCODES)
            ?: error("Could not create transcodes directory.")
        val safeFile = sanitizePathSegment(fileName, "kuro_transcode.mp4")
        transDir.findFile(safeFile)?.delete()
        val created = transDir.createFile(mimeType, safeFile)
            ?: error("Could not allocate transcode output file.")
        created.uri
    }

    /**
     * Writes an encrypted `.kurobackup` file directly into `<workspace>/backups/`.
     */
    fun writeBackupToWorkspace(treeUri: Uri, fileName: String, encryptedPayload: String): Result<Uri> = runCatching {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Workspace folder not accessible.")
        val backupDir = root.findFile(DIR_BACKUPS)?.takeIf { it.isDirectory }
            ?: root.createDirectory(DIR_BACKUPS)
            ?: error("Could not create backups directory.")
        val safeName = sanitizePathSegment(fileName, "kuro_backup.kurobackup")
        backupDir.findFile(safeName)?.delete()
        val doc = backupDir.createFile("application/octet-stream", safeName)
            ?: error("Could not create backup file.")
        context.contentResolver.openOutputStream(doc.uri)?.use { out ->
            out.write(encryptedPayload.toByteArray(Charsets.UTF_8))
        } ?: error("Failed writing backup bytes.")
        doc.uri
    }

    fun listWorkspaceBackups(treeUriString: String): List<WorkspaceBackupFile> {
        if (treeUriString.isBlank()) return emptyList()
        return runCatching {
            val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString)) ?: return emptyList()
            val backupDir = root.findFile(DIR_BACKUPS)?.takeIf { it.isDirectory } ?: return emptyList()
            backupDir.listFiles()
                .filter { !it.isDirectory && (it.name?.endsWith(".kurobackup") == true) }
                .sortedByDescending { it.lastModified() }
                .map {
                    WorkspaceBackupFile(
                        uriString = it.uri.toString(),
                        fileName = it.name.orEmpty(),
                        sizeBytes = it.length().coerceAtLeast(0L),
                        lastModifiedMs = it.lastModified().coerceAtLeast(0L)
                    )
                }
        }.getOrDefault(emptyList())
    }
}
