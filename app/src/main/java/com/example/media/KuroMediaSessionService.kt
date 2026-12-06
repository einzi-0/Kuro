package com.example.media

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import java.lang.ref.WeakReference

/**
 * Shared process-local holder allowing [KuroPlayerController] and [KuroMediaSessionService]
 * to share the exact active [ExoPlayer] instance without duplicating decoders or losing state.
 */
object KuroMediaSessionBridge {
    @Volatile
    private var activePlayerRef: WeakReference<ExoPlayer>? = null

    fun registerPlayer(player: ExoPlayer) {
        activePlayerRef = WeakReference(player)
    }

    fun getPlayer(): ExoPlayer? = activePlayerRef?.get()

    fun startServiceIfNeeded(context: Context) {
        runCatching {
            val intent = Intent(context, KuroMediaSessionService::class.java)
            context.startService(intent)
        }
    }

    fun stopServiceIfRunning(context: Context) {
        runCatching {
            context.stopService(Intent(context, KuroMediaSessionService::class.java))
        }
    }
}

/**
 * Foreground Media3 [MediaSessionService] providing:
 * - Persistent lockscreen media notification with artwork, title, and timeline scrubbing
 * - Bluetooth AVRCP / headphone media button control (play/pause/seek)
 * - Seamless background audio playback when Background Audio mode is enabled
 */
@OptIn(UnstableApi::class)
class KuroMediaSessionService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var fallbackPlayer: ExoPlayer? = null

    override fun onCreate() {
        super.onCreate()
        val player: Player = KuroMediaSessionBridge.getPlayer() ?: run {
            ExoPlayer.Builder(this).build().also { fallbackPlayer = it }
        }
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .setId("kuro_media_session_v3")
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        fallbackPlayer?.release()
        fallbackPlayer = null
        super.onDestroy()
    }
}
