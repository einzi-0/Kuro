package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Centralized Android progress & status notification engine for Kuro v1.0005:
 * - Cloud S3/R2 multipart upload progress
 * - Offline KRV2 Vault download progress
 * - Pre-Playback Media3 Transformer transcoding progress
 * - Local Torrent / Magnet HTTP streaming server status
 */
class KuroNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_TRANSFERS = "kuro_transfers_channel"
        const val CHANNEL_TRANSCODE = "kuro_transcode_channel"
        const val CHANNEL_TORRENT = "kuro_torrent_channel"

        const val NOTIF_UPLOAD_ID = 4101
        const val NOTIF_DOWNLOAD_ID = 4102
        const val NOTIF_TRANSCODE_ID = 4103
        const val NOTIF_TORRENT_ID = 4104
    }

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_TRANSFERS,
                "Uploads & Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live progress for S3/R2 cloud uploads and encrypted offline Vault downloads."
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_TRANSCODE,
                "Video Pre-Transcoding",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progress updates when preparing hardware-transcoded videos before playback."
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_TORRENT,
                "Torrent & Local Stream Server",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active status while Kuro's local magnet/torrent HTTP server is streaming."
                setShowBadge(false)
            }
        )
        nm.createNotificationChannels(channels)
    }

    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun launchIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showUploadProgress(
        fileName: String,
        progressPercent: Int,
        detail: String,
        completed: Boolean = false,
        failed: Boolean = false
    ) {
        if (!canPostNotifications()) return
        val pct = progressPercent.coerceIn(0, 100)
        val builder = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(
                when {
                    failed -> android.R.drawable.stat_notify_error
                    completed -> android.R.drawable.stat_sys_upload_done
                    else -> android.R.drawable.stat_sys_upload
                }
            )
            .setContentTitle(
                when {
                    failed -> "Upload Failed • $fileName"
                    completed -> "Upload Complete • $fileName"
                    else -> "Uploading $fileName ($pct%)"
                }
            )
            .setContentText(detail)
            .setContentIntent(launchIntent())
            .setOnlyAlertOnce(true)
            .setOngoing(!completed && !failed)
            .setAutoCancel(completed || failed)

        if (!completed && !failed) {
            builder.setProgress(100, pct, pct == 0)
        }
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_UPLOAD_ID, builder.build()) }
    }

    fun cancelUploadNotification() {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_UPLOAD_ID) }
    }

    fun showDownloadProgress(
        title: String,
        progressPercent: Int,
        detail: String,
        completed: Boolean = false,
        failed: Boolean = false
    ) {
        if (!canPostNotifications()) return
        val pct = progressPercent.coerceIn(0, 100)
        val builder = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(
                when {
                    failed -> android.R.drawable.stat_notify_error
                    completed -> android.R.drawable.stat_sys_download_done
                    else -> android.R.drawable.stat_sys_download
                }
            )
            .setContentTitle(
                when {
                    failed -> "Download Failed • $title"
                    completed -> "Vault Ready • $title"
                    else -> "Downloading $title ($pct%)"
                }
            )
            .setContentText(detail)
            .setContentIntent(launchIntent())
            .setOnlyAlertOnce(true)
            .setOngoing(!completed && !failed)
            .setAutoCancel(completed || failed)

        if (!completed && !failed) {
            builder.setProgress(100, pct, pct == 0)
        }
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_DOWNLOAD_ID, builder.build()) }
    }

    fun showTranscodeProgress(
        title: String,
        profileLabel: String,
        progressPercent: Int,
        detail: String,
        completed: Boolean = false,
        failed: Boolean = false
    ) {
        if (!canPostNotifications()) return
        val pct = progressPercent.coerceIn(0, 100)
        val builder = NotificationCompat.Builder(context, CHANNEL_TRANSCODE)
            .setSmallIcon(
                when {
                    failed -> android.R.drawable.stat_notify_error
                    completed -> android.R.drawable.stat_sys_download_done
                    else -> android.R.drawable.ic_media_ff
                }
            )
            .setContentTitle(
                when {
                    failed -> "Pre-Transcode Failed • $title"
                    completed -> "Pre-Transcode Ready • $title"
                    else -> "Transcoding ($profileLabel) • $pct%"
                }
            )
            .setContentText(detail)
            .setContentIntent(launchIntent())
            .setOnlyAlertOnce(true)
            .setOngoing(!completed && !failed)
            .setAutoCancel(completed || failed)

        if (!completed && !failed) {
            builder.setProgress(100, pct, pct == 0)
        }
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_TRANSCODE_ID, builder.build()) }
    }

    fun showTorrentServerStatus(
        activeTitle: String,
        streamUrl: String,
        peersCount: Int,
        progressPercent: Int,
        running: Boolean
    ) {
        if (!running) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_TORRENT_ID) }
            return
        }
        if (!canPostNotifications()) return
        val pct = progressPercent.coerceIn(0, 100)
        val builder = NotificationCompat.Builder(context, CHANNEL_TORRENT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Kuro Torrent Server • $activeTitle")
            .setContentText("Peers: $peersCount • $streamUrl")
            .setContentIntent(launchIntent())
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, pct, pct == 0)

        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_TORRENT_ID, builder.build()) }
    }
}
