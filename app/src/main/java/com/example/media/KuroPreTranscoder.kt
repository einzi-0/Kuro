package com.example.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.model.TranscodeProfile
import com.example.data.storage.KuroFolderManager
import com.example.notifications.KuroNotificationManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

@Immutable
data class PreTranscodeState(
    val active: Boolean = false,
    val mediaId: String = "",
    val title: String = "",
    val profileLabel: String = "",
    val progressPercent: Int = 0,
    val outputUriString: String = "",
    val statusText: String = "Idle",
    val completed: Boolean = false,
    val error: String? = null
)

/**
 * Hardware-accelerated Pre-Playback Video Transcoder built on AndroidX Media3 Transformer.
 *
 * Allows users to pre-transcode any MKV/MP4/stream into a device-friendly H.264/HEVC + AAC MP4
 * BEFORE opening playback, publishing live Android progress notifications and optionally saving
 * the transcoded output into the user's configured Kuro Workspace `transcodes/` folder.
 */
@UnstableApi
class KuroPreTranscoder(
    private val context: Context,
    private val folderManager: KuroFolderManager,
    private val notificationManager: KuroNotificationManager
) {
    private val _state = MutableStateFlow(PreTranscodeState())
    val state: StateFlow<PreTranscodeState> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTransformer: Transformer? = null
    private var progressRunnable: Runnable? = null

    fun startPreTranscode(
        mediaId: String,
        title: String,
        sourceUrl: String,
        profile: TranscodeProfile,
        workspaceTreeUriString: String,
        notifyProgress: Boolean = true,
        onCompleted: (outputUriString: String) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (sourceUrl.isBlank()) {
            onError("No source URL available to pre-transcode.")
            return
        }
        cancel()

        val safeName = KuroFolderManager.sanitizePathSegment(title, "kuro_video")
        val outputFileName = "${safeName}_${profile.name.lowercase()}.mp4"
        val cacheDir = File(context.cacheDir, "kuro_transcodes").apply { mkdirs() }
        val localOutFile = File(cacheDir, outputFileName).apply { if (exists()) delete() }

        val targetVideoMime = if (profile.isHevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
        val targetHeight = profile.targetHeightPx

        _state.value = PreTranscodeState(
            active = true,
            mediaId = mediaId,
            title = title,
            profileLabel = profile.label,
            progressPercent = 1,
            statusText = "Starting ${profile.label} hardware transcode…"
        )
        if (notifyProgress) {
            notificationManager.showTranscodeProgress(
                title = title,
                profileLabel = profile.label,
                progressPercent = 1,
                detail = "Preparing Media3 hardware encoder…"
            )
        }

        mainHandler.post {
            runCatching {
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(targetVideoMime)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            stopProgressPolling()
                            activeTransformer = null

                            // Optionally copy into user's configured Workspace `transcodes/` folder
                            var finalUriString = Uri.fromFile(localOutFile).toString()
                            if (workspaceTreeUriString.isNotBlank()) {
                                val copied = runCatching {
                                    val treeUri = Uri.parse(workspaceTreeUriString)
                                    val destDocUri = folderManager.createTranscodeDocument(treeUri, outputFileName).getOrThrow()
                                    context.contentResolver.openOutputStream(destDocUri)?.use { out ->
                                        localOutFile.inputStream().use { inp -> inp.copyTo(out, 64 * 1024) }
                                    }
                                    destDocUri.toString()
                                }.getOrNull()
                                if (!copied.isNullOrBlank()) {
                                    finalUriString = copied
                                    localOutFile.delete()
                                }
                            }

                            _state.value = PreTranscodeState(
                                active = false,
                                mediaId = mediaId,
                                title = title,
                                profileLabel = profile.label,
                                progressPercent = 100,
                                outputUriString = finalUriString,
                                statusText = "Ready to play (${profile.label})",
                                completed = true
                            )
                            if (notifyProgress) {
                                notificationManager.showTranscodeProgress(
                                    title = title,
                                    profileLabel = profile.label,
                                    progressPercent = 100,
                                    detail = "Pre-transcoded file ready in library",
                                    completed = true
                                )
                            }
                            onCompleted(finalUriString)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            stopProgressPolling()
                            activeTransformer = null
                            val msg = exportException.localizedMessage ?: "Hardware transcode failed"
                            _state.value = PreTranscodeState(
                                active = false,
                                mediaId = mediaId,
                                title = title,
                                profileLabel = profile.label,
                                progressPercent = 0,
                                statusText = msg,
                                completed = false,
                                error = msg
                            )
                            if (notifyProgress) {
                                notificationManager.showTranscodeProgress(
                                    title = title,
                                    profileLabel = profile.label,
                                    progressPercent = 0,
                                    detail = msg,
                                    failed = true
                                )
                            }
                            onError(msg)
                        }
                    })
                    .build()

                activeTransformer = transformer
                val mediaItem = MediaItem.fromUri(Uri.parse(sourceUrl))
                if (targetHeight > 0) {
                    val editedItem = EditedMediaItem.Builder(mediaItem)
                        .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(targetHeight))))
                        .build()
                    transformer.start(editedItem, localOutFile.absolutePath)
                } else {
                    transformer.start(mediaItem, localOutFile.absolutePath)
                }

                val holder = ProgressHolder()
                val poll = object : Runnable {
                    override fun run() {
                        val tr = activeTransformer ?: return
                        val stateInt = tr.getProgress(holder)
                        if (stateInt == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val pct = holder.progress.coerceIn(1, 99)
                            _state.value = _state.value.copy(
                                progressPercent = pct,
                                statusText = "Encoding ${profile.label} • $pct%"
                            )
                            if (notifyProgress) {
                                notificationManager.showTranscodeProgress(
                                    title = title,
                                    profileLabel = profile.label,
                                    progressPercent = pct,
                                    detail = "Encoding ${profile.label} before playback…"
                                )
                            }
                        }
                        mainHandler.postDelayed(this, 600L)
                    }
                }
                progressRunnable = poll
                mainHandler.postDelayed(poll, 500L)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Unable to start Media3 Transformer"
                _state.value = PreTranscodeState(
                    active = false,
                    mediaId = mediaId,
                    title = title,
                    profileLabel = profile.label,
                    statusText = msg,
                    error = msg
                )
                onError(msg)
            }
        }
    }

    fun cancel() {
        stopProgressPolling()
        mainHandler.post {
            runCatching { activeTransformer?.cancel() }
            activeTransformer = null
        }
        if (_state.value.active) {
            _state.value = PreTranscodeState(statusText = "Cancelled")
        }
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }
}
