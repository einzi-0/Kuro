package com.example

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.library.LibrarySeriesOrganizer
import com.example.data.local.KuroPreferences
import com.example.ui.components.AudioReactiveBackdrop
import com.example.ui.components.AudioSpectrumBars
import com.example.ui.components.CastDeviceModalSheet
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.FloatingNavItem
import com.example.ui.components.GlassCard
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SeriesDetailScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupWizardScreen
import com.example.ui.screens.VaultPlaylistsScreen
import com.example.ui.screens.WatchPartyScreen
import com.example.ui.theme.KuroTheme
import com.example.viewmodel.KuroViewModel

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_PARTY = "party"
private const val ROUTE_VAULT = "vault"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_SETTINGS = "settings"

class MainActivity : ComponentActivity() {

    private val pipModeState = mutableStateOf(false)
    private var canAutoEnterPip = false
    private var manualLandscapeOverride: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        applyHighRefreshRate(enabled = true)

        setContent {
            val isInPip by pipModeState
            KuroRootApp(
                isInPipMode = isInPip,
                onApplyHighRefreshRate = { enabled -> applyHighRefreshRate(enabled) },
                onPlayerModeChanged = { inPlayer, autoRotate ->
                    canAutoEnterPip = inPlayer
                    updateImmersiveAndOrientation(inPlayer, autoRotate)
                },
                onManualRotateToggle = { toggleManualOrientation() },
                onRequestPip = { triggerPictureInPicture() }
            )
        }
    }

    private fun applyHighRefreshRate(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        runCatching {
            val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                this.display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val currentMode = display?.mode ?: return
            val modes = display.supportedModes ?: return
            val targetMode = if (enabled) {
                modes.filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }.maxByOrNull { it.refreshRate } ?: currentMode
            } else {
                modes.filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }.minByOrNull { it.refreshRate } ?: currentMode
            }
            val lp = window.attributes
            if (lp.preferredDisplayModeId != targetMode.modeId) {
                lp.preferredDisplayModeId = targetMode.modeId
                window.attributes = lp
            }
        }
    }

    private fun updateImmersiveAndOrientation(inPlayer: Boolean, autoRotate: Boolean) {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (inPlayer) {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            manualLandscapeOverride = null
            if (autoRotate) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            manualLandscapeOverride = null
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    private fun toggleManualOrientation() {
        val currentlyLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val nextLandscape = !currentlyLandscape
        manualLandscapeOverride = nextLandscape
        requestedOrientation = if (nextLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (canAutoEnterPip) {
            triggerPictureInPicture()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipModeState.value = isInPictureInPictureMode
    }

    private fun triggerPictureInPicture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }
}

@Composable
fun KuroRootApp(
    isInPipMode: Boolean,
    onApplyHighRefreshRate: (Boolean) -> Unit,
    onPlayerModeChanged: (inPlayer: Boolean, autoRotate: Boolean) -> Unit,
    onManualRotateToggle: () -> Unit,
    onRequestPip: () -> Unit
) {
    val context = LocalContext.current
    val preferences = remember(context) { KuroPreferences(context) }
    var localProfileId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        localProfileId = preferences.getOrCreateProfileId()
    }

    val resolvedId = localProfileId ?: return

    val viewModel: KuroViewModel = viewModel(
        key = resolvedId,
        factory = KuroViewModel.factory(context, resolvedId)
    )

    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val playerSnap by viewModel.playerState.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val libraryItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val floatingReactions by viewModel.floatingReactions.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val externalSub by viewModel.loadedSubtitle.collectAsStateWithLifecycle()
    val secondarySub by viewModel.secondarySubtitle.collectAsStateWithLifecycle()
    val aspectMode by viewModel.aspectMode.collectAsStateWithLifecycle()
    val colorGrade by viewModel.colorGrade.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(ROUTE_LIBRARY) }
    var selectedSeriesKey by remember { mutableStateOf<String?>(null) }
    var isPlayerFullscreen by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(prefs.highRefreshRateEnabled) {
        onApplyHighRefreshRate(prefs.highRefreshRateEnabled)
    }

    LaunchedEffect(isPlayerFullscreen, prefs.autoRotateVideo) {
        onPlayerModeChanged(isPlayerFullscreen, prefs.autoRotateVideo)
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            snackbarHostState.showSnackbar(toastMessage!!)
            viewModel.consumeToast()
        }
    }

    val navTabs = remember {
        listOf(
            FloatingNavItem(ROUTE_LIBRARY, "Library", Icons.Rounded.Movie, "nav_library"),
            FloatingNavItem(ROUTE_PARTY, "Party", Icons.Rounded.Groups, "nav_party"),
            FloatingNavItem(ROUTE_VAULT, "Vault", Icons.Rounded.QueueMusic, "nav_vault"),
            FloatingNavItem(ROUTE_PROFILE, "Profile", Icons.Rounded.Person, "nav_profile"),
            FloatingNavItem(ROUTE_SETTINGS, "Studio", Icons.Rounded.Tune, "nav_settings")
        )
    }

    KuroTheme(
        preset = prefs.themePreset,
        lowEndMode = prefs.lowEndMode,
        audioReactiveEnabled = prefs.audioReactiveGlow,
        audioEnergyFlow = viewModel.audioEnergyFlow
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                !prefs.setupWizardCompleted -> {
                    SetupWizardScreen(
                        prefs = prefs,
                        onSelectTheme = { viewModel.setThemePreset(it) },
                        onSaveProfile = { u, d, b, uri, preset ->
                            viewModel.updateProfile(u, d, b, uri, preset)
                        },
                        onSaveStorageProfile = { viewModel.saveStorageProfile(it) },
                        onTestStorageProfile = { profile, cb ->
                            viewModel.testStorageProfile(profile) { res -> cb(res.summary) }
                        },
                        onToggleAutoRotate = { viewModel.setAutoRotateVideo(it) },
                        onToggleHighRefresh = { viewModel.setHighRefreshRateEnabled(it) },
                        onToggleHaptics = { viewModel.setHapticsEnabled(it) },
                        onUpdateSubtitleStyle = { viewModel.updateSubtitleStyle(it) },
                        onRestoreBackupUri = { uri, pass, done ->
                            viewModel.importEncryptedBackupFromUri(uri, pass, done)
                        },
                        onComplete = { viewModel.completeSetupWizard() }
                    )
                }

                isPlayerFullscreen -> {
                    val upNext = remember(playerSnap.mediaId, libraryItems) {
                        LibrarySeriesOrganizer.findUpNextEpisode(playerSnap.mediaId, libraryItems)
                    }
                    val currentBookmarks = remember(playerSnap.mediaId, bookmarks) {
                        bookmarks.filter { it.mediaId == playerSnap.mediaId || it.mediaTitle == playerSnap.title }
                    }
                    PlayerScreen(
                        exoPlayer = viewModel.playerController.getOrCreatePlayer(),
                        playerState = playerSnap,
                        subtitleStyle = prefs.subtitleStyle,
                        externalSubtitleTrack = externalSub,
                        secondarySubtitleTrack = secondarySub,
                        aspectMode = aspectMode,
                        colorGrade = colorGrade,
                        autoRotateVideo = prefs.autoRotateVideo,
                        hapticsEnabled = prefs.hapticsEnabled,
                        skipIntroSeconds = prefs.introSkipSeconds,
                        activeRoom = activeRoom,
                        isRoomHost = viewModel.isCurrentUserRoomHost(activeRoom),
                        chatMessages = chatMessages,
                        floatingReactions = floatingReactions,
                        bookmarks = currentBookmarks,
                        upNextItem = upNext,
                        onBack = { isPlayerFullscreen = false },
                        onEnterPip = onRequestPip,
                        onManualRotate = onManualRotateToggle,
                        onToggleAutoRotate = { viewModel.setAutoRotateVideo(it) },
                        onSelectAspectMode = { viewModel.setAspectMode(it) },
                        onUpdateColorGrade = { viewModel.updateColorGrade(it) },
                        onTogglePlayPause = {
                            viewModel.playerController.togglePlayPause()
                            viewModel.syncCurrentPlaybackToRoom()
                        },
                        onSeekTo = { pos ->
                            viewModel.playerController.seekTo(pos)
                            viewModel.syncCurrentPlaybackToRoom()
                        },
                        onSeekBy = { delta ->
                            viewModel.playerController.seekBy(delta)
                            viewModel.syncCurrentPlaybackToRoom()
                        },
                        onSetSpeed = { speed ->
                            viewModel.playerController.setPlaybackSpeed(speed)
                            viewModel.syncCurrentPlaybackToRoom()
                        },
                        onRetry = { viewModel.playerController.retryPlayback() },
                        onToggleSubtitles = { viewModel.playerController.setSubtitlesEnabled(it) },
                        onSelectEmbeddedSubtitle = { g, t ->
                            viewModel.clearExternalSubtitle(secondary = false)
                            viewModel.playerController.selectEmbeddedSubtitleTrack(g, t)
                        },
                        onSelectAudioTrack = { g, t -> viewModel.playerController.selectAudioTrack(g, t) },
                        onSelectEqPreset = { viewModel.setAudioEqPreset(it) },
                        onSetVolumeBoost = { viewModel.setVolumeBoostPercent(it) },
                        onSetAudioDelay = { viewModel.setAudioDelayMs(it) },
                        onStartSleepTimer = { mins -> viewModel.playerController.startSleepTimer(mins) },
                        onSelectTranscode = { viewModel.setTranscodeProfile(it) },
                        onLoadPrimarySubtitleUri = { uri -> viewModel.loadExternalSubtitleFromUri(uri, false) },
                        onClearPrimarySubtitle = { viewModel.clearExternalSubtitle(false) },
                        onLoadSecondarySubtitleUri = { uri -> viewModel.loadExternalSubtitleFromUri(uri, true) },
                        onClearSecondarySubtitle = { viewModel.clearExternalSubtitle(true) },
                        onUpdateSubtitleStyle = { viewModel.updateSubtitleStyle(it) },
                        onAutoSyncSubtitle = { viewModel.autoSyncExternalSubtitle() },
                        onSetLoopA = { viewModel.playerController.setLoopPointA() },
                        onSetLoopB = { viewModel.playerController.setLoopPointB() },
                        onClearLoop = { viewModel.playerController.clearAbLoop() },
                        onStepFrame = { fwd -> viewModel.playerController.stepFrame(fwd) },
                        onAddBookmark = { note -> viewModel.addBookmarkForCurrentPlayback(note) },
                        onSendChatMessage = { msg -> viewModel.sendWatchPartyChatMessage(msg) },
                        onSendReaction = { emoji -> viewModel.sendWatchPartyReaction(emoji) },
                        onForceSync = { viewModel.syncCurrentPlaybackToRoom(forceBroadcast = true) },
                        onPlayUpNext = { item -> viewModel.playLibraryItem(item) },
                        onSnapshotSaved = { msg -> viewModel.showToast(msg) }
                    )
                }

                selectedSeriesKey != null -> {
                    AudioReactiveBackdrop {
                        SeriesDetailScreen(
                            seriesKey = selectedSeriesKey!!,
                            viewModel = viewModel,
                            onBack = { selectedSeriesKey = null },
                            onOpenPlayer = { isPlayerFullscreen = true },
                            onStartWatchParty = { ep ->
                                selectedSeriesKey = null
                                selectedTab = ROUTE_PARTY
                                viewModel.createWatchRoom(
                                    title = ep.title,
                                    mode = com.example.data.model.WatchRoomMode.CINEMA,
                                    mediaUrl = ep.sourceUrl,
                                    mediaTitle = ep.title,
                                    coverUrl = ep.coverUrl,
                                    passphrase = ""
                                )
                            }
                        )
                    }
                }

                else -> {
                    AudioReactiveBackdrop {
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = {
                                fadeIn(spring(stiffness = Spring.StiffnessMediumLow))
                                    .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                            },
                            label = "kuro_tab_transition"
                        ) { tab ->
                            when (tab) {
                                ROUTE_LIBRARY -> LibraryScreen(
                                    viewModel = viewModel,
                                    onOpenSeriesDetail = { key -> selectedSeriesKey = key },
                                    onOpenPlayer = { isPlayerFullscreen = true },
                                    onOpenCastSheet = { showCastSheet = true }
                                )
                                ROUTE_PARTY -> WatchPartyScreen(
                                    viewModel = viewModel,
                                    onOpenFullscreenPlayer = { isPlayerFullscreen = true }
                                )
                                ROUTE_VAULT -> VaultPlaylistsScreen(
                                    viewModel = viewModel,
                                    onOpenPlayer = { isPlayerFullscreen = true }
                                )
                                ROUTE_PROFILE -> ProfileScreen(viewModel = viewModel)
                                ROUTE_SETTINGS -> SettingsScreen(
                                    viewModel = viewModel,
                                    onOpenPlayer = { isPlayerFullscreen = true }
                                )
                            }
                        }

                        // Bottom Mini-Player Pill + Floating Navigation Bar
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            AnimatedVisibility(
                                visible = playerSnap.sourceUrl.isNotBlank() && !isInPipMode,
                                enter = slideInVertically { it } + fadeIn(),
                                exit = slideOutVertically { it } + fadeOut()
                            ) {
                                GlassCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 4.dp)
                                        .testTag("mini_player_pill"),
                                    shape = RoundedCornerShape(22.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                    onClick = { isPlayerFullscreen = true }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            AudioSpectrumBars(
                                                energy = if (playerSnap.isPlaying) 0.72f else 0.14f,
                                                barCount = 4
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column {
                                                Text(
                                                    text = playerSnap.title.ifBlank { "Now Playing" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (playerSnap.isOfflineVault) "Encrypted Offline Vault" else "Tap to expand theater",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { viewModel.playerController.togglePlayPause() },
                                            modifier = Modifier.testTag("mini_player_toggle_button")
                                        ) {
                                            Icon(
                                                imageVector = if (playerSnap.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (playerSnap.isPlaying) "Pause" else "Play",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }

                            FloatingGlassNavBar(
                                items = navTabs,
                                selectedRoute = selectedTab,
                                onSelect = { selectedTab = it }
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .navigationBarsPadding()
                    .padding(top = 48.dp, start = 16.dp, end = 16.dp)
            )

            if (showCastSheet) {
                CastDeviceModalSheet(
                    viewModel = viewModel,
                    onDismiss = { showCastSheet = false }
                )
            }
        }
    }
}
