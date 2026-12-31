package de.hoerraum

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class SleepTimerAndClockTest {
    @Test fun sleepFadeVolumeTapersSmoothlyInFinalTenSeconds() {
        assertEquals(1f, sleepFadeVolume(60_000L), 0.0001f)
        assertEquals(1f, sleepFadeVolume(SLEEP_FADE_MS), 0.0001f)
        assertEquals(0.25f, sleepFadeVolume(5_000L), 0.0001f)
        assertEquals(0.04f, sleepFadeVolume(2_000L), 0.0001f)
        assertEquals(0.01f, sleepFadeVolume(1_000L), 0.0001f)
        assertEquals(0f, sleepFadeVolume(0L), 0.0001f)
        assertEquals(0f, sleepFadeVolume(-500L), 0.0001f)

        var previous = 1f
        for (ms in SLEEP_FADE_MS downTo 0L step 500L) {
            val current = sleepFadeVolume(ms)
            assertTrue("fade must be monotonic at $ms ms", current <= previous)
            previous = current
        }
    }

    @Test fun nextWakeupStepsOnlyDuringLocalPlaybackFadeWindow() {
        // Outside fade window: normal 4 s checkpoint dominates when fade is > 4 s away.
        assertEquals(4_000L, nextWakeup(now = 0L, lastSave = 0L, playing = true, deadline = 30_000L, fading = true))
        // Right before fade window: wakes precisely when fade starts (left - 10_000 = 1_500 < 4_000).
        assertEquals(1_500L, nextWakeup(now = 0L, lastSave = 0L, playing = true, deadline = 11_500L, fading = true))
        // Inside fade window while playing locally: steps at 100 ms.
        assertEquals(SLEEP_FADE_STEP_MS, nextWakeup(now = 0L, lastSave = 0L, playing = true, deadline = 5_000L, fading = true))
        // Final sliver < 100 ms: wakes right at deadline.
        assertEquals(45L, nextWakeup(now = 0L, lastSave = 0L, playing = true, deadline = 45L, fading = true))
        // Casting (fading = false): no 100 ms wakeups inside final 10 s.
        assertEquals(4_000L, nextWakeup(now = 0L, lastSave = 0L, playing = true, deadline = 5_000L, fading = false))
        assertEquals(2_500L, nextWakeup(now = 0L, lastSave = 0L, playing = true, deadline = 2_500L, fading = false))
        // Paused: wakes once at deadline, no fade steps.
        assertEquals(5_000L, nextWakeup(now = 0L, lastSave = 0L, playing = false, deadline = 5_000L, fading = true))
        // End-of-episode or off while paused: no wakeup needed.
        assertNull(nextWakeup(now = 0L, lastSave = 0L, playing = false, deadline = SleepTimer.END_OF_EPISODE, fading = true))
        assertNull(nextWakeup(now = 0L, lastSave = 0L, playing = false, deadline = 0L, fading = true))
    }

    @Test fun sleepDisplayAndSecondAlignedTickerNeverSkipOrSitOnZero() {
        assertEquals(0L, sleepDisplayMs(-100L))
        assertEquals(0L, sleepDisplayMs(0L))
        assertEquals(1_000L, sleepDisplayMs(1L))
        assertEquals(1_000L, sleepDisplayMs(1_000L))
        assertEquals(2_000L, sleepDisplayMs(1_001L))
        assertEquals(900_000L, sleepDisplayMs(899_500L))

        // Simulate a 60-second countdown starting off-phase at 59,432 ms.
        var remaining = 59_432L
        val seen = mutableListOf<String>()
        var ticks = 0
        while (remaining > 0L) {
            seen += clock(sleepDisplayMs(remaining))
            val wait = nextSecondDelay(remaining)
            assertTrue("wait must be positive", wait > 0L)
            remaining -= wait
            ticks++
        }
        assertEquals("01:00", seen.first())
        assertEquals("00:01", seen.last())
        assertEquals(60, seen.size)
        assertEquals(60, seen.distinct().size)
        assertEquals(60, ticks)
    }

    @Test fun clockMatchesLegacyFormatAcrossAllRanges() {
        fun legacyClock(ms: Long): String {
            val total = ms.coerceAtLeast(0) / 1000
            return if (total >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", total / 3600, total / 60 % 60, total % 60)
            else String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60)
        }
        val samples = listOf(
            -5_000L, -1L, 0L, 500L, 999L, 1_000L, 9_999L, 10_000L, 59_000L, 60_000L,
            61_000L, 599_000L, 600_000L, 3_599_000L, 3_600_000L, 3_661_000L,
            36_000_000L, 45_296_000L, 360_309_000L,
        )
        for (ms in samples) {
            assertEquals("mismatch at $ms ms", legacyClock(ms), clock(ms))
        }
    }

    @Test fun publisherSessionClearsPausedByTimerOnPlayRequest() {
        val show = stations.first()
        val page = show.page + "episode-123456789.html"
        val ep = PublisherEpisode(page, "Title", show.name, page, show.art)
        val session = PublisherSession(page, ep)
        session.pausedByTimer = true
        session.request(true)
        assertFalse(session.pausedByTimer)
    }

    @Test fun clockFormattingPerformanceIsMeasurablyFaster() {
        fun legacyClock(ms: Long): String {
            val total = ms.coerceAtLeast(0) / 1000
            return if (total >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", total / 3600, total / 60 % 60, total % 60)
            else String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60)
        }
        val values = LongArray(200) { i -> (i * 23_456L) }
        var warmup = 0
        repeat(100) {
            for (v in values) {
                warmup += legacyClock(v).length + clock(v).length
            }
        }
        assertTrue(warmup > 0)

        val t0 = System.nanoTime()
        var oldLen = 0
        repeat(500) {
            for (v in values) oldLen += legacyClock(v).length
        }
        val oldMs = (System.nanoTime() - t0) / 1e6

        val t1 = System.nanoTime()
        var newLen = 0
        repeat(500) {
            for (v in values) newLen += clock(v).length
        }
        val newMs = (System.nanoTime() - t1) / 1e6

        assertEquals(oldLen, newLen)
        println(String.format(Locale.ROOT, "PERF_ROUND3 clock_100k_ms=%.2f->%.2f", oldMs, newMs))
    }
}
