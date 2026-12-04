package com.example.viewmodel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.crypto.KuroCrypto
import com.example.data.local.CachedMediaEntity
import com.example.data.local.KuroDatabase
import com.example.data.local.KuroLocalPrefs
import com.example.data.local.KuroPreferences
import com.example.data.local.LocalLibraryEntity
import com.example.data.local.LocalPlaylistEntity
import com.example.data.model.CastDevice
import com.example.data.model.CloudPlaylist
import com.example.data.model.DecryptedChatMessage
import com.example.data.model.KuroThemePreset
import com.example.data.model.LibraryItem
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
import com.example.data.model.ParticipantMatchStatus
import com.example.data.model.R2MediaStatus
import com.example.data.model.R2UploadUiState
import com.example.data.model.RoomParticipant
import com.example.data.model.ServerConfig
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SyncHealthStatus
import com.example.data.model.TranscodeProfile
import com.example.data.model.UiState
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
import com.example.data.repository.VaultRepository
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
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    val isGuestSession: Boolean = currentUserId.startsWith("guest_")

    val vaultRepository = VaultRepository(appContext, database.vaultDao())
    val r2WorkerApi = R2WorkerApi(guestIdProvider = { if (isGuestSession) currentUserId else "" })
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
    val r2UploadState: StateFlow<R2UploadUiState> = r2UploadManager.state

    private val _workerHealthStatus = MutableStateFlow<String?>(null)
    val workerHealthStatus: StateFlow<String?> = _workerHealthStatus.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _isFetchingMetadata = MutableStateFlow(false)
    val isFetchingMetadata: StateFlow<Boolean> = _isFetchingMetadata.asStateFlow()

    private val _loadedSubtitle = MutableStateFlow<LoadedSubtitleTrack?>(null)
    val loadedSubtitle: StateFlow<LoadedSubtitleTrack?> = _loadedSubtitle.asStateFlow()

    private val _isOfflineSynced = MutableStateFlow(true)
    val isOfflineSynced: StateFlow<Boolean> = _isOfflineSynced.asStateFlow()

    // --- LIBRARY & PLAYLISTS (Firestore with Room offline fallback mirror) ---

    private val localLibraryFlow = database.offlineMirrorDao().observeLibrary(currentUserId)
    private val localPlaylistsFlow = database.offlineMirrorDao().observePlaylists(currentUserId)

    val vaultItems: StateFlow<List<CachedMediaEntity>> = vaultRepository.observeVaultItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val libraryState: StateFlow<UiState<List<LibraryItem>>> = if (isGuestSession) {
        localLibraryFlow
            .map<List<LocalLibraryEntity>, UiState<List<LibraryItem>>> { list ->
                UiState.Success(list.map { it.toDomain() })
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))
    } else {
        combine(
            firestoreRepo.observeLibraryItems()
                .map<List<LibraryItem>, Result<List<LibraryItem>>> { items ->
                    mirrorLibraryLocally(items)
                    _isOfflineSynced.value = true
                    Result.success(items)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    _isOfflineSynced.value = false
                    emit(Result.failure(firestoreError ?: error))
                },
            localLibraryFlow
        ) { cloudResult, localMirror ->
            cloudResult.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { err ->
                    if (localMirror.isNotEmpty()) {
                        UiState.Success(localMirror.map { it.toDomain() })
                    } else {
                        UiState.Error(err.message ?: "Unable to sync library")
                    }
                }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)
    }

    val playlistsState: StateFlow<UiState<List<CloudPlaylist>>> = if (isGuestSession) {
        localPlaylistsFlow
            .map<List<LocalPlaylistEntity>, UiState<List<CloudPlaylist>>> { list ->
                UiState.Success(list.map { it.toDomain() })
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))
    } else {
        combine(
            firestoreRepo.observePlaylists()
                .map<List<CloudPlaylist>, Result<List<CloudPlaylist>>> { playlists ->
                    mirrorPlaylistsLocally(playlists)
                    Result.success(playlists)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(Result.failure(firestoreError ?: error))
                },
            localPlaylistsFlow
        ) { cloudResult, localMirror ->
            cloudResult.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { err ->
                    if (localMirror.isNotEmpty()) {
                        UiState.Success(localMirror.map { it.toDomain() })
                    } else {
                        UiState.Error(err.message ?: "Unable to sync playlists")
                    }
                }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)
    }

    // --- WATCH PARTIES & COLLABORATIVE LISTENING ROOMS ---

    val myRoomsState: StateFlow<UiState<List<WatchRoom>>> = if (isGuestSession) {
        MutableStateFlow<UiState<List<WatchRoom>>>(UiState.Success(emptyList())).asStateFlow()
    } else {
        firestoreRepo.observeMyRooms()
            .map<List<WatchRoom>, UiState<List<WatchRoom>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error((firestoreError ?: error).message ?: "Failed to load watch rooms"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)
    }

    private val _activeRoomCode = MutableStateFlow<String?>(null)
    val activeRoomCode: StateFlow<String?> = _activeRoomCode.asStateFlow()

    private val _roomPassphrase = MutableStateFlow("")
    val roomPassphrase: StateFlow<String> = _roomPassphrase.asStateFlow()

    private val _activeRoom = MutableStateFlow<WatchRoom?>(null)
    val activeRoom: StateFlow<WatchRoom?> = _activeRoom.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<DecryptedChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<DecryptedChatMessage>> = _chatMessages.asStateFlow()

    private val _voiceParticipants = MutableStateFlow<List<VoiceParticipant>>(emptyList())
    val voiceParticipants: StateFlow<List<VoiceParticipant>> = _voiceParticipants.asStateFlow()

    private val _roomParticipants = MutableStateFlow<List<RoomParticipant>>(emptyList())
    val roomParticipants: StateFlow<List<RoomParticipant>> = _roomParticipants.asStateFlow()

    private val _localDirectFingerprint = MutableStateFlow<LocalMediaFingerprint?>(null)
    val localDirectFingerprint: StateFlow<LocalMediaFingerprint?> = _localDirectFingerprint.asStateFlow()

    private val _localMatchEvaluation = MutableStateFlow<MediaMatchEvaluation?>(null)
    val localMatchEvaluation: StateFlow<MediaMatchEvaluation?> = _localMatchEvaluation.asStateFlow()

    private val _isFingerprintingLocalFile = MutableStateFlow(false)
    val isFingerprintingLocalFile: StateFlow<Boolean> = _isFingerprintingLocalFile.asStateFlow()

    private val _syncHealthStatus = MutableStateFlow(SyncHealthStatus.IDLE)
    val syncHealthStatus: StateFlow<SyncHealthStatus> = _syncHealthStatus.asStateFlow()

    private val _syncDriftMs = MutableStateFlow(0L)
    val syncDriftMs: StateFlow<Long> = _syncDriftMs.asStateFlow()

    private var roomObserverJob: Job? = null
    private var chatObserverJob: Job? = null
    private var voiceObserverJob: Job? = null
    private var participantsObserverJob: Job? = null
    private var syncDriftMonitorJob: Job? = null

    private var lastLocalSyncPublishMs: Long = 0L
    private var lastPublishedPositionMs: Long = 0L
    private var lastPublishedPlaying: Boolean? = null
    private var lastPublishedSpeed: Float? = null
    private var hasAppliedInitialRoomSync: Boolean = false
    private var lastPublishedDirectTargetHash: String? = null
    private var isApplyingRemoteSync: Boolean = false

    val isLowRamDevice: Boolean by lazy {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }

    init {
        if (!isGuestSession && Firebase.auth.currentUser != null) {
            viewModelScope.launch {
                val currentPrefs = preferences.prefsFlow.first()
                val displayName = currentPrefs.displayName.ifBlank {
                    Firebase.auth.currentUser?.displayName ?: "Kuro Viewer"
                }
                firestoreRepo.ensureUserProfile(
                    displayName = displayName,
                    themePreset = currentPrefs.themePreset,
                    audioReactiveGlow = currentPrefs.audioReactiveGlow,
                    lowEndMode = currentPrefs.lowEndMode || isLowRamDevice
                )
                flushPendingOfflineSync()
            }
        }
        viewModelScope.launch {
            preferences.prefsFlow.collect { p ->
                playerController.applyConfig(
                    serverConfig = p.serverConfig,
                    lowEnd = p.lowEndMode,
                    hwAccel = p.hardwareAcceleration,
                    transcodeProfile = p.transcodeProfile
                )
            }
        }
    }

    fun currentDisplayName(): String {
        return prefs.value.displayName.trim().ifBlank {
            Firebase.auth.currentUser?.displayName?.trim().orEmpty().ifBlank { "Kuro Viewer" }
        }
    }

    fun updateDisplayName(newName: String) {
        val clean = newName.trim().take(48)
        if (clean.isEmpty()) {
            showToast("Display name cannot be empty")
            return
        }
        viewModelScope.launch {
            preferences.setDisplayName(clean)
            showToast("Display name set to $clean")
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    private fun showToast(message: String) {
        _toastMessage.value = message
    }

    // --- LIBRARY & ANILIST AUTO-FETCH ---

    fun addMediaSource(
        sourceUrlOrPath: String,
        sourceType: MediaSourceType,
        customTitle: String = "",
        mediaKindOverride: MediaKind? = null
    ) {
        val raw = sourceUrlOrPath.trim()
        if (raw.isEmpty()) {
            showToast("Please enter a Cloudflare R2 URL, VPS stream, or magnet URI")
            return
        }
        viewModelScope.launch {
            _isFetchingMetadata.value = true
            val parsed = ReleaseFilenameParser.parse(raw)
            val queryTitle = customTitle.trim().ifBlank { parsed.cleanTitle }
            val anilist = aniListApi.searchAnime(queryTitle)

            val finalTitle = anilist?.title ?: queryTitle
            val resolvedKind = mediaKindOverride ?: if (parsed.isAudio) MediaKind.AUDIO else MediaKind.VIDEO

            val result = firestoreRepo.addLibraryItem(
                title = finalTitle,
                rawFilename = parsed.rawFilename,
                sourceUrl = raw,
                sourceType = sourceType,
                releaseGroup = parsed.releaseGroup,
                resolution = parsed.resolution,
                episodeNumber = parsed.episodeNumber,
                anilistId = anilist?.anilistId ?: 0,
                coverUrl = anilist?.coverUrl.orEmpty(),
                bannerUrl = anilist?.bannerUrl.orEmpty(),
                synopsis = anilist?.synopsis.orEmpty(),
                genres = anilist?.genres.orEmpty(),
                mediaKind = resolvedKind
            )
            _isFetchingMetadata.value = false
            result.fold(
                onSuccess = {
                    val matchNote = if (anilist != null) " • Matched on AniList" else ""
                    showToast("Added $finalTitle$matchNote")
                },
                onFailure = {
                    // Save offline mirror with pendingSync = true for poor internet resilience
                    val offlineId = "local_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                    database.offlineMirrorDao().upsertLibraryItem(
                        LocalLibraryEntity(
                            id = offlineId,
                            userId = currentUserId,
                            title = finalTitle,
                            rawFilename = parsed.rawFilename,
                            sourceUrl = raw,
                            sourceType = sourceType.name,
                            releaseGroup = parsed.releaseGroup,
                            resolution = parsed.resolution,
                            episodeNumber = parsed.episodeNumber,
                            anilistId = anilist?.anilistId ?: 0,
                            coverUrl = anilist?.coverUrl.orEmpty(),
                            bannerUrl = anilist?.bannerUrl.orEmpty(),
                            synopsis = anilist?.synopsis.orEmpty(),
                            genresCsv = anilist?.genres?.joinToString("|").orEmpty(),
                            mediaKind = resolvedKind.name,
                            lastPositionMs = 0L,
                            durationMs = 0L,
                            pendingSync = true,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    showToast("Saved offline ($finalTitle) — will sync when online")
                }
            )
        }
    }

    fun importLocalSafMedia(uri: Uri) {
        val displayName = resolveUriDisplayName(uri) ?: uri.lastPathSegment ?: "Local_Media.mkv"
        addMediaSource(
            sourceUrlOrPath = uri.toString(),
            sourceType = MediaSourceType.LOCAL_SAF,
            customTitle = ReleaseFilenameParser.parse(displayName).cleanTitle
        )
    }

    fun deleteLibraryItem(itemId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteLibraryItem(itemId)
            database.offlineMirrorDao().deleteLibraryItem(itemId)
            vaultRepository.removeVaultItem(itemId)
            showToast("Removed from library")
        }
    }

    // --- PLAYBACK, SUBTITLES & VAULT ---

    fun playLibraryItem(item: LibraryItem, preferOfflineVault: Boolean = true) {
        viewModelScope.launch {
            val cached = if (preferOfflineVault) vaultRepository.getVaultItem(item.id) else null
            val urlToPlay = if (cached != null && cached.downloadState == "ENCRYPTED") {
                vaultRepository.buildVaultUri(item.id)
            } else {
                item.sourceUrl
            }
            playerController.loadAndPlay(
                mediaId = item.id,
                title = if (item.episodeNumber > 0) "${item.title} • Ep ${item.episodeNumber}" else item.title,
                rawSourceUrl = urlToPlay,
                coverUrl = item.coverUrl,
                startPositionMs = item.lastPositionMs,
                autoPlay = true
            )
        }
    }

    fun playVaultEntity(entity: CachedMediaEntity) {
        playerController.loadAndPlay(
            mediaId = entity.itemId,
            title = entity.title,
            rawSourceUrl = vaultRepository.buildVaultUri(entity.itemId),
            coverUrl = entity.coverUrl,
            startPositionMs = 0L,
            autoPlay = true
        )
    }

    fun persistCurrentProgress() {
        val snap = playerState.value
        if (snap.mediaId.isBlank() || snap.positionMs <= 0L) return
        viewModelScope.launch {
            firestoreRepo.updatePlaybackProgress(snap.mediaId, snap.positionMs, snap.durationMs)
        }
    }

    fun loadExternalSubtitleUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val name = resolveUriDisplayName(uri) ?: "External Subtitle"
                val content = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: return@launch
                val track = SubtitleEngine.parse(content, name)
                _loadedSubtitle.value = track
                showToast("Loaded ${track.format.label} (${track.cues.size} cues)")
            } catch (e: Exception) {
                showToast("Could not parse subtitle: ${e.localizedMessage}")
            }
        }
    }

    fun clearSubtitleTrack() {
        _loadedSubtitle.value = null
    }

    fun autoSyncSubtitles() {
        val track = _loadedSubtitle.value ?: run {
            showToast("Load an ASS, SRT, or VTT file first")
            return
        }
        val offset = SubtitleEngine.suggestAutoSyncOffsetMs(track, playerState.value.positionMs)
        updateSubtitleStyle(prefs.value.subtitleStyle.copy(syncOffsetMs = offset))
        showToast("Auto-synced subtitles (${if (offset >= 0) "+$offset" else "$offset"} ms)")
    }

    fun cacheItemToEncryptedVault(item: LibraryItem) {
        viewModelScope.launch {
            showToast("Encrypting ${item.title} into AES-256 Vault…")
            val result = vaultRepository.cacheEncryptedMedia(item, prefs.value.serverConfig.jwtToken)
            result.fold(
                onSuccess = { showToast("Encrypted & cached offline: ${item.title}") },
                onFailure = { showToast("Vault cache failed: ${it.localizedMessage ?: "Network error"}") }
            )
        }
    }

    fun deleteFromVault(itemId: String) {
        viewModelScope.launch {
            vaultRepository.removeVaultItem(itemId)
            showToast("Deleted encrypted vault cache")
        }
    }

    // --- CLOUD PLAYLISTS + OFFLINE SYNC ---

    fun createPlaylist(name: String, description: String, collaborative: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val res = firestoreRepo.createPlaylist(name, description, collaborative)
            res.fold(
                onSuccess = { showToast("Created cloud playlist \"$name\"") },
                onFailure = {
                    val localId = "pl_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                    database.offlineMirrorDao().upsertPlaylist(
                        LocalPlaylistEntity(
                            id = localId,
                            userId = currentUserId,
                            name = name.trim().take(100),
                            description = description.trim().take(500),
                            coverUrl = "",
                            itemIdsCsv = "",
                            collaborative = collaborative,
                            pendingSync = true,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    showToast("Playlist saved offline — queued for cloud sync")
                }
            )
        }
    }

    fun addItemToPlaylist(playlist: CloudPlaylist, itemId: String) {
        viewModelScope.launch {
            val next = (playlist.itemIds + itemId).distinct()
            firestoreRepo.updatePlaylistItems(playlist.id, next)
            showToast("Added to ${playlist.name}")
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            firestoreRepo.deletePlaylist(playlistId)
            database.offlineMirrorDao().deletePlaylist(playlistId)
            showToast("Deleted playlist")
        }
    }

    fun flushPendingOfflineSync() {
        viewModelScope.launch(Dispatchers.IO) {
            val pendingLib = database.offlineMirrorDao().getPendingLibraryItems(currentUserId)
            pendingLib.forEach { entity ->
                val res = firestoreRepo.addLibraryItem(
                    title = entity.title,
                    rawFilename = entity.rawFilename,
                    sourceUrl = entity.sourceUrl,
                    sourceType = MediaSourceType.fromRaw(entity.sourceType),
                    releaseGroup = entity.releaseGroup,
                    resolution = entity.resolution,
                    episodeNumber = entity.episodeNumber,
                    anilistId = entity.anilistId,
                    coverUrl = entity.coverUrl,
                    bannerUrl = entity.bannerUrl,
                    synopsis = entity.synopsis,
                    genres = entity.genresCsv.split("|").filter { it.isNotBlank() },
                    mediaKind = MediaKind.fromRaw(entity.mediaKind),
                    customDocId = entity.id
                )
                if (res.isSuccess) {
                    database.offlineMirrorDao().upsertLibraryItem(entity.copy(pendingSync = false))
                }
            }

            val pendingPlaylists = database.offlineMirrorDao().getPendingPlaylists(currentUserId)
            pendingPlaylists.forEach { entity ->
                val res = firestoreRepo.createPlaylist(
                    name = entity.name,
                    description = entity.description,
                    collaborative = entity.collaborative,
                    itemIds = entity.itemIdsCsv.split(",").filter { it.isNotBlank() },
                    coverUrl = entity.coverUrl,
                    customDocId = entity.id
                )
                if (res.isSuccess) {
                    database.offlineMirrorDao().upsertPlaylist(entity.copy(pendingSync = false))
                }
            }
        }
    }

    // --- WATCH PARTIES, E2EE CHAT & DISCORD-LIKE VOICE CHANNELS ---

    fun createWatchRoom(
        title: String,
        mode: WatchRoomMode,
        mediaItem: LibraryItem?,
        passphrase: String
    ) {
        if (isGuestSession || Firebase.auth.currentUser == null) {
            showToast("Sign in with Google to host a new room, or join an existing room with an invite code")
            return
        }
        viewModelScope.launch {
            val code = generateRoomCode()
            val salt = KuroCrypto.generateRandomSaltB64()
            val hostName = currentDisplayName()
            val isLocalOnly = mediaItem?.sourceType == MediaSourceType.LOCAL_SAF.name ||
                mediaItem?.sourceUrl?.startsWith("content://", ignoreCase = true) == true ||
                mediaItem?.sourceUrl?.startsWith("file://", ignoreCase = true) == true
            val shareableItem = if (isLocalOnly) null else mediaItem

            val result = firestoreRepo.createRoom(
                roomCode = code,
                title = title.ifBlank { if (mode == WatchRoomMode.CINEMA) "Cinema Night" else "Listening Lounge" },
                mode = mode,
                mediaUrl = shareableItem?.sourceUrl.orEmpty(),
                mediaTitle = shareableItem?.title.orEmpty(),
                coverUrl = shareableItem?.coverUrl.orEmpty(),
                e2eeSaltB64 = salt,
                hostDisplayName = hostName
            )
            result.fold(
                onSuccess = { createdCode ->
                    _roomPassphrase.value = passphrase.trim()
                    attachToRoom(createdCode)
                    if (shareableItem != null) {
                        playLibraryItem(shareableItem, preferOfflineVault = false)
                    }
                    showToast("Created room $createdCode • E2EE active")
                },
                onFailure = { showToast("Could not create room: ${it.localizedMessage}") }
            )
        }
    }

    fun joinWatchRoom(roomCode: String, passphrase: String) {
        val clean = roomCode.trim().uppercase()
        if (clean.length < 4) {
            showToast("Enter a valid room invite code")
            return
        }
        viewModelScope.launch {
            val res = firestoreRepo.joinRoomByCode(clean)
            res.fold(
                onSuccess = { room ->
                    _roomPassphrase.value = passphrase.trim()
                    attachToRoom(room.roomCode)
                    val playbackUri = resolveWatchRoomPlaybackUri(room)
                    if (playbackUri.isNotBlank()) {
                        playerController.loadAndPlay(
                            mediaId = room.roomCode,
                            title = room.mediaTitle.ifBlank { room.r2FileName.ifBlank { room.title } },
                            rawSourceUrl = playbackUri,
                            coverUrl = room.coverUrl,
                            startPositionMs = room.positionMs,
                            autoPlay = room.playing
                        )
                    }
                    showToast("Joined room ${room.roomCode}")
                },
                onFailure = { showToast(it.localizedMessage ?: "Failed to join room") }
            )
        }
    }

    fun openExistingRoom(room: WatchRoom, passphrase: String = _roomPassphrase.value) {
        _roomPassphrase.value = passphrase
        attachToRoom(room.roomCode)
        val playbackUri = resolveWatchRoomPlaybackUri(room)
        if (playbackUri.isNotBlank() && playbackUri != playerState.value.sourceUrl) {
            playerController.loadAndPlay(
                mediaId = room.roomCode,
                title = room.mediaTitle.ifBlank { room.r2FileName.ifBlank { room.title } },
                rawSourceUrl = playbackUri,
                coverUrl = room.coverUrl,
                startPositionMs = room.positionMs,
                autoPlay = room.playing
            )
        }
    }

    fun updateRoomPassphrase(newPassphrase: String) {
        _roomPassphrase.value = newPassphrase
        val code = _activeRoomCode.value ?: return
        attachToRoom(code)
    }

    private fun attachToRoom(roomCode: String) {
        detachRoomListeners()
        _activeRoomCode.value = roomCode
        hasAppliedInitialRoomSync = false
        lastPublishedDirectTargetHash = null
        _syncHealthStatus.value = SyncHealthStatus.IDLE
        _syncDriftMs.value = 0L

        viewModelScope.launch {
            r2UploadManager.inspectCheckpointForRoom(roomCode)
        }

        roomObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoom(roomCode)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    _syncHealthStatus.value = SyncHealthStatus.RECONNECTING
                    hasAppliedInitialRoomSync = false
                    showToast("Room sync reconnecting: ${(fsErr ?: error).message}")
                }
                .collect { room ->
                    _activeRoom.value = room
                    if (room == null) return@collect

                    if (room.status == "ENDED") {
                        _syncHealthStatus.value = SyncHealthStatus.IDLE
                        playerController.setPlaying(false)
                        showToast("Watch Room ${room.roomCode} ended")
                        return@collect
                    }

                    val sourceMode = WatchRoomMediaSource.fromRaw(room.mediaSourceType)
                    if (sourceMode == WatchRoomMediaSource.LOCAL_DIRECT_SYNC) {
                        val fp = _localDirectFingerprint.value
                        val eval = MediaFingerprintMatcher.evaluate(
                            targetFingerprint = room.directMediaFingerprint,
                            targetSizeBytes = room.directMediaSizeBytes,
                            targetDurationMs = room.directMediaDurationMs,
                            localFingerprint = fp?.fingerprintHash.orEmpty(),
                            localSizeBytes = fp?.fileSizeBytes ?: 0L,
                            localDurationMs = fp?.durationMs ?: 0L
                        )
                        _localMatchEvaluation.value = eval
                        if (lastPublishedDirectTargetHash != room.directMediaFingerprint) {
                            lastPublishedDirectTargetHash = room.directMediaFingerprint
                            publishMyParticipantPresence(room, fp, eval.status)
                        }
                        if (eval.status != ParticipantMatchStatus.READY) {
                            _syncHealthStatus.value = SyncHealthStatus.WAITING_FOR_MEDIA
                        }
                    } else if (lastPublishedDirectTargetHash == null) {
                        lastPublishedDirectTargetHash = ""
                        publishMyParticipantPresence(room, null, ParticipantMatchStatus.READY)
                    }

                    if (room.lastSyncedByUid != currentUserId || !hasAppliedInitialRoomSync) {
                        applyRemoteRoomSync(room, forceHardSync = !hasAppliedInitialRoomSync)
                    }
                    hasAppliedInitialRoomSync = true
                }
        }

        participantsObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoomParticipants(roomCode)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collect { participants ->
                    _roomParticipants.value = participants
                }
        }

        syncDriftMonitorJob = viewModelScope.launch {
            while (isActive) {
                delay(1_500L)
                val room = _activeRoom.value ?: continue
                if (room.status == "ENDED") continue
                val sourceMode = WatchRoomMediaSource.fromRaw(room.mediaSourceType)
                if (sourceMode == WatchRoomMediaSource.LOCAL_DIRECT_SYNC &&
                    _localMatchEvaluation.value?.status != ParticipantMatchStatus.READY
                ) {
                    _syncHealthStatus.value = SyncHealthStatus.WAITING_FOR_MEDIA
                    continue
                }
                if (!room.playing) {
                    _syncHealthStatus.value = SyncHealthStatus.PAUSED
                    _syncDriftMs.value = 0L
                    continue
                }
                val snap = playerState.value
                if (snap.sourceUrl.isBlank()) continue
                val plan = WatchPartySyncEngine.evaluate(
                    authoritative = room.toAuthoritativeState(),
                    localPositionMs = snap.positionMs,
                    localIsPlaying = snap.isPlaying,
                    localDurationMs = snap.durationMs,
                    nowMs = System.currentTimeMillis(),
                    forceHardSync = false
                )
                _syncHealthStatus.value = plan.status
                _syncDriftMs.value = plan.driftMs
                if (plan.seekToMs != null) {
                    playerController.seekTo(plan.seekToMs)
                }
                if (abs(snap.playbackSpeed - plan.targetSpeed) >= 0.015f) {
                    playerController.setPlaybackSpeed(plan.targetSpeed)
                }
                if (plan.shouldPlay != snap.isPlaying) {
                    playerController.setPlaying(plan.shouldPlay)
                }
            }
        }

        chatObserverJob = viewModelScope.launch {
            combine(
                firestoreRepo.observeRoomMessages(roomCode),
                _activeRoom,
                _roomPassphrase
            ) { encryptedList, room, pass ->
                val salt = room?.e2eeSaltB64.orEmpty()
                val key = if (salt.isNotBlank()) KuroCrypto.deriveRoomKey(roomCode, pass, salt) else null
                encryptedList.map { msg ->
                    val decrypted = key?.let { KuroCrypto.decryptChatMessage(msg.ciphertextB64, msg.ivB64, it) }
                    DecryptedChatMessage(
                        id = msg.id,
                        senderUid = msg.senderUid,
                        senderName = msg.senderName,
                        plaintext = decrypted?.getOrNull() ?: "🔒 Encrypted message (check passphrase)",
                        verifiedE2ee = decrypted?.isSuccess == true,
                        timestampMs = msg.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
            }.catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
            }.collect { decrypted ->
                _chatMessages.value = decrypted
            }
        }

        voiceObserverJob = viewModelScope.launch {
            firestoreRepo.observeVoiceParticipants(roomCode)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collect { participants ->
                    _voiceParticipants.value = participants
                }
        }
    }

    private fun WatchRoom.toAuthoritativeState(): AuthoritativePlaybackState = AuthoritativePlaybackState(
        playing = playing,
        positionMs = positionMs,
        playbackSpeed = playbackSpeed,
        syncVersion = syncVersion,
        serverUpdatedAtMs = updatedAt?.toDate()?.time ?: 0L,
        lastSyncedByUid = lastSyncedByUid
    )

    private fun publishMyParticipantPresence(
        room: WatchRoom,
        fingerprint: LocalMediaFingerprint?,
        matchStatus: ParticipantMatchStatus
    ) {
        viewModelScope.launch {
            firestoreRepo.upsertRoomParticipant(
                roomCode = room.roomCode,
                displayName = currentDisplayName(),
                isHost = room.hostUid == currentUserId,
                fileFingerprint = fingerprint?.fingerprintHash.orEmpty(),
                fileSizeBytes = fingerprint?.fileSizeBytes ?: 0L,
                fileDurationMs = fingerprint?.durationMs ?: 0L,
                fileLabel = fingerprint?.displayName.orEmpty(),
                matchStatus = matchStatus,
                syncStatus = _syncHealthStatus.value,
                driftMs = _syncDriftMs.value,
                memberUids = room.memberUids
            )
        }
    }

    fun selectLocalFileForDirectSync(uri: Uri) {
        val room = _activeRoom.value ?: run {
            showToast("Open an active Watch Party room first")
            return
        }
        val isHost = room.hostUid == currentUserId
        if (!isHost && WatchRoomMediaSource.fromRaw(room.mediaSourceType) != WatchRoomMediaSource.LOCAL_DIRECT_SYNC) {
            showToast("Wait for the host to start Direct Playback Sync first")
            return
        }

        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        viewModelScope.launch {
            _isFingerprintingLocalFile.value = true
            val fpResult = runCatching { LocalMediaFingerprinter.fingerprintUri(appContext, uri) }
            _isFingerprintingLocalFile.value = false

            val fp = fpResult.getOrElse { err ->
                showToast("Could not inspect local video: ${err.localizedMessage ?: "Permission denied"}")
                return@launch
            }

            _localDirectFingerprint.value = fp
            val parsedTitle = ReleaseFilenameParser.parse(fp.displayName).cleanTitle.ifBlank { fp.displayName }

            if (isHost) {
                val updateRes = firestoreRepo.updateRoomDirectPlaybackMedia(
                    roomCode = room.roomCode,
                    fingerprintHash = fp.fingerprintHash,
                    fileSizeBytes = fp.fileSizeBytes,
                    durationMs = fp.durationMs,
                    formatLabel = fp.formatLabel,
                    displayLabel = fp.displayName,
                    mediaTitle = parsedTitle,
                    resetPlayback = true
                )
                updateRes.fold(
                    onSuccess = {
                        val eval = MediaFingerprintMatcher.evaluate(
                            targetFingerprint = fp.fingerprintHash,
                            targetSizeBytes = fp.fileSizeBytes,
                            targetDurationMs = fp.durationMs,
                            localFingerprint = fp.fingerprintHash,
                            localSizeBytes = fp.fileSizeBytes,
                            localDurationMs = fp.durationMs
                        )
                        _localMatchEvaluation.value = eval
                        lastPublishedDirectTargetHash = fp.fingerprintHash
                        publishMyParticipantPresence(room, fp, ParticipantMatchStatus.READY)
                        playerController.loadAndPlay(
                            mediaId = room.roomCode,
                            title = parsedTitle,
                            rawSourceUrl = fp.contentUri,
                            startPositionMs = 0L,
                            autoPlay = false,
                            isLocalDirectSync = true
                        )
                        _syncHealthStatus.value = SyncHealthStatus.PAUSED
                        _syncDriftMs.value = 0L
                        showToast("Direct Sync armed for \"$parsedTitle\" — participants can now match their copy")
                    },
                    onFailure = { err ->
                        showToast("Could not bind Direct Sync video: ${err.localizedMessage}")
                    }
                )
            } else {
                val eval = MediaFingerprintMatcher.evaluate(
                    targetFingerprint = room.directMediaFingerprint,
                    targetSizeBytes = room.directMediaSizeBytes,
                    targetDurationMs = room.directMediaDurationMs,
                    localFingerprint = fp.fingerprintHash,
                    localSizeBytes = fp.fileSizeBytes,
                    localDurationMs = fp.durationMs
                )
                _localMatchEvaluation.value = eval
                publishMyParticipantPresence(room, fp, eval.status)
                if (eval.status == ParticipantMatchStatus.READY) {
                    val expectedPos = WatchPartySyncEngine.computeExpectedPositionMs(
                        authoritative = room.toAuthoritativeState(),
                        nowMs = System.currentTimeMillis(),
                        localDurationMs = fp.durationMs
                    )
                    playerController.loadAndPlay(
                        mediaId = room.roomCode,
                        title = room.mediaTitle.ifBlank { parsedTitle },
                        rawSourceUrl = fp.contentUri,
                        startPositionMs = expectedPos,
                        autoPlay = room.playing,
                        isLocalDirectSync = true
                    )
                    playerController.setPlaybackSpeed(room.playbackSpeed.toFloat())
                    _syncHealthStatus.value = if (room.playing) SyncHealthStatus.IN_SYNC else SyncHealthStatus.PAUSED
                    _syncDriftMs.value = 0L
                    showToast("Matched host video! Ready for synchronized playback")
                } else {
                    _syncHealthStatus.value = SyncHealthStatus.WAITING_FOR_MEDIA
                    showToast(eval.userFriendlyMessage)
                }
            }
        }
    }

    fun startDirectSyncedPlayback() {
        val room = _activeRoom.value ?: return
        if (room.hostUid != currentUserId) {
            showToast("Only the host can start the Direct Sync session")
            return
        }
        val fp = _localDirectFingerprint.value
        if (fp == null || _localMatchEvaluation.value?.status != ParticipantMatchStatus.READY) {
            showToast("Select your local video file first")
            return
        }
        if (playerState.value.sourceUrl != fp.contentUri) {
            playerController.loadAndPlay(
                mediaId = room.roomCode,
                title = room.mediaTitle.ifBlank { fp.displayName },
                rawSourceUrl = fp.contentUri,
                startPositionMs = room.positionMs,
                autoPlay = true,
                isLocalDirectSync = true
            )
        } else {
            playerController.setPlaying(true)
        }
        broadcastRoomPlayback(
            playing = true,
            positionMs = playerState.value.positionMs,
            speed = playerState.value.playbackSpeed,
            force = true
        )
        _syncHealthStatus.value = SyncHealthStatus.IN_SYNC
    }

    fun transferHostTo(participant: RoomParticipant) {
        val room = _activeRoom.value ?: return
        if (room.hostUid != currentUserId) {
            showToast("Only the current host can transfer host controls")
            return
        }
        if (participant.userId.startsWith("guest_")) {
            showToast("Host role can only be transferred to a signed-in member")
            return
        }
        viewModelScope.launch {
            val res = firestoreRepo.transferRoomHost(
                roomCode = room.roomCode,
                newHostUid = participant.userId,
                newHostName = participant.displayName
            )
            res.fold(
                onSuccess = {
                    publishMyParticipantPresence(
                        room = room.copy(hostUid = participant.userId, hostName = participant.displayName),
                        fingerprint = _localDirectFingerprint.value,
                        matchStatus = _localMatchEvaluation.value?.status ?: ParticipantMatchStatus.READY
                    )
                    showToast("Transferred host controls to ${participant.displayName}")
                },
                onFailure = { err ->
                    showToast("Could not transfer host: ${err.localizedMessage}")
                }
            )
        }
    }

    private fun resolveWatchRoomPlaybackUri(room: WatchRoom): String {
        val sourceMode = WatchRoomMediaSource.fromRaw(room.mediaSourceType)
        if (sourceMode == WatchRoomMediaSource.LOCAL_DIRECT_SYNC) {
            return if (_localMatchEvaluation.value?.status == ParticipantMatchStatus.READY) {
                _localDirectFingerprint.value?.contentUri.orEmpty()
            } else ""
        }
        val isR2 = sourceMode == WatchRoomMediaSource.R2_SHARED
        val r2Status = R2MediaStatus.fromRaw(room.r2Status)
        if (isR2 && r2Status == R2MediaStatus.READY && room.r2MediaId.isNotBlank()) {
            return R2PlaybackUrlResolver.buildKuroR2Uri(room.roomCode, room.r2MediaId)
        }
        return room.mediaUrl
    }

    private fun applyRemoteRoomSync(room: WatchRoom, forceHardSync: Boolean = false) {
        if (isApplyingRemoteSync) return
        isApplyingRemoteSync = true
        try {
            val currentSnap = playerState.value
            val sourceMode = WatchRoomMediaSource.fromRaw(room.mediaSourceType)
            if (sourceMode == WatchRoomMediaSource.LOCAL_DIRECT_SYNC &&
                _localMatchEvaluation.value?.status != ParticipantMatchStatus.READY
            ) {
                _syncHealthStatus.value = SyncHealthStatus.WAITING_FOR_MEDIA
                return
            }

            val authState = room.toAuthoritativeState()
            val expectedPos = WatchPartySyncEngine.computeExpectedPositionMs(
                authoritative = authState,
                nowMs = System.currentTimeMillis(),
                localDurationMs = currentSnap.durationMs
            )

            val targetSourceUri = resolveWatchRoomPlaybackUri(room)
            if (targetSourceUri.isNotBlank() && targetSourceUri != currentSnap.sourceUrl) {
                playerController.loadAndPlay(
                    mediaId = room.roomCode,
                    title = room.mediaTitle.ifBlank {
                        room.directMediaLabel.ifBlank { room.r2FileName.ifBlank { room.title } }
                    },
                    rawSourceUrl = targetSourceUri,
                    coverUrl = room.coverUrl,
                    startPositionMs = expectedPos,
                    autoPlay = room.playing,
                    isLocalDirectSync = sourceMode == WatchRoomMediaSource.LOCAL_DIRECT_SYNC
                )
                playerController.setPlaybackSpeed(room.playbackSpeed.toFloat())
                _syncHealthStatus.value = if (room.playing) SyncHealthStatus.IN_SYNC else SyncHealthStatus.PAUSED
                _syncDriftMs.value = 0L
                return
            }

            val plan = WatchPartySyncEngine.evaluate(
                authoritative = authState,
                localPositionMs = currentSnap.positionMs,
                localIsPlaying = currentSnap.isPlaying,
                localDurationMs = currentSnap.durationMs,
                nowMs = System.currentTimeMillis(),
                forceHardSync = forceHardSync
            )
            _syncHealthStatus.value = plan.status
            _syncDriftMs.value = plan.driftMs
            if (plan.seekToMs != null) {
                playerController.seekTo(plan.seekToMs)
            }
            playerController.setPlaying(plan.shouldPlay)
            playerController.setPlaybackSpeed(plan.targetSpeed)
        } finally {
            isApplyingRemoteSync = false
        }
    }

    fun broadcastRoomPlayback(
        playing: Boolean,
        positionMs: Long,
        speed: Float = playerState.value.playbackSpeed,
        force: Boolean = false
    ) {
        val room = _activeRoom.value ?: return
        val nowMs = System.currentTimeMillis()
        val playChanged = lastPublishedPlaying != playing
        val speedChanged = lastPublishedSpeed == null || abs((lastPublishedSpeed ?: speed) - speed) >= 0.05f
        val deltaMs = positionMs - lastPublishedPositionMs

        if (!force && !WatchPartySyncEngine.shouldPublishLocalChange(
                lastPublishedMs = lastLocalSyncPublishMs,
                nowMs = nowMs,
                playStateChanged = playChanged,
                speedChanged = speedChanged,
                positionDeltaMs = deltaMs
            )
        ) {
            return
        }

        lastLocalSyncPublishMs = nowMs
        lastPublishedPositionMs = positionMs
        lastPublishedPlaying = playing
        lastPublishedSpeed = speed

        viewModelScope.launch {
            firestoreRepo.syncRoomPlayback(
                roomCode = room.roomCode,
                playing = playing,
                positionMs = positionMs,
                playbackSpeed = speed.toDouble()
            )
        }
    }

    fun loadMediaIntoActiveRoom(item: LibraryItem) {
        val room = _activeRoom.value ?: return
        val isLocal = item.sourceType == MediaSourceType.LOCAL_SAF.name ||
            item.sourceUrl.startsWith("content://", ignoreCase = true) ||
            item.sourceUrl.startsWith("file://", ignoreCase = true)
        if (isLocal) {
            if (room.hostUid == currentUserId) {
                startLocalVideoUploadToRoom(Uri.parse(item.sourceUrl))
            } else {
                showToast("Only the room host can upload local videos to Cloudflare R2")
            }
            return
        }
        playLibraryItem(item, preferOfflineVault = false)
        viewModelScope.launch {
            if (room.hostUid == currentUserId &&
                WatchRoomMediaSource.fromRaw(room.mediaSourceType) == WatchRoomMediaSource.R2_SHARED
            ) {
                // Switching away from R2 shared media back to a direct URL
                val oldMediaId = room.r2MediaId
                val workerUrl = prefs.value.serverConfig.r2WorkerBaseUrl
                if (oldMediaId.isNotBlank() && workerUrl.isNotBlank()) {
                    runCatching { r2WorkerApi.deleteMedia(workerUrl, room.roomCode, oldMediaId) }
                    r2PlaybackUrlResolver.invalidate(room.roomCode, oldMediaId)
                }
                firestoreRepo.updateRoomR2MediaState(
                    roomCode = room.roomCode,
                    mediaSourceType = WatchRoomMediaSource.DIRECT,
                    r2MediaId = "",
                    r2Status = R2MediaStatus.NONE,
                    r2FileName = "",
                    r2MimeType = "",
                    r2FileSizeBytes = 0L,
                    r2ExpiresAtMs = 0L,
                    mediaTitle = item.title,
                    coverUrl = item.coverUrl,
                    resetPlayback = true
                )
            }
            firestoreRepo.syncRoomPlayback(
                roomCode = room.roomCode,
                playing = true,
                positionMs = 0L,
                mediaUrl = item.sourceUrl,
                mediaTitle = item.title,
                coverUrl = item.coverUrl
            )
            showToast("Synced \"${item.title}\" to room ${room.roomCode}")
        }
    }

    // --- CLOUDFLARE R2 DIRECT SHARED UPLOAD & CLEANUP ---

    fun startLocalVideoUploadToRoom(uri: Uri) {
        val room = _activeRoom.value ?: run {
            showToast("Open an active Watch Party room first")
            return
        }
        if (room.hostUid != currentUserId) {
            showToast("Only the Watch Party host can upload shared media to R2")
            return
        }
        val workerUrl = prefs.value.serverConfig.r2WorkerBaseUrl.trim()
        if (workerUrl.isBlank()) {
            showToast("Configure your Cloudflare R2 Watch-Party Worker URL in Settings first")
            return
        }

        // Persist SAF read permission so uploads can resume across app restarts
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        val (fileName, mimeType, fileSizeBytes) = R2MultipartUploadManager.resolveSafMediaMetadata(appContext, uri)
        if (fileSizeBytes <= 0L) {
            showToast("Unable to read selected video size from device storage")
            return
        }

        val parsed = ReleaseFilenameParser.parse(fileName)
        val previousMediaId = room.r2MediaId

        viewModelScope.launch {
            val anilist = runCatching { aniListApi.searchAnime(parsed.cleanTitle) }.getOrNull()
            val displayTitle = anilist?.title ?: parsed.cleanTitle.ifBlank { fileName }
            val coverArt = anilist?.coverUrl.orEmpty()

            // Best-effort cleanup of any previous R2 file in this room before uploading replacement
            if (previousMediaId.isNotBlank()) {
                runCatching { r2WorkerApi.deleteMedia(workerUrl, room.roomCode, previousMediaId) }
                r2PlaybackUrlResolver.invalidate(room.roomCode, previousMediaId)
            }

            r2UploadManager.startNewUpload(
                scope = viewModelScope,
                workerBaseUrl = workerUrl,
                roomCode = room.roomCode,
                contentUri = uri.toString(),
                fileName = fileName,
                mimeType = mimeType,
                fileSizeBytes = fileSizeBytes,
                lowEndMode = prefs.value.lowEndMode,
                onInitCreated = { mediaId, safeName, safeMime, size, expiresAtMs ->
                    firestoreRepo.updateRoomR2MediaState(
                        roomCode = room.roomCode,
                        mediaSourceType = WatchRoomMediaSource.R2_SHARED,
                        r2MediaId = mediaId,
                        r2Status = R2MediaStatus.UPLOADING,
                        r2FileName = safeName,
                        r2MimeType = safeMime,
                        r2FileSizeBytes = size,
                        r2ExpiresAtMs = expiresAtMs,
                        mediaTitle = displayTitle,
                        coverUrl = coverArt,
                        resetPlayback = false
                    )
                },
                onCompleted = { resp ->
                    firestoreRepo.updateRoomR2MediaState(
                        roomCode = room.roomCode,
                        mediaSourceType = WatchRoomMediaSource.R2_SHARED,
                        r2MediaId = resp.mediaId,
                        r2Status = R2MediaStatus.READY,
                        r2FileName = resp.fileName,
                        r2MimeType = resp.mimeType,
                        r2FileSizeBytes = resp.fileSizeBytes,
                        r2ExpiresAtMs = resp.expiresAtMs,
                        mediaTitle = displayTitle,
                        coverUrl = coverArt,
                        resetPlayback = true
                    )
                    val kuroR2Uri = R2PlaybackUrlResolver.buildKuroR2Uri(room.roomCode, resp.mediaId)
                    playerController.loadAndPlay(
                        mediaId = room.roomCode,
                        title = displayTitle,
                        rawSourceUrl = kuroR2Uri,
                        coverUrl = coverArt,
                        startPositionMs = 0L,
                        autoPlay = false
                    )
                    showToast("Uploaded to R2 — all room viewers can now stream \"$displayTitle\"")
                },
                onFailed = { err ->
                    val currentMediaId = r2UploadState.value.mediaId
                    if (currentMediaId.isNotBlank()) {
                        firestoreRepo.updateRoomR2MediaState(
                            roomCode = room.roomCode,
                            mediaSourceType = WatchRoomMediaSource.R2_SHARED,
                            r2MediaId = currentMediaId,
                            r2Status = R2MediaStatus.FAILED,
                            r2FileName = fileName,
                            r2MimeType = mimeType,
                            r2FileSizeBytes = fileSizeBytes,
                            r2ExpiresAtMs = r2UploadState.value.expiresAtMs
                        )
                    }
                    showToast("R2 upload failed: ${err.localizedMessage ?: "Network error"}")
                }
            )
        }
    }

    fun pauseRoomR2Upload() {
        r2UploadManager.pauseUpload()
        showToast("Paused R2 upload — checkpoint saved")
    }

    fun resumeRoomR2Upload() {
        val room = _activeRoom.value ?: return
        val workerUrl = prefs.value.serverConfig.r2WorkerBaseUrl.trim()
        if (workerUrl.isBlank()) {
            showToast("Configure your Cloudflare R2 Watch-Party Worker URL in Settings")
            return
        }
        val parsed = ReleaseFilenameParser.parse(r2UploadState.value.fileName.ifBlank { room.r2FileName })
        val displayTitle = room.mediaTitle.ifBlank { parsed.cleanTitle.ifBlank { room.title } }
        val coverArt = room.coverUrl

        r2UploadManager.resumeExistingUpload(
            scope = viewModelScope,
            workerBaseUrl = workerUrl,
            roomCode = room.roomCode,
            lowEndMode = prefs.value.lowEndMode,
            onCompleted = { resp ->
                firestoreRepo.updateRoomR2MediaState(
                    roomCode = room.roomCode,
                    mediaSourceType = WatchRoomMediaSource.R2_SHARED,
                    r2MediaId = resp.mediaId,
                    r2Status = R2MediaStatus.READY,
                    r2FileName = resp.fileName,
                    r2MimeType = resp.mimeType,
                    r2FileSizeBytes = resp.fileSizeBytes,
                    r2ExpiresAtMs = resp.expiresAtMs,
                    mediaTitle = displayTitle,
                    coverUrl = coverArt,
                    resetPlayback = true
                )
                val kuroR2Uri = R2PlaybackUrlResolver.buildKuroR2Uri(room.roomCode, resp.mediaId)
                playerController.loadAndPlay(
                    mediaId = room.roomCode,
                    title = displayTitle,
                    rawSourceUrl = kuroR2Uri,
                    coverUrl = coverArt,
                    startPositionMs = 0L,
                    autoPlay = false
                )
                showToast("Resumed upload complete — ready on R2")
            },
            onFailed = { err ->
                showToast("Resume failed: ${err.localizedMessage ?: "Check connection"}")
            }
        )
    }

    fun cancelRoomR2Upload() {
        val room = _activeRoom.value ?: return
        val workerUrl = prefs.value.serverConfig.r2WorkerBaseUrl.trim()
        viewModelScope.launch {
            r2UploadManager.cancelAndAbortUpload(workerUrl, room.roomCode)
            if (room.hostUid == currentUserId && R2MediaStatus.fromRaw(room.r2Status) == R2MediaStatus.UPLOADING) {
                firestoreRepo.updateRoomR2MediaState(
                    roomCode = room.roomCode,
                    mediaSourceType = WatchRoomMediaSource.DIRECT,
                    r2MediaId = "",
                    r2Status = R2MediaStatus.NONE,
                    r2FileName = "",
                    r2MimeType = "",
                    r2FileSizeBytes = 0L,
                    r2ExpiresAtMs = 0L
                )
            }
            showToast("Cancelled R2 upload and freed partial storage")
        }
    }

    fun deleteRoomR2Media() {
        val room = _activeRoom.value ?: return
        if (room.hostUid != currentUserId || room.r2MediaId.isBlank()) return
        val workerUrl = prefs.value.serverConfig.r2WorkerBaseUrl.trim()
        val mediaIdToDelete = room.r2MediaId
        viewModelScope.launch {
            if (workerUrl.isNotBlank()) {
                runCatching { r2WorkerApi.deleteMedia(workerUrl, room.roomCode, mediaIdToDelete) }
            }
            r2PlaybackUrlResolver.invalidate(room.roomCode, mediaIdToDelete)
            firestoreRepo.updateRoomR2MediaState(
                roomCode = room.roomCode,
                mediaSourceType = WatchRoomMediaSource.DIRECT,
                r2MediaId = "",
                r2Status = R2MediaStatus.DELETED,
                r2FileName = "",
                r2MimeType = "",
                r2FileSizeBytes = 0L,
                r2ExpiresAtMs = 0L,
                mediaTitle = "",
                coverUrl = "",
                resetPlayback = true
            )
            r2UploadManager.resetState()
            showToast("Deleted shared video from Cloudflare R2")
        }
    }

    fun testR2WorkerConnection(workerBaseUrl: String) {
        viewModelScope.launch {
            _workerHealthStatus.value = "Testing connection…"
            val res = r2WorkerApi.checkHealth(workerBaseUrl)
            res.fold(
                onSuccess = { health ->
                    val maxGb = health.maxUploadBytes / (1024L * 1024L * 1024L)
                    val msg = "Connected (v${health.version} • max ${maxGb} GB • ${health.defaultRetentionHours}h TTL)"
                    _workerHealthStatus.value = msg
                    showToast("R2 Worker online: $msg")
                },
                onFailure = { err ->
                    val msg = "Connection failed: ${err.localizedMessage ?: "Unreachable"}"
                    _workerHealthStatus.value = msg
                    showToast(msg)
                }
            )
        }
    }

    fun sendE2eeChatMessage(plaintext: String) {
        val clean = plaintext.trim()
        val room = _activeRoom.value ?: return
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            val key = KuroCrypto.deriveRoomKey(room.roomCode, _roomPassphrase.value, room.e2eeSaltB64)
            val (cipherB64, ivB64) = KuroCrypto.encryptChatMessage(clean, key)
            val senderName = currentDisplayName()
            firestoreRepo.sendEncryptedMessage(
                roomCode = room.roomCode,
                senderName = senderName,
                ciphertextB64 = cipherB64,
                ivB64 = ivB64,
                memberUids = room.memberUids
            )
        }
    }

    fun joinVoiceChannel(hasMicPermission: Boolean) {
        val room = _activeRoom.value ?: return
        val displayName = currentDisplayName()
        val sdpOfferStub = "v=0\r\no=kuro-${currentUserId.take(8)} 1 1 IN IP4 0.0.0.0\r\ns=KuroVoice\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111"

        voiceController.startVoiceCapture(hasMicPermission) { level ->
            viewModelScope.launch {
                val active = _activeRoom.value ?: return@launch
                firestoreRepo.joinOrUpdateVoice(
                    roomCode = active.roomCode,
                    displayName = currentDisplayName(),
                    muted = voiceController.isMuted.value,
                    deafened = voiceController.isDeafened.value,
                    speakingLevel = level.toDouble(),
                    memberUids = active.memberUids,
                    sdpSignal = sdpOfferStub
                )
            }
        }

        viewModelScope.launch {
            firestoreRepo.joinOrUpdateVoice(
                roomCode = room.roomCode,
                displayName = displayName,
                muted = !hasMicPermission,
                deafened = false,
                speakingLevel = 0.0,
                memberUids = room.memberUids,
                sdpSignal = sdpOfferStub
            )
            showToast(if (hasMicPermission) "Connected to Voice Channel" else "Joined Voice (Muted — Mic permission denied)")
        }
    }

    fun toggleVoiceMute() {
        val muted = voiceController.toggleMute()
        syncVoiceStateNow(muted, voiceController.isDeafened.value)
    }

    fun toggleVoiceDeafen() {
        val deafened = voiceController.toggleDeafen()
        syncVoiceStateNow(voiceController.isMuted.value, deafened)
    }

    private fun syncVoiceStateNow(muted: Boolean, deafened: Boolean) {
        val room = _activeRoom.value ?: return
        val displayName = currentDisplayName()
        viewModelScope.launch {
            firestoreRepo.joinOrUpdateVoice(
                roomCode = room.roomCode,
                displayName = displayName,
                muted = muted,
                deafened = deafened,
                speakingLevel = 0.0,
                memberUids = room.memberUids
            )
        }
    }

    fun leaveVoiceChannel() {
        val code = _activeRoomCode.value
        voiceController.stopVoiceCapture()
        if (code != null) {
            viewModelScope.launch { firestoreRepo.leaveVoice(code) }
        }
    }

    fun endActiveRoom() {
        val code = _activeRoomCode.value ?: return
        val room = _activeRoom.value
        val workerUrl = prefs.value.serverConfig.r2WorkerBaseUrl.trim()
        leaveVoiceChannel()
        viewModelScope.launch {
            val hadR2Media = room != null && room.r2MediaId.isNotBlank()
            if (r2UploadState.value.isActive || r2UploadState.value.resumable) {
                r2UploadManager.cancelAndAbortUpload(workerUrl, code)
            }
            if (hadR2Media && workerUrl.isNotBlank()) {
                runCatching { r2WorkerApi.deleteMedia(workerUrl, code, room!!.r2MediaId) }
                r2PlaybackUrlResolver.invalidate(code, room!!.r2MediaId)
            }
            firestoreRepo.endRoom(code, markR2Deleted = hadR2Media)
            detachRoomListeners()
            _activeRoomCode.value = null
            _activeRoom.value = null
            r2UploadManager.resetState()
            showToast(if (hadR2Media) "Ended Watch Room $code & cleaned up R2 media" else "Ended Watch Room $code")
        }
    }

    fun closeActiveRoomView() {
        val room = _activeRoom.value
        leaveVoiceChannel()
        if (room != null && room.hostUid != currentUserId) {
            viewModelScope.launch {
                firestoreRepo.leaveRoomAsMember(room.roomCode, room.memberUids)
            }
        }
        detachRoomListeners()
        _activeRoomCode.value = null
        _activeRoom.value = null
    }

    private fun detachRoomListeners() {
        roomObserverJob?.cancel()
        chatObserverJob?.cancel()
        voiceObserverJob?.cancel()
        participantsObserverJob?.cancel()
        syncDriftMonitorJob?.cancel()
        _chatMessages.value = emptyList()
        _voiceParticipants.value = emptyList()
        _roomParticipants.value = emptyList()
        _localDirectFingerprint.value = null
        _localMatchEvaluation.value = null
        _syncHealthStatus.value = SyncHealthStatus.IDLE
        _syncDriftMs.value = 0L
        hasAppliedInitialRoomSync = false
        lastPublishedDirectTargetHash = null
    }

    // --- CASTING ---

    fun startCastScan() {
        castManager.startScan(prefs.value.serverConfig)
    }

    fun castCurrentMediaTo(device: CastDevice) {
        val snap = playerState.value
        val active = _activeRoom.value
        val url = snap.sourceUrl.ifBlank { active?.let { resolveWatchRoomPlaybackUri(it) }.orEmpty() }
        if (url.isBlank()) {
            showToast("Start playing a media item first to cast")
            return
        }
        viewModelScope.launch {
            val r2Ref = R2PlaybackUrlResolver.parseKuroR2Uri(url)
            val resolved = if (r2Ref != null) {
                runCatching { r2PlaybackUrlResolver.resolveForCasting(r2Ref.roomCode, r2Ref.mediaId).url }
                    .getOrElse { err ->
                        showToast("Unable to mint R2 cast URL: ${err.localizedMessage}")
                        return@launch
                    }
            } else {
                playerController.resolveStreamUrl(url)
            }
            val castJwt = if (r2Ref != null) "" else prefs.value.serverConfig.jwtToken
            val res = castManager.castMediaTo(
                device = device,
                mediaUrl = resolved,
                mediaTitle = snap.title.ifBlank { "Kuro Stream" },
                positionMs = snap.positionMs,
                jwtToken = castJwt
            )
            res.fold(
                onSuccess = { showToast(it) },
                onFailure = { showToast("Cast error: ${it.localizedMessage}") }
            )
        }
    }

    // --- SETTINGS & PREFERENCES ---

    fun setThemePreset(preset: KuroThemePreset) {
        viewModelScope.launch {
            preferences.setThemePreset(preset)
            if (!isGuestSession && Firebase.auth.currentUser != null) {
                firestoreRepo.updateUserPreferences(themePreset = preset)
            }
        }
    }

    fun setAudioReactiveGlow(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAudioReactiveGlow(enabled)
            if (!isGuestSession && Firebase.auth.currentUser != null) {
                firestoreRepo.updateUserPreferences(audioReactiveGlow = enabled)
            }
        }
    }

    fun setLowEndMode(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setLowEndMode(enabled)
            if (!isGuestSession && Firebase.auth.currentUser != null) {
                firestoreRepo.updateUserPreferences(lowEndMode = enabled)
            }
        }
    }

    fun setHardwareAcceleration(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setHardwareAcceleration(enabled)
        }
    }

    fun setTranscodeProfile(profile: TranscodeProfile) {
        viewModelScope.launch {
            preferences.setTranscodeProfile(profile)
            playerController.selectTranscodeProfile(profile)
        }
    }

    fun updateSubtitleStyle(style: SubtitleStyleConfig) {
        viewModelScope.launch {
            preferences.saveSubtitleStyle(style)
            if (!isGuestSession && Firebase.auth.currentUser != null) {
                firestoreRepo.updateUserPreferences(
                    subtitleFontSizeSp = style.fontSizeSp.toDouble(),
                    subtitleOffsetMs = style.syncOffsetMs
                )
            }
        }
    }

    fun saveServerConfig(config: ServerConfig) {
        viewModelScope.launch {
            preferences.saveServerConfig(config)
            showToast("Saved R2 / VPS / JWT configuration securely")
        }
    }

    // --- HELPERS ---

    private suspend fun mirrorLibraryLocally(items: List<LibraryItem>) = withContext(Dispatchers.IO) {
        val entities = items.map {
            LocalLibraryEntity(
                id = it.id,
                userId = currentUserId,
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
                genresCsv = it.genres.joinToString("|"),
                mediaKind = it.mediaKind,
                lastPositionMs = it.lastPositionMs,
                durationMs = it.durationMs,
                pendingSync = false,
                updatedAtMs = it.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
            )
        }
        database.offlineMirrorDao().upsertLibraryItems(entities)
    }

    private suspend fun mirrorPlaylistsLocally(items: List<CloudPlaylist>) = withContext(Dispatchers.IO) {
        val entities = items.map {
            LocalPlaylistEntity(
                id = it.id,
                userId = currentUserId,
                name = it.name,
                description = it.description,
                coverUrl = it.coverUrl,
                itemIdsCsv = it.itemIds.joinToString(","),
                collaborative = it.collaborative,
                pendingSync = false,
                updatedAtMs = it.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
            )
        }
        database.offlineMirrorDao().upsertPlaylists(entities)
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
        durationMs = durationMs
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

    private fun resolveUriDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && cursor.moveToFirst()) cursor.getString(nameIdx) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars.random() }.joinToString("")
    }

    override fun onCleared() {
        super.onCleared()
        voiceController.stopVoiceCapture()
        castManager.stopScan()
        playerController.release()
    }

    companion object {
        fun factory(context: Context, userId: String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appCtx = context.applicationContext
                    return KuroViewModel(
                        appContext = appCtx,
                        currentUserId = userId,
                        firestoreRepo = KuroFirestoreRepository(appCtx, sessionUserId = userId),
                        database = KuroDatabase.getInstance(appCtx),
                        preferences = KuroPreferences(appCtx)
                    ) as T
                }
            }
    }
}
