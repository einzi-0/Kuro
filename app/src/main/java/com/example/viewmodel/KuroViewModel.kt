package com.example.viewmodel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.KuroBackupManager
import com.example.data.crypto.KuroCrypto
import com.example.data.crypto.SyncVaultCrypto
import com.example.data.library.BatchRenamePreviewItem
import com.example.data.library.LibrarySeriesOrganizer
import java.io.ByteArrayOutputStream
import com.example.data.local.CachedMediaEntity
import com.example.data.local.KuroDatabase
import com.example.data.local.KuroLocalPrefs
import com.example.data.local.KuroPreferences
import com.example.data.local.LibraryCategoryEntity
import com.example.data.local.LocalLibraryEntity
import com.example.data.local.LocalPlaylistEntity
import com.example.data.local.MediaBookmarkEntity
import androidx.compose.ui.graphics.ImageBitmap
import com.example.data.local.CachedChapterEntity
import com.example.data.local.CloudUpdateEntity
import com.example.data.local.DanmakuCommentEntity
import com.example.data.model.AudioDspConfig
import com.example.data.model.AudioEqPreset
import com.example.data.model.CastDevice
import com.example.data.model.ChapterType
import com.example.data.model.CloudBucketObject
import com.example.data.model.CloudPlaylist
import com.example.data.model.CloudUpdateItem
import com.example.data.model.DanmakuComment
import com.example.data.model.DanmakuConfig
import com.example.data.model.DanmakuMode
import com.example.data.model.DecryptedChatMessage
import com.example.data.model.DiscoveredLanRoom
import com.example.data.model.FloatingReactionEvent
import com.example.data.model.KuroThemePreset
import com.example.data.model.LanServerStatus
import com.example.data.model.LibraryItem
import com.example.data.model.LibrarySortOption
import com.example.data.model.LibraryViewMode
import com.example.data.model.LrcLine
import com.example.data.model.MediaBookmark
import com.example.data.model.MediaChapter
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
import com.example.data.model.NtpSyncMetrics
import com.example.data.model.ParticipantMatchStatus
import com.example.data.model.R2MediaStatus
import com.example.data.model.R2UploadPhase
import com.example.data.model.R2UploadUiState
import com.example.data.model.RoomParticipant
import com.example.data.model.ServerConfig
import com.example.data.model.StorageProfile
import com.example.data.model.StorageProviderType
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SyncHealthStatus
import com.example.data.model.TranscodeProfile
import com.example.data.model.UiState
import com.example.data.model.VideoAspectMode
import com.example.data.model.VideoColorGrade
import com.example.data.model.VideoLutPreset
import com.example.data.model.VoiceParticipant
import com.example.data.model.WatchPartyQueueItem
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMediaSource
import com.example.data.model.WatchRoomMode
import com.example.data.network.AniListApi
import com.example.data.network.R2WorkerApi
import com.example.data.network.ReleaseFilenameParser
import com.example.data.r2.R2MultipartUploadManager
import com.example.data.r2.R2PlaybackUrlResolver
import com.example.data.repository.KuroFirestoreRepository
import com.example.data.repository.PassphraseSyncRepository
import com.example.data.repository.StorageProfileRepository
import com.example.data.repository.SyncVaultSnapshot
import com.example.data.repository.VaultRepository
import com.example.data.s3.CloudAutoIndexer
import com.example.data.s3.S3ConnectionTestResult
import com.example.data.s3.S3SigV4Signer
import com.example.data.s3.UniversalS3Client
import com.example.data.work.CloudIndexerWorker
import com.example.data.storage.KuroFolderManager
import com.example.data.storage.WorkspaceBackupFile
import com.example.data.storage.WorkspaceSummary
import com.example.media.AniSkipClient
import com.example.media.AuthoritativePlaybackState
import com.example.media.CastDiscoveryManager
import com.example.media.FilmstripGenerator
import com.example.media.KuroLanHttpServer
import com.example.media.KuroPlayerController
import com.example.media.KuroPreTranscoder
import com.example.media.KuroTorrentServer
import com.example.media.LanNsdDiscoveryManager
import com.example.media.LoadedSubtitleTrack
import com.example.media.LocalMediaFingerprint
import com.example.media.LocalMediaFingerprinter
import com.example.media.LrcLyricsEngine
import com.example.media.MediaFingerprintMatcher
import com.example.media.MediaMatchEvaluation
import com.example.media.MkvChapterParser
import com.example.media.PlayerUiSnapshot
import com.example.media.PreTranscodeState
import com.example.media.SubtitleEngine
import com.example.media.TorrentServerState
import com.example.media.VoiceAudioController
import com.example.media.WatchPartySyncEngine
import com.example.notifications.KuroNotificationManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class KuroViewModel(
    private val appContext: Context,
    val currentUserId: String,
    private val firestoreRepo: KuroFirestoreRepository,
    private val database: KuroDatabase,
    private val preferences: KuroPreferences,
    private val aniListApi: AniListApi = AniListApi()
) : ViewModel() {

    companion object {
        private const val REACTION_PREFIX = "__KURO_REACT__:"
        val DEFAULT_CATEGORIES = listOf("Watching", "Plan to Watch", "Completed", "Favorites")

        fun factory(context: Context, profileId: String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appCtx = context.applicationContext
                    return KuroViewModel(
                        appContext = appCtx,
                        currentUserId = profileId,
                        firestoreRepo = KuroFirestoreRepository(appCtx, profileId),
                        database = KuroDatabase.getInstance(appCtx),
                        preferences = KuroPreferences(appCtx)
                    ) as T
                }
            }
    }

    val vaultRepository = VaultRepository(appContext, database.vaultDao())
    val storageProfileRepo = StorageProfileRepository(database.storageProfileDao())
    val passphraseSyncRepo = PassphraseSyncRepository(appContext, currentUserId)
    val universalS3Client = UniversalS3Client()
    val r2WorkerApi = R2WorkerApi(guestIdProvider = { currentUserId })
    val r2UploadManager = R2MultipartUploadManager(
        context = appContext,
        workerApi = r2WorkerApi,
        checkpointDao = database.r2UploadCheckpointDao()
    )

    val prefs: StateFlow<KuroLocalPrefs> = preferences.prefsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = KuroLocalPrefs()
    )

    val r2PlaybackUrlResolver = R2PlaybackUrlResolver(
        workerApi = r2WorkerApi,
        workerBaseUrlProvider = { prefs.value.serverConfig.r2WorkerBaseUrl }
    )

    val playerController = KuroPlayerController(
        context = appContext,
        vaultRepository = vaultRepository,
        scope = viewModelScope,
        r2PlaybackUrlResolver = r2PlaybackUrlResolver
    )
    val castManager = CastDiscoveryManager(appContext, viewModelScope)
    val voiceController = VoiceAudioController(viewModelScope)
    val filmstripGenerator = FilmstripGenerator(appContext)
    val lanHttpServer = KuroLanHttpServer(appContext)
    val lanNsdManager = LanNsdDiscoveryManager(appContext)
    val notificationManager = KuroNotificationManager(appContext)
    val folderManager = KuroFolderManager(appContext)
    val torrentServer = KuroTorrentServer(notificationManager)
    @OptIn(UnstableApi::class)
    val preTranscoder = KuroPreTranscoder(appContext, folderManager, notificationManager)
    private val cloudAutoIndexer = CloudAutoIndexer(
        s3Client = universalS3Client,
        aniListApi = aniListApi,
        cloudUpdatesDao = database.cloudUpdatesDao(),
        offlineMirrorDao = database.offlineMirrorDao()
    )

    val playerState: StateFlow<PlayerUiSnapshot> = playerController.state
    val audioEnergyFlow: StateFlow<Float> = playerController.audioEnergyFlow
    val torrentServerState: StateFlow<TorrentServerState> = torrentServer.state
    @OptIn(UnstableApi::class)
    val preTranscodeState: StateFlow<PreTranscodeState> = preTranscoder.state

    private val _workspaceSummary = MutableStateFlow(WorkspaceSummary())
    val workspaceSummary: StateFlow<WorkspaceSummary> = _workspaceSummary.asStateFlow()

    private val _workspaceBackups = MutableStateFlow<List<WorkspaceBackupFile>>(emptyList())
    val workspaceBackups: StateFlow<List<WorkspaceBackupFile>> = _workspaceBackups.asStateFlow()

    private val _isReindexingWorkspace = MutableStateFlow(false)
    val isReindexingWorkspace: StateFlow<Boolean> = _isReindexingWorkspace.asStateFlow()

    private val _isContextualBarActive = MutableStateFlow(false)
    val isContextualBarActive: StateFlow<Boolean> = _isContextualBarActive.asStateFlow()

    private val _isUploadingAvatar = MutableStateFlow(false)
    val isUploadingAvatar: StateFlow<Boolean> = _isUploadingAvatar.asStateFlow()

    fun setContextualBarActive(active: Boolean) {
        _isContextualBarActive.value = active
    }

    /**
     * Recomposition-isolated root shell config: only emits when theme/wizard/display flags change.
     */
    val shellConfig: StateFlow<KuroShellConfig> = prefs
        .map { p ->
            KuroShellConfig(
                themePreset = p.themePreset,
                customThemeEnabled = p.customThemeEnabled,
                customPrimaryArgb = p.customPrimaryArgb,
                customSecondaryArgb = p.customSecondaryArgb,
                customBackgroundArgb = p.customBackgroundArgb,
                lowEndMode = p.lowEndMode,
                audioReactiveGlow = p.audioReactiveGlow,
                highRefreshRateEnabled = p.highRefreshRateEnabled,
                autoRotateVideo = p.autoRotateVideo,
                setupWizardCompleted = p.setupWizardCompleted,
                pageTransitionStyle = p.pageTransitionStyle,
                blurEffectsEnabled = p.blurEffectsEnabled,
                swipeBetweenTabsEnabled = p.swipeBetweenTabsEnabled,
                swipeGestureSensitivity = p.swipeGestureSensitivity,
                playerGestureSensitivity = p.playerGestureSensitivity,
                reduceMotionEnabled = p.reduceMotionEnabled,
                autoEnterPipOnLeave = p.autoEnterPipOnLeave,
                keepScreenOnInPlayer = p.keepScreenOnInPlayer,
                showMiniPlayerProgressBar = p.showMiniPlayerProgressBar
            )
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), KuroShellConfig())

    /**
     * Recomposition-isolated mini-player summary: excludes fast-ticking positionMs/bufferedPercent
     * so 200ms playback ticks produce ZERO recompositions at the root app shell.
     */
    val miniPlayerSummary: StateFlow<MiniPlayerSummary> = playerState
        .map { snap ->
            MiniPlayerSummary(
                mediaId = snap.mediaId,
                title = snap.title,
                sourceUrl = snap.sourceUrl,
                isPlaying = snap.isPlaying,
                isOfflineVault = snap.isOfflineVault,
                videoWidth = snap.videoWidth,
                videoHeight = snap.videoHeight
            )
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), MiniPlayerSummary())

    val lanServerStatus: StateFlow<LanServerStatus> = lanHttpServer.status
    val discoveredLanRooms: StateFlow<List<DiscoveredLanRoom>> = lanNsdManager.discoveredRooms
    val isLanScanning: StateFlow<Boolean> = lanNsdManager.isScanning

    // Unified Upload State (supports BOTH direct on-device S3/R2 profiles and optional Worker)
    private val _directS3UploadState = MutableStateFlow(R2UploadUiState())
    val r2UploadState: StateFlow<R2UploadUiState> = MutableStateFlow(R2UploadUiState()).also { merged ->
        viewModelScope.launch {
            r2UploadManager.state.collect { workerState ->
                if (workerState.phase != R2UploadPhase.IDLE || _directS3UploadState.value.phase == R2UploadPhase.IDLE) {
                    merged.value = workerState
                }
            }
        }
        viewModelScope.launch {
            _directS3UploadState.collect { directState ->
                if (directState.phase != R2UploadPhase.IDLE) {
                    merged.value = directState
                }
            }
        }
    }.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _syncVaultState = MutableStateFlow(SyncVaultUiState())
    val syncVaultState: StateFlow<SyncVaultUiState> = _syncVaultState.asStateFlow()

    private var activeSyncKeys: SyncVaultCrypto.SyncVaultKeys? = null
    private var syncVaultObserverJob: Job? = null
    private var syncVaultInitializedFromPrefs = false

    private val _workerHealthStatus = MutableStateFlow<String?>(null)
    val workerHealthStatus: StateFlow<String?> = _workerHealthStatus.asStateFlow()

    private val _isFetchingMetadata = MutableStateFlow(false)
    val isFetchingMetadata: StateFlow<Boolean> = _isFetchingMetadata.asStateFlow()

    private val _loadedSubtitle = MutableStateFlow<LoadedSubtitleTrack?>(null)
    val loadedSubtitle: StateFlow<LoadedSubtitleTrack?> = _loadedSubtitle.asStateFlow()

    private val _secondarySubtitle = MutableStateFlow<LoadedSubtitleTrack?>(null)
    val secondarySubtitle: StateFlow<LoadedSubtitleTrack?> = _secondarySubtitle.asStateFlow()

    private val _aspectMode = MutableStateFlow(VideoAspectMode.ORIGINAL_FIT)
    val aspectMode: StateFlow<VideoAspectMode> = _aspectMode.asStateFlow()

    private val _colorGrade = MutableStateFlow(VideoColorGrade())
    val colorGrade: StateFlow<VideoColorGrade> = _colorGrade.asStateFlow()

    private val _bucketObjects = MutableStateFlow<UiState<List<CloudBucketObject>>>(UiState.Success(emptyList()))
    val bucketObjects: StateFlow<UiState<List<CloudBucketObject>>> = _bucketObjects.asStateFlow()

    private val _bucketCurrentPrefix = MutableStateFlow("")
    val bucketCurrentPrefix: StateFlow<String> = _bucketCurrentPrefix.asStateFlow()

    // --- LOCAL-FIRST ROOM DATA FLOWS ---

    val storageProfiles: StateFlow<List<StorageProfile>> = storageProfileRepo.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val libraryItems: StateFlow<List<LibraryItem>> = database.offlineMirrorDao().observeAllLibrary()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val libraryState: StateFlow<UiState<List<LibraryItem>>> = libraryItems
        .map<List<LibraryItem>, UiState<List<LibraryItem>>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))

    val playlistsState: StateFlow<UiState<List<CloudPlaylist>>> = database.offlineMirrorDao().observeAllPlaylists()
        .map<List<LocalPlaylistEntity>, UiState<List<CloudPlaylist>>> { list ->
            UiState.Success(list.map { it.toDomain() })
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))

    val categories: StateFlow<List<String>> = database.categoryDao().observeAll()
        .map { rows ->
            val custom = rows.map { it.name }
            (DEFAULT_CATEGORIES + custom).distinct()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DEFAULT_CATEGORIES)

    val bookmarks: StateFlow<List<MediaBookmark>> = database.bookmarkDao().observeAll()
        .map { rows ->
            rows.map {
                MediaBookmark(
                    id = it.id,
                    mediaId = it.mediaId,
                    mediaTitle = it.mediaTitle,
                    positionMs = it.positionMs,
                    note = it.note,
                    createdAtMs = it.createdAtMs
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val vaultItems: StateFlow<List<CachedMediaEntity>> = vaultRepository.observeVaultItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cloudUpdates: StateFlow<List<CloudUpdateItem>> = database.cloudUpdatesDao().observeRecent()
        .map { rows -> rows.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _isScanningCloudUpdates = MutableStateFlow(false)
    val isScanningCloudUpdates: StateFlow<Boolean> = _isScanningCloudUpdates.asStateFlow()

    private val _chapters = MutableStateFlow<List<MediaChapter>>(emptyList())
    val chapters: StateFlow<List<MediaChapter>> = _chapters.asStateFlow()

    private val _lrcLines = MutableStateFlow<List<LrcLine>>(emptyList())
    val lrcLines: StateFlow<List<LrcLine>> = _lrcLines.asStateFlow()

    private val _ntpMetrics = MutableStateFlow(NtpSyncMetrics())
    val ntpMetrics: StateFlow<NtpSyncMetrics> = _ntpMetrics.asStateFlow()

    private val _roomQueue = MutableStateFlow<List<WatchPartyQueueItem>>(emptyList())
    val roomQueue: StateFlow<List<WatchPartyQueueItem>> = _roomQueue.asStateFlow()

    private val _localDanmaku = MutableStateFlow<List<DanmakuComment>>(emptyList())
    private val _roomDanmaku = MutableStateFlow<List<DanmakuComment>>(emptyList())
    val danmakuComments: StateFlow<List<DanmakuComment>> = combine(_localDanmaku, _roomDanmaku) { local, remote ->
        (local + remote).distinctBy { it.id }.sortedBy { it.timeMs }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _canResumeDirectS3Upload = MutableStateFlow(false)
    val canResumeDirectS3Upload: StateFlow<Boolean> = _canResumeDirectS3Upload.asStateFlow()

    // --- WATCH PARTY & DIRECT PLAYBACK SYNC STATE ---

    private val _activeRoomCode = MutableStateFlow<String?>(null)
    val activeRoomCode: StateFlow<String?> = _activeRoomCode.asStateFlow()

    private val _roomPassphrase = MutableStateFlow("")
    val roomPassphrase: StateFlow<String> = _roomPassphrase.asStateFlow()

    private val _activeRoom = MutableStateFlow<WatchRoom?>(null)
    val activeRoom: StateFlow<WatchRoom?> = _activeRoom.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<DecryptedChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<DecryptedChatMessage>> = _chatMessages.asStateFlow()

    private val _floatingReactions = MutableStateFlow<List<FloatingReactionEvent>>(emptyList())
    val floatingReactions: StateFlow<List<FloatingReactionEvent>> = _floatingReactions.asStateFlow()

    private val _voiceParticipants = MutableStateFlow<List<VoiceParticipant>>(emptyList())
    val voiceParticipants: StateFlow<List<VoiceParticipant>> = _voiceParticipants.asStateFlow()

    private val _roomParticipants = MutableStateFlow<List<RoomParticipant>>(emptyList())
    val roomParticipants: StateFlow<List<RoomParticipant>> = _roomParticipants.asStateFlow()

    private val _localDirectUri = MutableStateFlow<Uri?>(null)
    val localDirectUri: StateFlow<Uri?> = _localDirectUri.asStateFlow()

    private val _localDirectFingerprint = MutableStateFlow<LocalMediaFingerprint?>(null)
    val localDirectFingerprint: StateFlow<LocalMediaFingerprint?> = _localDirectFingerprint.asStateFlow()

    private val _directMatchEvaluation = MutableStateFlow(
        MediaMatchEvaluation(
            status = ParticipantMatchStatus.NONE,
            reason = com.example.media.MediaMatchReason.MISSING_LOCAL_FILE,
            userFriendlyMessage = "No local video selected yet."
        )
    )
    val directMatchEvaluation: StateFlow<MediaMatchEvaluation> = _directMatchEvaluation.asStateFlow()

    private val _syncHealthStatus = MutableStateFlow(SyncHealthStatus.IDLE)
    val syncHealthStatus: StateFlow<SyncHealthStatus> = _syncHealthStatus.asStateFlow()

    private val _currentDriftMs = MutableStateFlow(0L)
    val currentDriftMs: StateFlow<Long> = _currentDriftMs.asStateFlow()

    private val _isAnalyzingLocalFile = MutableStateFlow(false)
    val isAnalyzingLocalFile: StateFlow<Boolean> = _isAnalyzingLocalFile.asStateFlow()

    private val _directSyncOverrideAllowed = MutableStateFlow(false)
    val directSyncOverrideAllowed: StateFlow<Boolean> = _directSyncOverrideAllowed.asStateFlow()

    private val _voiceJoined = MutableStateFlow(false)
    val voiceJoined: StateFlow<Boolean> = _voiceJoined.asStateFlow()

    private val _voiceMuted = MutableStateFlow(false)
    val voiceMuted: StateFlow<Boolean> = _voiceMuted.asStateFlow()

    private val _voiceDeafened = MutableStateFlow(false)
    val voiceDeafened: StateFlow<Boolean> = _voiceDeafened.asStateFlow()

    private val _activeCastDevice = MutableStateFlow<CastDevice?>(null)
    val activeCastDevice: StateFlow<CastDevice?> = _activeCastDevice.asStateFlow()

    private var roomObserverJob: Job? = null
    private var chatObserverJob: Job? = null
    private var voiceObserverJob: Job? = null
    private var participantsObserverJob: Job? = null
    private var queueObserverJob: Job? = null
    private var danmakuObserverJob: Job? = null
    private var localDanmakuObserverJob: Job? = null
    private var chapterExtractionJob: Job? = null
    private var voiceBeaconJob: Job? = null
    private var directSyncLoopJob: Job? = null
    private var directUploadJob: Job? = null
    private val s3UploadPauseRequested = AtomicBoolean(false)
    private var lastPausedUploadRoom: WatchRoom? = null
    private var lastPausedUploadProfile: StorageProfile? = null
    private var lastPausedUploadUri: Uri? = null
    private var lastPausedUploadCheckpointId: String = ""
    private var lastPausedUploadObjectKey: String = ""
    private var lastAppliedSyncVersion = -1L
    private var lastLoadedRoomMediaKey = ""
    private var lastLoadedLocalDirectUri = ""
    private var lastChapterSourceKey = ""
    private var seenReactionIds = HashSet<String>()
    private var lastProgressSavedMs = 0L

    init {
        detectLowEndHardwareDefault()

        playerController.onMediaEnded = {
            handlePlaybackEnded()
        }

        viewModelScope.launch {
            prefs.collect { p ->
                playerController.applyConfig(
                    serverConfig = p.serverConfig,
                    lowEnd = p.lowEndMode,
                    hwAccel = p.hardwareAcceleration,
                    transcodeProfile = p.transcodeProfile
                )
                playerController.setEqPreset(p.audioEqPreset)
                playerController.setVolumeBoostPercent(p.nightVolumeBoostPercent)
                playerController.setAudioDelayMs(p.audioDelayMs)
                playerController.setAudioDspConfig(p.audioDsp)
                _aspectMode.value = p.defaultAspectMode
                if (!syncVaultInitializedFromPrefs && p.syncVaultEnabled && p.syncVaultPassphrase.isNotBlank()) {
                    syncVaultInitializedFromPrefs = true
                    activateSyncVaultInternal(
                        rawPassphrase = p.syncVaultPassphrase,
                        pushLocalFirst = false,
                        silent = true
                    )
                }
            }
        }

        // Auto-extract MKV/AniSkip chapters, observe local Danmaku, and sync LAN HTTP companion snapshot
        viewModelScope.launch {
            playerState.collect { snap ->
                if (lanHttpServer.status.value.running) {
                    lanHttpServer.updateSyncSnapshot(
                        KuroLanHttpServer.SyncSnapshot(
                            title = snap.title.ifBlank { "Kuro LAN Theater" },
                            playing = snap.isPlaying,
                            positionMs = snap.positionMs,
                            durationMs = snap.durationMs,
                            playbackSpeed = snap.playbackSpeed,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
                val sourceKey = "${snap.mediaId}|${snap.sourceUrl}"
                if (snap.sourceUrl.isNotBlank() && sourceKey != lastChapterSourceKey) {
                    lastChapterSourceKey = sourceKey
                    loadChaptersForActiveMedia(snap)
                    observeLocalDanmakuForMedia(snap.mediaId.ifBlank { snap.title })
                } else if (snap.sourceUrl.isBlank() && lastChapterSourceKey.isNotBlank()) {
                    lastChapterSourceKey = ""
                    _chapters.value = emptyList()
                    _lrcLines.value = emptyList()
                    localDanmakuObserverJob?.cancel()
                    _localDanmaku.value = emptyList()
                }
            }
        }

        // Periodic local progress & watch-time analytics persistence
        viewModelScope.launch(Dispatchers.IO) {
            var tickCount = 0
            while (isActive) {
                delay(5_000L)
                val snap = playerState.value
                if (snap.isPlaying && snap.mediaId.isNotBlank()) {
                    tickCount++
                    val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val watchPctThreshold = (prefs.value.markWatchedPercent.coerceIn(75, 98)) / 100f
                    val completedNow = snap.durationMs > 0L && (snap.positionMs.toFloat() / snap.durationMs.toFloat()) >= watchPctThreshold
                    if (abs(snap.positionMs - lastProgressSavedMs) >= 4_000L) {
                        lastProgressSavedMs = snap.positionMs
                        val now = System.currentTimeMillis()
                        database.offlineMirrorDao().updateProgress(
                            id = snap.mediaId,
                            positionMs = snap.positionMs,
                            durationMs = snap.durationMs,
                            watched = completedNow,
                            updatedAtMs = now
                        )
                        activeSyncKeys?.let { keys ->
                            passphraseSyncRepo.pushProgress(
                                keys = keys,
                                record = SyncVaultCrypto.SyncProgressRecord(
                                    mediaId = snap.mediaId,
                                    title = snap.title,
                                    positionMs = snap.positionMs,
                                    durationMs = snap.durationMs,
                                    completed = completedNow,
                                    updatedAtMs = now
                                )
                            )
                        }
                    }
                    if (tickCount % 2 == 0) {
                        preferences.recordWatchAnalytics(
                            deltaWatchMs = 10_000L,
                            completedEpisode = false,
                            dayKey = dayKey
                        )
                    }
                }
            }
        }

        // Live Android Notification: Cloud S3/R2 Upload Progress
        viewModelScope.launch {
            var lastNotifiedPct = -1
            var lastPhase: R2UploadPhase? = null
            r2UploadState.collect { up ->
                if (!prefs.value.notifyUploadProgress) {
                    if (lastPhase != null && lastPhase != R2UploadPhase.IDLE) {
                        notificationManager.cancelUploadNotification()
                    }
                    lastPhase = up.phase
                    return@collect
                }
                val pct = (up.progressFraction * 100f).toInt().coerceIn(0, 100)
                when (up.phase) {
                    R2UploadPhase.INITIALIZING, R2UploadPhase.UPLOADING, R2UploadPhase.COMPLETING -> {
                        if (pct != lastNotifiedPct || up.phase != lastPhase) {
                            lastNotifiedPct = pct
                            val speedMb = if (up.bytesPerSecond > 0L) {
                                String.format(Locale.US, " • %.1f MB/s", up.bytesPerSecond / 1_048_576.0)
                            } else ""
                            val parts = if (up.totalParts > 0) "Part ${up.completedParts}/${up.totalParts}" else up.providerLabel
                            notificationManager.showUploadProgress(
                                fileName = up.fileName.ifBlank { "Watch Party video" },
                                progressPercent = pct,
                                detail = "$parts$speedMb"
                            )
                        }
                    }
                    R2UploadPhase.COMPLETED -> {
                        if (lastPhase != R2UploadPhase.COMPLETED) {
                            notificationManager.showUploadProgress(
                                fileName = up.fileName.ifBlank { "Watch Party video" },
                                progressPercent = 100,
                                detail = "Uploaded to ${up.providerLabel.ifBlank { "Cloud" }}",
                                completed = true
                            )
                        }
                    }
                    R2UploadPhase.FAILED -> {
                        if (lastPhase != R2UploadPhase.FAILED) {
                            notificationManager.showUploadProgress(
                                fileName = up.fileName.ifBlank { "Upload" },
                                progressPercent = pct,
                                detail = up.errorMessage ?: "Upload failed",
                                failed = true
                            )
                        }
                    }
                    R2UploadPhase.PAUSED -> {
                        if (lastPhase != R2UploadPhase.PAUSED) {
                            notificationManager.showUploadProgress(
                                fileName = up.fileName.ifBlank { "Upload" },
                                progressPercent = pct,
                                detail = "Paused at $pct% — resume in Watch Party"
                            )
                        }
                    }
                    R2UploadPhase.IDLE, R2UploadPhase.CANCELLED -> {
                        if (lastPhase != null && lastPhase != R2UploadPhase.IDLE && lastPhase != R2UploadPhase.COMPLETED) {
                            notificationManager.cancelUploadNotification()
                        }
                        lastNotifiedPct = -1
                    }
                }
                lastPhase = up.phase
            }
        }

        // Live Android Notification: Offline KRV2 Vault Download Progress
        viewModelScope.launch {
            var activeDownloadingIds = emptySet<String>()
            var lastDownloadPct = -1
            vaultItems.collect { items ->
                if (!prefs.value.notifyDownloadProgress) {
                    activeDownloadingIds = emptySet()
                    return@collect
                }
                val downloading = items.filter { it.downloadState == "DOWNLOADING" || it.downloadState == "QUEUED" }
                if (downloading.isNotEmpty()) {
                    val primary = downloading.first()
                    val pct = (primary.progress * 100f).toInt().coerceIn(0, 100)
                    if (pct != lastDownloadPct || primary.itemId !in activeDownloadingIds) {
                        lastDownloadPct = pct
                        val queueNote = if (downloading.size > 1) " (+${downloading.size - 1} queued)" else ""
                        notificationManager.showDownloadProgress(
                            title = primary.title,
                            progressPercent = pct,
                            detail = "Encrypting KRV2 offline cache$queueNote"
                        )
                    }
                    activeDownloadingIds = downloading.map { it.itemId }.toSet()
                } else if (activeDownloadingIds.isNotEmpty()) {
                    val finished = items.firstOrNull { it.itemId in activeDownloadingIds && it.downloadState == "ENCRYPTED" }
                    val failedItem = items.firstOrNull { it.itemId in activeDownloadingIds && it.downloadState == "FAILED" }
                    if (finished != null) {
                        notificationManager.showDownloadProgress(
                            title = finished.title,
                            progressPercent = 100,
                            detail = "Saved in encrypted KRV2 Vault",
                            completed = true
                        )
                    } else if (failedItem != null) {
                        notificationManager.showDownloadProgress(
                            title = failedItem.title,
                            progressPercent = 0,
                            detail = "Download failed — tap to retry",
                            failed = true
                        )
                    }
                    activeDownloadingIds = emptySet()
                    lastDownloadPct = -1
                }
            }
        }

        // Workspace folder summary & backups watcher
        viewModelScope.launch {
            prefs.map { it.workspaceTreeUri }.distinctUntilChanged().collect { uriStr ->
                refreshWorkspaceInfoInternal(uriStr)
            }
        }
    }

    private fun detectLowEndHardwareDefault() {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.isLowRamDevice == true) {
            viewModelScope.launch { preferences.setLowEndMode(true) }
        }
    }

    private fun handlePlaybackEnded() {
        val snap = playerState.value
        if (snap.mediaId.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val now = System.currentTimeMillis()
                database.offlineMirrorDao().updateProgress(
                    id = snap.mediaId,
                    positionMs = snap.durationMs,
                    durationMs = snap.durationMs,
                    watched = true,
                    updatedAtMs = now
                )
                activeSyncKeys?.let { keys ->
                    passphraseSyncRepo.pushProgress(
                        keys = keys,
                        record = SyncVaultCrypto.SyncProgressRecord(
                            mediaId = snap.mediaId,
                            title = snap.title,
                            positionMs = snap.durationMs,
                            durationMs = snap.durationMs,
                            completed = true,
                            updatedAtMs = now
                        )
                    )
                }
                preferences.recordWatchAnalytics(0L, completedEpisode = true, dayKey = dayKey)
            }
        }
        val upNext = LibrarySeriesOrganizer.findUpNextEpisode(snap.mediaId, libraryItems.value)
        if (upNext != null && _activeRoom.value == null && prefs.value.autoPlayNextEpisode) {
            playLibraryItem(upNext)
            showToast("Auto-playing next: ${upNext.title}")
        }
    }

    fun showToast(message: String) {
        _toastMessage.value = message
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun isCurrentUserRoomHost(room: WatchRoom? = _activeRoom.value): Boolean =
        room != null && room.hostUid == currentUserId

    fun activeDisplayLabel(): String {
        val p = prefs.value.profile
        return p.displayName.ifBlank { p.formattedHandle }
    }

    // ─── PROFILE & SETUP WIZARD ───

    fun updateProfile(
        username: String,
        displayName: String,
        bio: String,
        avatarUri: String,
        avatarPresetId: Int
    ) {
        viewModelScope.launch {
            preferences.saveLocalProfile(username, displayName, bio, avatarUri, avatarPresetId)
            publishActiveRoomParticipantPresence()
            showToast("Profile updated (${KuroPreferences.sanitizeUsername(username)})")
        }
    }

    /**
     * Compresses the selected profile icon to max 512x512 JPEG and uploads it directly to the
     * user's configured Cloudflare R2 / S3 storage profile so Watch Party viewers can see it.
     */
    fun uploadProfileAvatarToR2(imageUri: Uri, targetProfile: StorageProfile? = null) {
        val profile = targetProfile
            ?: storageProfiles.value.firstOrNull { it.isDefault && it.isConfiguredForS3 }
            ?: storageProfiles.value.firstOrNull { it.isConfiguredForS3 }
        if (profile == null) {
            showToast("Configure an R2/S3 profile in Studio first to upload your icon")
            return
        }
        if (_isUploadingAvatar.value) return
        viewModelScope.launch {
            _isUploadingAvatar.value = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rawBytes = appContext.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                        ?: error("Unable to open image")
                    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                        ?: error("Unsupported image format")
                    val maxDim = 512
                    val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                        val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                        val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
                        val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(decoded, w, h, true).also {
                            if (it !== decoded) decoded.recycle()
                        }
                    } else decoded
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
                    scaled.recycle()
                    val jpegBytes = out.toByteArray()
                    val safeUid = currentUserId.replace(Regex("[^A-Za-z0-9_\\-]"), "").ifBlank { "viewer" }
                    val objectKey = "avatars/$safeUid.jpg"
                    universalS3Client.putObjectBytes(
                        profile = profile,
                        objectKey = objectKey,
                        bytes = jpegBytes,
                        contentType = "image/jpeg"
                    ).getOrThrow()
                }
            }
            _isUploadingAvatar.value = false
            result.onSuccess { uploaded ->
                val cur = prefs.value.profile
                preferences.saveLocalProfile(
                    username = cur.username,
                    displayName = cur.displayName,
                    bio = cur.bio,
                    avatarUri = imageUri.toString(),
                    avatarPresetId = cur.avatarPresetId
                )
                preferences.setProfileAvatarCloudUrl(uploaded.playbackUrl)
                publishActiveRoomParticipantPresence()
                showToast("Profile icon uploaded to ${profile.name}")
            }.onFailure { err ->
                showToast("Avatar upload failed: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    fun completeSetupWizard() {
        viewModelScope.launch {
            preferences.setSetupWizardCompleted(true)
        }
    }

    fun reopenSetupWizard() {
        viewModelScope.launch {
            preferences.setSetupWizardCompleted(false)
        }
    }

    // ─── SHARED CROSS-DEVICE PASSPHRASE SYNC VAULT (ZERO-LOGIN E2EE FIRESTORE) ───

    fun generateAndEnableSyncVault() {
        val generated = SyncVaultCrypto.generateSyncPassphrase()
        activateSyncVaultInternal(
            rawPassphrase = generated,
            pushLocalFirst = true,
            silent = false
        )
    }

    fun linkSyncVaultPassphrase(passphrase: String) {
        val clean = SyncVaultCrypto.normalizePassphrase(passphrase)
        if (clean.length < 8) {
            showToast("Sync passphrase must be at least 8 characters")
            return
        }
        activateSyncVaultInternal(
            rawPassphrase = clean,
            pushLocalFirst = true,
            silent = false
        )
    }

    fun syncVaultNow() {
        val keys = activeSyncKeys
        if (keys == null) {
            showToast("Enable or link a Cross-Device Sync Vault first")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _syncVaultState.value = _syncVaultState.value.copy(isSyncing = true, statusSummary = "Syncing encrypted vault…")
            val pullRes = passphraseSyncRepo.pullFullSnapshot(keys)
            pullRes.onSuccess { snapshot ->
                mergeRemoteVaultSnapshot(snapshot)
            }
            val pushLib = passphraseSyncRepo.pushLibraryItems(keys, libraryItems.value)
            bookmarks.value.forEach { bm ->
                passphraseSyncRepo.pushBookmark(keys, bm, deleted = false, updatedAtMs = bm.createdAtMs)
            }
            val now = System.currentTimeMillis()
            preferences.updateSyncVaultLastSynced(now)
            val summary = if (pullRes.isSuccess && pushLib.isSuccess) {
                "Synced ${libraryItems.value.size} items • ${bookmarks.value.size} bookmarks"
            } else {
                "Offline cache active • will retry automatically"
            }
            _syncVaultState.value = _syncVaultState.value.copy(
                isSyncing = false,
                lastSyncedAtMs = now,
                statusSummary = summary
            )
            withContext(Dispatchers.Main) {
                showToast(summary)
            }
        }
    }

    fun unlinkSyncVault() {
        syncVaultObserverJob?.cancel()
        syncVaultObserverJob = null
        activeSyncKeys = null
        _syncVaultState.value = SyncVaultUiState()
        viewModelScope.launch {
            preferences.saveSyncVaultConfig(enabled = false, passphrase = "", lastSyncedAtMs = 0L)
            showToast("Unlinked Cross-Device Sync Vault (local data kept)")
        }
    }

    private fun activateSyncVaultInternal(rawPassphrase: String, pushLocalFirst: Boolean, silent: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val keys = runCatching { SyncVaultCrypto.deriveVaultKeys(rawPassphrase) }.getOrElse { err ->
                withContext(Dispatchers.Main) {
                    if (!silent) showToast(err.localizedMessage ?: "Invalid sync passphrase")
                }
                return@launch
            }
            _syncVaultState.value = SyncVaultUiState(
                enabled = true,
                passphrase = keys.normalizedPassphrase,
                isSyncing = true,
                statusSummary = "Verifying E2EE vault…"
            )
            val manifestRes = passphraseSyncRepo.ensureVaultManifest(keys)
            if (manifestRes.isFailure) {
                val msg = manifestRes.exceptionOrNull()?.localizedMessage ?: "Sync vault unreachable"
                _syncVaultState.value = SyncVaultUiState(
                    enabled = true,
                    passphrase = keys.normalizedPassphrase,
                    isSyncing = false,
                    statusSummary = "Offline: $msg"
                )
                activeSyncKeys = keys
                preferences.saveSyncVaultConfig(enabled = true, passphrase = keys.normalizedPassphrase)
                if (!silent) withContext(Dispatchers.Main) { showToast("Saved locally • will sync when online") }
                return@launch
            }

            activeSyncKeys = keys
            preferences.saveSyncVaultConfig(enabled = true, passphrase = keys.normalizedPassphrase)

            // 1. Pull and merge remote state first
            val pulled = passphraseSyncRepo.pullFullSnapshot(keys).getOrNull()
            if (pulled != null) {
                mergeRemoteVaultSnapshot(pulled)
            }

            // 2. Push local sanitized items & bookmarks
            if (pushLocalFirst) {
                passphraseSyncRepo.pushLibraryItems(keys, libraryItems.value)
                bookmarks.value.forEach { bm ->
                    passphraseSyncRepo.pushBookmark(keys, bm, deleted = false, updatedAtMs = bm.createdAtMs)
                }
            }

            val now = System.currentTimeMillis()
            preferences.updateSyncVaultLastSynced(now)
            val isNew = manifestRes.getOrDefault(false)
            val summary = if (isNew) {
                "Vault created • ${libraryItems.value.size} items encrypted"
            } else {
                "Linked • ${pulled?.library?.size ?: 0} remote items merged"
            }
            _syncVaultState.value = SyncVaultUiState(
                enabled = true,
                passphrase = keys.normalizedPassphrase,
                isSyncing = false,
                statusSummary = summary,
                lastSyncedAtMs = now
            )

            // 3. Observe live updates from future Windows/Linux/Web/Android Kuro clients
            syncVaultObserverJob?.cancel()
            syncVaultObserverJob = viewModelScope.launch(Dispatchers.IO) {
                passphraseSyncRepo.observeVaultSnapshot(keys)
                    .catch { }
                    .collect { remoteSnap ->
                        mergeRemoteVaultSnapshot(remoteSnap)
                    }
            }

            if (!silent) {
                withContext(Dispatchers.Main) {
                    showToast(summary)
                }
            }
        }
    }

    private suspend fun mergeRemoteVaultSnapshot(snapshot: SyncVaultSnapshot) {
        val dao = database.offlineMirrorDao()
        val bmDao = database.bookmarkDao()

        // 1. Merge Library items via LWW while preserving local SAF URIs
        for (remote in snapshot.library) {
            val localEntity = dao.getLibraryItemById(remote.id)
            val localRecord = localEntity?.let {
                SyncVaultCrypto.SyncLibraryRecord(
                    id = it.id,
                    title = it.title,
                    rawFilename = it.rawFilename,
                    sourceUrl = it.sourceUrl,
                    sourceType = it.sourceType,
                    releaseGroup = it.releaseGroup,
                    resolution = it.resolution,
                    episodeNumber = it.episodeNumber,
                    anilistId = it.anilistId,
                    coverUrl = it.coverUrl,
                    bannerUrl = it.bannerUrl,
                    synopsis = it.synopsis,
                    genres = it.genresCsv.split("|").filter { g -> g.isNotBlank() },
                    mediaKind = it.mediaKind,
                    category = it.category,
                    watched = it.watched,
                    lastPositionMs = it.lastPositionMs,
                    durationMs = it.durationMs,
                    updatedAtMs = it.updatedAtMs,
                    deleted = false
                )
            }
            val merged = SyncVaultCrypto.mergeLibraryLww(localRecord, remote)
            if (merged.deleted) {
                if (localEntity != null && remote.updatedAtMs >= localEntity.updatedAtMs) {
                    dao.deleteLibraryItem(merged.id)
                }
            } else if (localEntity == null || merged.updatedAtMs > localEntity.updatedAtMs || merged.lastPositionMs != localEntity.lastPositionMs) {
                dao.upsertLibraryItem(
                    LocalLibraryEntity(
                        id = merged.id,
                        userId = currentUserId,
                        title = merged.title,
                        rawFilename = merged.rawFilename,
                        sourceUrl = merged.sourceUrl,
                        sourceType = merged.sourceType,
                        releaseGroup = merged.releaseGroup,
                        resolution = merged.resolution,
                        episodeNumber = merged.episodeNumber,
                        anilistId = merged.anilistId,
                        coverUrl = merged.coverUrl,
                        bannerUrl = merged.bannerUrl,
                        synopsis = merged.synopsis,
                        genresCsv = merged.genres.joinToString("|"),
                        mediaKind = merged.mediaKind,
                        lastPositionMs = merged.lastPositionMs,
                        durationMs = merged.durationMs,
                        pendingSync = false,
                        updatedAtMs = merged.updatedAtMs,
                        category = merged.category.ifBlank { "Watching" },
                        watched = merged.watched,
                        storageProfileId = localEntity?.storageProfileId.orEmpty(),
                        storageObjectKey = localEntity?.storageObjectKey.orEmpty()
                    )
                )
            }
        }

        // 2. Merge Watch Progress records via LWW
        for (remotePrg in snapshot.progress) {
            if (remotePrg.deleted) continue
            val localEntity = dao.getLibraryItemById(remotePrg.mediaId) ?: continue
            val localPrg = SyncVaultCrypto.SyncProgressRecord(
                mediaId = localEntity.id,
                title = localEntity.title,
                positionMs = localEntity.lastPositionMs,
                durationMs = localEntity.durationMs,
                completed = localEntity.watched,
                updatedAtMs = localEntity.updatedAtMs
            )
            val merged = SyncVaultCrypto.mergeProgressLww(localPrg, remotePrg)
            if (merged.updatedAtMs > localEntity.updatedAtMs || merged.positionMs != localEntity.lastPositionMs || merged.completed != localEntity.watched) {
                dao.updateProgress(
                    id = localEntity.id,
                    positionMs = merged.positionMs,
                    durationMs = maxOf(localEntity.durationMs, merged.durationMs),
                    watched = merged.completed,
                    updatedAtMs = merged.updatedAtMs
                )
            }
        }

        // 3. Merge Bookmarks via LWW + tombstones
        val localBookmarks = bmDao.observeAll().first().associateBy { it.id }
        for (remoteBm in snapshot.bookmarks) {
            val local = localBookmarks[remoteBm.id]?.let {
                SyncVaultCrypto.SyncBookmarkRecord(
                    id = it.id,
                    mediaId = it.mediaId,
                    mediaTitle = it.mediaTitle,
                    positionMs = it.positionMs,
                    note = it.note,
                    createdAtMs = it.createdAtMs,
                    updatedAtMs = it.createdAtMs,
                    deleted = false
                )
            }
            val merged = SyncVaultCrypto.mergeBookmarkLww(local, remoteBm)
            if (merged.deleted) {
                if (local != null) bmDao.deleteById(merged.id)
            } else if (local == null || merged.updatedAtMs > local.updatedAtMs) {
                bmDao.upsert(
                    MediaBookmarkEntity(
                        id = merged.id,
                        mediaId = merged.mediaId,
                        mediaTitle = merged.mediaTitle,
                        positionMs = merged.positionMs,
                        note = merged.note,
                        createdAtMs = merged.createdAtMs.takeIf { it > 0L } ?: merged.updatedAtMs
                    )
                )
            }
        }
    }

    // ─── UNIVERSAL CLOUD STORAGE PROFILES & BUCKET BROWSER ───

    fun saveStorageProfile(profile: StorageProfile, onSaved: (StorageProfile) -> Unit = {}) {
        viewModelScope.launch {
            val saved = storageProfileRepo.saveProfile(profile)
            if (saved.providerType == StorageProviderType.CLOUDFLARE_WORKER && saved.endpointUrl.isNotBlank()) {
                val cur = prefs.value.serverConfig
                preferences.saveServerConfig(cur.copy(r2WorkerBaseUrl = saved.endpointUrl))
            }
            onSaved(saved)
            showToast("Saved ${saved.name} (${saved.providerType.shortBadge})")
        }
    }

    fun deleteStorageProfile(id: String) {
        viewModelScope.launch {
            storageProfileRepo.deleteProfile(id)
            showToast("Storage profile removed")
        }
    }

    fun setDefaultStorageProfile(id: String) {
        viewModelScope.launch {
            storageProfileRepo.setDefaultProfile(id)
            showToast("Default storage updated")
        }
    }

    fun testStorageProfile(profile: StorageProfile, onResult: (S3ConnectionTestResult) -> Unit = {}) {
        viewModelScope.launch {
            val result = if (profile.providerType == StorageProviderType.CLOUDFLARE_WORKER) {
                val start = System.currentTimeMillis()
                val workerRes = r2WorkerApi.checkHealth(profile.endpointUrl)
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                workerRes.fold(
                    onSuccess = { health ->
                        S3ConnectionTestResult(
                            ok = true,
                            latencyMs = latency,
                            summary = "Worker online • ${health.service.ifBlank { "R2" }} (${latency}ms)"
                        )
                    },
                    onFailure = { err ->
                        S3ConnectionTestResult(
                            ok = false,
                            latencyMs = latency,
                            summary = err.localizedMessage ?: "Worker check failed"
                        )
                    }
                )
            } else {
                universalS3Client.testConnection(profile)
            }
            if (profile.id.isNotBlank()) {
                storageProfileRepo.updateTestResult(profile.id, result.latencyMs, result.summary)
            }
            onResult(result)
            showToast(result.summary)
        }
    }

    fun browseBucket(profile: StorageProfile, prefix: String = "") {
        _bucketCurrentPrefix.value = prefix
        _bucketObjects.value = UiState.Loading
        viewModelScope.launch {
            val res = universalS3Client.listObjects(profile, prefix)
            _bucketObjects.value = res.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "Failed to list bucket objects") }
            )
        }
    }

    fun buildPlaybackUrlForBucketObject(profile: StorageProfile, objectKey: String): String {
        return S3SigV4Signer.buildPlaybackUrl(profile, objectKey)
    }

    fun playBucketObject(profile: StorageProfile, obj: CloudBucketObject) {
        val url = buildPlaybackUrlForBucketObject(profile, obj.key)
        val parsed = ReleaseFilenameParser.parse(obj.displayName)
        playerController.loadAndPlay(
            mediaId = "s3_${obj.key.hashCode()}",
            title = parsed.cleanTitle.ifBlank { obj.displayName },
            rawSourceUrl = url
        )
    }

    fun importBucketObjectToLibrary(profile: StorageProfile, obj: CloudBucketObject, category: String = "Watching") {
        val playbackUrl = buildPlaybackUrlForBucketObject(profile, obj.key)
        addMediaItem(
            rawFilenameOrTitle = obj.displayName,
            sourceUrl = playbackUrl,
            sourceType = profile.providerType.toMediaSourceType(),
            mediaKind = if (obj.displayName.lowercase().endsWith(".flac") ||
                obj.displayName.lowercase().endsWith(".mp3") ||
                obj.displayName.lowercase().endsWith(".opus")
            ) MediaKind.AUDIO else MediaKind.VIDEO,
            category = category,
            storageProfileId = profile.id,
            storageObjectKey = obj.key
        )
    }

    // ─── LIBRARY, CATEGORIES, BOOKMARKS & PLAYLISTS (LOCAL-FIRST ROOM) ───

    fun addMediaItem(
        rawFilenameOrTitle: String,
        sourceUrl: String,
        sourceType: MediaSourceType,
        mediaKind: MediaKind = MediaKind.VIDEO,
        category: String = "Watching",
        storageProfileId: String = "",
        storageObjectKey: String = ""
    ) {
        viewModelScope.launch {
            _isFetchingMetadata.value = true
            val parsed = ReleaseFilenameParser.parse(rawFilenameOrTitle.ifBlank { sourceUrl.substringAfterLast('/') })
            val aniMeta = if (prefs.value.autoEnrichAniListOnImport && mediaKind == MediaKind.VIDEO && parsed.cleanTitle.length >= 2) {
                aniListApi.searchAnime(parsed.cleanTitle)
            } else null

            val itemId = "lib_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val now = System.currentTimeMillis()
            val entity = LocalLibraryEntity(
                id = itemId,
                userId = currentUserId,
                title = aniMeta?.title ?: parsed.cleanTitle,
                rawFilename = rawFilenameOrTitle.trim(),
                sourceUrl = sourceUrl.trim(),
                sourceType = sourceType.name,
                releaseGroup = parsed.releaseGroup,
                resolution = parsed.resolution,
                episodeNumber = parsed.episodeNumber,
                anilistId = aniMeta?.anilistId ?: 0,
                coverUrl = aniMeta?.coverUrl.orEmpty(),
                bannerUrl = aniMeta?.bannerUrl.orEmpty(),
                synopsis = aniMeta?.synopsis.orEmpty(),
                genresCsv = aniMeta?.genres?.joinToString("|").orEmpty(),
                mediaKind = mediaKind.name,
                lastPositionMs = 0L,
                durationMs = 0L,
                pendingSync = false,
                updatedAtMs = now,
                category = category.ifBlank { "Watching" },
                watched = false,
                storageProfileId = storageProfileId,
                storageObjectKey = storageObjectKey
            )
            withContext(Dispatchers.IO) {
                database.offlineMirrorDao().upsertLibraryItem(entity)
            }
            _isFetchingMetadata.value = false
            showToast(if (aniMeta != null) "Added ${aniMeta.title} with AniList metadata" else "Added ${entity.title}")
        }
    }

    fun addLocalFileToLibrary(uri: Uri, category: String = "Watching") {
        viewModelScope.launch {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = resolveContentDisplayName(uri)
            val isAudio = displayName.lowercase().let {
                it.endsWith(".mp3") || it.endsWith(".flac") || it.endsWith(".wav") || it.endsWith(".opus") || it.endsWith(".m4a")
            }
            addMediaItem(
                rawFilenameOrTitle = displayName,
                sourceUrl = uri.toString(),
                sourceType = MediaSourceType.LOCAL_SAF,
                mediaKind = if (isAudio) MediaKind.AUDIO else MediaKind.VIDEO,
                category = category
            )
        }
    }

    fun deleteLibraryItem(itemId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.offlineMirrorDao().deleteLibraryItem(itemId)
            activeSyncKeys?.let { keys ->
                passphraseSyncRepo.pushLibraryTombstone(keys, itemId)
            }
        }
        showToast("Removed from library")
    }

    /**
     * Manual entry creation — does NOT require picking a file or folder.
     * Supports creating full series placeholders, manual episodes, or direct stream entries.
     */
    fun addManualLibraryEntry(
        title: String,
        rawFilename: String = "",
        sourceUrl: String = "",
        episodeNumber: Int = 0,
        category: String = "Watching",
        releaseGroup: String = "",
        resolution: String = "",
        coverUrl: String = "",
        bannerUrl: String = "",
        synopsis: String = "",
        genres: List<String> = emptyList(),
        mediaKind: MediaKind = MediaKind.VIDEO,
        watched: Boolean = false
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            showToast("Enter a title first")
            return
        }
        viewModelScope.launch {
            val cleanUrl = sourceUrl.trim()
            val inferredSourceType = when {
                cleanUrl.startsWith("content://", ignoreCase = true) ||
                    cleanUrl.startsWith("file://", ignoreCase = true) -> MediaSourceType.LOCAL_SAF
                cleanUrl.startsWith("magnet:", ignoreCase = true) -> MediaSourceType.P2P_TORRENT
                cleanUrl.startsWith("http://", ignoreCase = true) ||
                    cleanUrl.startsWith("https://", ignoreCase = true) -> MediaSourceType.WEBDAV_HTTP
                else -> MediaSourceType.LOCAL_SAF
            }
            val now = System.currentTimeMillis()
            val itemId = "lib_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val epFile = rawFilename.trim().ifBlank {
                if (episodeNumber > 0) "$cleanTitle - ${episodeNumber.toString().padStart(2, '0')}" else cleanTitle
            }
            val entity = LocalLibraryEntity(
                id = itemId,
                userId = currentUserId,
                title = cleanTitle,
                rawFilename = epFile,
                sourceUrl = cleanUrl,
                sourceType = inferredSourceType.name,
                releaseGroup = releaseGroup.trim(),
                resolution = resolution.trim(),
                episodeNumber = episodeNumber.coerceAtLeast(0),
                anilistId = 0,
                coverUrl = coverUrl.trim(),
                bannerUrl = bannerUrl.trim(),
                synopsis = synopsis.trim(),
                genresCsv = genres.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("|"),
                mediaKind = mediaKind.name,
                lastPositionMs = 0L,
                durationMs = 0L,
                pendingSync = false,
                updatedAtMs = now,
                category = category.ifBlank { "Watching" },
                watched = watched,
                storageProfileId = "",
                storageObjectKey = ""
            )
            withContext(Dispatchers.IO) {
                database.offlineMirrorDao().upsertLibraryItem(entity)
                activeSyncKeys?.let { keys ->
                    passphraseSyncRepo.pushLibraryItems(keys, listOf(entity.toDomain()))
                }
            }
            showToast("Added \"$cleanTitle\" to library")
        }
    }

    /**
     * Complete editing of any single LibraryItem (title, filename, episode #, URL, artwork, synopsis, genres, watched).
     */
    fun updateLibraryItemFull(updated: LibraryItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val finalItem = updated.copy(updatedAtMs = now)
            database.offlineMirrorDao().upsertLibraryItem(finalItem.toEntity(currentUserId))
            activeSyncKeys?.let { keys ->
                passphraseSyncRepo.pushLibraryItems(keys, listOf(finalItem))
            }
            withContext(Dispatchers.Main) {
                showToast("Saved changes to ${finalItem.title}")
            }
        }
    }

    /**
     * Edits shared series metadata (title, category, release group, cover, banner, synopsis, genres)
     * across all episodes belonging to a series shelf.
     */
    fun updateSeriesMetadata(
        episodes: List<LibraryItem>,
        newTitle: String,
        newCategory: String,
        newCoverUrl: String,
        newBannerUrl: String,
        newSynopsis: String,
        newGenres: List<String>,
        newReleaseGroup: String
    ) {
        if (episodes.isEmpty()) return
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val updatedItems = episodes.mapNotNull { ep ->
                val row = database.offlineMirrorDao().getLibraryItemById(ep.id) ?: return@mapNotNull null
                val next = row.copy(
                    title = cleanTitle,
                    category = newCategory.ifBlank { row.category },
                    coverUrl = newCoverUrl.trim(),
                    bannerUrl = newBannerUrl.trim(),
                    synopsis = newSynopsis.trim(),
                    genresCsv = newGenres.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("|"),
                    releaseGroup = newReleaseGroup.trim().ifBlank { row.releaseGroup },
                    updatedAtMs = now
                )
                database.offlineMirrorDao().upsertLibraryItem(next)
                next.toDomain()
            }
            activeSyncKeys?.let { keys ->
                if (updatedItems.isNotEmpty()) {
                    passphraseSyncRepo.pushLibraryItems(keys, updatedItems)
                }
            }
            withContext(Dispatchers.Main) {
                showToast("Updated series \"$cleanTitle\" (${updatedItems.size} entries)")
            }
        }
    }

    /**
     * Applies a Batch Renamer preview list to Room metadata and optionally renames underlying
     * SAF Workspace files using `DocumentFile.renameTo`.
     */
    fun applyBatchRename(
        previews: List<BatchRenamePreviewItem>,
        alsoRenameWorkspaceFiles: Boolean
    ) {
        val changed = previews.filter { it.changed }
        if (changed.isEmpty()) {
            showToast("No items changed")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            var renamedMetadataCount = 0
            var renamedFileCount = 0
            val syncedList = mutableListOf<LibraryItem>()

            changed.forEach { entry ->
                val row = database.offlineMirrorDao().getLibraryItemById(entry.item.id) ?: return@forEach
                var nextSourceUrl = row.sourceUrl
                if (alsoRenameWorkspaceFiles && row.sourceUrl.startsWith("content://", ignoreCase = true)) {
                    runCatching {
                        val doc = DocumentFile.fromSingleUri(appContext, Uri.parse(row.sourceUrl))
                        if (doc != null && doc.canWrite() && doc.renameTo(entry.newFilename)) {
                            renamedFileCount++
                            nextSourceUrl = doc.uri.toString()
                        }
                    }
                }
                val updatedRow = row.copy(
                    rawFilename = entry.newFilename,
                    title = entry.newTitle.ifBlank { row.title },
                    episodeNumber = entry.newEpisodeNumber,
                    sourceUrl = nextSourceUrl,
                    updatedAtMs = now
                )
                database.offlineMirrorDao().upsertLibraryItem(updatedRow)
                syncedList.add(updatedRow.toDomain())
                renamedMetadataCount++
            }
            activeSyncKeys?.let { keys ->
                if (syncedList.isNotEmpty()) passphraseSyncRepo.pushLibraryItems(keys, syncedList)
            }
            val msg = if (alsoRenameWorkspaceFiles && renamedFileCount > 0) {
                "Renamed $renamedMetadataCount entries ($renamedFileCount files on disk)"
            } else {
                "Batch renamed $renamedMetadataCount entries"
            }
            withContext(Dispatchers.Main) { showToast(msg) }
        }
    }

    /**
     * Multi-option Removal Engine for Hold Contextual Action Mode:
     * - LIBRARY_ONLY: removes database metadata entries only
     * - LIBRARY_AND_VAULT: also purges encrypted KRV2 offline cache
     * - LIBRARY_AND_SOURCE: also attempts deleting the underlying SAF/local file OR R2/S3 cloud object
     */
    fun removeLibraryItems(items: List<LibraryItem>, scope: MediaRemovalScope) {
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var removedVault = 0
            var removedSource = 0
            val profilesById = storageProfiles.value.associateBy { it.id }

            items.forEach { item ->
                database.offlineMirrorDao().deleteLibraryItem(item.id)
                activeSyncKeys?.let { keys ->
                    passphraseSyncRepo.pushLibraryTombstone(keys, item.id)
                }

                if (scope == MediaRemovalScope.LIBRARY_AND_VAULT || scope == MediaRemovalScope.LIBRARY_AND_SOURCE) {
                    val hasVault = vaultItems.value.any { it.itemId == item.id }
                    if (hasVault) {
                        runCatching {
                            vaultRepository.cancelBackgroundDownload(item.id)
                            vaultRepository.removeVaultItem(item.id)
                        }
                        removedVault++
                    }
                }

                if (scope == MediaRemovalScope.LIBRARY_AND_SOURCE) {
                    val url = item.sourceUrl.trim()
                    when {
                        url.startsWith("content://", ignoreCase = true) -> {
                            runCatching {
                                val doc = DocumentFile.fromSingleUri(appContext, Uri.parse(url))
                                if (doc != null && doc.delete()) removedSource++
                            }
                        }
                        url.startsWith("file://", ignoreCase = true) -> {
                            runCatching {
                                val path = Uri.parse(url).path
                                if (!path.isNullOrBlank() && File(path).delete()) removedSource++
                            }
                        }
                        item.storageProfileId.isNotBlank() && item.storageObjectKey.isNotBlank() -> {
                            val sp = profilesById[item.storageProfileId]
                            if (sp != null && sp.isConfiguredForS3) {
                                val delRes = universalS3Client.deleteObject(sp, item.storageObjectKey)
                                if (delRes.isSuccess) removedSource++
                            }
                        }
                    }
                }
            }

            val summary = when (scope) {
                MediaRemovalScope.LIBRARY_ONLY -> "Removed ${items.size} ${if (items.size == 1) "item" else "items"} from library"
                MediaRemovalScope.LIBRARY_AND_VAULT -> "Removed ${items.size} from library & $removedVault vault cache"
                MediaRemovalScope.LIBRARY_AND_SOURCE -> "Removed ${items.size} from library ($removedSource source deleted)"
            }
            withContext(Dispatchers.Main) { showToast(summary) }
        }
    }

    fun setItemsWatched(items: List<LibraryItem>, watched: Boolean) {
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            items.forEach { item ->
                database.offlineMirrorDao().setWatched(item.id, watched, now)
                activeSyncKeys?.let { keys ->
                    passphraseSyncRepo.pushProgress(
                        keys = keys,
                        record = SyncVaultCrypto.SyncProgressRecord(
                            mediaId = item.id,
                            title = item.title,
                            positionMs = if (watched && item.durationMs > 0L) item.durationMs else item.lastPositionMs,
                            durationMs = item.durationMs,
                            completed = watched,
                            updatedAtMs = now
                        )
                    )
                }
            }
            withContext(Dispatchers.Main) {
                showToast(if (watched) "Marked ${items.size} watched" else "Marked ${items.size} unwatched")
            }
        }
    }

    fun toggleEpisodeWatched(item: LibraryItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val newWatched = !item.isCompleted
            database.offlineMirrorDao().setWatched(
                id = item.id,
                watched = newWatched,
                updatedAtMs = now
            )
            activeSyncKeys?.let { keys ->
                passphraseSyncRepo.pushProgress(
                    keys = keys,
                    record = SyncVaultCrypto.SyncProgressRecord(
                        mediaId = item.id,
                        title = item.title,
                        positionMs = if (newWatched && item.durationMs > 0L) item.durationMs else item.lastPositionMs,
                        durationMs = item.durationMs,
                        completed = newWatched,
                        updatedAtMs = now
                    )
                )
            }
        }
    }

    fun updateSeriesCategory(episodes: List<LibraryItem>, newCategory: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            episodes.forEach { ep ->
                val entity = database.offlineMirrorDao().getLibraryItemById(ep.id) ?: return@forEach
                database.offlineMirrorDao().upsertLibraryItem(
                    entity.copy(category = newCategory, updatedAtMs = now)
                )
            }
        }
        showToast("Moved to $newCategory")
    }

    fun refreshSeriesMetadata(episodes: List<LibraryItem>) {
        if (episodes.isEmpty()) return
        viewModelScope.launch {
            _isFetchingMetadata.value = true
            val queryTitle = LibrarySeriesOrganizer.displaySeriesTitle(episodes.first())
            val meta = aniListApi.searchAnime(queryTitle)
            if (meta != null) {
                withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    episodes.forEach { ep ->
                        val row = database.offlineMirrorDao().getLibraryItemById(ep.id) ?: return@forEach
                        database.offlineMirrorDao().upsertLibraryItem(
                            row.copy(
                                anilistId = meta.anilistId,
                                coverUrl = meta.coverUrl,
                                bannerUrl = meta.bannerUrl,
                                synopsis = meta.synopsis,
                                genresCsv = meta.genres.joinToString("|"),
                                updatedAtMs = now
                            )
                        )
                    }
                }
                showToast("Synced AniList artwork & synopsis for ${meta.title}")
            } else {
                showToast("No AniList match found for $queryTitle")
            }
            _isFetchingMetadata.value = false
        }
    }

    fun addCustomCategory(name: String) {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            database.categoryDao().insert(
                LibraryCategoryEntity(
                    name = clean,
                    sortOrder = 10,
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
        showToast("Created category \"$clean\"")
    }

    fun deleteCustomCategory(name: String) {
        if (name in DEFAULT_CATEGORIES) {
            showToast("Default categories cannot be deleted")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            database.categoryDao().deleteByName(name)
        }
        showToast("Removed category \"$name\"")
    }

    fun createPlaylist(name: String, description: String, itemIds: List<String>) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val entity = LocalPlaylistEntity(
                id = "pl_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                userId = currentUserId,
                name = clean,
                description = description.trim(),
                coverUrl = "",
                itemIdsCsv = itemIds.joinToString(","),
                collaborative = false,
                pendingSync = false,
                updatedAtMs = System.currentTimeMillis()
            )
            database.offlineMirrorDao().upsertPlaylist(entity)
        }
        showToast("Playlist \"$clean\" created")
    }

    fun deletePlaylist(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.offlineMirrorDao().deletePlaylist(id)
        }
        showToast("Playlist deleted")
    }

    fun addBookmarkForCurrentPlayback(note: String) {
        val snap = playerState.value
        if (snap.mediaId.isBlank() && snap.title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val bm = MediaBookmark(
                id = "bm_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                mediaId = snap.mediaId.ifBlank { snap.title },
                mediaTitle = snap.title.ifBlank { "Media" },
                positionMs = snap.positionMs,
                note = note.trim().take(120),
                createdAtMs = now
            )
            database.bookmarkDao().upsert(
                MediaBookmarkEntity(
                    id = bm.id,
                    mediaId = bm.mediaId,
                    mediaTitle = bm.mediaTitle,
                    positionMs = bm.positionMs,
                    note = bm.note,
                    createdAtMs = bm.createdAtMs
                )
            )
            activeSyncKeys?.let { keys ->
                passphraseSyncRepo.pushBookmark(keys, bm, deleted = false, updatedAtMs = now)
            }
        }
        showToast("Bookmark saved")
    }

    fun deleteBookmark(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = bookmarks.value.firstOrNull { it.id == id }
            database.bookmarkDao().deleteById(id)
            activeSyncKeys?.let { keys ->
                val tombstone = existing ?: MediaBookmark(id = id, mediaId = "", mediaTitle = "", positionMs = 0L, note = "", createdAtMs = 0L)
                passphraseSyncRepo.pushBookmark(keys, tombstone, deleted = true, updatedAtMs = System.currentTimeMillis())
            }
        }
    }

    // ─── PLAYBACK & SUBTITLES ───

    fun playLibraryItem(item: LibraryItem) {
        viewModelScope.launch {
            val p = prefs.value
            val startPos = when {
                item.isCompleted -> 0L
                item.lastPositionMs < p.resumeThresholdSeconds * 1000L -> 0L
                else -> item.lastPositionMs
            }

            // Direct Magnet / Torrent Stream: automatically spin up KuroTorrentServer on localhost!
            if (item.sourceUrl.startsWith("magnet:", ignoreCase = true)) {
                val res = withContext(Dispatchers.IO) {
                    torrentServer.startForMagnet(
                        magnetUri = item.sourceUrl,
                        p2pBridgeBaseUrl = p.serverConfig.p2pBridgeUrl,
                        preferredPort = p.torrentServerPort,
                        notifyProgress = p.notifyTorrentServer
                    )
                }
                res.onSuccess { st ->
                    playerController.loadAndPlay(
                        mediaId = item.id,
                        title = item.title.ifBlank { st.title },
                        rawSourceUrl = st.localStreamUrl,
                        coverUrl = item.coverUrl,
                        startPositionMs = startPos
                    )
                    if (!p.rememberPlaybackSpeed) {
                        playerController.setPlaybackSpeed(p.defaultPlaybackSpeed)
                    }
                    showToast("Torrent server active on port ${st.port} (${st.peersDiscovered} peers)")
                }.onFailure { err ->
                    showToast("Torrent start failed: ${err.localizedMessage ?: "invalid magnet"}")
                }
                return@launch
            }

            // Re-sign fresh URL on demand if this library item belongs to an S3 storage profile!
            val freshUrl = if (item.storageProfileId.isNotBlank() && item.storageObjectKey.isNotBlank()) {
                val sp = storageProfileRepo.getProfileById(item.storageProfileId)
                if (sp != null && sp.isConfiguredForS3) {
                    S3SigV4Signer.buildPlaybackUrl(sp, item.storageObjectKey)
                } else item.sourceUrl
            } else {
                val cached = vaultItems.value.firstOrNull { it.itemId == item.id && it.downloadState == "ENCRYPTED" }
                if (cached != null) "kurovault://${item.id}" else item.sourceUrl
            }

            playerController.loadAndPlay(
                mediaId = item.id,
                title = item.title,
                rawSourceUrl = freshUrl,
                coverUrl = item.coverUrl,
                startPositionMs = startPos
            )
            if (!p.rememberPlaybackSpeed) {
                playerController.setPlaybackSpeed(p.defaultPlaybackSpeed)
            }
        }
    }

    // ─── v1.0005 DIRECT TORRENT / MAGNET STREAMING SERVER ───

    fun playOrAddMagnetStream(
        magnetUri: String,
        category: String = "Watching",
        playImmediately: Boolean = true,
        onReadyToPlay: () -> Unit = {}
    ) {
        val clean = magnetUri.trim()
        val parsed = KuroTorrentServer.parseMagnetUri(clean)
        if (parsed == null) {
            showToast("Enter a valid magnet:?xt=urn:btih:... link")
            return
        }
        viewModelScope.launch {
            val existing = libraryItems.value.firstOrNull {
                it.sourceUrl.equals(clean, ignoreCase = true) ||
                    it.sourceUrl.contains(parsed.infoHashHex, ignoreCase = true)
            }
            val itemId = existing?.id ?: "tor_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            if (existing == null) {
                val release = ReleaseFilenameParser.parse(parsed.displayName)
                val aniMeta = if (prefs.value.autoEnrichAniListOnImport && release.cleanTitle.length >= 2) {
                    aniListApi.searchAnime(release.cleanTitle)
                } else null
                val entity = LocalLibraryEntity(
                    id = itemId,
                    userId = currentUserId,
                    title = aniMeta?.title ?: release.cleanTitle.ifBlank { parsed.displayName },
                    rawFilename = parsed.displayName,
                    sourceUrl = clean,
                    sourceType = MediaSourceType.P2P_TORRENT.name,
                    releaseGroup = release.releaseGroup,
                    resolution = release.resolution,
                    episodeNumber = release.episodeNumber,
                    anilistId = aniMeta?.anilistId ?: 0,
                    coverUrl = aniMeta?.coverUrl.orEmpty(),
                    bannerUrl = aniMeta?.bannerUrl.orEmpty(),
                    synopsis = aniMeta?.synopsis.orEmpty(),
                    genresCsv = aniMeta?.genres?.joinToString("|").orEmpty(),
                    mediaKind = MediaKind.VIDEO.name,
                    lastPositionMs = 0L,
                    durationMs = 0L,
                    pendingSync = false,
                    updatedAtMs = System.currentTimeMillis(),
                    category = category.ifBlank { "Watching" },
                    watched = false,
                    storageProfileId = "",
                    storageObjectKey = ""
                )
                withContext(Dispatchers.IO) {
                    database.offlineMirrorDao().upsertLibraryItem(entity)
                }
            }

            if (playImmediately || prefs.value.torrentAutoStartServer) {
                val p = prefs.value
                val res = withContext(Dispatchers.IO) {
                    torrentServer.startForMagnet(
                        magnetUri = clean,
                        p2pBridgeBaseUrl = p.serverConfig.p2pBridgeUrl,
                        preferredPort = p.torrentServerPort,
                        notifyProgress = p.notifyTorrentServer
                    )
                }
                res.onSuccess { st ->
                    if (playImmediately) {
                        playerController.loadAndPlay(
                            mediaId = itemId,
                            title = existing?.title ?: parsed.displayName,
                            rawSourceUrl = st.localStreamUrl,
                            coverUrl = existing?.coverUrl.orEmpty()
                        )
                        onReadyToPlay()
                    }
                    showToast("Torrent Server running on 127.0.0.1:${st.port}")
                }.onFailure { err ->
                    showToast("Torrent Server error: ${err.localizedMessage ?: "failed"}")
                }
            } else {
                showToast("Added magnet to library: ${parsed.displayName}")
            }
        }
    }

    fun stopTorrentServer() {
        torrentServer.stop()
        showToast("Stopped local Torrent streaming server")
    }

    // ─── v1.0005 PRE-PLAYBACK VIDEO TRANSCODING (MEDIA3 TRANSFORMER) ───

    @OptIn(UnstableApi::class)
    fun startPreTranscodeForItem(
        item: LibraryItem,
        profile: TranscodeProfile = prefs.value.preTranscodeTargetProfile,
        autoPlayWhenDone: Boolean = false,
        onReadyToPlay: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val resolvedSource = if (item.storageProfileId.isNotBlank() && item.storageObjectKey.isNotBlank()) {
                val sp = storageProfileRepo.getProfileById(item.storageProfileId)
                if (sp != null && sp.isConfiguredForS3) {
                    S3SigV4Signer.buildPlaybackUrl(sp, item.storageObjectKey)
                } else item.sourceUrl
            } else if (item.sourceUrl.startsWith("magnet:", ignoreCase = true)) {
                val res = withContext(Dispatchers.IO) {
                    torrentServer.startForMagnet(
                        magnetUri = item.sourceUrl,
                        p2pBridgeBaseUrl = prefs.value.serverConfig.p2pBridgeUrl,
                        preferredPort = prefs.value.torrentServerPort,
                        notifyProgress = prefs.value.notifyTorrentServer
                    )
                }
                res.getOrNull()?.localStreamUrl ?: run {
                    showToast("Start torrent stream before pre-transcoding")
                    return@launch
                }
            } else {
                playerController.resolveStreamUrl(item.sourceUrl)
            }

            val workspaceUri = if (prefs.value.preTranscodeSaveToWorkspace) prefs.value.workspaceTreeUri else ""
            showToast("Pre-transcoding ${item.title} (${profile.label})…")

            preTranscoder.startPreTranscode(
                mediaId = item.id,
                title = item.title,
                sourceUrl = resolvedSource,
                profile = profile,
                workspaceTreeUriString = workspaceUri,
                notifyProgress = prefs.value.notifyTranscodeProgress,
                onCompleted = { outputUriString ->
                    viewModelScope.launch(Dispatchers.IO) {
                        val newId = "tr_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                        val now = System.currentTimeMillis()
                        val transcodedEntity = LocalLibraryEntity(
                            id = newId,
                            userId = currentUserId,
                            title = "${item.title} (${profile.label})",
                            rawFilename = "${KuroFolderManager.sanitizePathSegment(item.title)}_${profile.name.lowercase()}.mp4",
                            sourceUrl = outputUriString,
                            sourceType = MediaSourceType.LOCAL_SAF.name,
                            releaseGroup = "Kuro Transcode",
                            resolution = profile.label,
                            episodeNumber = item.episodeNumber,
                            anilistId = item.anilistId,
                            coverUrl = item.coverUrl,
                            bannerUrl = item.bannerUrl,
                            synopsis = item.synopsis,
                            genresCsv = item.genres.joinToString("|"),
                            mediaKind = MediaKind.VIDEO.name,
                            lastPositionMs = 0L,
                            durationMs = item.durationMs,
                            pendingSync = false,
                            updatedAtMs = now,
                            category = item.category.ifBlank { "Watching" },
                            watched = false,
                            storageProfileId = "",
                            storageObjectKey = ""
                        )
                        database.offlineMirrorDao().upsertLibraryItem(transcodedEntity)
                        refreshWorkspaceInfoInternal(prefs.value.workspaceTreeUri)
                        withContext(Dispatchers.Main) {
                            showToast("Pre-transcode finished: ${item.title}")
                            if (autoPlayWhenDone) {
                                playerController.loadAndPlay(
                                    mediaId = newId,
                                    title = transcodedEntity.title,
                                    rawSourceUrl = outputUriString,
                                    coverUrl = item.coverUrl
                                )
                                onReadyToPlay()
                            }
                        }
                    }
                },
                onError = { err ->
                    viewModelScope.launch(Dispatchers.Main) {
                        showToast("Pre-transcode error: $err")
                    }
                }
            )
        }
    }

    @OptIn(UnstableApi::class)
    fun cancelPreTranscode() {
        preTranscoder.cancel()
        showToast("Cancelled pre-transcode")
    }

    // ─── v1.0005 KURO WORKSPACE FOLDER (`library/{series}/{episode}`) & FOLDER IMPORTS ───

    fun configureWorkspaceFolder(treeUri: Uri, autoReindex: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = folderManager.ensureWorkspaceStructure(treeUri)
            res.onSuccess { summary ->
                preferences.saveWorkspaceFolder(summary.treeUriString, summary.displayName)
                _workspaceSummary.value = summary
                _workspaceBackups.value = folderManager.listWorkspaceBackups(summary.treeUriString)
                withContext(Dispatchers.Main) {
                    showToast("Workspace ready: ${summary.displayName}/library/{series}/{ep}")
                }
                if (autoReindex) {
                    reindexDownloadsAndWorkspace()
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    showToast("Folder setup failed: ${err.localizedMessage ?: "error"}")
                }
            }
        }
    }

    fun refreshWorkspaceInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshWorkspaceInfoInternal(prefs.value.workspaceTreeUri)
        }
    }

    private suspend fun refreshWorkspaceInfoInternal(uriStr: String) = withContext(Dispatchers.IO) {
        if (uriStr.isBlank()) {
            _workspaceSummary.value = WorkspaceSummary()
            _workspaceBackups.value = emptyList()
            return@withContext
        }
        _workspaceSummary.value = folderManager.inspectWorkspace(uriStr)
        _workspaceBackups.value = folderManager.listWorkspaceBackups(uriStr)
    }

    fun importFolderToLibrary(treeUri: Uri, category: String = "Watching") {
        viewModelScope.launch(Dispatchers.IO) {
            _isReindexingWorkspace.value = true
            folderManager.persistTreePermission(treeUri)
            val scanned = folderManager.scanFolderForMedia(
                treeUri = treeUri,
                maxDepth = prefs.value.scanSubfoldersDepth
            )
            val addedCount = upsertScannedFilesToLibrary(scanned, category)
            _isReindexingWorkspace.value = false
            withContext(Dispatchers.Main) {
                showToast(
                    if (addedCount > 0) "Imported $addedCount episode(s) organized by folder"
                    else if (scanned.isEmpty()) "No supported video/audio files found in folder"
                    else "All ${scanned.size} files from folder are already in Library"
                )
            }
        }
    }

    fun reindexDownloadsAndWorkspace() {
        val treeUriStr = prefs.value.workspaceTreeUri
        if (treeUriStr.isBlank()) {
            showToast("Choose a Kuro Workspace folder in Studio or Profile first")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isReindexingWorkspace.value = true
            val treeUri = Uri.parse(treeUriStr)
            val scanned = folderManager.scanFolderForMedia(
                treeUri = treeUri,
                maxDepth = prefs.value.scanSubfoldersDepth
            )
            val addedCount = upsertScannedFilesToLibrary(scanned, category = "Watching")
            refreshWorkspaceInfoInternal(treeUriStr)
            _isReindexingWorkspace.value = false
            withContext(Dispatchers.Main) {
                showToast(
                    if (addedCount > 0) "Reindexed workspace • discovered $addedCount new file(s)"
                    else "Workspace up to date (${scanned.size} local media files)"
                )
            }
        }
    }

    private suspend fun upsertScannedFilesToLibrary(
        scanned: List<com.example.data.storage.ScannedMediaFile>,
        category: String
    ): Int {
        if (scanned.isEmpty()) return 0
        val existingUrls = libraryItems.value.map { it.sourceUrl }.toHashSet()
        val seriesMetaCache = HashMap<String, com.example.data.network.AniListMediaMetadata?>()
        val enrich = prefs.value.autoEnrichAniListOnImport
        var added = 0
        val now = System.currentTimeMillis()
        for (file in scanned) {
            if (file.uriString in existingUrls) continue
            val parsed = ReleaseFilenameParser.parse(file.fileName)
            val folderSeriesName = file.seriesFolderName
                .takeIf { it.isNotBlank() && !it.equals("library", true) && !it.equals("downloads", true) && !it.equals("transcodes", true) }
                ?: parsed.cleanTitle.ifBlank { file.fileName.substringBeforeLast('.') }

            val aniMeta = if (enrich && !file.isAudio && folderSeriesName.length >= 2) {
                seriesMetaCache.getOrPut(folderSeriesName.lowercase()) {
                    aniListApi.searchAnime(folderSeriesName)
                }
            } else null

            val itemId = "lib_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val entity = LocalLibraryEntity(
                id = itemId,
                userId = currentUserId,
                title = aniMeta?.title ?: folderSeriesName,
                rawFilename = file.fileName,
                sourceUrl = file.uriString,
                sourceType = MediaSourceType.LOCAL_SAF.name,
                releaseGroup = parsed.releaseGroup,
                resolution = parsed.resolution,
                episodeNumber = parsed.episodeNumber,
                anilistId = aniMeta?.anilistId ?: 0,
                coverUrl = aniMeta?.coverUrl.orEmpty(),
                bannerUrl = aniMeta?.bannerUrl.orEmpty(),
                synopsis = aniMeta?.synopsis.orEmpty(),
                genresCsv = aniMeta?.genres?.joinToString("|").orEmpty(),
                mediaKind = if (file.isAudio) MediaKind.AUDIO.name else MediaKind.VIDEO.name,
                lastPositionMs = 0L,
                durationMs = 0L,
                pendingSync = false,
                updatedAtMs = now + added,
                category = category.ifBlank { "Watching" },
                watched = false,
                storageProfileId = "",
                storageObjectKey = ""
            )
            database.offlineMirrorDao().upsertLibraryItem(entity)
            existingUrls.add(file.uriString)
            added++
        }
        return added
    }

    fun exportBackupToWorkspace(passphrase: String, includeStorageKeys: Boolean) {
        val treeUriStr = prefs.value.workspaceTreeUri
        if (treeUriStr.isBlank()) {
            showToast("Configure a Kuro Workspace folder first")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val p = prefs.value
                val playlists = database.offlineMirrorDao().observeAllPlaylists().first().map { it.toDomain() }
                val encrypted = KuroBackupManager.exportEncrypted(
                    passphrase = passphrase,
                    profile = p.profile,
                    categories = categories.value,
                    library = libraryItems.value,
                    playlists = playlists,
                    bookmarks = bookmarks.value,
                    storageProfiles = storageProfiles.value,
                    includeStorageCredentials = includeStorageKeys
                )
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val fileName = "kuro_backup_$stamp.kurobackup"
                folderManager.writeBackupToWorkspace(Uri.parse(treeUriStr), fileName, encrypted).getOrThrow()
                fileName
            }.onSuccess { fileName ->
                refreshWorkspaceInfoInternal(treeUriStr)
                withContext(Dispatchers.Main) {
                    showToast("Saved $fileName in Workspace/backups/")
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    showToast("Workspace backup failed: ${err.localizedMessage ?: "error"}")
                }
            }
        }
    }

    fun playVaultItem(item: CachedMediaEntity) {
        playerController.loadAndPlay(
            mediaId = item.itemId,
            title = item.title,
            rawSourceUrl = "kurovault://${item.itemId}",
            coverUrl = item.coverUrl
        )
    }

    fun downloadToVault(item: LibraryItem) {
        viewModelScope.launch {
            val freshUrl = if (item.storageProfileId.isNotBlank() && item.storageObjectKey.isNotBlank()) {
                val sp = storageProfileRepo.getProfileById(item.storageProfileId)
                if (sp != null && sp.isConfiguredForS3) {
                    S3SigV4Signer.buildPlaybackUrl(sp, item.storageObjectKey)
                } else item.sourceUrl
            } else {
                playerController.resolveStreamUrl(item.sourceUrl)
            }
            vaultRepository.enqueueBackgroundDownload(
                item = item.copy(sourceUrl = freshUrl),
                jwtToken = prefs.value.serverConfig.jwtToken,
                wifiOnly = prefs.value.vaultWifiOnly
            )
            showToast(
                if (prefs.value.vaultWifiOnly) "Queued ${item.title} for Wi-Fi KRV2 Vault download"
                else "Queued ${item.title} for encrypted KRV2 Vault download"
            )
        }
    }

    fun cancelVaultDownload(itemId: String) {
        vaultRepository.cancelBackgroundDownload(itemId)
        showToast("Cancelled background Vault download")
    }

    fun deleteVaultItem(itemId: String) {
        viewModelScope.launch {
            vaultRepository.cancelBackgroundDownload(itemId)
            vaultRepository.removeVaultItem(itemId)
            showToast("Deleted encrypted cache")
        }
    }

    fun dismissMiniPlayer() {
        playerController.stopAndClear()
    }

    // ─── CHAPTERS, ANISKIP, FILMSTRIP & LRC LYRICS ───

    private fun loadChaptersForActiveMedia(snap: PlayerUiSnapshot) {
        chapterExtractionJob?.cancel()
        val mediaKey = snap.mediaId.ifBlank { snap.sourceUrl.hashCode().toString() }
        chapterExtractionJob = viewModelScope.launch(Dispatchers.IO) {
            // 1. Check Room cache first
            val cached = database.cachedChaptersDao().getForMedia(mediaKey)
            if (cached != null) {
                val restored = MkvChapterParser.deserializeChapters(cached.chaptersEncoded)
                if (restored.isNotEmpty()) {
                    _chapters.value = restored
                    return@launch
                }
            }
            // 2. Try native EBML/MKV chapter extraction (supports local SAF, file://, HTTP Range)
            val resolvedUrl = playerController.resolveStreamUrl(snap.sourceUrl)
            val extracted = MkvChapterParser.extractChaptersFromSource(
                context = appContext,
                sourceUrl = resolvedUrl,
                durationHintMs = snap.durationMs
            )
            val finalChapters = if (extracted.isNotEmpty()) {
                extracted
            } else {
                // 3. Fallback to AniSkip v2 API using AniList -> MAL ID lookup
                val libItem = libraryItems.value.firstOrNull { it.id == snap.mediaId }
                val epNum = libItem?.episodeNumber ?: ReleaseFilenameParser.parse(snap.title).episodeNumber
                if (epNum > 0) {
                    val searchTitle = libItem?.title ?: ReleaseFilenameParser.parse(snap.title).cleanTitle
                    val aniMeta = if (searchTitle.length >= 2) aniListApi.searchAnime(searchTitle) else null
                    val malId = aniMeta?.malId ?: 0
                    if (malId > 0) {
                        AniSkipClient.fetchSkipChapters(
                            malId = malId,
                            episodeNumber = epNum,
                            episodeLengthSec = (snap.durationMs / 1000L).toInt()
                        )
                    } else emptyList()
                } else emptyList()
            }
            _chapters.value = finalChapters
            if (finalChapters.isNotEmpty()) {
                database.cachedChaptersDao().upsert(
                    CachedChapterEntity(
                        mediaKey = mediaKey,
                        chaptersEncoded = MkvChapterParser.serializeChapters(finalChapters),
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun skipChapter(chapter: MediaChapter) {
        val targetMs = chapter.endMs.coerceAtLeast(chapter.startMs + 1_000L)
        playerController.seekTo(targetMs)
        syncCurrentPlaybackToRoom()
        showToast("Skipped ${chapter.type.badge}: ${chapter.title}")
    }

    suspend fun extractFilmstripFrame(positionMs: Long): ImageBitmap? {
        val src = playerState.value.sourceUrl
        if (src.isBlank()) return null
        val resolved = playerController.resolveStreamUrl(src)
        return filmstripGenerator.extractFrame(resolved, positionMs)
    }

    fun loadExternalLrcFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read .lrc lyrics file")
                LrcLyricsEngine.parse(raw)
            }.onSuccess { parsed ->
                _lrcLines.value = parsed
                showToast("Loaded ${parsed.size} synchronized lyric lines")
            }.onFailure { err ->
                showToast("LRC load failed: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    fun clearLrcLyrics() {
        _lrcLines.value = emptyList()
    }

    // ─── CLOUD AUTO-INDEXER & UPDATES FEED ───

    fun scanCloudBucketsNow() {
        if (_isScanningCloudUpdates.value) return
        viewModelScope.launch {
            _isScanningCloudUpdates.value = true
            val summary = cloudAutoIndexer.scanProfiles(storageProfiles.value)
            _isScanningCloudUpdates.value = false
            val msg = when {
                summary.errorSummary != null -> summary.errorSummary
                summary.newUpdatesAdded > 0 -> "Discovered ${summary.newUpdatesAdded} new episode(s) across ${summary.profilesScanned} bucket(s)"
                else -> "Buckets up to date (${summary.totalObjectsFound} media files indexed)"
            }
            showToast(msg)
        }
    }

    fun importCloudUpdateToLibrary(update: CloudUpdateItem, autoPlay: Boolean = false) {
        viewModelScope.launch {
            val profile = storageProfileRepo.getProfileById(update.storageProfileId)
            if (profile == null || !profile.isConfiguredForS3) {
                showToast("Storage profile for this update is no longer configured")
                return@launch
            }
            val url = S3SigV4Signer.buildPlaybackUrl(profile, update.objectKey)
            val isAudio = update.displayName.lowercase().let {
                it.endsWith(".flac") || it.endsWith(".mp3") || it.endsWith(".opus") || it.endsWith(".m4a")
            }
            addMediaItem(
                rawFilenameOrTitle = update.displayName,
                sourceUrl = url,
                sourceType = profile.providerType.toMediaSourceType(),
                mediaKind = if (isAudio) MediaKind.AUDIO else MediaKind.VIDEO,
                category = "Watching",
                storageProfileId = profile.id,
                storageObjectKey = update.objectKey
            )
            withContext(Dispatchers.IO) {
                database.cloudUpdatesDao().markImported(update.id)
            }
            if (autoPlay) {
                playerController.loadAndPlay(
                    mediaId = "upd_${update.id}",
                    title = update.seriesTitle.ifBlank { update.displayName },
                    rawSourceUrl = url,
                    coverUrl = update.coverUrl
                )
            }
        }
    }

    fun dismissCloudUpdate(updateId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.cloudUpdatesDao().deleteById(updateId)
        }
    }

    // ─── ZERO-CLOUD LAN WI-FI STREAMING SERVER & NSD DISCOVERY ───

    fun startLanHostingForActiveMedia() {
        val snap = playerState.value
        val src = snap.sourceUrl
        if (src.isBlank()) {
            showToast("Play a local video or audio file first to host on LAN")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val res = lanHttpServer.startWithLocalUri(
                sourceUrl = src,
                title = snap.title.ifBlank { "Kuro LAN Cinema" }
            )
            res.onSuccess { status ->
                lanNsdManager.advertiseRoom(
                    roomTitle = status.activeTitle,
                    hostName = activeDisplayLabel(),
                    port = status.port,
                    sessionToken = status.sessionToken
                )
                showToast("LAN Theater live at ${status.webCompanionUrl}")
            }.onFailure { err ->
                showToast("LAN host failed: ${err.localizedMessage ?: "Select a local file"}")
            }
        }
    }

    fun stopLanHosting() {
        lanNsdManager.stopAdvertising()
        lanHttpServer.stop()
        showToast("Stopped LAN Theater server")
    }

    fun scanLanRooms() {
        lanNsdManager.startDiscovery()
        showToast("Scanning Wi-Fi for Kuro LAN rooms…")
    }

    fun joinLanRoom(room: DiscoveredLanRoom) {
        playerController.loadAndPlay(
            mediaId = "lan_${room.hostIp}_${room.port}",
            title = room.roomTitle.ifBlank { "LAN Theater (${room.hostName})" },
            rawSourceUrl = room.streamUrl
        )
        showToast("Connected to ${room.hostName}'s LAN stream")
    }

    // ─── DANMAKU & COLLABORATIVE WATCH PARTY QUEUE ───

    private fun observeLocalDanmakuForMedia(mediaKey: String) {
        localDanmakuObserverJob?.cancel()
        if (mediaKey.isBlank()) return
        localDanmakuObserverJob = viewModelScope.launch {
            database.danmakuDao().observeForMedia(mediaKey)
                .collect { rows ->
                    _localDanmaku.value = rows.map { it.toDomain() }
                }
        }
    }

    fun sendDanmakuComment(text: String, colorArgb: Long = 0xFFCCFFEE, mode: DanmakuMode = DanmakuMode.SCROLL) {
        val clean = text.trim().take(120)
        if (clean.isEmpty()) return
        val snap = playerState.value
        val mediaKey = snap.mediaId.ifBlank { snap.title.ifBlank { "media" } }
        val timeMs = snap.positionMs.coerceAtLeast(0L)
        val room = _activeRoom.value

        viewModelScope.launch(Dispatchers.IO) {
            val localId = "dm_loc_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            database.danmakuDao().upsert(
                DanmakuCommentEntity(
                    id = localId,
                    mediaKey = mediaKey,
                    senderName = activeDisplayLabel(),
                    text = clean,
                    timeMs = timeMs,
                    colorArgb = colorArgb,
                    mode = mode.name,
                    createdAtMs = System.currentTimeMillis()
                )
            )
            if (room != null) {
                firestoreRepo.sendRoomDanmaku(
                    roomCode = room.roomCode,
                    mediaKey = mediaKey,
                    senderName = activeDisplayLabel(),
                    text = clean,
                    timeMs = timeMs,
                    colorArgb = colorArgb,
                    mode = mode,
                    memberUids = room.memberUids
                )
            }
        }
    }

    fun recalibrateRoomClock() {
        val room = _activeRoom.value ?: return
        viewModelScope.launch {
            firestoreRepo.calibrateRoomClock(room.roomCode)
                .onSuccess { metrics ->
                    _ntpMetrics.value = metrics
                    showToast("NTP synced: ±${metrics.rttMs / 2}ms (RTT ${metrics.rttMs}ms)")
                }
                .onFailure {
                    showToast("Clock calibration skipped (offline)")
                }
        }
    }

    fun proposeQueueItem(title: String, mediaUrl: String, coverUrl: String = "") {
        val room = _activeRoom.value ?: return
        viewModelScope.launch {
            firestoreRepo.proposeQueueItem(
                roomCode = room.roomCode,
                title = title,
                mediaUrl = mediaUrl,
                coverUrl = coverUrl,
                proposerName = activeDisplayLabel(),
                memberUids = room.memberUids
            ).onSuccess {
                showToast("Added \"$title\" to Watch Party voting queue")
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Provide a cloud or HTTP URL to propose")
            }
        }
    }

    fun toggleQueueVote(item: WatchPartyQueueItem) {
        val room = _activeRoom.value ?: return
        viewModelScope.launch {
            firestoreRepo.toggleQueueVote(room.roomCode, item)
        }
    }

    fun playQueueItemAsHost(item: WatchPartyQueueItem) {
        val room = _activeRoom.value ?: return
        if (!isCurrentUserRoomHost(room)) {
            showToast("Only the room host can launch the next queued episode")
            return
        }
        viewModelScope.launch {
            firestoreRepo.markQueueItemPlayed(room.roomCode, item.id)
            firestoreRepo.updateRoomSharedCloudMedia(
                roomCode = room.roomCode,
                mediaSourceType = WatchRoomMediaSource.DIRECT,
                mediaUrl = item.mediaUrl,
                r2MediaId = "",
                r2Status = R2MediaStatus.NONE,
                r2FileName = item.title,
                r2MimeType = "video/mp4",
                r2FileSizeBytes = 0L,
                r2ExpiresAtMs = 0L,
                mediaTitle = item.title,
                resetPlayback = true
            )
            showToast("Now playing queued winner: ${item.title}")
        }
    }

    fun deleteQueueItem(itemId: String) {
        val room = _activeRoom.value ?: return
        viewModelScope.launch {
            firestoreRepo.deleteQueueItem(room.roomCode, itemId)
        }
    }

    fun loadExternalSubtitleFromUri(uri: Uri, secondary: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val fileName = resolveContentDisplayName(uri)
                val text = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read subtitle file")
                SubtitleEngine.parse(text, fileName)
            }.onSuccess { track ->
                if (secondary) {
                    _secondarySubtitle.value = track
                    val cur = prefs.value.subtitleStyle
                    preferences.saveSubtitleStyle(cur.copy(dualSubtitleEnabled = true))
                    showToast("Loaded 2nd track: ${track.name} (${track.cues.size} cues)")
                } else {
                    _loadedSubtitle.value = track
                    playerController.setSubtitlesEnabled(true)
                    showToast("Loaded ${track.format.label}: ${track.name} (${track.cues.size} cues)")
                }
            }.onFailure { err ->
                showToast("Subtitle load failed: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    fun clearExternalSubtitle(secondary: Boolean = false) {
        if (secondary) {
            _secondarySubtitle.value = null
        } else {
            _loadedSubtitle.value = null
        }
    }

    fun autoSyncExternalSubtitle() {
        val track = _loadedSubtitle.value ?: return
        val offset = SubtitleEngine.suggestAutoSyncOffsetMs(track, playerState.value.positionMs)
        updateSubtitleStyle(prefs.value.subtitleStyle.copy(syncOffsetMs = offset))
        showToast("Auto-synced subtitles (${if (offset >= 0) "+" else ""}${offset}ms)")
    }

    fun updateSubtitleStyle(style: SubtitleStyleConfig) {
        viewModelScope.launch { preferences.saveSubtitleStyle(style) }
    }

    fun setAspectMode(mode: VideoAspectMode) {
        _aspectMode.value = mode
        viewModelScope.launch { preferences.setDefaultAspectMode(mode) }
    }

    fun updateColorGrade(grade: VideoColorGrade) {
        _colorGrade.value = grade
    }

    // ─── PREFERENCES & ENCRYPTED BACKUP ───

    fun setThemePreset(preset: KuroThemePreset) = viewModelScope.launch { preferences.setThemePreset(preset) }
    fun setAudioReactiveGlow(enabled: Boolean) = viewModelScope.launch { preferences.setAudioReactiveGlow(enabled) }
    fun setLowEndMode(enabled: Boolean) = viewModelScope.launch { preferences.setLowEndMode(enabled) }
    fun setHardwareAcceleration(enabled: Boolean) = viewModelScope.launch { preferences.setHardwareAcceleration(enabled) }
    fun setHighRefreshRateEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setHighRefreshRateEnabled(enabled) }
    fun setAutoRotateVideo(enabled: Boolean) = viewModelScope.launch { preferences.setAutoRotateVideo(enabled) }
    fun setHapticsEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setHapticsEnabled(enabled) }
    fun setBackgroundAudioEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setBackgroundAudioEnabled(enabled) }
    fun setIntroSkipSeconds(seconds: Int) = viewModelScope.launch { preferences.setIntroSkipSeconds(seconds) }
    fun setAudioEqPreset(preset: AudioEqPreset) = viewModelScope.launch { preferences.setAudioEqPreset(preset) }
    fun setVolumeBoostPercent(pct: Int) = viewModelScope.launch { preferences.setNightVolumeBoostPercent(pct) }
    fun setAudioDelayMs(ms: Long) = viewModelScope.launch { preferences.setAudioDelayMs(ms) }
    fun setLibraryViewMode(mode: LibraryViewMode) = viewModelScope.launch { preferences.setLibraryViewMode(mode) }
    fun setLibrarySortOption(sort: LibrarySortOption) = viewModelScope.launch { preferences.setLibrarySortOption(sort) }
    fun setAutoSkipOpEdEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setAutoSkipOpEdEnabled(enabled) }
    fun setVideoLutPreset(preset: VideoLutPreset) = viewModelScope.launch { preferences.setVideoLutPreset(preset) }
    fun setAudioDspConfig(config: AudioDspConfig) = viewModelScope.launch {
        preferences.setAudioDspConfig(config)
        playerController.setAudioDspConfig(config)
    }
    fun saveDanmakuConfig(config: DanmakuConfig) = viewModelScope.launch { preferences.saveDanmakuConfig(config) }
    fun setVaultWifiOnly(enabled: Boolean) = viewModelScope.launch { preferences.setVaultWifiOnly(enabled) }
    fun setAutoIndexCloudEnabled(enabled: Boolean) = viewModelScope.launch {
        preferences.setAutoIndexCloudEnabled(enabled)
        CloudIndexerWorker.setPeriodicIndexingEnabled(appContext, enabled)
        showToast(if (enabled) "Auto-indexing cloud buckets every 6h" else "Background cloud indexer paused")
    }
    fun setTranscodeProfile(profile: TranscodeProfile) = viewModelScope.launch {
        preferences.setTranscodeProfile(profile)
        playerController.selectTranscodeProfile(profile)
    }
    fun setShowStatsOverlay(enabled: Boolean) = viewModelScope.launch {
        preferences.setShowStatsOverlay(enabled)
    }
    fun setBooleanSetting(keyName: String, value: Boolean) = viewModelScope.launch {
        preferences.setBooleanSetting(keyName, value)
    }
    fun setIntSetting(keyName: String, value: Int) = viewModelScope.launch {
        preferences.setIntSetting(keyName, value)
    }
    fun setFloatSetting(keyName: String, value: Float) = viewModelScope.launch {
        preferences.setFloatSetting(keyName, value)
    }
    fun setPageTransitionStyle(style: String) = viewModelScope.launch {
        preferences.setPageTransitionStyle(style)
        showToast("Page transition: ${style.replace('_', ' ')}")
    }
    fun setPreTranscodeTargetProfile(profile: TranscodeProfile) = viewModelScope.launch {
        preferences.setPreTranscodeTargetProfile(profile)
    }
    fun setCustomThemeColors(
        enabled: Boolean,
        primaryArgb: Long? = null,
        secondaryArgb: Long? = null,
        backgroundArgb: Long? = null
    ) = viewModelScope.launch {
        preferences.setCustomThemeColors(enabled, primaryArgb, secondaryArgb, backgroundArgb)
    }
    fun resetStudioPreferencesToDefaults() = viewModelScope.launch {
        preferences.resetStudioPreferencesToDefaults()
        showToast("Reset Studio preferences to defaults")
    }
    fun clearTemporaryCache() = viewModelScope.launch(Dispatchers.IO) {
        var bytesCleared = 0L
        runCatching {
            val transcodeDir = File(appContext.cacheDir, "kuro_transcodes")
            if (transcodeDir.exists()) {
                transcodeDir.walkTopDown().forEach { f ->
                    if (f.isFile) bytesCleared += f.length()
                }
                transcodeDir.deleteRecursively()
            }
            appContext.cacheDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("image_cache") || f.name.endsWith(".tmp")) {
                    f.walkTopDown().forEach { sub -> if (sub.isFile) bytesCleared += sub.length() }
                    f.deleteRecursively()
                }
            }
        }
        val mb = String.format(Locale.US, "%.1f MB", bytesCleared / 1_048_576.0)
        withContext(Dispatchers.Main) {
            showToast("Cleared $mb temporary cache")
        }
    }

    fun saveServerConfig(config: ServerConfig) = viewModelScope.launch {
        preferences.saveServerConfig(config)
        showToast("Server settings saved")
    }

    fun testWorkerConnection(workerUrl: String = prefs.value.serverConfig.r2WorkerBaseUrl) {
        viewModelScope.launch {
            _workerHealthStatus.value = "Testing Worker…"
            r2WorkerApi.checkHealth(workerUrl).fold(
                onSuccess = { health ->
                    _workerHealthStatus.value = "Connected • ${health.service.ifBlank { "R2" }} (OK)"
                    showToast("Cloudflare Worker online")
                },
                onFailure = { err ->
                    _workerHealthStatus.value = "Error: ${err.localizedMessage ?: "unreachable"}"
                    showToast("Worker check failed")
                }
            )
        }
    }

    fun exportEncryptedBackupToUri(uri: Uri, passphrase: String, includeStorageKeys: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val p = prefs.value
                val playlists = database.offlineMirrorDao().observeAllPlaylists().first().map { it.toDomain() }
                val encrypted = KuroBackupManager.exportEncrypted(
                    passphrase = passphrase,
                    profile = p.profile,
                    categories = categories.value,
                    library = libraryItems.value,
                    playlists = playlists,
                    bookmarks = bookmarks.value,
                    storageProfiles = storageProfiles.value,
                    includeStorageCredentials = includeStorageKeys
                )
                appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(encrypted.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot write backup file")
            }.onSuccess {
                showToast("Encrypted backup exported successfully")
            }.onFailure { err ->
                showToast("Backup export failed: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    fun importEncryptedBackupFromUri(uri: Uri, passphrase: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read backup file")
                val restored = KuroBackupManager.importEncrypted(raw, passphrase, currentUserId).getOrThrow()
                preferences.saveLocalProfile(
                    username = restored.username,
                    displayName = restored.displayName,
                    bio = restored.bio,
                    avatarUri = prefs.value.profile.avatarUri,
                    avatarPresetId = restored.avatarPresetId
                )
                restored.categories.forEach { cat ->
                    database.categoryDao().insert(LibraryCategoryEntity(cat, 10, System.currentTimeMillis()))
                }
                database.offlineMirrorDao().upsertLibraryItems(restored.library.map { it.toEntity(currentUserId) })
                database.offlineMirrorDao().upsertPlaylists(restored.playlists.map { it.toEntity(currentUserId) })
                restored.bookmarks.forEach { bm ->
                    database.bookmarkDao().upsert(
                        MediaBookmarkEntity(bm.id, bm.mediaId, bm.mediaTitle, bm.positionMs, bm.note, bm.createdAtMs)
                    )
                }
                restored.storageProfiles.forEach { sp ->
                    storageProfileRepo.saveProfile(sp)
                }
                restored
            }.onSuccess { restored ->
                withContext(Dispatchers.Main) {
                    showToast("Restored ${restored.library.size} media items & ${restored.storageProfiles.size} storage profiles")
                    onComplete()
                }
            }.onFailure { err ->
                showToast("Restore failed: ${err.localizedMessage ?: "wrong passphrase"}")
            }
        }
    }

    // ─── ACCOUNT-FREE WATCH PARTIES, DIRECT S3/R2 UPLOAD, E2EE CHAT & REACTIONS ───

    fun createWatchRoom(
        title: String,
        mode: WatchRoomMode,
        mediaUrl: String,
        mediaTitle: String,
        coverUrl: String,
        passphrase: String
    ) {
        viewModelScope.launch {
            val code = generateRoomCode()
            val saltB64 = KuroCrypto.generateRandomSaltB64()
            val cleanUrl = mediaUrl.trim()
            val res = firestoreRepo.createRoom(
                roomCode = code,
                title = title.ifBlank { "${activeDisplayLabel()}'s Party" },
                mode = mode,
                mediaUrl = cleanUrl,
                mediaTitle = mediaTitle,
                coverUrl = coverUrl,
                e2eeSaltB64 = saltB64,
                hostDisplayName = activeDisplayLabel(),
                mediaSourceType = if (cleanUrl.isBlank()) WatchRoomMediaSource.LOCAL_DIRECT_SYNC else WatchRoomMediaSource.DIRECT
            )
            res.onSuccess { createdCode ->
                _roomPassphrase.value = passphrase.ifBlank { createdCode }
                attachToRoom(createdCode)
                showToast("Watch Party $createdCode ready!")
            }.onFailure { err ->
                showToast("Could not create room: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    fun joinWatchRoom(roomCode: String, passphrase: String) {
        val code = roomCode.trim().uppercase()
        if (code.length < 4) {
            showToast("Enter a valid 4+ character room code")
            return
        }
        viewModelScope.launch {
            firestoreRepo.joinRoomByCode(code).onSuccess { room ->
                _roomPassphrase.value = passphrase.ifBlank { code }
                attachToRoom(room.roomCode)
                showToast("Joined party ${room.roomCode}")
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Room not found")
            }
        }
    }

    private fun attachToRoom(roomCode: String) {
        detachRoomObservers()
        _activeRoomCode.value = roomCode
        lastAppliedSyncVersion = -1L
        lastLoadedRoomMediaKey = ""
        seenReactionIds.clear()

        var publishedInitialPresence = false
        roomObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoom(roomCode)
                .catch { err -> showToast("Room sync paused: ${err.localizedMessage ?: "network"}") }
                .collect { room ->
                    _activeRoom.value = room
                    if (room != null) {
                        if (!publishedInitialPresence) {
                            publishedInitialPresence = true
                            publishActiveRoomParticipantPresence(room)
                        }
                        handleIncomingRoomSnapshot(room)
                    }
                }
        }

        chatObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoomMessages(roomCode)
                .catch { }
                .collect { encryptedList ->
                    val room = _activeRoom.value
                    val salt = room?.e2eeSaltB64.orEmpty()
                    val pass = _roomPassphrase.value.ifBlank { roomCode }
                    val decryptedAll = encryptedList.map { msg ->
                        val plain = if (salt.isNotBlank()) {
                            val roomKey = KuroCrypto.deriveRoomKey(roomCode, pass, salt)
                            KuroCrypto.decryptChatMessage(msg.ciphertextB64, msg.ivB64, roomKey).getOrNull()
                        } else null
                        DecryptedChatMessage(
                            id = msg.id,
                            senderUid = msg.senderUid,
                            senderName = msg.senderName,
                            plaintext = plain ?: "[Encrypted message — check room passphrase]",
                            verifiedE2ee = plain != null,
                            timestampMs = msg.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }

                    // Extract live floating emoji reactions cleanly from chat stream
                    val normalMessages = mutableListOf<DecryptedChatMessage>()
                    val newReactions = mutableListOf<FloatingReactionEvent>()
                    decryptedAll.forEach { dec ->
                        if (dec.verifiedE2ee && dec.plaintext.startsWith(REACTION_PREFIX)) {
                            val emoji = dec.plaintext.removePrefix(REACTION_PREFIX).trim()
                            if (emoji.isNotEmpty() && seenReactionIds.add(dec.id)) {
                                newReactions.add(FloatingReactionEvent(dec.id, emoji, dec.senderName))
                            }
                        } else {
                            normalMessages.add(dec)
                        }
                    }
                    _chatMessages.value = normalMessages
                    if (newReactions.isNotEmpty()) {
                        emitFloatingReactions(newReactions)
                    }
                }
        }

        participantsObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoomParticipants(roomCode)
                .catch { }
                .collect { _roomParticipants.value = it }
        }

        voiceObserverJob = viewModelScope.launch {
            firestoreRepo.observeVoiceParticipants(roomCode)
                .catch { }
                .collect { _voiceParticipants.value = it }
        }

        queueObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoomQueue(roomCode)
                .catch { }
                .collect { _roomQueue.value = it }
        }

        danmakuObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoomDanmaku(roomCode)
                .catch { }
                .collect { _roomDanmaku.value = it }
        }

        viewModelScope.launch {
            firestoreRepo.calibrateRoomClock(roomCode).onSuccess { metrics ->
                _ntpMetrics.value = metrics
            }
        }

        startDirectSyncLoop()
    }

    private fun emitFloatingReactions(events: List<FloatingReactionEvent>) {
        _floatingReactions.value = (_floatingReactions.value + events).takeLast(6)
        viewModelScope.launch {
            delay(3_200L)
            val ids = events.map { it.id }.toSet()
            _floatingReactions.value = _floatingReactions.value.filterNot { it.id in ids }
        }
    }

    private fun handleIncomingRoomSnapshot(room: WatchRoom) {
        val sourceMode = WatchRoomMediaSource.fromRaw(room.mediaSourceType)
        if (sourceMode == WatchRoomMediaSource.LOCAL_DIRECT_SYNC) {
            evaluateDirectFileMatch(room)
        } else {
            val resolvedUrl = when (sourceMode) {
                WatchRoomMediaSource.R2_SHARED -> {
                    if (room.r2Status == R2MediaStatus.READY.name && room.r2MediaId.isNotBlank()) {
                        R2PlaybackUrlResolver.buildKuroR2Uri(room.roomCode, room.r2MediaId)
                    } else ""
                }
                WatchRoomMediaSource.S3_PRESIGNED, WatchRoomMediaSource.DIRECT -> room.mediaUrl
                WatchRoomMediaSource.LOCAL_DIRECT_SYNC -> ""
            }
            val mediaKey = "${sourceMode.name}|$resolvedUrl"
            if (resolvedUrl.isNotBlank() && mediaKey != lastLoadedRoomMediaKey) {
                lastLoadedRoomMediaKey = mediaKey
                playerController.loadAndPlay(
                    mediaId = room.r2MediaId.ifBlank { "room_${room.roomCode}" },
                    title = room.mediaTitle.ifBlank { room.title },
                    rawSourceUrl = resolvedUrl,
                    coverUrl = room.coverUrl,
                    startPositionMs = room.positionMs,
                    autoPlay = room.playing
                )
            }
        }

        // Apply remote sync state using NTP-calibrated clock offset for sub-50ms precision
        if (room.syncVersion > lastAppliedSyncVersion && room.lastSyncedByUid != currentUserId) {
            lastAppliedSyncVersion = room.syncVersion
            val snap = playerState.value
            val clockOffset = _ntpMetrics.value.offsetMs
            val authState = AuthoritativePlaybackState(
                playing = room.playing,
                positionMs = room.positionMs,
                playbackSpeed = room.playbackSpeed,
                syncVersion = room.syncVersion,
                serverUpdatedAtMs = room.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                lastSyncedByUid = room.lastSyncedByUid
            )
            val plan = WatchPartySyncEngine.evaluate(
                authoritative = authState,
                localPositionMs = snap.positionMs,
                localIsPlaying = snap.isPlaying,
                localDurationMs = snap.durationMs,
                nowMs = System.currentTimeMillis(),
                clockOffsetMs = clockOffset
            )
            _currentDriftMs.value = plan.driftMs
            plan.seekToMs?.let { playerController.seekTo(it) }
            playerController.setPlaybackSpeed(plan.targetSpeed)
            playerController.setPlaying(plan.shouldPlay)
            _syncHealthStatus.value = plan.status
        }
    }

    fun syncCurrentPlaybackToRoom(forceBroadcast: Boolean = false) {
        val room = _activeRoom.value ?: return
        val snap = playerState.value
        viewModelScope.launch {
            firestoreRepo.syncRoomPlayback(
                roomCode = room.roomCode,
                playing = snap.isPlaying,
                positionMs = snap.positionMs,
                playbackSpeed = snap.playbackSpeed.toDouble()
            ).onSuccess {
                if (forceBroadcast) showToast("Force-synced all viewers to ${snap.positionMs / 1000L}s")
            }
        }
    }

    fun sendWatchPartyChatMessage(plaintext: String) {
        val room = _activeRoom.value ?: return
        if (plaintext.isBlank()) return
        val pass = _roomPassphrase.value.ifBlank { room.roomCode }
        val roomKey = KuroCrypto.deriveRoomKey(room.roomCode, pass, room.e2eeSaltB64)
        val (cipherB64, ivB64) = KuroCrypto.encryptChatMessage(plaintext.trim(), roomKey)
        viewModelScope.launch {
            firestoreRepo.sendEncryptedMessage(
                roomCode = room.roomCode,
                senderName = activeDisplayLabel(),
                ciphertextB64 = cipherB64,
                ivB64 = ivB64,
                memberUids = room.memberUids
            )
        }
    }

    fun sendWatchPartyReaction(emoji: String) {
        val room = _activeRoom.value ?: return
        val localEvent = FloatingReactionEvent("local_${System.currentTimeMillis()}", emoji, activeDisplayLabel())
        emitFloatingReactions(listOf(localEvent))
        sendWatchPartyChatMessage("$REACTION_PREFIX$emoji")
    }

    /**
     * Universal Watch-Party Cloud Upload:
     * - If user selected an S3-compatible profile (R2, AWS S3, DO Spaces, B2, Wasabi, MinIO):
     *   Uploads directly on-device via `UniversalS3Client.uploadMultipart` and publishes an expiring
     *   presigned GET URL (or optional custom CDN URL) to Firestore — ZERO secret keys ever leave the device!
     * - If user selected a Cloudflare Worker profile (or legacy Worker URL):
     *   Uploads via `R2MultipartUploadManager` as before!
     */
    fun uploadWatchPartyVideo(contentUri: Uri, storageProfile: StorageProfile?) {
        val room = _activeRoom.value ?: run {
            showToast("Create or join a Watch Party first")
            return
        }
        if (storageProfile != null && storageProfile.isConfiguredForS3) {
            uploadViaDirectS3Profile(room, storageProfile, contentUri)
            return
        }
        val workerUrl = storageProfile?.endpointUrl?.takeIf { it.isNotBlank() }
            ?: prefs.value.serverConfig.r2WorkerBaseUrl
        if (workerUrl.isNotBlank()) {
            uploadViaLegacyWorker(room, workerUrl, contentUri)
        } else {
            showToast("Add a Cloud Storage profile in Settings (R2, S3, DO Spaces, B2, etc.) first!")
        }
    }

    private fun uploadViaDirectS3Profile(
        room: WatchRoom,
        profile: StorageProfile,
        contentUri: Uri,
        resumeCheckpointId: String = "",
        resumeObjectKey: String = ""
    ) {
        directUploadJob?.cancel()
        s3UploadPauseRequested.set(false)
        _canResumeDirectS3Upload.value = false

        directUploadJob = viewModelScope.launch {
            val fileName = resolveContentDisplayName(contentUri)
            val mimeType = appContext.contentResolver.getType(contentUri) ?: "video/mp4"
            val fileSize = resolveContentFileSize(contentUri)
            val mediaId = resumeCheckpointId.ifBlank { "wp_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
            val safeFile = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val objectKey = resumeObjectKey.ifBlank { "watchparty/${room.roomCode}/${mediaId}_$safeFile" }

            lastPausedUploadRoom = room
            lastPausedUploadProfile = profile
            lastPausedUploadUri = contentUri
            lastPausedUploadCheckpointId = mediaId
            lastPausedUploadObjectKey = objectKey

            _directS3UploadState.value = R2UploadUiState(
                phase = R2UploadPhase.INITIALIZING,
                roomCode = room.roomCode,
                mediaId = mediaId,
                contentUri = contentUri.toString(),
                fileName = fileName,
                mimeType = mimeType,
                totalBytes = fileSize,
                providerLabel = "${profile.name} (${profile.providerType.shortBadge} • 3x Parallel)"
            )

            firestoreRepo.updateRoomSharedCloudMedia(
                roomCode = room.roomCode,
                mediaSourceType = WatchRoomMediaSource.S3_PRESIGNED,
                mediaUrl = "",
                r2MediaId = mediaId,
                r2Status = R2MediaStatus.UPLOADING,
                r2FileName = fileName,
                r2MimeType = mimeType,
                r2FileSizeBytes = fileSize,
                r2ExpiresAtMs = 0L,
                mediaTitle = ReleaseFilenameParser.parse(fileName).cleanTitle
            )

            val res = universalS3Client.uploadMultipartResumable(
                context = appContext,
                profile = profile,
                objectKey = objectKey,
                contentUri = contentUri,
                fileName = fileName,
                mimeType = mimeType,
                fileSizeBytes = fileSize,
                checkpointId = mediaId,
                checkpointDao = database.s3UploadCheckpointDao(),
                maxConcurrency = if (prefs.value.lowEndMode) 2 else 3,
                isPauseRequested = { s3UploadPauseRequested.get() }
            ) { prog ->
                _directS3UploadState.value = _directS3UploadState.value.copy(
                    phase = R2UploadPhase.UPLOADING,
                    uploadedBytes = prog.uploadedBytes,
                    confirmedBytes = prog.confirmedBytes,
                    totalBytes = prog.totalBytes,
                    completedParts = prog.completedParts,
                    totalParts = prog.totalParts,
                    bytesPerSecond = prog.bytesPerSecond
                )
            }

            res.onSuccess { uploaded ->
                _canResumeDirectS3Upload.value = false
                _directS3UploadState.value = _directS3UploadState.value.copy(
                    phase = R2UploadPhase.COMPLETED,
                    uploadedBytes = uploaded.fileSizeBytes,
                    confirmedBytes = uploaded.fileSizeBytes,
                    expiresAtMs = uploaded.expiresAtMs
                )
                firestoreRepo.updateRoomSharedCloudMedia(
                    roomCode = room.roomCode,
                    mediaSourceType = WatchRoomMediaSource.S3_PRESIGNED,
                    mediaUrl = uploaded.playbackUrl,
                    r2MediaId = mediaId,
                    r2Status = R2MediaStatus.READY,
                    r2FileName = fileName,
                    r2MimeType = mimeType,
                    r2FileSizeBytes = uploaded.fileSizeBytes,
                    r2ExpiresAtMs = uploaded.expiresAtMs,
                    mediaTitle = ReleaseFilenameParser.parse(fileName).cleanTitle,
                    resetPlayback = true
                )
                showToast("Uploaded to ${profile.providerType.shortBadge} — viewers ready to stream!")
            }.onFailure { err ->
                if (s3UploadPauseRequested.get() || err.message?.contains("paused", ignoreCase = true) == true) {
                    _canResumeDirectS3Upload.value = true
                    _directS3UploadState.value = _directS3UploadState.value.copy(
                        phase = R2UploadPhase.PAUSED,
                        errorMessage = "Upload paused — checkpoint saved. Tap Resume to continue."
                    )
                    showToast("Upload paused — progress saved in Room")
                } else {
                    _canResumeDirectS3Upload.value = true
                    _directS3UploadState.value = _directS3UploadState.value.copy(
                        phase = R2UploadPhase.FAILED,
                        errorMessage = err.localizedMessage ?: "Direct S3 upload failed"
                    )
                    firestoreRepo.updateRoomSharedCloudMedia(
                        roomCode = room.roomCode,
                        mediaSourceType = WatchRoomMediaSource.S3_PRESIGNED,
                        mediaUrl = "",
                        r2MediaId = mediaId,
                        r2Status = R2MediaStatus.FAILED,
                        r2FileName = fileName,
                        r2MimeType = mimeType,
                        r2FileSizeBytes = fileSize,
                        r2ExpiresAtMs = 0L
                    )
                    showToast("Upload failed: ${err.localizedMessage ?: "check credentials"}")
                }
            }
        }
    }

    fun pauseActiveS3Upload() {
        s3UploadPauseRequested.set(true)
        _canResumeDirectS3Upload.value = true
        showToast("Pausing upload after current chunks complete…")
    }

    fun resumeDirectS3Upload() {
        val room = lastPausedUploadRoom ?: _activeRoom.value ?: return
        val profile = lastPausedUploadProfile ?: return
        val uri = lastPausedUploadUri ?: return
        uploadViaDirectS3Profile(
            room = room,
            profile = profile,
            contentUri = uri,
            resumeCheckpointId = lastPausedUploadCheckpointId,
            resumeObjectKey = lastPausedUploadObjectKey
        )
    }

    private fun uploadViaLegacyWorker(room: WatchRoom, workerUrl: String, contentUri: Uri) {
        val fileName = resolveContentDisplayName(contentUri)
        val mimeType = appContext.contentResolver.getType(contentUri) ?: "video/mp4"
        val fileSize = resolveContentFileSize(contentUri)
        r2UploadManager.startNewUpload(
            scope = viewModelScope,
            workerBaseUrl = workerUrl,
            roomCode = room.roomCode,
            contentUri = contentUri.toString(),
            fileName = fileName,
            mimeType = mimeType,
            fileSizeBytes = fileSize,
            lowEndMode = prefs.value.lowEndMode,
            onInitCreated = { mediaId, initFileName, initMime, initSize, expiresAtMs ->
                firestoreRepo.updateRoomSharedCloudMedia(
                    roomCode = room.roomCode,
                    mediaSourceType = WatchRoomMediaSource.R2_SHARED,
                    mediaUrl = "",
                    r2MediaId = mediaId,
                    r2Status = R2MediaStatus.UPLOADING,
                    r2FileName = initFileName,
                    r2MimeType = initMime,
                    r2FileSizeBytes = initSize,
                    r2ExpiresAtMs = expiresAtMs,
                    mediaTitle = ReleaseFilenameParser.parse(initFileName).cleanTitle
                )
            },
            onCompleted = { result ->
                firestoreRepo.updateRoomSharedCloudMedia(
                    roomCode = room.roomCode,
                    mediaSourceType = WatchRoomMediaSource.R2_SHARED,
                    mediaUrl = R2PlaybackUrlResolver.buildKuroR2Uri(room.roomCode, result.mediaId),
                    r2MediaId = result.mediaId,
                    r2Status = R2MediaStatus.READY,
                    r2FileName = result.fileName,
                    r2MimeType = result.mimeType,
                    r2FileSizeBytes = result.fileSizeBytes,
                    r2ExpiresAtMs = result.expiresAtMs,
                    mediaTitle = ReleaseFilenameParser.parse(result.fileName).cleanTitle,
                    resetPlayback = true
                )
                showToast("Cloudflare R2 upload complete!")
            },
            onFailed = { err ->
                showToast("R2 upload failed: ${err.localizedMessage ?: "error"}")
            }
        )
    }

    fun cancelActiveUpload() {
        directUploadJob?.cancel()
        _directS3UploadState.value = R2UploadUiState()
        val roomCode = _activeRoomCode.value
        val workerUrl = prefs.value.serverConfig.r2WorkerBaseUrl
        if (roomCode != null && workerUrl.isNotBlank()) {
            viewModelScope.launch {
                r2UploadManager.cancelAndAbortUpload(workerUrl, roomCode)
            }
        }
    }

    // ─── DIRECT LOCAL FILE SYNC ───

    fun selectLocalVideoForDirectSync(uri: Uri) {
        val room = _activeRoom.value ?: return
        viewModelScope.launch {
            _isAnalyzingLocalFile.value = true
            val fpResult = withContext(Dispatchers.IO) {
                runCatching { LocalMediaFingerprinter.fingerprintUri(appContext, uri) }
            }
            _isAnalyzingLocalFile.value = false
            fpResult.onSuccess { fp ->
                _localDirectUri.value = uri
                _localDirectFingerprint.value = fp
                if (isCurrentUserRoomHost(room)) {
                    firestoreRepo.updateRoomDirectPlaybackMedia(
                        roomCode = room.roomCode,
                        fingerprintHash = fp.fingerprintHash,
                        fileSizeBytes = fp.fileSizeBytes,
                        durationMs = fp.durationMs,
                        formatLabel = fp.formatLabel,
                        displayLabel = fp.displayName,
                        mediaTitle = ReleaseFilenameParser.parse(fp.displayName).cleanTitle
                    )
                }
                evaluateDirectFileMatch(room)
                lastLoadedLocalDirectUri = uri.toString()
                playerController.loadAndPlay(
                    mediaId = "direct_${room.roomCode}",
                    title = fp.displayName,
                    rawSourceUrl = uri.toString(),
                    startPositionMs = room.positionMs,
                    autoPlay = room.playing,
                    isLocalDirectSync = true
                )
            }.onFailure { err ->
                showToast("Unable to analyze local file: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    fun allowDirectSyncOverride(allow: Boolean) {
        _directSyncOverrideAllowed.value = allow
    }

    private fun evaluateDirectFileMatch(room: WatchRoom) {
        val localFp = _localDirectFingerprint.value
        val eval = MediaFingerprintMatcher.evaluate(
            targetFingerprint = room.directMediaFingerprint,
            targetSizeBytes = room.directMediaSizeBytes,
            targetDurationMs = room.directMediaDurationMs,
            localFingerprint = localFp?.fingerprintHash.orEmpty(),
            localSizeBytes = localFp?.fileSizeBytes ?: 0L,
            localDurationMs = localFp?.durationMs ?: 0L
        )
        _directMatchEvaluation.value = eval
        viewModelScope.launch {
            val localProfile = prefs.value.profile
            firestoreRepo.upsertRoomParticipant(
                roomCode = room.roomCode,
                displayName = activeDisplayLabel(),
                isHost = isCurrentUserRoomHost(room),
                fileFingerprint = localFp?.fingerprintHash.orEmpty(),
                fileSizeBytes = localFp?.fileSizeBytes ?: 0L,
                fileDurationMs = localFp?.durationMs ?: 0L,
                fileLabel = localFp?.displayName.orEmpty(),
                matchStatus = eval.status,
                syncStatus = _syncHealthStatus.value,
                driftMs = _currentDriftMs.value,
                memberUids = room.memberUids,
                avatarUrl = localProfile.avatarCloudUrl,
                avatarPresetId = localProfile.avatarPresetId
            )
        }
    }

    fun publishActiveRoomParticipantPresence(roomOverride: WatchRoom? = null) {
        val room = roomOverride ?: _activeRoom.value ?: return
        val localFp = _localDirectFingerprint.value
        val localProfile = prefs.value.profile
        viewModelScope.launch {
            firestoreRepo.upsertRoomParticipant(
                roomCode = room.roomCode,
                displayName = activeDisplayLabel(),
                isHost = isCurrentUserRoomHost(room),
                fileFingerprint = localFp?.fingerprintHash.orEmpty(),
                fileSizeBytes = localFp?.fileSizeBytes ?: 0L,
                fileDurationMs = localFp?.durationMs ?: 0L,
                fileLabel = localFp?.displayName.orEmpty(),
                matchStatus = _directMatchEvaluation.value.status,
                syncStatus = _syncHealthStatus.value,
                driftMs = _currentDriftMs.value,
                memberUids = room.memberUids,
                avatarUrl = localProfile.avatarCloudUrl,
                avatarPresetId = localProfile.avatarPresetId
            )
        }
    }

    fun transferRoomHost(targetUid: String, targetName: String) {
        val room = _activeRoom.value ?: return
        if (!isCurrentUserRoomHost(room)) {
            showToast("Only the current host can transfer host control")
            return
        }
        viewModelScope.launch {
            firestoreRepo.transferRoomHost(room.roomCode, targetUid, targetName)
                .onSuccess { showToast("Transferred host control to $targetName") }
                .onFailure { err -> showToast("Host transfer failed: ${err.localizedMessage ?: "error"}") }
        }
    }

    private fun startDirectSyncLoop() {
        directSyncLoopJob?.cancel()
        directSyncLoopJob = viewModelScope.launch {
            while (isActive) {
                delay(2_000L)
                val room = _activeRoom.value ?: continue
                if (isCurrentUserRoomHost(room) && playerState.value.isPlaying) {
                    val snap = playerState.value
                    val expected = WatchPartySyncEngine.computeExpectedPositionMs(
                        authoritative = AuthoritativePlaybackState(
                            playing = room.playing,
                            positionMs = room.positionMs,
                            playbackSpeed = room.playbackSpeed,
                            syncVersion = room.syncVersion,
                            serverUpdatedAtMs = room.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                            lastSyncedByUid = room.lastSyncedByUid
                        ),
                        nowMs = System.currentTimeMillis()
                    )
                    if (abs(snap.positionMs - expected) > 2_500L) {
                        firestoreRepo.syncRoomPlayback(
                            roomCode = room.roomCode,
                            playing = snap.isPlaying,
                            positionMs = snap.positionMs,
                            playbackSpeed = snap.playbackSpeed.toDouble()
                        )
                    }
                }
            }
        }
    }

    // ─── VOICE CHANNEL ───

    fun joinVoiceChannel() {
        val room = _activeRoom.value ?: return
        _voiceJoined.value = true
        val hasAudioPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        voiceController.startVoiceCapture(hasAudioPermission = hasAudioPerm) { }
        voiceBeaconJob?.cancel()
        voiceBeaconJob = viewModelScope.launch {
            while (isActive && _voiceJoined.value) {
                firestoreRepo.joinOrUpdateVoice(
                    roomCode = room.roomCode,
                    displayName = activeDisplayLabel(),
                    muted = _voiceMuted.value,
                    deafened = _voiceDeafened.value,
                    speakingLevel = if (_voiceMuted.value) 0.0 else voiceController.micLevel.value.toDouble(),
                    memberUids = room.memberUids
                )
                delay(1_800L)
            }
        }
    }

    fun toggleVoiceMute() {
        _voiceMuted.value = voiceController.toggleMute()
    }

    fun toggleVoiceDeafen() {
        _voiceDeafened.value = voiceController.toggleDeafen()
    }

    fun leaveVoiceChannel() {
        val room = _activeRoom.value
        _voiceJoined.value = false
        voiceBeaconJob?.cancel()
        voiceController.stopVoiceCapture()
        if (room != null) {
            viewModelScope.launch { firestoreRepo.leaveVoice(room.roomCode) }
        }
    }

    fun leaveWatchRoom() {
        val room = _activeRoom.value
        leaveVoiceChannel()
        detachRoomObservers()
        _activeRoomCode.value = null
        _activeRoom.value = null
        _chatMessages.value = emptyList()
        _roomParticipants.value = emptyList()
        _voiceParticipants.value = emptyList()
        _floatingReactions.value = emptyList()
        if (room != null) {
            viewModelScope.launch {
                firestoreRepo.leaveRoomAsMember(room.roomCode, room.memberUids)
            }
        }
        showToast("Left Watch Party")
    }

    fun endWatchRoom() {
        val room = _activeRoom.value ?: return
        leaveVoiceChannel()
        detachRoomObservers()
        _activeRoomCode.value = null
        _activeRoom.value = null
        viewModelScope.launch {
            firestoreRepo.endRoom(room.roomCode)
        }
        showToast("Watch Party ended")
    }

    fun selectCastDevice(device: CastDevice?) {
        _activeCastDevice.value = device
        if (device != null) {
            showToast("Connected cast target: ${device.name}")
        }
    }

    fun startCastScan() {
        castManager.startScan(prefs.value.serverConfig)
    }

    fun castCurrentMediaTo(device: CastDevice) {
        val snap = playerState.value
        val rawUrl = playerController.resolveStreamUrl(snap.sourceUrl)
        if (rawUrl.isBlank()) {
            showToast("Start playing a video first to cast")
            return
        }
        viewModelScope.launch {
            // Local-File-to-Cast Bridge: auto-serve local content:// or file:// files over LAN HTTP Range
            val castUrl = if (rawUrl.startsWith("content://") || rawUrl.startsWith("file://")) {
                val lanRes = withContext(Dispatchers.IO) {
                    lanHttpServer.startWithLocalUri(rawUrl, snap.title.ifBlank { "Kuro Cast" })
                }
                lanRes.getOrNull()?.streamUrl ?: run {
                    showToast("Unable to bridge local file to Wi-Fi Cast server")
                    return@launch
                }
            } else {
                rawUrl
            }
            castManager.castMediaTo(
                device = device,
                mediaUrl = castUrl,
                mediaTitle = snap.title,
                positionMs = snap.positionMs,
                jwtToken = prefs.value.serverConfig.jwtToken
            ).onSuccess { msg ->
                _activeCastDevice.value = device
                showToast(msg)
            }.onFailure { err ->
                showToast("Cast failed: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    private fun detachRoomObservers() {
        roomObserverJob?.cancel()
        chatObserverJob?.cancel()
        voiceObserverJob?.cancel()
        participantsObserverJob?.cancel()
        queueObserverJob?.cancel()
        danmakuObserverJob?.cancel()
        directSyncLoopJob?.cancel()
        _roomQueue.value = emptyList()
        _roomDanmaku.value = emptyList()
        _ntpMetrics.value = NtpSyncMetrics()
    }

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars.random() }.joinToString("")
    }

    private fun resolveContentDisplayName(uri: Uri): String {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val name = c.getString(0)
                if (!name.isNullOrBlank()) return name
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
    }

    private fun resolveContentFileSize(uri: Uri): Long {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val sz = c.getLong(0)
                if (sz > 0L) return sz
            }
        }
        return appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
    }

    @OptIn(UnstableApi::class)
    override fun onCleared() {
        super.onCleared()
        detachRoomObservers()
        syncVaultObserverJob?.cancel()
        localDanmakuObserverJob?.cancel()
        chapterExtractionJob?.cancel()
        voiceBeaconJob?.cancel()
        directUploadJob?.cancel()
        voiceController.stopVoiceCapture()
        lanNsdManager.release()
        lanHttpServer.stop()
        torrentServer.stop()
        preTranscoder.cancel()
        filmstripGenerator.release()
        playerController.release()
    }
}

private fun CloudUpdateEntity.toDomain() = CloudUpdateItem(
    id = id,
    storageProfileId = storageProfileId,
    providerBadge = providerBadge,
    objectKey = objectKey,
    seriesTitle = seriesTitle,
    displayName = displayName,
    episodeNumber = episodeNumber,
    resolution = resolution,
    coverUrl = coverUrl,
    sizeBytes = sizeBytes,
    discoveredAtMs = discoveredAtMs,
    importedToLibrary = importedToLibrary
)

private fun DanmakuCommentEntity.toDomain() = DanmakuComment(
    id = id,
    mediaKey = mediaKey,
    senderUid = "local",
    senderName = senderName,
    text = text,
    timeMs = timeMs,
    colorArgb = colorArgb,
    mode = mode
)

private fun LocalLibraryEntity.toDomain() = LibraryItem(
    id = id,
    userId = userId,
    title = title,
    rawFilename = rawFilename,
    sourceUrl = sourceUrl,
    sourceType = sourceType,
    releaseGroup = releaseGroup,
    resolution = resolution,
    episodeNumber = episodeNumber,
    anilistId = anilistId,
    coverUrl = coverUrl,
    bannerUrl = bannerUrl,
    synopsis = synopsis,
    genres = genresCsv.split("|").filter { it.isNotBlank() },
    mediaKind = mediaKind,
    lastPositionMs = lastPositionMs,
    durationMs = durationMs,
    category = category.ifBlank { "Watching" },
    watched = watched,
    storageProfileId = storageProfileId,
    storageObjectKey = storageObjectKey,
    updatedAtMs = updatedAtMs
)

private fun LibraryItem.toEntity(ownerId: String) = LocalLibraryEntity(
    id = id,
    userId = ownerId,
    title = title,
    rawFilename = rawFilename,
    sourceUrl = sourceUrl,
    sourceType = sourceType,
    releaseGroup = releaseGroup,
    resolution = resolution,
    episodeNumber = episodeNumber,
    anilistId = anilistId,
    coverUrl = coverUrl,
    bannerUrl = bannerUrl,
    synopsis = synopsis,
    genresCsv = genres.joinToString("|"),
    mediaKind = mediaKind,
    lastPositionMs = lastPositionMs,
    durationMs = durationMs,
    pendingSync = false,
    updatedAtMs = updatedAtMs,
    category = category.ifBlank { "Watching" },
    watched = watched,
    storageProfileId = storageProfileId,
    storageObjectKey = storageObjectKey
)

private fun LocalPlaylistEntity.toDomain() = CloudPlaylist(
    id = id,
    userId = userId,
    name = name,
    description = description,
    coverUrl = coverUrl,
    itemIds = itemIdsCsv.split(",").filter { it.isNotBlank() },
    collaborative = collaborative
)

private fun CloudPlaylist.toEntity(ownerId: String) = LocalPlaylistEntity(
    id = id,
    userId = ownerId,
    name = name,
    description = description,
    coverUrl = coverUrl,
    itemIdsCsv = itemIds.joinToString(","),
    collaborative = collaborative,
    pendingSync = false,
    updatedAtMs = System.currentTimeMillis()
)

enum class MediaRemovalScope {
    LIBRARY_ONLY,
    LIBRARY_AND_VAULT,
    LIBRARY_AND_SOURCE
}

@Immutable
data class KuroShellConfig(
    val themePreset: KuroThemePreset = KuroThemePreset.MINT_OBSIDIAN,
    val customThemeEnabled: Boolean = false,
    val customPrimaryArgb: Long = 0xFFB8F0D8L,
    val customSecondaryArgb: Long = 0xFF7AD9B8L,
    val customBackgroundArgb: Long = 0xFF0A0D0CL,
    val lowEndMode: Boolean = false,
    val audioReactiveGlow: Boolean = true,
    val highRefreshRateEnabled: Boolean = true,
    val autoRotateVideo: Boolean = true,
    val setupWizardCompleted: Boolean = false,
    val pageTransitionStyle: String = "SLIDE_FADE",
    val blurEffectsEnabled: Boolean = true,
    val swipeBetweenTabsEnabled: Boolean = true,
    val swipeGestureSensitivity: Float = 0.75f,
    val playerGestureSensitivity: Float = 0.75f,
    val reduceMotionEnabled: Boolean = false,
    val autoEnterPipOnLeave: Boolean = true,
    val keepScreenOnInPlayer: Boolean = true,
    val showMiniPlayerProgressBar: Boolean = true
)

@Immutable
data class MiniPlayerSummary(
    val mediaId: String = "",
    val title: String = "",
    val sourceUrl: String = "",
    val isPlaying: Boolean = false,
    val isOfflineVault: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0
)

@Immutable
data class SyncVaultUiState(
    val enabled: Boolean = false,
    val passphrase: String = "",
    val isSyncing: Boolean = false,
    val statusSummary: String = "",
    val lastSyncedAtMs: Long = 0L
)

