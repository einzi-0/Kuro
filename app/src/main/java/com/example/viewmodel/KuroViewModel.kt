package com.example.viewmodel

import android.app.ActivityManager
import android.content.Context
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
import com.example.data.model.ServerConfig
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.TranscodeProfile
import com.example.data.model.UiState
import com.example.data.model.VoiceParticipant
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMode
import com.example.data.network.AniListApi
import com.example.data.network.ReleaseFilenameParser
import com.example.data.repository.KuroFirestoreRepository
import com.example.data.repository.VaultRepository
import com.example.media.CastDiscoveryManager
import com.example.media.KuroPlayerController
import com.example.media.LoadedSubtitleTrack
import com.example.media.PlayerUiSnapshot
import com.example.media.SubtitleEngine
import com.example.media.VoiceAudioController
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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

    val vaultRepository = VaultRepository(appContext, database.vaultDao())
    val playerController = KuroPlayerController(appContext, vaultRepository, viewModelScope)
    val castManager = CastDiscoveryManager(appContext, viewModelScope)
    val voiceController = VoiceAudioController(viewModelScope)

    val playerState: StateFlow<PlayerUiSnapshot> = playerController.state

    val prefs: StateFlow<KuroLocalPrefs> = preferences.prefsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = KuroLocalPrefs()
    )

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

    val libraryState: StateFlow<UiState<List<LibraryItem>>> = combine(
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

    val playlistsState: StateFlow<UiState<List<CloudPlaylist>>> = combine(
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

    // --- WATCH PARTIES & COLLABORATIVE LISTENING ROOMS ---

    val myRoomsState: StateFlow<UiState<List<WatchRoom>>> = firestoreRepo.observeMyRooms()
        .map<List<WatchRoom>, UiState<List<WatchRoom>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(UiState.Error((firestoreError ?: error).message ?: "Failed to load watch rooms"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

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

    private var roomObserverJob: Job? = null
    private var chatObserverJob: Job? = null
    private var voiceObserverJob: Job? = null

    val isLowRamDevice: Boolean by lazy {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }

    init {
        viewModelScope.launch {
            val displayName = Firebase.auth.currentUser?.displayName ?: "Kuro Viewer"
            val currentPrefs = preferences.prefsFlow.first()
            firestoreRepo.ensureUserProfile(
                displayName = displayName,
                themePreset = currentPrefs.themePreset,
                audioReactiveGlow = currentPrefs.audioReactiveGlow,
                lowEndMode = currentPrefs.lowEndMode || isLowRamDevice
            )
            flushPendingOfflineSync()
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
        viewModelScope.launch {
            val code = generateRoomCode()
            val salt = KuroCrypto.generateRandomSaltB64()
            val hostName = Firebase.auth.currentUser?.displayName ?: "Kuro Host"
            val result = firestoreRepo.createRoom(
                roomCode = code,
                title = title.ifBlank { if (mode == WatchRoomMode.CINEMA) "Cinema Night" else "Listening Lounge" },
                mode = mode,
                mediaUrl = mediaItem?.sourceUrl.orEmpty(),
                mediaTitle = mediaItem?.title.orEmpty(),
                coverUrl = mediaItem?.coverUrl.orEmpty(),
                e2eeSaltB64 = salt,
                hostDisplayName = hostName
            )
            result.fold(
                onSuccess = { createdCode ->
                    _roomPassphrase.value = passphrase.trim()
                    attachToRoom(createdCode)
                    if (mediaItem != null) {
                        playLibraryItem(mediaItem, preferOfflineVault = false)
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
                    if (room.mediaUrl.isNotBlank()) {
                        playerController.loadAndPlay(
                            mediaId = room.roomCode,
                            title = room.mediaTitle.ifBlank { room.title },
                            rawSourceUrl = room.mediaUrl,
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
    }

    fun updateRoomPassphrase(newPassphrase: String) {
        _roomPassphrase.value = newPassphrase
        val code = _activeRoomCode.value ?: return
        attachToRoom(code)
    }

    private fun attachToRoom(roomCode: String) {
        detachRoomListeners()
        _activeRoomCode.value = roomCode

        roomObserverJob = viewModelScope.launch {
            firestoreRepo.observeRoom(roomCode)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    showToast("Room sync error: ${(fsErr ?: error).message}")
                }
                .collect { room ->
                    _activeRoom.value = room
                    if (room != null && room.lastSyncedByUid != currentUserId) {
                        applyRemoteRoomSync(room)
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

    private fun applyRemoteRoomSync(room: WatchRoom) {
        val currentSnap = playerState.value
        if (room.mediaUrl.isNotBlank() && room.mediaUrl != currentSnap.sourceUrl) {
            playerController.loadAndPlay(
                mediaId = room.roomCode,
                title = room.mediaTitle.ifBlank { room.title },
                rawSourceUrl = room.mediaUrl,
                coverUrl = room.coverUrl,
                startPositionMs = room.positionMs,
                autoPlay = room.playing
            )
            return
        }
        val driftMs = abs(currentSnap.positionMs - room.positionMs)
        if (driftMs > 1600L) {
            playerController.seekTo(room.positionMs)
        }
        playerController.setPlaying(room.playing)
        playerController.setPlaybackSpeed(room.playbackSpeed.toFloat())
    }

    fun broadcastRoomPlayback(playing: Boolean, positionMs: Long, speed: Float = playerState.value.playbackSpeed) {
        val room = _activeRoom.value ?: return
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
        playLibraryItem(item, preferOfflineVault = false)
        viewModelScope.launch {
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

    fun sendE2eeChatMessage(plaintext: String) {
        val clean = plaintext.trim()
        val room = _activeRoom.value ?: return
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            val key = KuroCrypto.deriveRoomKey(room.roomCode, _roomPassphrase.value, room.e2eeSaltB64)
            val (cipherB64, ivB64) = KuroCrypto.encryptChatMessage(clean, key)
            val senderName = Firebase.auth.currentUser?.displayName ?: "Viewer"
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
        val displayName = Firebase.auth.currentUser?.displayName ?: "Listener"
        val sdpOfferStub = "v=0\r\no=kuro-${currentUserId.take(8)} 1 1 IN IP4 0.0.0.0\r\ns=KuroVoice\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111"

        voiceController.startVoiceCapture(hasMicPermission) { level ->
            viewModelScope.launch {
                val active = _activeRoom.value ?: return@launch
                firestoreRepo.joinOrUpdateVoice(
                    roomCode = active.roomCode,
                    displayName = displayName,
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
        val displayName = Firebase.auth.currentUser?.displayName ?: "Listener"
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
        leaveVoiceChannel()
        viewModelScope.launch {
            firestoreRepo.endRoom(code)
            detachRoomListeners()
            _activeRoomCode.value = null
            _activeRoom.value = null
            showToast("Ended Watch Room $code")
        }
    }

    fun closeActiveRoomView() {
        leaveVoiceChannel()
        detachRoomListeners()
        _activeRoomCode.value = null
        _activeRoom.value = null
    }

    private fun detachRoomListeners() {
        roomObserverJob?.cancel()
        chatObserverJob?.cancel()
        voiceObserverJob?.cancel()
        _chatMessages.value = emptyList()
        _voiceParticipants.value = emptyList()
    }

    // --- CASTING ---

    fun startCastScan() {
        castManager.startScan(prefs.value.serverConfig)
    }

    fun castCurrentMediaTo(device: CastDevice) {
        val snap = playerState.value
        val url = snap.sourceUrl.ifBlank { _activeRoom.value?.mediaUrl.orEmpty() }
        if (url.isBlank()) {
            showToast("Start playing a media item first to cast")
            return
        }
        viewModelScope.launch {
            val resolved = playerController.resolveStreamUrl(url)
            val res = castManager.castMediaTo(
                device = device,
                mediaUrl = resolved,
                mediaTitle = snap.title.ifBlank { "Kuro Stream" },
                positionMs = snap.positionMs,
                jwtToken = prefs.value.serverConfig.jwtToken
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
            firestoreRepo.updateUserPreferences(themePreset = preset)
        }
    }

    fun setAudioReactiveGlow(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAudioReactiveGlow(enabled)
            firestoreRepo.updateUserPreferences(audioReactiveGlow = enabled)
        }
    }

    fun setLowEndMode(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setLowEndMode(enabled)
            firestoreRepo.updateUserPreferences(lowEndMode = enabled)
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
            firestoreRepo.updateUserPreferences(
                subtitleFontSizeSp = style.fontSizeSp.toDouble(),
                subtitleOffsetMs = style.syncOffsetMs
            )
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
                        firestoreRepo = KuroFirestoreRepository(appCtx),
                        database = KuroDatabase.getInstance(appCtx),
                        preferences = KuroPreferences(appCtx)
                    ) as T
                }
            }
    }
}
