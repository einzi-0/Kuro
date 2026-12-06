package com.example

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.library.LibrarySeriesOrganizer
import com.example.data.local.KuroPreferences
import com.example.data.model.WatchRoomMode
import com.example.ui.components.AudioReactiveBackdrop
import com.example.ui.components.CastDeviceModalSheet
import com.example.ui.components.DismissibleMiniPlayerPill
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.FloatingNavItem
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

private const val ACTION_PIP_CONTROL = "com.example.kuro.ACTION_PIP_CONTROL"
private const val EXTRA_PIP_COMMAND = "pip_command"
private const val PIP_CMD_REWIND = 1
private const val PIP_CMD_TOGGLE = 2
private const val PIP_CMD_FORWARD = 3

private enum class RootStage {
    WIZARD,
    MAIN,
    SERIES_DETAIL,
    PLAYER
}

class MainActivity : ComponentActivity() {

    private val pipModeState = mutableStateOf(false)
    private var canAutoEnterPip = false
    private var lastPipPlaying = false
    private var lastPipAspect = Rational(16, 9)
    private var onPipCommandCallback: ((Int) -> Unit)? = null

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CONTROL) return
            val cmd = intent.getIntExtra(EXTRA_PIP_COMMAND, 0)
            if (cmd != 0) {
                onPipCommandCallback?.invoke(cmd)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        applyHighRefreshRate(enabled = true)

        val filter = IntentFilter(ACTION_PIP_CONTROL)
        ContextCompat.registerReceiver(this, pipReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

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
                onRequestPip = { triggerPictureInPicture() },
                onUpdatePipState = { playing, width, height ->
                    lastPipPlaying = playing
                    if (width > 0 && height > 0) {
                        val ratio = width.toFloat() / height.toFloat()
                        lastPipAspect = when {
                            ratio < 0.42f -> Rational(1, 2)
                            ratio > 2.38f -> Rational(21, 9)
                            else -> Rational(width, height)
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && pipModeState.value) {
                        runCatching { setPictureInPictureParams(buildPipParams()) }
                    }
                },
                onRegisterPipHandler = { handler ->
                    onPipCommandCallback = handler
                }
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(pipReceiver) }
        onPipCommandCallback = null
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
            if (autoRotate) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    private fun toggleManualOrientation() {
        val currentlyLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (!currentlyLandscape) {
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

    private fun buildPipParams(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(lastPipAspect)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val actions = listOf(
                createPipAction(
                    cmd = PIP_CMD_REWIND,
                    iconRes = android.R.drawable.ic_media_rew,
                    title = "Rewind 10s"
                ),
                createPipAction(
                    cmd = PIP_CMD_TOGGLE,
                    iconRes = if (lastPipPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    title = if (lastPipPlaying) "Pause" else "Play"
                ),
                createPipAction(
                    cmd = PIP_CMD_FORWARD,
                    iconRes = android.R.drawable.ic_media_ff,
                    title = "Forward 10s"
                )
            )
            builder.setActions(actions)
        }
        return builder.build()
    }

    private fun createPipAction(cmd: Int, iconRes: Int, title: String): RemoteAction {
        val intent = Intent(ACTION_PIP_CONTROL)
            .setPackage(packageName)
            .putExtra(EXTRA_PIP_COMMAND, cmd)
        val pending = PendingIntent.getBroadcast(
            this,
            cmd,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteAction(
            AndroidIcon.createWithResource(this, iconRes),
            title,
            title,
            pending
        )
    }

    private fun triggerPictureInPicture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                enterPictureInPictureMode(buildPipParams())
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
    onRequestPip: () -> Unit,
    onUpdatePipState: (playing: Boolean, width: Int, height: Int) -> Unit,
    onRegisterPipHandler: (((Int) -> Unit)?) -> Unit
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
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val lrcLines by viewModel.lrcLines.collectAsStateWithLifecycle()
    val ntpMetrics by viewModel.ntpMetrics.collectAsStateWithLifecycle()
    val roomQueue by viewModel.roomQueue.collectAsStateWithLifecycle()
    val danmakuComments by viewModel.danmakuComments.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(ROUTE_LIBRARY) }
    var selectedSeriesKey by remember { mutableStateOf<String?>(null) }
    var isPlayerFullscreen by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var askedNotificationPermission by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* MediaSession playback continues smoothly regardless of notification grant */ }

    LaunchedEffect(playerSnap.isPlaying) {
        if (playerSnap.isPlaying && !askedNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            askedNotificationPermission = true
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(playerSnap.isPlaying, playerSnap.videoWidth, playerSnap.videoHeight) {
        onUpdatePipState(playerSnap.isPlaying, playerSnap.videoWidth, playerSnap.videoHeight)
    }

    DisposableEffect(viewModel) {
        onRegisterPipHandler { cmd ->
            when (cmd) {
                PIP_CMD_REWIND -> {
                    viewModel.playerController.seekBy(-10_000L)
                    viewModel.syncCurrentPlaybackToRoom()
                }
                PIP_CMD_TOGGLE -> {
                    viewModel.playerController.togglePlayPause()
                    viewModel.syncCurrentPlaybackToRoom()
                }
                PIP_CMD_FORWARD -> {
                    viewModel.playerController.seekBy(10_000L)
                    viewModel.syncCurrentPlaybackToRoom()
                }
            }
        }
        onDispose { onRegisterPipHandler(null) }
    }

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
            FloatingNavItem(ROUTE_VAULT, "Vault", Icons.AutoMirrored.Rounded.QueueMusic, "nav_vault"),
            FloatingNavItem(ROUTE_PROFILE, "Profile", Icons.Rounded.Person, "nav_profile"),
            FloatingNavItem(ROUTE_SETTINGS, "Studio", Icons.Rounded.Tune, "nav_settings")
        )
    }

    val currentStage = when {
        !prefs.setupWizardCompleted -> RootStage.WIZARD
        isPlayerFullscreen -> RootStage.PLAYER
        selectedSeriesKey != null -> RootStage.SERIES_DETAIL
        else -> RootStage.MAIN
    }

    val miniPlayerVisible = playerSnap.sourceUrl.isNotBlank() && !isInPipMode

    KuroTheme(
        preset = prefs.themePreset,
        lowEndMode = prefs.lowEndMode,
        audioReactiveEnabled = prefs.audioReactiveGlow,
        audioEnergyFlow = viewModel.audioEnergyFlow
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = currentStage,
                transitionSpec = {
                    when {
                        targetState == RootStage.PLAYER -> {
                            (slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 6 } +
                                scaleIn(tween(260, easing = FastOutSlowInEasing), initialScale = 0.96f) +
                                fadeIn(tween(220)))
                                .togetherWith(fadeOut(tween(180)))
                        }
                        initialState == RootStage.PLAYER -> {
                            fadeIn(tween(220)).togetherWith(
                                slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { it / 5 } +
                                    scaleOut(tween(240), targetScale = 0.96f) +
                                    fadeOut(tween(200))
                            )
                        }
                        targetState == RootStage.SERIES_DETAIL -> {
                            (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeIn(tween(200)))
                                .togetherWith(
                                    slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 6 } +
                                        fadeOut(tween(160))
                                )
                        }
                        initialState == RootStage.SERIES_DETAIL -> {
                            (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 6 } +
                                fadeIn(tween(180)))
                                .togetherWith(
                                    slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 } +
                                        fadeOut(tween(180))
                                )
                        }
                        else -> fadeIn(tween(220)).togetherWith(fadeOut(tween(180)))
                    }
                },
                label = "kuro_root_stage_transition"
            ) { stage ->
                when (stage) {
                    RootStage.WIZARD -> {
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

                    RootStage.PLAYER -> {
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
                            videoLutPreset = prefs.videoLutPreset,
                            audioDsp = prefs.audioDsp,
                            autoRotateVideo = prefs.autoRotateVideo,
                            hapticsEnabled = prefs.hapticsEnabled,
                            skipIntroSeconds = prefs.introSkipSeconds,
                            autoSkipOpEdEnabled = prefs.autoSkipOpEdEnabled,
                            chapters = chapters,
                            lrcLines = lrcLines,
                            danmakuConfig = prefs.danmakuConfig,
                            danmakuComments = danmakuComments,
                            ntpMetrics = ntpMetrics,
                            roomQueue = roomQueue,
                            currentUserId = viewModel.currentUserId,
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
                            onSelectVideoLut = { viewModel.setVideoLutPreset(it) },
                            onUpdateAudioDsp = { viewModel.setAudioDspConfig(it) },
                            onToggleAutoSkipOpEd = { viewModel.setAutoSkipOpEdEnabled(it) },
                            onSkipChapter = { viewModel.skipChapter(it) },
                            onExtractFilmstripFrame = { pos -> viewModel.extractFilmstripFrame(pos) },
                            onLoadLrcUri = { uri -> viewModel.loadExternalLrcFromUri(uri) },
                            onClearLrc = { viewModel.clearLrcLyrics() },
                            onUpdateDanmakuConfig = { viewModel.saveDanmakuConfig(it) },
                            onSendDanmaku = { text, color, mode -> viewModel.sendDanmakuComment(text, color, mode) },
                            onRecalibrateClock = { viewModel.recalibrateRoomClock() },
                            onToggleQueueVote = { item -> viewModel.toggleQueueVote(item) },
                            onPlayQueueItem = { item -> viewModel.playQueueItemAsHost(item) },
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

                    RootStage.SERIES_DETAIL -> {
                        val key = selectedSeriesKey
                        if (key != null) {
                            AudioReactiveBackdrop {
                                SeriesDetailScreen(
                                    seriesKey = key,
                                    viewModel = viewModel,
                                    onBack = { selectedSeriesKey = null },
                                    onOpenPlayer = { isPlayerFullscreen = true },
                                    onStartWatchParty = { ep ->
                                        selectedSeriesKey = null
                                        selectedTab = ROUTE_PARTY
                                        viewModel.createWatchRoom(
                                            title = ep.title,
                                            mode = WatchRoomMode.CINEMA,
                                            mediaUrl = ep.sourceUrl,
                                            mediaTitle = ep.title,
                                            coverUrl = ep.coverUrl,
                                            passphrase = ""
                                        )
                                    }
                                )
                            }
                        }
                    }

                    RootStage.MAIN -> {
                        AudioReactiveBackdrop {
                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = {
                                    val fromIdx = navTabs.indexOfFirst { it.route == initialState }.coerceAtLeast(0)
                                    val toIdx = navTabs.indexOfFirst { it.route == targetState }.coerceAtLeast(0)
                                    val dir = if (toIdx >= fromIdx) 1 else -1
                                    (slideInHorizontally(
                                        animationSpec = tween(230, easing = FastOutSlowInEasing)
                                    ) { width -> dir * (width / 5) } + fadeIn(tween(210)))
                                        .togetherWith(
                                            slideOutHorizontally(
                                                animationSpec = tween(200, easing = FastOutSlowInEasing)
                                            ) { width -> -dir * (width / 6) } + fadeOut(tween(150))
                                        )
                                },
                                label = "kuro_tab_transition"
                            ) { tab ->
                                when (tab) {
                                    ROUTE_LIBRARY -> LibraryScreen(
                                        viewModel = viewModel,
                                        miniPlayerVisible = miniPlayerVisible,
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

                            // Non-Congesting Gesture-Dismissible Mini-Player Pill + Floating Navigation Dock
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .fillMaxWidth()
                            ) {
                                AnimatedVisibility(
                                    visible = miniPlayerVisible,
                                    enter = slideInVertically(
                                        spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    ) { it } + fadeIn(tween(180)),
                                    exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160))
                                ) {
                                    DismissibleMiniPlayerPill(
                                        title = playerSnap.title,
                                        subtitle = if (playerSnap.isOfflineVault) {
                                            "KRV2 Vault • Swipe to dismiss"
                                        } else {
                                            "Swipe ↑ expand • Swipe ←/→ dismiss"
                                        },
                                        isPlaying = playerSnap.isPlaying,
                                        onExpand = { isPlayerFullscreen = true },
                                        onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                                        onDismiss = { viewModel.dismissMiniPlayer() }
                                    )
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
