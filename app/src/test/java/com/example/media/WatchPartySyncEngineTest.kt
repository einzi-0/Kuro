package com.example.media

import com.example.data.model.SyncHealthStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPartySyncEngineTest {

    @Test
    fun computeExpectedPosition_compensatesNetworkLatencyWhilePlaying() {
        val auth = AuthoritativePlaybackState(
            playing = true,
            positionMs = 120_000L,
            playbackSpeed = 1.0,
            syncVersion = 5L,
            serverUpdatedAtMs = 1_000_000L,
            lastSyncedByUid = "host_1"
        )
        // Viewer receives snapshot 450ms later
        val expected = WatchPartySyncEngine.computeExpectedPositionMs(
            authoritative = auth,
            nowMs = 1_000_450L,
            localDurationMs = 1_500_000L
        )
        assertEquals(120_450L, expected)
    }

    @Test
    fun deadzoneDrift_keepsNominalSpeedWithNoSeek() {
        val auth = AuthoritativePlaybackState(
            playing = true,
            positionMs = 60_000L,
            playbackSpeed = 1.0,
            syncVersion = 2L,
            serverUpdatedAtMs = 5_000L,
            lastSyncedByUid = "host_1"
        )
        val plan = WatchPartySyncEngine.evaluate(
            authoritative = auth,
            localPositionMs = 60_120L, // 120ms ahead (within 350ms deadzone)
            localIsPlaying = true,
            localDurationMs = 1_400_000L,
            nowMs = 5_000L
        )
        assertEquals(SyncHealthStatus.IN_SYNC, plan.status)
        assertNull(plan.seekToMs)
        assertEquals(1.0f, plan.targetSpeed, 0.001f)
        assertTrue(plan.shouldPlay)
    }

    @Test
    fun moderateDrift_appliesSmoothPlaybackRateNudgeWithoutSeeking() {
        val auth = AuthoritativePlaybackState(
            playing = true,
            positionMs = 100_000L,
            playbackSpeed = 1.0,
            syncVersion = 3L,
            serverUpdatedAtMs = 10_000L,
            lastSyncedByUid = "host_1"
        )
        // Viewer is 900ms behind -> gently speed up (1.03x..1.06x) without seeking
        val behindPlan = WatchPartySyncEngine.evaluate(
            authoritative = auth,
            localPositionMs = 99_100L,
            localIsPlaying = true,
            localDurationMs = 1_400_000L,
            nowMs = 10_000L
        )
        assertEquals(SyncHealthStatus.CATCHING_UP, behindPlan.status)
        assertNull(behindPlan.seekToMs)
        assertTrue(behindPlan.targetSpeed in 1.02f..1.07f)

        // Viewer is 900ms ahead -> gently slow down (0.94x..0.97x) without seeking
        val aheadPlan = WatchPartySyncEngine.evaluate(
            authoritative = auth,
            localPositionMs = 100_900L,
            localIsPlaying = true,
            localDurationMs = 1_400_000L,
            nowMs = 10_000L
        )
        assertEquals(SyncHealthStatus.CATCHING_UP, aheadPlan.status)
        assertNull(aheadPlan.seekToMs)
        assertTrue(aheadPlan.targetSpeed in 0.93f..0.98f)
    }

    @Test
    fun largeDriftOrMidSessionJoin_triggersDirectSeekToAuthoritativeTimestamp() {
        val auth = AuthoritativePlaybackState(
            playing = true,
            positionMs = 300_000L,
            playbackSpeed = 1.0,
            syncVersion = 9L,
            serverUpdatedAtMs = 20_000L,
            lastSyncedByUid = "host_1"
        )
        // Mid-session joiner starts at 0ms -> must hard seek to latency-compensated 301_000ms
        val joinPlan = WatchPartySyncEngine.evaluate(
            authoritative = auth,
            localPositionMs = 0L,
            localIsPlaying = false,
            localDurationMs = 1_400_000L,
            nowMs = 21_000L,
            forceHardSync = true
        )
        assertEquals(SyncHealthStatus.SEEKING, joinPlan.status)
        assertEquals(301_000L, joinPlan.seekToMs)
        assertEquals(1.0f, joinPlan.targetSpeed, 0.001f)
        assertTrue(joinPlan.shouldPlay)
    }

    @Test
    fun shouldPublishLocalChange_debouncesRapidMicroUpdatesButAllowsPlayPauseImmediately() {
        assertTrue(
            WatchPartySyncEngine.shouldPublishLocalChange(
                lastPublishedMs = 1_000L,
                nowMs = 1_050L,
                playStateChanged = true,
                speedChanged = false,
                positionDeltaMs = 0L
            )
        )
        assertFalse(
            WatchPartySyncEngine.shouldPublishLocalChange(
                lastPublishedMs = 1_000L,
                nowMs = 1_150L,
                playStateChanged = false,
                speedChanged = false,
                positionDeltaMs = 2_000L
            )
        )
        assertTrue(
            WatchPartySyncEngine.shouldPublishLocalChange(
                lastPublishedMs = 1_000L,
                nowMs = 1_600L,
                playStateChanged = false,
                speedChanged = false,
                positionDeltaMs = 2_000L
            )
        )
    }
}
