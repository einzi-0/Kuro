package com.example.media

import android.content.Context
import android.media.audiofx.Visualizer
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.example.data.model.ServerConfig
import com.example.data.model.TranscodeProfile
import com.example.data.r2.R2PlaybackUrlResolver
import com.example.data.repository.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sin

data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean
)

data class SubtitleTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean
)

data class PlayerUiSnapshot(
    val mediaId: String = "",
    val title: String = "",
    val sourceUrl: String = "",
    val coverUrl: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val hardwareAccelEnabled: Boolean = true,
    val lowEndMode: Boolean = false,
    val transcodeProfile: TranscodeProfile = TranscodeProfile.ORIGINAL,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val subtitlesEnabled: Boolean = true,
    val embeddedSubtitleText: String = "",
    val errorMessage: String? = null,
    val audioEnergy: Float = 0.25f,
    val isOfflineVault: Boolean = false,
    val isR2SharedStream: Boolean = false,
    val isLocalDirectSync: Boolean = false
)

/**
 * Manages Jetpack Media3 ExoPlayer with:
 * - Direct Cloudflare R2 presigned watch-party streaming (`kuror2://`) with seamless URL renewal
 * - Cloudflare R2 static & VPS JWT Bearer authentication headers (auto-skipped on S3 SigV4 URLs)
 * - AES-256-GCM Encrypted Offline Vault playback (`kurovault://`)
 * - Hardware acceleration & Low-End Device buffer optimization
 * - VPS high-resolution audio transcode & P2P magnet relay URL routing
 * - Real-time audio rhythm energy feed for Obsidian Ambient Glow
 */
@OptIn(UnstableApi::class)
class KuroPlayerController(
    private val context: Context,
    private val vaultRepository: VaultRepository,
    private val scope: CoroutineScope,
    private val r2PlaybackUrlResolver: R2PlaybackUrlResolver? = null
) {
    private val _state = MutableStateFlow(PlayerUiSnapshot())
    val state: StateFlow<PlayerUiSnapshot> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var visualizer: Visualizer? = null
    private var tickerJob: Job? = null
    private var r2RefreshJob: Job? = null
    private var currentJwt: String = ""
    private var currentServerConfig: ServerConfig = ServerConfig()
    private var lowEndMode: Boolean = false
    private var hardwareAccel: Boolean = true
    private var pulsePhase = 0f

    fun getOrCreatePlayer(): ExoPlayer {
        player?.let { return it }
        return rebuildPlayer()
    }

    fun applyConfig(
        serverConfig: ServerConfig,
        lowEnd: Boolean,
        hwAccel: Boolean,
        transcodeProfile: TranscodeProfile
    ) {
        val needsRebuild = (serverConfig.jwtToken != currentJwt) ||
            (lowEnd != lowEndMode) ||
            (hwAccel != hardwareAccel)
        currentServerConfig = serverConfig
        currentJwt = serverConfig.jwtToken
        lowEndMode = lowEnd
        hardwareAccel = hwAccel
        _state.value = _state.value.copy(
            lowEndMode = lowEnd,
            hardwareAccelEnabled = hwAccel,
            transcodeProfile = transcodeProfile
        )
        if (needsRebuild && player != null) {
            val prevPos = player?.currentPosition ?: 0L
            val wasPlaying = player?.isPlaying == true
            val curSnapshot = _state.value
            rebuildPlayer()
            if (curSnapshot.sourceUrl.isNotBlank()) {
                loadAndPlay(
                    mediaId = curSnapshot.mediaId,
                    title = curSnapshot.title,
                    rawSourceUrl = curSnapshot.sourceUrl,
                    coverUrl = curSnapshot.coverUrl,
                    startPositionMs = prevPos,
                    autoPlay = wasPlaying
                )
            }
        }
    }

    private fun rebuildPlayer(): ExoPlayer {
        releaseVisualizer()
        player?.release()

        val okHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request()
                val reqBuilder = req.newBuilder()
                val skipBearer = R2PlaybackUrlResolver.shouldSkipBearerAuthHeader(
                    host = req.url.host,
                    encodedQuery = req.url.encodedQuery
                )
                if (currentJwt.isNotBlank() && !skipBearer) {
                    reqBuilder.header("Authorization", "Bearer $currentJwt")
                }
                chain.proceed(reqBuilder.build())
            }
            .build()

        val httpFactory = OkHttpDataSource.Factory(okHttp)
            .setUserAgent("KuroPlayer/1.0 (Android; Media3)")
        val defaultFactory = DefaultDataSource.Factory(context, httpFactory)
        val vaultFactory = vaultRepository.createDataSourceFactory()
        val r2ResolvingFactory = r2PlaybackUrlResolver?.let { resolver ->
            ResolvingDataSource.Factory(httpFactory, resolver.createMedia3Resolver())
        }

        val compositeFactory = DataSource.Factory {
            RoutingDataSource(
                vaultSource = vaultFactory.createDataSource(),
                r2SharedSource = r2ResolvingFactory?.createDataSource(),
                defaultSource = defaultFactory.createDataSource()
            )
        }

        val r2LoadErrorPolicy = object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                val httpErr = loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException
                val activeRef = R2PlaybackUrlResolver.parseKuroR2Uri(_state.value.sourceUrl)
                if (activeRef != null && httpErr != null && (httpErr.responseCode == 403 || httpErr.responseCode == 401)) {
                    // Presigned R2 GET URL expired mid-session: evict cached URL and retry at same byte offset
                    if (loadErrorInfo.errorCount <= 2) {
                        r2PlaybackUrlResolver?.invalidate(activeRef.roomCode, activeRef.mediaId)
                        return 300L
                    }
                    return C.TIME_UNSET
                }
                return super.getRetryDelayMsFor(loadErrorInfo)
            }
        }

        val loadControl = if (lowEndMode) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(4_000, 14_000, 750, 1_500)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(12_000, 45_000, 800, 1_800)
                .build()
        }

        val renderersFactory = DefaultRenderersFactory(context).apply {
            setExtensionRendererMode(
                if (hardwareAccel) {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                }
            )
            setEnableDecoderFallback(true)
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(compositeFactory)
            .setLoadErrorHandlingPolicy(r2LoadErrorPolicy)

        val exo = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.EXACT)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(isPlaying = isPlaying)
                if (isPlaying) {
                    attachVisualizerSafe(exo.audioSessionId)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.value = _state.value.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = exo.duration.coerceAtLeast(0L)
                )
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioOptions = mutableListOf<AudioTrackOption>()
                val subOptions = mutableListOf<SubtitleTrackOption>()
                tracks.groups.forEachIndexed { gIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            for (tIdx in 0 until group.length) {
                                val format = group.getTrackFormat(tIdx)
                                val lang = format.language?.uppercase() ?: "UND"
                                val ch = if (format.channelCount > 0) "${format.channelCount}ch" else ""
                                val rate = if (format.sampleRate > 0) "${format.sampleRate / 1000}kHz" else ""
                                val codec = format.codecs ?: format.sampleMimeType?.substringAfter('/') ?: "Audio"
                                val label = listOf(lang, codec, ch, rate).filter { it.isNotBlank() }.joinToString(" • ")
                                audioOptions.add(
                                    AudioTrackOption(
                                        groupIndex = gIdx,
                                        trackIndex = tIdx,
                                        label = label,
                                        selected = group.isTrackSelected(tIdx)
                                    )
                                )
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (tIdx in 0 until group.length) {
                                val format = group.getTrackFormat(tIdx)
                                val lang = format.language?.uppercase() ?: "UND"
                                val name = format.label?.takeIf { it.isNotBlank() }
                                val mime = format.sampleMimeType?.substringAfter('/')?.uppercase() ?: "SUB"
                                val label = listOfNotNull(name, lang, mime).distinct().joinToString(" • ")
                                subOptions.add(
                                    SubtitleTrackOption(
                                        groupIndex = gIdx,
                                        trackIndex = tIdx,
                                        label = label,
                                        selected = group.isTrackSelected(tIdx)
                                    )
                                )
                            }
                        }
                    }
                }
                _state.value = _state.value.copy(
                    audioTracks = audioOptions,
                    subtitleTracks = subOptions
                )
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                val text = cueGroup.cues
                    .mapNotNull { it.text?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    .distinct()
                    .joinToString("\n")
                _state.value = _state.value.copy(embeddedSubtitleText = text)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("KuroPlayer", "Playback error: ${error.errorCodeName}", error)
                _state.value = _state.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = error.localizedMessage ?: "Playback error (${error.errorCodeName})"
                )
            }
        })

        player = exo
        startTicker()
        return exo
    }

    /**
     * Resolves Cloudflare R2 paths, P2P magnet URIs (routed to configured P2P/VPS bridge),
     * VPS high-res audio transcoding profiles, or local `kurovault://` URIs.
     */
    fun resolveStreamUrl(rawUrl: String, profile: TranscodeProfile = _state.value.transcodeProfile): String {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("kurovault://") ||
            trimmed.startsWith("${R2PlaybackUrlResolver.SCHEME}://") ||
            trimmed.startsWith("content://") ||
            trimmed.startsWith("file://")
        ) {
            return trimmed
        }
        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            val bridge = currentServerConfig.p2pBridgeUrl.ifBlank { currentServerConfig.vpsBaseUrl }.trimEnd('/')
            return if (bridge.isNotBlank()) {
                "$bridge/p2p/stream?magnet=${URLEncoder.encode(trimmed, "UTF-8")}&audio=${profile.id}"
            } else {
                trimmed
            }
        }
        val baseUrl = if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            val r2 = currentServerConfig.r2BaseUrl.trimEnd('/')
            if (r2.isNotBlank()) "$r2/${trimmed.trimStart('/')}" else trimmed
        } else {
            trimmed
        }
        if (profile != TranscodeProfile.ORIGINAL && currentServerConfig.vpsBaseUrl.isNotBlank()) {
            val vps = currentServerConfig.vpsBaseUrl.trimEnd('/')
            return "$vps/transcode?src=${URLEncoder.encode(baseUrl, "UTF-8")}&profile=${profile.id}"
        }
        return baseUrl
    }

    fun loadAndPlay(
        mediaId: String,
        title: String,
        rawSourceUrl: String,
        coverUrl: String = "",
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
        isLocalDirectSync: Boolean = false
    ) {
        val resolvedUrl = resolveStreamUrl(rawSourceUrl)
        val isVault = resolvedUrl.startsWith("kurovault://")
        val r2Ref = R2PlaybackUrlResolver.parseKuroR2Uri(resolvedUrl)

        _state.value = _state.value.copy(
            mediaId = mediaId,
            title = title,
            sourceUrl = rawSourceUrl,
            coverUrl = coverUrl,
            errorMessage = null,
            embeddedSubtitleText = "",
            isOfflineVault = isVault,
            isR2SharedStream = r2Ref != null,
            isLocalDirectSync = isLocalDirectSync
        )

        if (resolvedUrl.startsWith("magnet:", ignoreCase = true)) {
            _state.value = _state.value.copy(
                errorMessage = "Configure your P2P / VPS Stream Bridge URL in Settings to stream magnet links directly."
            )
            return
        }

        scheduleProactiveR2Refresh(r2Ref)

        val exo = getOrCreatePlayer()
        val mediaItem = MediaItem.fromUri(Uri.parse(resolvedUrl))
        exo.setMediaItem(mediaItem)
        exo.prepare()
        if (startPositionMs > 0L) {
            exo.seekTo(startPositionMs)
        }
        exo.playWhenReady = autoPlay
    }

    fun retryPlayback() {
        val cur = _state.value
        if (cur.sourceUrl.isBlank()) return
        val r2Ref = R2PlaybackUrlResolver.parseKuroR2Uri(cur.sourceUrl)
        if (r2Ref != null) {
            r2PlaybackUrlResolver?.invalidate(r2Ref.roomCode, r2Ref.mediaId)
        }
        loadAndPlay(
            mediaId = cur.mediaId,
            title = cur.title,
            rawSourceUrl = cur.sourceUrl,
            coverUrl = cur.coverUrl,
            startPositionMs = cur.positionMs,
            autoPlay = true,
            isLocalDirectSync = cur.isLocalDirectSync
        )
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(subtitlesEnabled = enabled)
        player?.let { exo ->
            exo.trackSelectionParameters = exo.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
                .build()
        }
    }

    fun selectEmbeddedSubtitleTrack(groupIndex: Int, trackIndex: Int) {
        val exo = player ?: return
        val groups = exo.currentTracks.groups
        if (groupIndex !in groups.indices) return
        val group = groups[groupIndex]
        if (group.type != C.TRACK_TYPE_TEXT || trackIndex !in 0 until group.length) return
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
            .build()
        _state.value = _state.value.copy(subtitlesEnabled = true)
    }

    fun selectAudioTrack(groupIndex: Int, trackIndex: Int) {
        val exo = player ?: return
        val groups = exo.currentTracks.groups
        if (groupIndex !in groups.indices) return
        val group = groups[groupIndex]
        if (group.type != C.TRACK_TYPE_AUDIO || trackIndex !in 0 until group.length) return
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
            .build()
    }

    private fun scheduleProactiveR2Refresh(ref: com.example.data.r2.KuroR2MediaRef?) {
        r2RefreshJob?.cancel()
        val resolver = r2PlaybackUrlResolver ?: return
        if (ref == null) return
        r2RefreshJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val cached = resolver.getCachedEntry(ref.roomCode, ref.mediaId)
                val now = System.currentTimeMillis()
                val sleepMs = if (cached != null) {
                    (cached.renewAfterMs - now).coerceIn(15_000L, 25 * 60 * 1000L)
                } else {
                    60_000L
                }
                delay(sleepMs)
                runCatching {
                    resolver.resolveForStreaming(ref.roomCode, ref.mediaId, forceRefresh = true)
                }
            }
        }
    }

    fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun setPlaying(playing: Boolean) {
        val exo = player ?: return
        if (playing && !exo.isPlaying) exo.play()
        else if (!playing && exo.isPlaying) exo.pause()
    }

    fun seekTo(positionMs: Long) {
        val exo = player ?: return
        val maxDur = exo.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, maxDur)
        exo.seekTo(target)
        _state.value = _state.value.copy(positionMs = target)
    }

    fun seekBy(deltaMs: Long) {
        val exo = player ?: return
        seekTo(exo.currentPosition + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        player?.setPlaybackSpeed(clamped)
        _state.value = _state.value.copy(playbackSpeed = clamped)
    }

    fun selectTranscodeProfile(profile: TranscodeProfile) {
        val cur = _state.value
        _state.value = cur.copy(transcodeProfile = profile)
        if (cur.sourceUrl.isNotBlank() && !cur.isOfflineVault) {
            loadAndPlay(
                mediaId = cur.mediaId,
                title = cur.title,
                rawSourceUrl = cur.sourceUrl,
                coverUrl = cur.coverUrl,
                startPositionMs = cur.positionMs,
                autoPlay = cur.isPlaying
            )
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    private fun attachVisualizerSafe(audioSessionId: Int) {
        if (lowEndMode || audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        try {
            releaseVisualizer()
            val vis = Visualizer(audioSessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[0]
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, rate: Int) {
                            if (waveform == null || waveform.isEmpty()) return
                            var sum = 0.0
                            for (b in waveform) {
                                val centered = (b.toInt() and 0xFF) - 128
                                sum += abs(centered)
                            }
                            val rms = ((sum / waveform.size) / 64.0).toFloat().coerceIn(0.1f, 1f)
                            _state.value = _state.value.copy(audioEnergy = rms)
                        }
                        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) = Unit
                    },
                    Visualizer.getMaxCaptureRate() / 4,
                    true,
                    false
                )
                enabled = true
            }
            visualizer = vis
        } catch (_: Exception) {
            // Devices without RECORD_AUDIO permission fall back to smooth playback rhythm envelope
        }
    }

    private fun releaseVisualizer() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
        } finally {
            visualizer = null
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val exo = player
                if (exo != null) {
                    val playing = exo.isPlaying
                    pulsePhase += if (playing) 0.22f else 0.04f
                    val fallbackEnergy = if (playing) {
                        (0.45f + 0.35f * abs(sin(pulsePhase)) + 0.15f * abs(sin(pulsePhase * 2.3f))).coerceIn(0.15f, 1f)
                    } else {
                        0.18f
                    }
                    _state.value = _state.value.copy(
                        positionMs = exo.currentPosition.coerceAtLeast(0L),
                        durationMs = exo.duration.coerceAtLeast(0L),
                        isPlaying = playing,
                        audioEnergy = if (visualizer != null) _state.value.audioEnergy else fallbackEnergy
                    )
                }
                delay(if (lowEndMode) 450L else 180L)
            }
        }
    }

    fun release() {
        r2RefreshJob?.cancel()
        tickerJob?.cancel()
        releaseVisualizer()
        player?.release()
        player = null
    }

    private class RoutingDataSource(
        private val vaultSource: DataSource,
        private val r2SharedSource: DataSource?,
        private val defaultSource: DataSource
    ) : DataSource {
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
            vaultSource.addTransferListener(transferListener)
            r2SharedSource?.addTransferListener(transferListener)
            defaultSource.addTransferListener(transferListener)
        }

        override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
            active = when (dataSpec.uri.scheme) {
                "kurovault" -> vaultSource
                R2PlaybackUrlResolver.SCHEME -> r2SharedSource ?: defaultSource
                else -> defaultSource
            }
            return active!!.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        }

        override fun getUri(): Uri? = active?.uri

        override fun close() {
            active?.close()
            active = null
        }
    }
}
