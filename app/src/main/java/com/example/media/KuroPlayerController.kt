package com.example.media

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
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
import com.example.data.model.AudioDspConfig
import com.example.data.model.AudioEqPreset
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
import kotlin.math.roundToLong
import kotlin.math.sin

@Immutable
data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean
)

@Immutable
data class SubtitleTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean
)

@Immutable
data class PlayerTelemetry(
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoFps: Float = 24f,
    val videoCodec: String = "—",
    val audioCodec: String = "—",
    val bitrateKbps: Int = 0,
    val bufferedPercent: Int = 0,
    val droppedFrames: Int = 0
)

@Immutable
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
    val isOfflineVault: Boolean = false,
    val isR2SharedStream: Boolean = false,
    val isLocalDirectSync: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val loopPointAMs: Long? = null,
    val loopPointBMs: Long? = null,
    val sleepTimerRemainingMs: Long = 0L,
    val eqPreset: AudioEqPreset = AudioEqPreset.FLAT,
    val audioDsp: AudioDspConfig = AudioDspConfig(),
    val volumeBoostPercent: Int = 100,
    val audioDelayMs: Long = 0L,
    val telemetry: PlayerTelemetry = PlayerTelemetry()
)

@OptIn(UnstableApi::class)
class KuroPlayerController(
    private val context: Context,
    private val vaultRepository: VaultRepository,
    private val scope: CoroutineScope,
    private val r2PlaybackUrlResolver: R2PlaybackUrlResolver? = null
) {
    private val _state = MutableStateFlow(PlayerUiSnapshot())
    val state: StateFlow<PlayerUiSnapshot> = _state.asStateFlow()

    /** Isolated high-frequency rhythm flow read only by draw-phase ambient glow & spectrum canvases. */
    private val _audioEnergyFlow = MutableStateFlow(0.22f)
    val audioEnergyFlow: StateFlow<Float> = _audioEnergyFlow.asStateFlow()

    var onMediaEnded: (() -> Unit)? = null

    private var player: ExoPlayer? = null
    private var visualizer: Visualizer? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var tickerJob: Job? = null
    private var r2RefreshJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var currentJwt: String = ""
    private var currentServerConfig: ServerConfig = ServerConfig()
    private var lowEndMode: Boolean = false
    private var hardwareAccel: Boolean = true
    private var pulsePhase = 0f
    private var currentEqPreset: AudioEqPreset = AudioEqPreset.FLAT
    private var currentBoostPercent: Int = 100
    private var currentDspConfig: AudioDspConfig = AudioDspConfig()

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
        releaseAudioEffects()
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
            .setUserAgent("KuroPlayer/1.0003 (Android; Media3)")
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
                    attachAudioEffectsSafe(exo.audioSessionId)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.value = _state.value.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = exo.duration.coerceAtLeast(0L)
                )
                if (playbackState == Player.STATE_ENDED) {
                    onMediaEnded?.invoke()
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _state.value = _state.value.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height,
                        telemetry = _state.value.telemetry.copy(
                            videoWidth = videoSize.width,
                            videoHeight = videoSize.height
                        )
                    )
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioOptions = mutableListOf<AudioTrackOption>()
                val subOptions = mutableListOf<SubtitleTrackOption>()
                var selectedVideoCodec = _state.value.telemetry.videoCodec
                var selectedVideoFps = _state.value.telemetry.videoFps
                var selectedAudioCodec = _state.value.telemetry.audioCodec
                var totalBitrate = 0

                tracks.groups.forEachIndexed { gIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> {
                            for (tIdx in 0 until group.length) {
                                if (group.isTrackSelected(tIdx)) {
                                    val fmt = group.getTrackFormat(tIdx)
                                    selectedVideoCodec = fmt.codecs ?: fmt.sampleMimeType?.substringAfter('/')?.uppercase() ?: "VIDEO"
                                    if (fmt.frameRate > 0f) selectedVideoFps = fmt.frameRate
                                    if (fmt.bitrate > 0) totalBitrate += fmt.bitrate
                                }
                            }
                        }
                        C.TRACK_TYPE_AUDIO -> {
                            for (tIdx in 0 until group.length) {
                                val format = group.getTrackFormat(tIdx)
                                val lang = format.language?.uppercase() ?: "UND"
                                val ch = if (format.channelCount > 0) "${format.channelCount}ch" else ""
                                val rate = if (format.sampleRate > 0) "${format.sampleRate / 1000}kHz" else ""
                                val codec = format.codecs ?: format.sampleMimeType?.substringAfter('/') ?: "Audio"
                                val label = listOf(lang, codec, ch, rate).filter { it.isNotBlank() }.joinToString(" • ")
                                val isSel = group.isTrackSelected(tIdx)
                                if (isSel) {
                                    selectedAudioCodec = label
                                    if (format.bitrate > 0) totalBitrate += format.bitrate
                                }
                                audioOptions.add(
                                    AudioTrackOption(
                                        groupIndex = gIdx,
                                        trackIndex = tIdx,
                                        label = label,
                                        selected = isSel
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
                    subtitleTracks = subOptions,
                    telemetry = _state.value.telemetry.copy(
                        videoCodec = selectedVideoCodec,
                        videoFps = selectedVideoFps,
                        audioCodec = selectedAudioCodec,
                        bitrateKbps = if (totalBitrate > 0) totalBitrate / 1000 else _state.value.telemetry.bitrateKbps
                    )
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
        KuroMediaSessionBridge.registerPlayer(exo)
        startTicker()
        return exo
    }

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
            isLocalDirectSync = isLocalDirectSync,
            loopPointAMs = null,
            loopPointBMs = null
        )

        if (resolvedUrl.startsWith("magnet:", ignoreCase = true)) {
            _state.value = _state.value.copy(
                errorMessage = "Configure your P2P / VPS Stream Bridge URL in Settings to stream magnet links directly."
            )
            return
        }

        scheduleProactiveR2Refresh(r2Ref)

        val exo = getOrCreatePlayer()
        exo.volume = 1f
        val metadata = MediaMetadata.Builder()
            .setTitle(title.ifBlank { "Kuro Media" })
            .setArtist("Kuro Theater")
            .apply {
                if (coverUrl.startsWith("http://") || coverUrl.startsWith("https://")) {
                    setArtworkUri(Uri.parse(coverUrl))
                }
            }
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(resolvedUrl))
            .setMediaMetadata(metadata)
            .build()
        exo.setMediaItem(mediaItem)
        exo.prepare()
        if (startPositionMs > 0L) {
            exo.seekTo(startPositionMs)
        }
        exo.playWhenReady = autoPlay
        KuroMediaSessionBridge.startServiceIfNeeded(context)
    }

    /**
     * Cleanly stops playback, releases active media item, and hides the mini-player pill.
     */
    fun stopAndClear() {
        r2RefreshJob?.cancel()
        sleepTimerJob?.cancel()
        player?.stop()
        player?.clearMediaItems()
        KuroMediaSessionBridge.stopServiceIfRunning(context)
        _state.value = _state.value.copy(
            mediaId = "",
            title = "",
            sourceUrl = "",
            coverUrl = "",
            isPlaying = false,
            isBuffering = false,
            positionMs = 0L,
            durationMs = 0L,
            embeddedSubtitleText = "",
            errorMessage = null,
            loopPointAMs = null,
            loopPointBMs = null,
            sleepTimerRemainingMs = 0L
        )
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

    fun setEqPreset(preset: AudioEqPreset) {
        currentEqPreset = preset
        _state.value = _state.value.copy(eqPreset = preset)
        applyEqPresetToHardware(preset)
    }

    fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        currentBoostPercent = clamped
        _state.value = _state.value.copy(volumeBoostPercent = clamped)
        applyLoudnessBoostToHardware(clamped)
    }

    fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-5000L, 5000L)
        _state.value = _state.value.copy(audioDelayMs = clamped)
    }

    fun setAudioDspConfig(config: AudioDspConfig) {
        currentDspConfig = config
        _state.value = _state.value.copy(audioDsp = config)
        applyDspToHardware(config)
    }

    // ─── A-B Loop Repeat ───
    fun setLoopPointA(posMs: Long = _state.value.positionMs) {
        val curB = _state.value.loopPointBMs
        _state.value = _state.value.copy(
            loopPointAMs = posMs.coerceAtLeast(0L),
            loopPointBMs = if (curB != null && curB <= posMs) null else curB
        )
    }

    fun setLoopPointB(posMs: Long = _state.value.positionMs) {
        val curA = _state.value.loopPointAMs ?: 0L
        if (posMs <= curA + 250L) return
        _state.value = _state.value.copy(loopPointAMs = curA, loopPointBMs = posMs)
    }

    fun clearAbLoop() {
        _state.value = _state.value.copy(loopPointAMs = null, loopPointBMs = null)
    }

    // ─── Frame-by-Frame Precision Stepping ───
    fun stepFrame(forward: Boolean) {
        val exo = player ?: return
        if (exo.isPlaying) exo.pause()
        val fps = _state.value.telemetry.videoFps.coerceIn(12f, 120f)
        val frameMs = (1000.0 / fps.toDouble()).roundToLong().coerceAtLeast(16L)
        val delta = if (forward) frameMs else -frameMs
        seekTo(exo.currentPosition + delta)
    }

    // ─── Sleep Timer with 5-Second Smooth Audio Fade-Out ───
    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            player?.volume = 1f
            _state.value = _state.value.copy(sleepTimerRemainingMs = 0L)
            return
        }
        val endMs = System.currentTimeMillis() + minutes * 60_000L
        sleepTimerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val remaining = (endMs - System.currentTimeMillis()).coerceAtLeast(0L)
                _state.value = _state.value.copy(sleepTimerRemainingMs = remaining)
                if (remaining in 1L..5_000L) {
                    player?.volume = (remaining / 5_000f).coerceIn(0.05f, 1f)
                }
                if (remaining <= 0L) {
                    player?.pause()
                    player?.volume = 1f
                    _state.value = _state.value.copy(sleepTimerRemainingMs = 0L)
                    break
                }
                delay(if (remaining <= 6_000L) 200L else 1_000L)
            }
        }
    }

    fun cancelSleepTimer() = startSleepTimer(0)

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

    private fun attachAudioEffectsSafe(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return

        // Hardware Equalizer
        if (equalizer == null) {
            runCatching {
                equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
                applyEqPresetToHardware(currentEqPreset)
            }
        }
        // LoudnessEnhancer Night Boost
        if (loudnessEnhancer == null) {
            runCatching {
                loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                applyLoudnessBoostToHardware(currentBoostPercent)
            }
        }
        // BassBoost Hardware DSP
        if (bassBoost == null) {
            runCatching {
                bassBoost = BassBoost(0, audioSessionId)
            }
        }
        // Spatial Virtualizer Hardware DSP
        if (virtualizer == null) {
            runCatching {
                @Suppress("DEPRECATION")
                virtualizer = Virtualizer(0, audioSessionId)
            }
        }
        // API 28+ DynamicsProcessing (Night Compressor & Loudness Normalizer)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dynamicsProcessing == null) {
            runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true, 1,
                    true, 1,
                    true, 1,
                    true
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, audioSessionId, cfg)
            }
        }
        applyDspToHardware(currentDspConfig)
        // Rhythm Visualizer (isolated to _audioEnergyFlow)
        if (!lowEndMode && visualizer == null) {
            runCatching {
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
                                _audioEnergyFlow.value = rms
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
            }
        }
    }

    private fun applyDspToHardware(config: AudioDspConfig) {
        runCatching {
            bassBoost?.let { bb ->
                val strength = config.bassBoostStrength.coerceIn(0, 1000).toShort()
                bb.setStrength(strength)
                bb.enabled = strength > 0
            }
        }
        runCatching {
            virtualizer?.let { virt ->
                val strength = config.virtualizerStrength.coerceIn(0, 1000).toShort()
                @Suppress("DEPRECATION")
                virt.setStrength(strength)
                virt.enabled = strength > 0
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                dynamicsProcessing?.let { dp ->
                    val active = config.nightCompressorEnabled || config.loudnessNormalizerEnabled
                    val limiter = DynamicsProcessing.Limiter(
                        true,
                        active,
                        0,
                        4.0f,   // attack ms
                        80.0f,  // release ms
                        if (config.nightCompressorEnabled) 6.0f else 2.5f, // compression ratio
                        if (config.nightCompressorEnabled) -18.0f else -8.0f, // threshold dB
                        if (config.loudnessNormalizerEnabled) 5.5f else 0.0f  // post-gain dB
                    )
                    dp.setLimiterAllChannelsTo(limiter)
                    dp.enabled = active
                }
            }
        }
    }

    private fun applyEqPresetToHardware(preset: AudioEqPreset) {
        val eq = equalizer ?: return
        runCatching {
            val bands = eq.numberOfBands.toInt().coerceAtLeast(1)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            for (b in 0 until bands) {
                val level = preset.bandLevelsMb.getOrElse(b) { 0 }.coerceIn(minMb, maxMb)
                eq.setBandLevel(b.toShort(), level.toShort())
            }
            eq.enabled = preset != AudioEqPreset.FLAT
        }
    }

    private fun applyLoudnessBoostToHardware(percent: Int) {
        val enhancer = loudnessEnhancer ?: return
        runCatching {
            val extra = (percent - 100).coerceIn(0, 100)
            if (extra <= 0) {
                enhancer.setTargetGain(0)
                enhancer.enabled = false
            } else {
                enhancer.setTargetGain(extra * 12)
                enhancer.enabled = true
            }
        }
    }

    private fun releaseAudioEffects() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        runCatching {
            equalizer?.enabled = false
            equalizer?.release()
        }
        equalizer = null
        runCatching {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        }
        loudnessEnhancer = null
        runCatching {
            bassBoost?.enabled = false
            bassBoost?.release()
        }
        bassBoost = null
        runCatching {
            virtualizer?.enabled = false
            virtualizer?.release()
        }
        virtualizer = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                dynamicsProcessing?.enabled = false
                dynamicsProcessing?.release()
            }
        }
        dynamicsProcessing = null
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val exo = player
                if (exo != null) {
                    val playing = exo.isPlaying
                    val curPos = exo.currentPosition.coerceAtLeast(0L)
                    val curDur = exo.duration.coerceAtLeast(0L)

                    // A-B Loop evaluation
                    val curState = _state.value
                    val loopA = curState.loopPointAMs
                    val loopB = curState.loopPointBMs
                    if (playing && loopA != null && loopB != null && curPos >= loopB) {
                        exo.seekTo(loopA)
                    }

                    // Smooth rhythm pulse isolated in _audioEnergyFlow
                    if (visualizer == null) {
                        pulsePhase += if (playing) 0.22f else 0.04f
                        val fallbackEnergy = if (playing) {
                            (0.45f + 0.35f * abs(sin(pulsePhase)) + 0.15f * abs(sin(pulsePhase * 2.3f))).coerceIn(0.15f, 1f)
                        } else {
                            0.18f
                        }
                        _audioEnergyFlow.value = fallbackEnergy
                    }

                    val dropped = exo.videoDecoderCounters?.droppedBufferCount ?: curState.telemetry.droppedFrames
                    _state.value = curState.copy(
                        positionMs = curPos,
                        durationMs = curDur,
                        isPlaying = playing,
                        telemetry = curState.telemetry.copy(
                            bufferedPercent = exo.bufferedPercentage,
                            droppedFrames = dropped
                        )
                    )
                }
                delay(if (lowEndMode) 450L else 120L)
            }
        }
    }

    fun release() {
        r2RefreshJob?.cancel()
        sleepTimerJob?.cancel()
        tickerJob?.cancel()
        releaseAudioEffects()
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
