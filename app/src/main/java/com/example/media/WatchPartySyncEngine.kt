package com.example.media

import com.example.data.model.SyncHealthStatus
import kotlin.math.abs

/**
 * Authoritative playback state snapshot published by the Watch Party room (Firestore).
 */
data class AuthoritativePlaybackState(
    val playing: Boolean,
    val positionMs: Long,
    val playbackSpeed: Double,
    val syncVersion: Long,
    val serverUpdatedAtMs: Long,
    val lastSyncedByUid: String
)

/**
 * Concrete correction directive emitted by [WatchPartySyncEngine] for ExoPlayer.
 */
data class SyncCorrectionPlan(
    val shouldPlay: Boolean,
    val seekToMs: Long? = null,
    val targetSpeed: Float = 1.0f,
    val expectedPositionMs: Long = 0L,
    val driftMs: Long = 0L,
    val status: SyncHealthStatus = SyncHealthStatus.IN_SYNC
)

/**
 * Pure-Kotlin authoritative Watch Party synchronization and smooth drift-correction engine.
 *
 * Design principles:
 * - Compensates for network delivery latency using elapsed time since Firestore's server timestamp
 *   whenever `playing == true`.
 * - Ignores tiny jitter (|drift| <= [DEADZONE_MS]) to prevent unnecessary micro-seeks or audio pitch artifacts.
 * - Uses gentle playback-rate nudging (e.g. 0.94x–1.06x) for moderate drift ([DEADZONE_MS] < |drift| <= [HARD_SEEK_THRESHOLD_MS])
 *   so viewers catch up smoothly without jarring keyframe jumps or rebuffering.
 * - Issues a direct seek only for large drift (> [HARD_SEEK_THRESHOLD_MS]), paused position mismatches,
 *   mid-session joins, or post-disconnect recovery.
 */
object WatchPartySyncEngine {

    const val DEADZONE_MS: Long = 350L
    const val HARD_SEEK_THRESHOLD_MS: Long = 1_800L
    const val PAUSED_SEEK_THRESHOLD_MS: Long = 600L
    const val MAX_LATENCY_COMPENSATION_MS: Long = 60_000L
    const val MAX_SPEED_NUDGE_FACTOR: Double = 0.06 // ±6% smooth catch-up
    const val MIN_SPEED_NUDGE_FACTOR: Double = 0.03 // ±3% mild catch-up
    const val MIN_WRITE_DEBOUNCE_MS: Long = 450L

    /**
     * Computes the latency-compensated authoritative playback timestamp at [nowMs],
     * factoring in [clockOffsetMs] (`serverTime - localTime`) from [NtpClockCalibrator].
     */
    fun computeExpectedPositionMs(
        authoritative: AuthoritativePlaybackState,
        nowMs: Long,
        localDurationMs: Long = 0L,
        clockOffsetMs: Long = 0L
    ): Long {
        val basePos = authoritative.positionMs.coerceAtLeast(0L)
        val speed = authoritative.playbackSpeed.coerceIn(0.25, 2.5)
        val calibratedNowMs = nowMs + clockOffsetMs
        val expected = if (authoritative.playing && authoritative.serverUpdatedAtMs > 0L) {
            val elapsedMs = (calibratedNowMs - authoritative.serverUpdatedAtMs)
                .coerceIn(0L, MAX_LATENCY_COMPENSATION_MS)
            basePos + (elapsedMs * speed).toLong()
        } else {
            basePos
        }
        return if (localDurationMs > 0L) {
            expected.coerceIn(0L, (localDurationMs - 250L).coerceAtLeast(0L))
        } else {
            expected.coerceAtLeast(0L)
        }
    }

    /**
     * Evaluates local playback position against the room's authoritative playback state and returns
     * the exact play/pause, speed, or seek adjustment to apply.
     */
    fun evaluate(
        authoritative: AuthoritativePlaybackState,
        localPositionMs: Long,
        localIsPlaying: Boolean,
        localDurationMs: Long,
        nowMs: Long,
        forceHardSync: Boolean = false,
        clockOffsetMs: Long = 0L
    ): SyncCorrectionPlan {
        val nominalSpeed = authoritative.playbackSpeed.toFloat().coerceIn(0.5f, 2.0f)
        val expectedPos = computeExpectedPositionMs(authoritative, nowMs, localDurationMs, clockOffsetMs)
        val driftMs = expectedPos - localPositionMs
        val absDrift = abs(driftMs)

        // Paused state: align cleanly without speed nudging
        if (!authoritative.playing) {
            val needsSeek = forceHardSync || absDrift > PAUSED_SEEK_THRESHOLD_MS
            return SyncCorrectionPlan(
                shouldPlay = false,
                seekToMs = if (needsSeek) expectedPos else null,
                targetSpeed = nominalSpeed,
                expectedPositionMs = expectedPos,
                driftMs = driftMs,
                status = if (needsSeek) SyncHealthStatus.SEEKING else SyncHealthStatus.PAUSED
            )
        }

        // Playing state: force hard sync on mid-session join or reconnect if off by > deadzone
        if (forceHardSync && absDrift > DEADZONE_MS) {
            return SyncCorrectionPlan(
                shouldPlay = true,
                seekToMs = expectedPos,
                targetSpeed = nominalSpeed,
                expectedPositionMs = expectedPos,
                driftMs = driftMs,
                status = SyncHealthStatus.SEEKING
            )
        }

        // Large drift -> direct seek + restore nominal playback rate
        if (absDrift > HARD_SEEK_THRESHOLD_MS) {
            return SyncCorrectionPlan(
                shouldPlay = true,
                seekToMs = expectedPos,
                targetSpeed = nominalSpeed,
                expectedPositionMs = expectedPos,
                driftMs = driftMs,
                status = SyncHealthStatus.SEEKING
            )
        }

        // Moderate drift while playing -> smooth playback-rate nudge instead of jarring seek
        if (absDrift > DEADZONE_MS && localIsPlaying) {
            val ratio = ((absDrift - DEADZONE_MS).toDouble() / (HARD_SEEK_THRESHOLD_MS - DEADZONE_MS).toDouble())
                .coerceIn(0.0, 1.0)
            val nudge = MIN_SPEED_NUDGE_FACTOR + (MAX_SPEED_NUDGE_FACTOR - MIN_SPEED_NUDGE_FACTOR) * ratio
            val multiplier = if (driftMs > 0L) 1.0 + nudge else 1.0 - nudge
            val nudgedSpeed = (nominalSpeed * multiplier).toFloat().coerceIn(0.5f, 2.0f)
            return SyncCorrectionPlan(
                shouldPlay = true,
                seekToMs = null,
                targetSpeed = nudgedSpeed,
                expectedPositionMs = expectedPos,
                driftMs = driftMs,
                status = SyncHealthStatus.CATCHING_UP
            )
        }

        // Within deadzone -> perfectly in sync at nominal speed
        return SyncCorrectionPlan(
            shouldPlay = true,
            seekToMs = null,
            targetSpeed = nominalSpeed,
            expectedPositionMs = expectedPos,
            driftMs = driftMs,
            status = SyncHealthStatus.IN_SYNC
        )
    }

    /**
     * Prevents Firestore write storms during scrubbing/periodic controls while allowing immediate
     * play/pause transitions or large seek jumps.
     */
    fun shouldPublishLocalChange(
        lastPublishedMs: Long,
        nowMs: Long,
        playStateChanged: Boolean,
        speedChanged: Boolean,
        positionDeltaMs: Long
    ): Boolean {
        if (playStateChanged || speedChanged) return true
        if (abs(positionDeltaMs) >= 1_500L && (nowMs - lastPublishedMs) >= MIN_WRITE_DEBOUNCE_MS) return true
        return (nowMs - lastPublishedMs) >= 2_500L && abs(positionDeltaMs) >= 500L
    }
}
