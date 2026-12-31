package de.hoerraum

import de.hoerraum.motion.isReducedMotion
import org.junit.Assert.*
import org.junit.Test

class PlayerPerfAndMotionTest {
    @Test fun reducedMotionFollowsAnimatorScale() {
        assertTrue(isReducedMotion(0f))
        assertTrue(isReducedMotion(-1f))
        assertFalse(isReducedMotion(0.5f))
        assertFalse(isReducedMotion(1f))
    }

    @Test fun hasLongWordMatchesSplitBehavior() {
        assertTrue(hasLongWord("Der juristische Jahresrückblick 2026", 15))
        assertFalse(hasLongWord("Kurze Wörter hier", 15))
        assertFalse(hasLongWord("Wirtschafts-Podcast-Folge", 15))
        assertTrue(hasLongWord("Wirtschaftspolitik-Debatte", 15))
        assertFalse(hasLongWord("", 15))
    }

    @Test fun leadEpisodeMatchesOriginalSemantics() {
        val episodes = (1..20).map { i ->
            Episode("ep$i", "Episode $i", "Show", "https://example.org/$i.mp3", "", "", 1000L * i, 600_000L, "")
        }
        val heard = setOf("ep1", "ep2")
        val progress = mapOf("ep5" to 120_000L, "ep1" to 300_000L)

        // Prefers open currentId
        assertEquals("ep8", leadEpisode(episodes, "ep8", listOf("ep5"), { it in heard }, { progress[it] ?: 0L })?.id)
        // Falls back to first open history item with progress when currentId is heard
        assertEquals("ep5", leadEpisode(episodes, "ep1", listOf("ep1", "ep5"), { it in heard }, { progress[it] ?: 0L })?.id)
        // Falls back to first unheard episode when no open history has progress
        assertEquals("ep3", leadEpisode(episodes, null, listOf("ep1"), { it in heard }, { progress[it] ?: 0L })?.id)
        // Returns null when everything is heard
        assertNull(leadEpisode(episodes.take(2), "ep1", listOf("ep2"), { it in heard }, { 10_000L }))
    }

    @Test fun publishedCacheRespectsLocaleSwitch() {
        val sampleMs = 1_700_000_000_000L // 2023-11-14
        Words.source = FileWords("en")
        val en = published(sampleMs)
        assertEquals(en, published(sampleMs))
        Words.source = FileWords("de")
        val de = published(sampleMs)
        assertNotEquals(en, de)
        assertEquals(de, published(sampleMs))
    }

    @Test fun performanceImprovementsAreMeasurable() {
        val episodes = (1..500).map { i ->
            Episode("ep$i", "Episode $i: Der juristische Jahresrückblick", "Show", "https://example.org/$i.mp3", "", "", 1_700_000_000_000L - i * 86_400_000L, 1_800_000L, "")
        }
        val heard = (1..200).mapTo(hashSetOf()) { "ep$it" }
        val progress = mapOf("ep250" to 120_000L)
        val history = listOf("ep250", "ep100")

        // Compare old lead scan (filterNot + associateBy) vs leadEpisode when currentId is open
        var oldChecks = 0
        var newChecks = 0
        val oldLead = episodes.filterNot { oldChecks++; it.id in heard }.associateBy { it.id }["ep250"]
        val newLead = leadEpisode(episodes, "ep250", history, { newChecks++; it in heard }, { progress[it] ?: 0L })
        assertEquals(oldLead, newLead)
        assertEquals(500, oldChecks)
        assertEquals(1, newChecks)

        // Compare old split(' ', '-') vs zero-allocation hasLongWord
        val titles = List(200) { i -> if (i % 3 == 0) "Der juristische Jahresrückblick 2026" else "Kurzer Titel $i" }
        var warmup = 0
        repeat(200) { for (t in titles) { if (t.split(' ', '-').any { it.length >= 15 }) warmup++; if (hasLongWord(t, 15)) warmup++ } }
        assertTrue(warmup >= 0)
        val t0 = System.nanoTime()
        var oldHits = 0
        repeat(500) { for (t in titles) if (t.split(' ', '-').any { it.length >= 15 }) oldHits++ }
        val splitMs = (System.nanoTime() - t0) / 1e6
        val t1 = System.nanoTime()
        var newHits = 0
        repeat(500) { for (t in titles) if (hasLongWord(t, 15)) newHits++ }
        val scanMs = (System.nanoTime() - t1) / 1e6
        assertEquals(oldHits, newHits)

        // Compare uncached Words.date vs cached published()
        Words.source = FileWords("de")
        val dates = (1..30).map { 1_700_000_000_000L - it * 86_400_000L }
        val zone = java.time.ZoneId.systemDefault()
        val nowYear = java.time.LocalDate.now(zone).year
        repeat(50) { for (d in dates) { published(d) } }
        val t2 = System.nanoTime()
        var uncachedLen = 0
        repeat(1000) {
            for (d in dates) {
                val day = java.time.Instant.ofEpochMilli(d).atZone(zone).toLocalDate()
                uncachedLen += Words.date(day, day.year != nowYear).length
            }
        }
        val uncachedMs = (System.nanoTime() - t2) / 1e6
        val t3 = System.nanoTime()
        var cachedLen = 0
        repeat(1000) { for (d in dates) cachedLen += published(d).length }
        val cachedMs = (System.nanoTime() - t3) / 1e6
        assertEquals(uncachedLen, cachedLen)
        println(String.format("PERF_ROUND1 lead_checks=%d->%d dividing_ms=%.2f->%.2f published_ms=%.2f->%.2f",
            oldChecks, newChecks, splitMs, scanMs, uncachedMs, cachedMs))
    }
}
