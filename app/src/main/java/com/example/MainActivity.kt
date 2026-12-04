package com.example

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.GoogleAuthManager
import com.example.ui.components.AudioReactiveBackdrop
import com.example.ui.components.AudioSpectrumBars
import com.example.ui.components.CastDeviceModalSheet
import com.example.ui.components.GlassCard
import com.example.ui.components.KuroFloatingNavBar
import com.example.ui.components.NavTabItem
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VaultPlaylistsScreen
import com.example.ui.screens.WatchPartyScreen
import com.example.ui.theme.KuroTheme
import com.example.viewmodel.KuroViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_PARTY = "party"
private const val ROUTE_VAULT = "vault"
private const val ROUTE_SETTINGS = "settings"

class MainActivity : ComponentActivity() {

    private val pipModeState = mutableStateOf(false)
    private var canAutoEnterPip = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val isInPip by pipModeState
            KuroRootApp(
                isInPipMode = isInPip,
                onPlayerVisibilityChanged = { visible -> canAutoEnterPip = visible },
                onRequestPip = { triggerPictureInPicture() }
            )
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
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
fun KuroRootApp(
    isInPipMode: Boolean,
    onPlayerVisibilityChanged: (Boolean) -> Unit,
    onRequestPip: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (currentUser == null) {
        KuroTheme {
            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
        }
    } else {
        val uid = currentUser!!.uid
        key(uid) {
            KuroAuthenticatedShell(
                currentUserId = uid,
                isInPipMode = isInPipMode,
                onPlayerVisibilityChanged = onPlayerVisibilityChanged,
                onRequestPip = onRequestPip
            )
        }
    }
}

@Composable
private fun KuroAuthenticatedShell(
    currentUserId: String,
    isInPipMode: Boolean,
    onPlayerVisibilityChanged: (Boolean) -> Unit,
    onRequestPip: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: KuroViewModel = viewModel(
        key = currentUserId,
        factory = KuroViewModel.factory(context, currentUserId)
    )

    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val playerSnap by viewModel.playerState.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(ROUTE_LIBRARY) }
    var isPlayerFullscreen by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            snackbarHostState.showSnackbar(toastMessage!!)
            viewModel.consumeToast()
        }
    }

    LaunchedEffect(isPlayerFullscreen) {
        onPlayerVisibilityChanged(isPlayerFullscreen)
    }

    val navTabs = remember {
        listOf(
            NavTabItem(ROUTE_LIBRARY, "Library", Icons.Rounded.Movie, Icons.Outlined.Movie, "nav_library"),
            NavTabItem(ROUTE_PARTY, "Party", Icons.Rounded.Groups, Icons.Outlined.Groups, "nav_party"),
            NavTabItem(ROUTE_VAULT, "Vault", Icons.Rounded.QueueMusic, Icons.Outlined.QueueMusic, "nav_vault"),
            NavTabItem(ROUTE_SETTINGS, "Studio", Icons.Rounded.Tune, Icons.Outlined.Tune, "nav_settings")
        )
    }

    KuroTheme(
        preset = prefs.themePreset,
        lowEndMode = prefs.lowEndMode,
        audioReactiveEnabled = prefs.audioReactiveGlow,
        audioEnergy = playerSnap.audioEnergy
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isPlayerFullscreen) {
                PlayerScreen(
                    viewModel = viewModel,
                    isInPipMode = isInPipMode,
                    onEnterPip = onRequestPip,
                    onOpenCastSheet = { showCastSheet = true },
                    onBack = { isPlayerFullscreen = false }
                )
            } else {
                AudioReactiveBackdrop {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                                scaleIn(initialScale = 0.97f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)))
                                .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                        },
                        label = "kuro_tab_transition"
                    ) { tab ->
                        when (tab) {
                            ROUTE_LIBRARY -> LibraryScreen(
                                viewModel = viewModel,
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
                            ROUTE_SETTINGS -> SettingsScreen(
                                viewModel = viewModel,
                                onSignOutClicked = {
                                    viewModel.leaveVoiceChannel()
                                    viewModel.playerController.setPlaying(false)
                                    GoogleAuthManager.signOut(credentialManager, scope)
                                }
                            )
                        }
                    }

                    // Bottom Mini-Player Pill + Floating Obsidian Glass Navigation Bar
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        AnimatedVisibility(
                            visible = playerSnap.sourceUrl.isNotBlank(),
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut()
                        ) {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .testTag("mini_player_pill"),
                                shape = RoundedCornerShape(26.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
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
                                            energy = if (playerSnap.isPlaying) playerSnap.audioEnergy else 0.15f,
                                            barCount = 4
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = playerSnap.title.ifBlank { "Now Playing" },
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (playerSnap.isOfflineVault) "Encrypted Offline Vault" else "Tap to expand cinema",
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

                        KuroFloatingNavBar(
                            tabs = navTabs,
                            selectedRoute = selectedTab,
                            onSelect = { selectedTab = it }
                        )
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
