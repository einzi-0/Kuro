package com.example.media

import com.example.data.model.NtpSyncMetrics
import kotlin.math.abs
import kotlin.math.ceil

/**
 * NTP-style Cristian's / Marzullo-filtered clock offset estimator for sub-50ms Watch Party sync.
 *
 * Each sample measures local transmit time `t0Ms`, Firestore server-echoed timestamp `serverMs`,
 * and local receive time `t3Ms`. High-latency outliers are discarded by keeping only the lowest-RTT
 * subset before taking the median offset.
 */
object NtpClockCalibrator {

    data class ClockSample(
        val t0LocalMs: Long,
        val serverMs: Long,
        val t3LocalMs: Long
    ) {
        val rttMs: Long get() = (t3LocalMs - t0LocalMs).coerceAtLeast(0L)
        val estimatedOffsetMs: Long get() = serverMs - (t0LocalMs + rttMs / 2L)
    }

    fun estimate(samples: List<ClockSample>, nowMs: Long = System.currentTimeMillis()): NtpSyncMetrics {
        if (samples.isEmpty()) return NtpSyncMetrics()

        // Sort by lowest RTT (best network symmetry) and keep lowest 60% (at least 1)
        val sortedByRtt = samples.sortedBy { it.rttMs }
        val keepCount = ceil(sortedByRtt.size * 0.6).toInt().coerceAtLeast(1)
        val best = sortedByRtt.take(keepCount)

        val offsets = best.map { it.estimatedOffsetMs }.sorted()
        val rtts = best.map { it.rttMs }.sorted()
        val medianOffset = offsets[offsets.size / 2]
        val medianRtt = rtts[rtts.size / 2]
        val jitter = if (offsets.size >= 2) {
            offsets.map { abs(it - medianOffset) }.average().toLong()
        } else {
            0L
        }

        return NtpSyncMetrics(
            calibrated = true,
            offsetMs = medianOffset,
            rttMs = medianRtt,
            jitterMs = jitter,
            sampleCount = samples.size,
            lastCalibratedMs = nowMs
        )
    }
}
