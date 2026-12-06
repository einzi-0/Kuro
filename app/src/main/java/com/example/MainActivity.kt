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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Transform
import com.example.ui.components.AudioReactiveBackdrop
import com.example.ui.components.CastDeviceModalSheet
import com.example.ui.components.DismissibleMiniPlayerPill
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.FloatingNavItem
import com.example.ui.components.HoldMenuAction
import com.example.ui.components.KuroFloatingToastPill
import com.example.ui.components.KuroHoldContextMenuDialog
import com.example.ui.components.KuroNavigationRail
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SeriesDetailScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupWizardScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.screens.VaultPlaylistsScreen
import com.example.ui.screens.WatchPartyScreen
import com.example.ui.components.kuroBackdropBlur
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.KuroTheme
import com.example.ui.theme.LocalBottomChromePadding
import com.example.viewmodel.KuroViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_PARTY = "party"
private const val ROUTE_MORE = "more"

private const val ACTION_PIP_CONTROL = "com.example.kuro.ACTION_PIP_CONTROL"
private const val EXTRA_PIP_COMMAND = "pip_command"
private const val PIP_CMD_REWIND = 1
private const val PIP_CMD_TOGGLE = 2
private const val PIP_CMD_FORWARD = 3

private enum class MoreDestination {
    STATS,
    VAULT,
    STUDIO
}

private enum class RootStage {
    WIZARD,
    MAIN,
    SERIES_DETAIL,
    MORE_SUBPAGE,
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

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        applyHighRefreshRate(enabled = true)

        val filter = IntentFilter(ACTION_PIP_CONTROL)
        ContextCompat.registerReceiver(this, pipReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        setContent {
            val isInPip by pipModeState
            val windowSizeClass = calculateWindowSizeClass(this)
            KuroRootApp(
                widthSizeClass = windowSizeClass.widthSizeClass,
                isInPipMode = isInPip,
                onApplyHighRefreshRate = { enabled -> applyHighRefreshRate(enabled) },
                onPlayerModeChanged = { inPlayer, autoRotate, autoPip, keepScreenOn ->
                    canAutoEnterPip = inPlayer && autoPip
                    updateImmersiveAndOrientation(inPlayer, autoRotate, keepScreenOn)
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

    private fun updateImmersiveAndOrientation(inPlayer: Boolean, autoRotate: Boolean, keepScreenOn: Boolean) {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (inPlayer) {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            if (keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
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
    widthSizeClass: WindowWidthSizeClass,
    isInPipMode: Boolean,
    onApplyHighRefreshRate: (Boolean) -> Unit,
    onPlayerModeChanged: (inPlayer: Boolean, autoRotate: Boolean, autoPip: Boolean, keepScreenOn: Boolean) -> Unit,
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

    // Recomposition-isolated root collectors: ZERO 200ms positionMs ticks touch KuroRootApp!
    val shellConfig by viewModel.shellConfig.collectAsStateWithLifecycle()
    val miniSummary by viewModel.miniPlayerSummary.collectAsStateWithLifecycle()
    val isContextualBarActive by viewModel.isContextualBarActive.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(ROUTE_LIBRARY) }
    var selectedSeriesKey by remember { mutableStateOf<String?>(null) }
    var activeMoreDestination by remember { mutableStateOf<MoreDestination?>(null) }
    var isPlayerFullscreen by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var showMiniPlayerHoldMenu by remember { mutableStateOf(false) }
    var askedNotificationPermission by remember { mutableStateOf(false) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* MediaSession playback continues smoothly regardless of notification grant */ }

    val torrentState by viewModel.torrentServerState.collectAsStateWithLifecycle()
    val transcodeState by viewModel.preTranscodeState.collectAsStateWithLifecycle()
    val uploadState by viewModel.r2UploadState.collectAsStateWithLifecycle()
    val needsNotif = miniSummary.isPlaying || torrentState.running || transcodeState.active ||
        uploadState.phase != com.example.data.model.R2UploadPhase.IDLE

    LaunchedEffect(needsNotif) {
        if (needsNotif && !askedNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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

    LaunchedEffect(miniSummary.isPlaying, miniSummary.videoWidth, miniSummary.videoHeight) {
        onUpdatePipState(miniSummary.isPlaying, miniSummary.videoWidth, miniSummary.videoHeight)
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

    LaunchedEffect(shellConfig.highRefreshRateEnabled) {
        onApplyHighRefreshRate(shellConfig.highRefreshRateEnabled)
    }

    LaunchedEffect(
        isPlayerFullscreen,
        shellConfig.autoRotateVideo,
        shellConfig.autoEnterPipOnLeave,
        shellConfig.keepScreenOnInPlayer
    ) {
        onPlayerModeChanged(
            isPlayerFullscreen,
            shellConfig.autoRotateVideo,
            shellConfig.autoEnterPipOnLeave,
            shellConfig.keepScreenOnInPlayer
        )
    }

    val navTabs = remember {
        listOf(
            FloatingNavItem(ROUTE_LIBRARY, "Library", Icons.Rounded.Movie, "nav_library"),
            FloatingNavItem(ROUTE_PARTY, "Party", Icons.Rounded.Groups, "nav_party"),
            FloatingNavItem(ROUTE_MORE, "More", Icons.Rounded.MoreHoriz, "nav_more")
        )
    }

    val currentStage = when {
        !shellConfig.setupWizardCompleted -> RootStage.WIZARD
        isPlayerFullscreen -> RootStage.PLAYER
        selectedSeriesKey != null -> RootStage.SERIES_DETAIL
        activeMoreDestination != null -> RootStage.MORE_SUBPAGE
        else -> RootStage.MAIN
    }

    val miniPlayerVisible = miniSummary.sourceUrl.isNotBlank() && !isInPipMode
    val useNavigationRail = widthSizeClass != WindowWidthSizeClass.Compact
    val saveableStateHolder = rememberSaveableStateHolder()
    val density = LocalDensity.current
    var bottomChromeHeightDp by remember { mutableStateOf(96.dp) }

    KuroTheme(
        preset = shellConfig.themePreset,
        customThemeEnabled = shellConfig.customThemeEnabled,
        customPrimaryArgb = shellConfig.customPrimaryArgb,
        customSecondaryArgb = shellConfig.customSecondaryArgb,
        customBackgroundArgb = shellConfig.customBackgroundArgb,
        lowEndMode = shellConfig.lowEndMode,
        audioReactiveEnabled = shellConfig.audioReactiveGlow,
        audioEnergyFlow = viewModel.audioEnergyFlow
    ) {
        // Mount AudioReactiveBackdrop ONCE behind the navigation host -> eliminates double full-screen overdraw!
        AudioReactiveBackdrop {
            Box(modifier = Modifier.fillMaxSize()) {
                val transitionStyle = if (shellConfig.reduceMotionEnabled) "INSTANT" else shellConfig.pageTransitionStyle
                val pagerScope = rememberCoroutineScope()
                val pagerState = rememberPagerState(
                    initialPage = navTabs.indexOfFirst { it.route == selectedTab }.coerceAtLeast(0),
                    pageCount = { navTabs.size }
                )

                // Keep selectedTab synced when user swipes HorizontalPager left/right
                LaunchedEffect(pagerState) {
                    snapshotFlow { pagerState.currentPage }
                        .distinctUntilChanged()
                        .collect { page ->
                            val targetRoute = navTabs.getOrNull(page)?.route
                            if (targetRoute != null && targetRoute != selectedTab) {
                                selectedTab = targetRoute
                            }
                        }
                }

                // Animate or snap pager whenever selectedTab changes programmatically (tab tap / start watch party)
                LaunchedEffect(selectedTab, transitionStyle) {
                    val targetIdx = navTabs.indexOfFirst { it.route == selectedTab }
                    if (targetIdx >= 0 && pagerState.currentPage != targetIdx) {
                        if (transitionStyle == "INSTANT") {
                            pagerState.scrollToPage(targetIdx)
                        } else {
                            pagerState.animateScrollToPage(
                                page = targetIdx,
                                animationSpec = KuroMotion.emphasizedTween()
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .kuroBackdropBlur(
                            active = (showCastSheet || showMiniPlayerHoldMenu) && shellConfig.blurEffectsEnabled,
                            radiusDp = 12.dp
                        )
                ) {
                    AnimatedContent(
                        targetState = currentStage,
                        transitionSpec = {
                            if (transitionStyle == "INSTANT") {
                                fadeIn(androidx.compose.animation.core.snap()).togetherWith(fadeOut(androidx.compose.animation.core.snap()))
                            } else if (transitionStyle == "FADE_ONLY") {
                                fadeIn(KuroMotion.enterTween()).togetherWith(fadeOut(KuroMotion.exitTween()))
                            } else if (transitionStyle == "SNAPPY_SCALE") {
                                (scaleIn(KuroMotion.enterTween(), initialScale = 0.95f) + fadeIn(KuroMotion.enterTween()))
                                    .togetherWith(scaleOut(KuroMotion.exitTween(), targetScale = 0.97f) + fadeOut(KuroMotion.exitTween()))
                            } else {
                                when {
                                    targetState == RootStage.PLAYER -> {
                                        (slideInVertically(KuroMotion.enterTween()) { it / 9 } +
                                            scaleIn(KuroMotion.enterTween(), initialScale = 0.96f) +
                                            fadeIn(KuroMotion.enterTween()))
                                            .togetherWith(fadeOut(KuroMotion.exitTween()))
                                    }
                                    initialState == RootStage.PLAYER -> {
                                        fadeIn(KuroMotion.enterTween()).togetherWith(
                                            slideOutVertically(KuroMotion.exitTween()) { it / 8 } +
                                                scaleOut(KuroMotion.exitTween(), targetScale = 0.96f) +
                                                fadeOut(KuroMotion.exitTween())
                                        )
                                    }
                                    targetState == RootStage.SERIES_DETAIL || targetState == RootStage.MORE_SUBPAGE -> {
                                        (slideInHorizontally(KuroMotion.enterTween()) { it / 6 } +
                                            fadeIn(KuroMotion.enterTween()))
                                            .togetherWith(
                                                slideOutHorizontally(KuroMotion.exitTween()) { -it / 10 } +
                                                    fadeOut(KuroMotion.exitTween())
                                            )
                                    }
                                    initialState == RootStage.SERIES_DETAIL || initialState == RootStage.MORE_SUBPAGE -> {
                                        (slideInHorizontally(KuroMotion.enterTween()) { -it / 10 } +
                                            fadeIn(KuroMotion.enterTween()))
                                            .togetherWith(
                                                slideOutHorizontally(KuroMotion.exitTween()) { it / 6 } +
                                                    fadeOut(KuroMotion.exitTween())
                                            )
                                    }
                                    else -> fadeIn(KuroMotion.enterTween()).togetherWith(fadeOut(KuroMotion.exitTween()))
                                }
                            }
                        },
                        label = "kuro_root_stage_transition"
                    ) { stage ->
                        when (stage) {
                            RootStage.WIZARD -> {
                                val prefs by viewModel.prefs.collectAsStateWithLifecycle()
                                val workspaceSummary by viewModel.workspaceSummary.collectAsStateWithLifecycle()
                                SetupWizardScreen(
                                    prefs = prefs,
                                    workspaceSummary = workspaceSummary,
                                    onSelectTheme = { viewModel.setThemePreset(it) },
                                    onSaveProfile = { u, d, b, uri, preset ->
                                        viewModel.updateProfile(u, d, b, uri, preset)
                                    },
                                    onConfigureWorkspaceFolder = { treeUri ->
                                        viewModel.configureWorkspaceFolder(treeUri, autoReindex = true)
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
                                    onLinkSyncPassphrase = { phrase ->
                                        viewModel.linkSyncVaultPassphrase(phrase)
                                    },
                                    onComplete = { viewModel.completeSetupWizard() }
                                )
                            }

                            RootStage.PLAYER -> {
                                PlayerStageHost(
                                    viewModel = viewModel,
                                    isInPipMode = isInPipMode,
                                    onBack = { isPlayerFullscreen = false },
                                    onEnterPip = onRequestPip,
                                    onManualRotate = onManualRotateToggle
                                )
                            }

                            RootStage.SERIES_DETAIL -> {
                                val key = selectedSeriesKey
                                if (key != null) {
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

                            RootStage.MORE_SUBPAGE -> {
                                when (activeMoreDestination) {
                                    MoreDestination.STATS -> StatsScreen(
                                        viewModel = viewModel,
                                        onBack = { activeMoreDestination = null }
                                    )
                                    MoreDestination.VAULT -> VaultPlaylistsScreen(
                                        viewModel = viewModel,
                                        onOpenPlayer = { isPlayerFullscreen = true },
                                        onBack = { activeMoreDestination = null }
                                    )
                                    MoreDestination.STUDIO -> SettingsScreen(
                                        viewModel = viewModel,
                                        onOpenPlayer = { isPlayerFullscreen = true },
                                        onBack = { activeMoreDestination = null }
                                    )
                                    null -> Unit
                                }
                            }

                            RootStage.MAIN -> {
                                CompositionLocalProvider(LocalBottomChromePadding provides bottomChromeHeightDp) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        if (useNavigationRail) {
                                            KuroNavigationRail(
                                                items = navTabs,
                                                selectedRoute = selectedTab,
                                                onSelect = { route ->
                                                    selectedTab = route
                                                    val idx = navTabs.indexOfFirst { it.route == route }
                                                    if (idx >= 0) {
                                                        pagerScope.launch {
                                                            if (transitionStyle == "INSTANT") {
                                                                pagerState.scrollToPage(idx)
                                                            } else {
                                                                pagerState.animateScrollToPage(idx, animationSpec = KuroMotion.emphasizedTween())
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                            // 120Hz HorizontalPager: swipe left/right between Library, Party & More
                                            HorizontalPager(
                                                state = pagerState,
                                                userScrollEnabled = shellConfig.swipeBetweenTabsEnabled && !isContextualBarActive,
                                                beyondViewportPageCount = 1,
                                                key = { navTabs[it].route },
                                                modifier = Modifier.fillMaxSize()
                                            ) { pageIdx ->
                                                val tab = navTabs[pageIdx].route
                                                saveableStateHolder.SaveableStateProvider(key = tab) {
                                                    when (tab) {
                                                        ROUTE_LIBRARY -> LibraryScreen(
                                                            viewModel = viewModel,
                                                            miniPlayerVisible = miniPlayerVisible && !isContextualBarActive,
                                                            onOpenSeriesDetail = { key -> selectedSeriesKey = key },
                                                            onOpenPlayer = { isPlayerFullscreen = true },
                                                            onOpenCastSheet = { showCastSheet = true }
                                                        )
                                                        ROUTE_PARTY -> WatchPartyScreen(
                                                            viewModel = viewModel,
                                                            onOpenFullscreenPlayer = { isPlayerFullscreen = true }
                                                        )
                                                        ROUTE_MORE -> ProfileScreen(
                                                            viewModel = viewModel,
                                                            onOpenStats = { activeMoreDestination = MoreDestination.STATS },
                                                            onOpenVault = { activeMoreDestination = MoreDestination.VAULT },
                                                            onOpenStudio = { activeMoreDestination = MoreDestination.STUDIO }
                                                        )
                                                    }
                                                }
                                            }

                                            // Measured Floating Bottom Chrome Stack -> smoothly hides when Contextual Hold Action Mode takes over!
                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = !isContextualBarActive,
                                                enter = slideInVertically(KuroMotion.enterTween()) { it } +
                                                    fadeIn(KuroMotion.enterTween()),
                                                exit = slideOutVertically(KuroMotion.exitTween()) { it } +
                                                    fadeOut(KuroMotion.exitTween()),
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .onSizeChanged { size ->
                                                            val measured = with(density) { size.height.toDp() }
                                                            bottomChromeHeightDp = measured.coerceAtLeast(if (useNavigationRail) 16.dp else 84.dp)
                                                        }
                                                        .navigationBarsPadding(),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    AnimatedVisibility(
                                                        visible = miniPlayerVisible,
                                                        enter = slideInVertically(KuroMotion.enterTween()) { it / 2 } +
                                                            fadeIn(KuroMotion.enterTween()),
                                                        exit = slideOutVertically(KuroMotion.exitTween()) { it / 2 } +
                                                            fadeOut(KuroMotion.exitTween())
                                                    ) {
                                                        DismissibleMiniPlayerPill(
                                                            title = miniSummary.title,
                                                            subtitle = if (miniSummary.isOfflineVault) {
                                                                "KRV2 Vault • Hold for options • Swipe dismiss"
                                                            } else {
                                                                "Hold for options • Swipe ↑ theater • ←/→ dismiss"
                                                            },
                                                            isPlaying = miniSummary.isPlaying,
                                                            onExpand = { isPlayerFullscreen = true },
                                                            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                                                            onDismiss = { viewModel.dismissMiniPlayer() },
                                                            onLongClick = { showMiniPlayerHoldMenu = true }
                                                        )
                                                    }

                                                    if (!useNavigationRail) {
                                                        FloatingGlassNavBar(
                                                            items = navTabs,
                                                            selectedRoute = selectedTab,
                                                            onSelect = { route ->
                                                                selectedTab = route
                                                                val idx = navTabs.indexOfFirst { it.route == route }
                                                                if (idx >= 0) {
                                                                    pagerScope.launch {
                                                                        if (transitionStyle == "INSTANT") {
                                                                            pagerState.scrollToPage(idx)
                                                                        } else {
                                                                            pagerState.animateScrollToPage(idx, animationSpec = KuroMotion.emphasizedTween())
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Isolated Toast Leaf Composable (never recomposes root navigation when toasts show)
                KuroToastHost(
                    viewModel = viewModel,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                )

                if (showCastSheet) {
                    CastDeviceModalSheet(
                        viewModel = viewModel,
                        onDismiss = { showCastSheet = false }
                    )
                }

                if (showMiniPlayerHoldMenu) {
                    KuroHoldContextMenuDialog(
                        title = miniSummary.title.ifBlank { "Now Playing" },
                        subtitle = "Mini-Player Hold Actions",
                        onDismiss = { showMiniPlayerHoldMenu = false },
                        actions = listOf(
                            HoldMenuAction(
                                id = "mini_expand",
                                label = "Open Fullscreen Theater",
                                subtitle = "Expand controls, subtitles & Danmaku",
                                icon = Icons.Rounded.OpenInFull,
                                onClick = { isPlayerFullscreen = true }
                            ),
                            HoldMenuAction(
                                id = "mini_cast",
                                label = "Cast to TV / DLNA",
                                subtitle = "Stream to Wi-Fi smart TV or Chromecast",
                                icon = Icons.Rounded.Cast,
                                onClick = { showCastSheet = true }
                            ),
                            HoldMenuAction(
                                id = "mini_pretranscode",
                                label = "Pre-Transcode Current",
                                subtitle = "Hardware-encode with Media3 Transformer",
                                icon = Icons.Rounded.Transform,
                                onClick = {
                                    val matching = viewModel.libraryItems.value.firstOrNull { it.id == miniSummary.mediaId }
                                    if (matching != null) {
                                        viewModel.startPreTranscodeForItem(
                                            item = matching,
                                            profile = viewModel.prefs.value.preTranscodeTargetProfile,
                                            autoPlayWhenDone = false
                                        )
                                    } else {
                                        viewModel.showToast("Add this stream to Library to pre-transcode")
                                    }
                                }
                            ),
                            HoldMenuAction(
                                id = "mini_dismiss",
                                label = "Stop & Dismiss Mini-Player",
                                subtitle = "Pause playback and close bar",
                                icon = Icons.Rounded.Close,
                                destructive = true,
                                onClick = { viewModel.dismissMiniPlayer() }
                            )
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun KuroToastHost(
    viewModel: KuroViewModel,
    modifier: Modifier = Modifier
) {
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2_800L)
            viewModel.consumeToast()
        }
    }

    AnimatedVisibility(
        visible = toastMessage != null,
        enter = slideInVertically(KuroMotion.spatialSpring()) { -it } + fadeIn(KuroMotion.fastTween()),
        exit = slideOutVertically(KuroMotion.fastTween()) { -it } + fadeOut(KuroMotion.fastTween()),
        modifier = modifier
    ) {
        KuroFloatingToastPill(message = toastMessage.orEmpty())
    }
}

/**
 * Isolated Player Stage Host: subscribes to high-frequency player & party flows ONLY while
 * fullscreen theater is active, keeping all 5 main app tabs completely immune to playback ticks.
 */
@Composable
private fun PlayerStageHost(
    viewModel: KuroViewModel,
    isInPipMode: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onManualRotate: () -> Unit
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val playerSnap by viewModel.playerState.collectAsStateWithLifecycle()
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
        isInPipMode = isInPipMode,
        minimalPipMode = prefs.minimalPipMode,
        blurEffectsEnabled = prefs.blurEffectsEnabled,
        doubleTapSeekSeconds = prefs.doubleTapSeekSeconds,
        longPressSpeedMultiplier = prefs.longPressSpeedMultiplier,
        volumeGestureEnabled = prefs.volumeGestureEnabled,
        brightnessGestureEnabled = prefs.brightnessGestureEnabled,
        horizontalSeekGestureEnabled = prefs.horizontalSeekGestureEnabled,
        pinchToZoomGestureEnabled = prefs.pinchToZoomGestureEnabled,
        swipeDownToMinimizeEnabled = prefs.swipeDownToMinimizeEnabled,
        gestureSensitivity = prefs.playerGestureSensitivity,
        controlsAutoHideSeconds = prefs.controlsAutoHideSeconds,
        showRemainingTime = prefs.showRemainingTime,
        showFilmstripPreviewOnScrub = prefs.showFilmstripPreviewOnScrub,
        initialShowStatsOverlay = prefs.showStatsOverlay,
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
        onBack = onBack,
        onEnterPip = onEnterPip,
        onManualRotate = onManualRotate,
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
