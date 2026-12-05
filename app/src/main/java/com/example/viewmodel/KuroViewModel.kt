package com.example.viewmodel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.KuroBackupManager
import com.example.data.crypto.KuroCrypto
import com.example.data.library.LibrarySeriesOrganizer
import com.example.data.local.CachedMediaEntity
import com.example.data.local.KuroDatabase
import com.example.data.local.KuroLocalPrefs
import com.example.data.local.KuroPreferences
import com.example.data.local.LibraryCategoryEntity
import com.example.data.local.LocalLibraryEntity
import com.example.data.local.LocalPlaylistEntity
import com.example.data.local.MediaBookmarkEntity
import com.example.data.model.AudioEqPreset
import com.example.data.model.CastDevice
import com.example.data.model.CloudBucketObject
import com.example.data.model.CloudPlaylist
import com.example.data.model.DecryptedChatMessage
import com.example.data.model.FloatingReactionEvent
import com.example.data.model.KuroThemePreset
import com.example.data.model.LibraryItem
import com.example.data.model.LibrarySortOption
import com.example.data.model.LibraryViewMode
import com.example.data.model.MediaBookmark
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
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
import com.example.data.model.VoiceParticipant
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMediaSource
import com.example.data.model.WatchRoomMode
import com.example.data.network.AniListApi
import com.example.data.network.R2WorkerApi
import com.example.data.network.ReleaseFilenameParser
import com.example.data.r2.R2MultipartUploadManager
import com.example.data.r2.R2PlaybackUrlResolver
import com.example.data.repository.KuroFirestoreRepository
import com.example.data.repository.StorageProfileRepository
import com.example.data.repository.VaultRepository
import com.example.data.s3.S3ConnectionTestResult
import com.example.data.s3.S3SigV4Signer
import com.example.data.s3.UniversalS3Client
import com.example.media.AuthoritativePlaybackState
import com.example.media.CastDiscoveryManager
import com.example.media.KuroPlayerController
import com.example.media.LoadedSubtitleTrack
import com.example.media.LocalMediaFingerprint
import com.example.media.LocalMediaFingerprinter
import com.example.media.MediaFingerprintMatcher
import com.example.media.MediaMatchEvaluation
import com.example.media.PlayerUiSnapshot
import com.example.media.SubtitleEngine
import com.example.media.VoiceAudioController
import com.example.media.WatchPartySyncEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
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

    val playerState: StateFlow<PlayerUiSnapshot> = playerController.state
    val audioEnergyFlow: StateFlow<Float> = playerController.audioEnergyFlow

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
    private var voiceBeaconJob: Job? = null
    private var directSyncLoopJob: Job? = null
    private var directUploadJob: Job? = null
    private var lastAppliedSyncVersion = -1L
    private var lastLoadedRoomMediaKey = ""
    private var lastLoadedLocalDirectUri = ""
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
                _aspectMode.value = p.defaultAspectMode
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
                    val completedNow = snap.durationMs > 0L && (snap.positionMs.toFloat() / snap.durationMs.toFloat()) >= 0.90f
                    if (abs(snap.positionMs - lastProgressSavedMs) >= 4_000L) {
                        lastProgressSavedMs = snap.positionMs
                        database.offlineMirrorDao().updateProgress(
                            id = snap.mediaId,
                            positionMs = snap.positionMs,
                            durationMs = snap.durationMs,
                            watched = completedNow,
                            updatedAtMs = System.currentTimeMillis()
                        )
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
                database.offlineMirrorDao().updateProgress(
                    id = snap.mediaId,
                    positionMs = snap.durationMs,
                    durationMs = snap.durationMs,
                    watched = true,
                    updatedAtMs = System.currentTimeMillis()
                )
                preferences.recordWatchAnalytics(0L, completedEpisode = true, dayKey = dayKey)
            }
        }
        val upNext = LibrarySeriesOrganizer.findUpNextEpisode(snap.mediaId, libraryItems.value)
        if (upNext != null && _activeRoom.value == null) {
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
            showToast("Profile updated (${KuroPreferences.sanitizeUsername(username)})")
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
            val aniMeta = if (mediaKind == MediaKind.VIDEO && parsed.cleanTitle.length >= 2) {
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
        }
        showToast("Removed from library")
    }

    fun toggleEpisodeWatched(item: LibraryItem) {
        viewModelScope.launch(Dispatchers.IO) {
            database.offlineMirrorDao().setWatched(
                id = item.id,
                watched = !item.isCompleted,
                updatedAtMs = System.currentTimeMillis()
            )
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
            database.bookmarkDao().upsert(
                MediaBookmarkEntity(
                    id = "bm_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                    mediaId = snap.mediaId.ifBlank { snap.title },
                    mediaTitle = snap.title.ifBlank { "Media" },
                    positionMs = snap.positionMs,
                    note = note.trim().take(120),
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
        showToast("Bookmark saved")
    }

    fun deleteBookmark(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.bookmarkDao().deleteById(id)
        }
    }

    // ─── PLAYBACK & SUBTITLES ───

    fun playLibraryItem(item: LibraryItem) {
        viewModelScope.launch {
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
                startPositionMs = if (item.isCompleted) 0L else item.lastPositionMs
            )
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
            showToast("Encrypting ${item.title} into Offline Vault…")
            val resolved = playerController.resolveStreamUrl(item.sourceUrl)
            vaultRepository.cacheEncryptedMedia(
                item = item.copy(sourceUrl = resolved),
                jwtToken = prefs.value.serverConfig.jwtToken
            ).onSuccess {
                showToast("Saved ${item.title} to AES-256 Vault")
            }.onFailure { err ->
                showToast("Vault download failed: ${err.localizedMessage ?: "error"}")
            }
        }
    }

    fun deleteVaultItem(itemId: String) {
        viewModelScope.launch {
            vaultRepository.removeVaultItem(itemId)
            showToast("Deleted encrypted cache")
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
    fun setTranscodeProfile(profile: TranscodeProfile) = viewModelScope.launch {
        preferences.setTranscodeProfile(profile)
        playerController.selectTranscodeProfile(profile)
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

        roomObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoom(roomCode)
                .catch { err -> showToast("Room sync paused: ${err.localizedMessage ?: "network"}") }
                .collect { room ->
                    _activeRoom.value = room
                    if (room != null) {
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
                else -> ""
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

        // Apply remote sync state if authored by another participant or newer syncVersion
        if (room.syncVersion > lastAppliedSyncVersion && room.lastSyncedByUid != currentUserId) {
            lastAppliedSyncVersion = room.syncVersion
            val snap = playerState.value
            val drift = abs(snap.positionMs - room.positionMs)
            _currentDriftMs.value = snap.positionMs - room.positionMs
            if (drift > 1_200L) {
                playerController.seekTo(room.positionMs)
            }
            playerController.setPlaybackSpeed(room.playbackSpeed.toFloat())
            playerController.setPlaying(room.playing)
            _syncHealthStatus.value = if (room.playing) SyncHealthStatus.IN_SYNC else SyncHealthStatus.PAUSED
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

    private fun uploadViaDirectS3Profile(room: WatchRoom, profile: StorageProfile, contentUri: Uri) {
        directUploadJob?.cancel()
        directUploadJob = viewModelScope.launch {
            val fileName = resolveContentDisplayName(contentUri)
            val mimeType = appContext.contentResolver.getType(contentUri) ?: "video/mp4"
            val fileSize = resolveContentFileSize(contentUri)
            val mediaId = "wp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val safeFile = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val objectKey = "watchparty/${room.roomCode}/${mediaId}_$safeFile"

            _directS3UploadState.value = R2UploadUiState(
                phase = R2UploadPhase.INITIALIZING,
                roomCode = room.roomCode,
                mediaId = mediaId,
                contentUri = contentUri.toString(),
                fileName = fileName,
                mimeType = mimeType,
                totalBytes = fileSize,
                providerLabel = "${profile.name} (${profile.providerType.shortBadge})"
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

            val res = universalS3Client.uploadMultipart(
                context = appContext,
                profile = profile,
                objectKey = objectKey,
                contentUri = contentUri,
                mimeType = mimeType,
                fileSizeBytes = fileSize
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
                memberUids = room.memberUids
            )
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
        val url = playerController.resolveStreamUrl(snap.sourceUrl)
        if (url.isBlank()) {
            showToast("Start playing a video first to cast")
            return
        }
        viewModelScope.launch {
            castManager.castMediaTo(
                device = device,
                mediaUrl = url,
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
        directSyncLoopJob?.cancel()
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

    override fun onCleared() {
        super.onCleared()
        detachRoomObservers()
        voiceBeaconJob?.cancel()
        directUploadJob?.cancel()
        voiceController.stopVoiceCapture()
        playerController.release()
    }
}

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
