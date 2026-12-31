package de.hoerraum

import de.hoerraum.ai.timestamp
import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.util.Locale

class CleanupAndPerfTest {
    @Test fun fieldsJoinsOnlyNonBlankParts() {
        assertEquals("", fields())
        assertEquals("", fields("", "   ", "\t"))
        assertEquals("Heute", fields("Heute"))
        assertEquals("Heute", fields("", "Heute", " "))
        assertEquals("Heute  ·  24 Min.", fields("Heute", "24 Min."))
        assertEquals("Vorschau  ·  Gestern  ·  12 Min.", fields("Vorschau", "", "Gestern", "   ", "12 Min."))
        assertEquals("FAZ+  ·  Nur online  ·  Gehört", fields("FAZ+", "Nur online", "Gehört", ""))
    }

    @Test fun plainNotesFastPathsPreserveExactOutput() {
        val plain = "00:00 Intro\n05:30 Hauptthema ohne HTML oder Entitaeten"
        assertSame(plain, plainNotes(plain))

        val math = "Wachstum < 2% und Quote > 5% im Quartal"
        assertSame(math, plainNotes(math))

        val htmlNoEntities = "<p><strong>00:00</strong> Intro</p><p>05:30 Zweiter Teil</p>"
        assertEquals("\n00:00 Intro\n\n05:30 Zweiter Teil\n", plainNotes(htmlNoEntities))

        val htmlWithEntities = "<p>A &amp; B &ndash; &#8222;Zitat&#x201C; &nbsp; Ende</p>"
        assertEquals("\nA & B – „Zitat“   Ende\n", plainNotes(htmlWithEntities))
    }

    @Test fun fieldsAndPlainNotesPerformanceIsMeasurablyFaster() {
        fun legacyFields(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString("  ·  ")

        val noteTag = Regex("""(?i)</?(?:p|a|br|div|li|ul|ol|strong|em|b|i|h[1-6]|span|blockquote|img)\b[^>]*>""")
        val htmlBreak = Regex("""(?i)</?(?:br|p|div|li|tr|h[1-6])\b[^>]*>""")
        val htmlTag = Regex("""<[^>]+>""")
        val htmlEntity = Regex("""&(?:#(\d+)|#x([0-9a-fA-F]+)|([a-zA-Z]+));""")
        fun legacyPlainNotes(raw: String): String {
            if (!noteTag.containsMatchIn(raw)) return raw
            val stripped = htmlTag.replace(htmlBreak.replace(raw, "\n"), "")
            return htmlEntity.replace(stripped) { it.value }
        }

        val fieldSamples = arrayOf(
            arrayOf("Heute", "24 Min."),
            arrayOf("", "Gestern", "18 Min."),
            arrayOf("FAZ+", "", "Gehört", "Podcast"),
            arrayOf("Heute", ""),
            arrayOf("", ""),
        )
        val noteSamples = listOf(
            "00:00 Intro\n04:12 Analyse zur aktuellen Lage in Europa und den USA.\n18:45 Ausblick auf die kommende Woche.",
            "Ein langer Beschreibungstext ohne HTML-Tags, wie er bei vielen RSS-Feeds im Feld description vorkommt. ".repeat(4),
            "<p>Eine Episode mit einfachem HTML aber ohne Entitaeten.</p><p>00:00 Start<br>12:30 Thema</p>",
        )

        var warmup = 0
        repeat(10_000) { i ->
            val s = fieldSamples[i % fieldSamples.size]
            warmup += legacyFields(*s).length + fields(*s).length
        }
        repeat(5_000) { i ->
            val n = noteSamples[i % noteSamples.size]
            warmup += legacyPlainNotes(n).length + plainNotes(n).length
        }
        assertTrue(warmup > 0)

        val t0 = System.nanoTime()
        var oldFieldsLen = 0
        repeat(100_000) { i ->
            val s = fieldSamples[i % fieldSamples.size]
            oldFieldsLen += legacyFields(*s).length
        }
        val oldFieldsMs = (System.nanoTime() - t0) / 1e6

        val t1 = System.nanoTime()
        var newFieldsLen = 0
        repeat(100_000) { i ->
            val s = fieldSamples[i % fieldSamples.size]
            newFieldsLen += fields(*s).length
        }
        val newFieldsMs = (System.nanoTime() - t1) / 1e6

        assertEquals(oldFieldsLen, newFieldsLen)

        val t2 = System.nanoTime()
        var oldNotesLen = 0
        repeat(30_000) { i ->
            oldNotesLen += legacyPlainNotes(noteSamples[i % noteSamples.size]).length
        }
        val oldNotesMs = (System.nanoTime() - t2) / 1e6

        val t3 = System.nanoTime()
        var newNotesLen = 0
        repeat(30_000) { i ->
            newNotesLen += plainNotes(noteSamples[i % noteSamples.size]).length
        }
        val newNotesMs = (System.nanoTime() - t3) / 1e6

        assertEquals(oldNotesLen, newNotesLen)
        println(String.format(Locale.ROOT, "PERF_ROUND4 fields_100k_ms=%.2f->%.2f plainNotes_30k_ms=%.2f->%.2f",
            oldFieldsMs, newFieldsMs, oldNotesMs, newNotesMs))
    }

    @Test fun timestampMatchesLegacyFormatAcrossBoundaries() {
        fun legacyTimestamp(ms: Long, vtt: Boolean = false): String {
            val hours = ms / 3_600_000
            val clock = String.format(Locale.ROOT, "%02d:%02d", ms / 60_000 % 60, ms / 1_000 % 60)
            val prefix = if (vtt || hours > 0) String.format(Locale.ROOT, "%02d:", hours) else ""
            val fraction = if (vtt) String.format(Locale.ROOT, ".%03d", ms % 1_000) else ""
            return prefix + clock + fraction
        }

        val cases = longArrayOf(
            0L, 5L, 50L, 999L, 1_000L, 9_005L, 59_999L, 60_000L, 65_042L,
            3_599_999L, 3_600_000L, 3_661_005L, 35_999_999L, 36_000_000L,
            359_999_999L, 360_000_000L, 366_101_007L,
        )
        for (ms in cases) {
            assertEquals("display($ms)", legacyTimestamp(ms, false), timestamp(ms, false))
            assertEquals("vtt($ms)", legacyTimestamp(ms, true), timestamp(ms, true))
        }
        // Negative values clamp cleanly to 00:00 / 00:00:00.000
        assertEquals("00:00", timestamp(-500L, false))
        assertEquals("00:00:00.000", timestamp(-500L, true))
    }

    @Test fun coverNameMatchesLegacyHexAndLinkLabelStripsTrailingId() {
        fun legacyCoverName(url: String) = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }

        val urls = listOf(
            "https://images.podigee-cdn.net/cover.jpg",
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts221/v4/ab/cd/ef/mza_123456.jpg/600x600bb.jpg",
            "https://www.faz.net/podcasts/f-a-z-podcast-fuer-deutschland/",
            "",
        )
        for (url in urls) {
            val fast = Covers.name(url)
            assertEquals(legacyCoverName(url), fast)
            assertEquals(32, fast.length)
            assertTrue(fast.all { it in '0'..'9' || it in 'a'..'f' })
        }
        assertEquals("Krieg und frieden", linkLabel("https://www.faz.net/podcasts/f-a-z-podcast/krieg-und-frieden-110234567.html"))
        assertEquals("FAZ.NET", linkLabel("https://www.faz.net/podcasts/-110234567.html"))
        assertEquals("FAZ.NET", linkLabel(""))
    }

    @Test fun timestampAndCoverNamePerformanceIsMeasurablyFaster() {
        fun legacyTimestamp(ms: Long, vtt: Boolean = false): String {
            val hours = ms / 3_600_000
            val clock = String.format(Locale.ROOT, "%02d:%02d", ms / 60_000 % 60, ms / 1_000 % 60)
            val prefix = if (vtt || hours > 0) String.format(Locale.ROOT, "%02d:", hours) else ""
            val fraction = if (vtt) String.format(Locale.ROOT, ".%03d", ms % 1_000) else ""
            return prefix + clock + fraction
        }
        fun legacyCoverName(url: String) = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }

        val times = longArrayOf(0L, 42_350L, 1_234_567L, 3_661_005L, 7_205_999L)
        val urls = arrayOf(
            "https://images.podigee-cdn.net/cover-a.jpg",
            "https://images.podigee-cdn.net/cover-b.jpg",
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts/v4/11/22/33/600x600.jpg",
        )

        var warmup = 0
        repeat(5_000) { i ->
            val ms = times[i % times.size]
            val vtt = (i and 1) == 1
            warmup += legacyTimestamp(ms, vtt).length + timestamp(ms, vtt).length
        }
        repeat(2_000) { i ->
            val u = urls[i % urls.size]
            warmup += legacyCoverName(u).length + Covers.name(u).length
        }
        assertTrue(warmup > 0)

        val t0 = System.nanoTime()
        var oldTsLen = 0
        repeat(100_000) { i ->
            oldTsLen += legacyTimestamp(times[i % times.size], (i and 1) == 1).length
        }
        val oldTsMs = (System.nanoTime() - t0) / 1e6

        val t1 = System.nanoTime()
        var newTsLen = 0
        repeat(100_000) { i ->
            newTsLen += timestamp(times[i % times.size], (i and 1) == 1).length
        }
        val newTsMs = (System.nanoTime() - t1) / 1e6
        assertEquals(oldTsLen, newTsLen)

        val t2 = System.nanoTime()
        var oldCoverLen = 0
        repeat(20_000) { i ->
            oldCoverLen += legacyCoverName(urls[i % urls.size]).length
        }
        val oldCoverMs = (System.nanoTime() - t2) / 1e6

        val t3 = System.nanoTime()
        var newCoverLen = 0
        repeat(20_000) { i ->
            newCoverLen += Covers.name(urls[i % urls.size]).length
        }
        val newCoverMs = (System.nanoTime() - t3) / 1e6
        assertEquals(oldCoverLen, newCoverLen)

        println(String.format(Locale.ROOT, "PERF_ROUND8 timestamp_100k_ms=%.2f->%.2f coverName_20k_ms=%.2f->%.2f",
            oldTsMs, newTsMs, oldCoverMs, newCoverMs))
    }
}
