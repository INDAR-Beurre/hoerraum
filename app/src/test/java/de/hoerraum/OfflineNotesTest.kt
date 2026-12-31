package de.hoerraum

import org.junit.Assert.*
import org.junit.Test

class OfflineNotesTest {
    @get:org.junit.Rule val german = SpeaksGerman()

    private val feed = Show("Meine Sendung", "https://example.podigee.io/feed/mp3?token=sample", "")
    private val original = Episode("a", "Ein ausführliches Gespräch", feed.name,
        "https://audio.podigee-cdn.net/1.mp3", "", "", 0, 0, "Text der alten Version")

    @Test fun tokenFeedKeepsItsOwnMediaUrlAndRichNotes() {
        val notes = """<p>Text</p><p><a href="https://example.org/a">Link</a></p>"""
        val xml = """<rss xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel>
          <item><title>Folge</title><description>Kurztext</description>
          <content:encoded><![CDATA[$notes]]></content:encoded>
          <enclosure type="audio/mpeg" url="https://audio.example.org/a.mp3?sig=example&amp;n=1"/></item>
          </channel></rss>"""
        val ep = parsePodcast(feed, xml.byteInputStream()).episodes.single()
        assertEquals("Kurztext", ep.description)
        assertEquals(notes, ep.showNotes)
        assertEquals("https://audio.example.org/a.mp3?sig=example&n=1", ep.audio)
        assertTrue(ep.downloadable)
        assertFalse(ep.id.contains("sample"))
        assertTrue(ep.page.isEmpty())
    }

    @Test fun fallbackAndLegacyCacheHaveNotes() {
        assertEquals(original.description, original.showNotes)
        val xml = """<rss xmlns:itunes="urn:itunes"><channel><item><title>Heute</title>
            <itunes:summary>00:00 Start
01:20 Interview</itunes:summary>
            <enclosure type="audio/mpeg" url="/1.mp3"/></item></channel></rss>"""
        val ep = parsePodcast(feed, xml.byteInputStream()).episodes.single()
        assertEquals("00:00 Start\n01:20 Interview", ep.showNotes)
        assertFalse(ep.audio.contains("token="))
    }

    @Test fun chaptersStayWithinBoundsAndIgnoreOrdinaryProse() {
        val text = "00:00 Start\n• 01:23 Interview\n[1:00:02] Fragen\n(66:00) Ende\n12:60 falsch\nUm 20:15 Uhr"
        val times = chapterTimes(text, 3_960_000)
        assertEquals(listOf(0L, 83_000L, 3_602_000L), times.map { it.second })
        assertEquals(listOf("00:00", "01:23", "1:00:02"), times.map { text.substring(it.first) })
        assertEquals(4, chapterTimes(text, 0).size)
    }

    @Test fun parseChaptersExtractsTitlesFromPlainAndHtmlNotes() {
        val html = "<p>Intro text</p><p>00:00 – Begrüßung &amp; Überblick<br>05:30: Hauptthema</p><ul><li>[12:15] Fazit</li><li>99:00 Out of range</li></ul>"
        val chapters = parseChapters(html, 1_800_000L)
        assertEquals(
            listOf(
                Chapter(0L, "Begrüßung & Überblick"),
                Chapter(330_000L, "Hauptthema"),
                Chapter(735_000L, "Fazit"),
            ),
            chapters,
        )
        assertEquals("Begrüßung & Überblick", currentChapter(chapters, 0L)?.title)
        assertEquals("Begrüßung & Überblick", currentChapter(chapters, 329_999L)?.title)
        assertEquals("Hauptthema", currentChapter(chapters, 330_000L)?.title)
        assertEquals("Fazit", currentChapter(chapters, 1_000_000L)?.title)
        assertNull(currentChapter(listOf(Chapter(60_000L, "Later")), 10_000L))
    }

    @Test fun timelineTicksCombineChaptersAndMarksWithinBounds() {
        val chapters = listOf(Chapter(0L, "Start"), Chapter(300_000L, "Mid"), Chapter(600_000L, "End"))
        val ticks = timelineTicks(chapters, listOf(150_000L, 300_000L, 1_000_000L), 1_000_000L)
        assertEquals(listOf(0.3f, 0.6f, 0.15f), ticks)
        assertTrue(timelineTicks(chapters, emptyList(), 0L).isEmpty())
    }

    @Test fun batchSkipsDuplicatesLocalWebOnlyAndPending() {
        val items = listOf(original, original, original.copy(id = "saved"), original.copy(id = "working"),
            original.copy(id = "local", audio = "content://audio"), original.copy(id = "web", audio = ""))
        assertEquals(listOf(original), pendingEpisodes(items, setOf("saved"), setOf("working")))
        assertEquals("Wartet auf Download", downloadLabel(WAITING))
        assertEquals("Wird geladen", downloadLabel(UNKNOWN_LENGTH))
    }

    @Test fun webPagesAndPlaylistsAreNotAudioFiles() {
        for (mime in listOf("audio/mpeg", "audio/mp4", "audio/ogg", "application/octet-stream"))
            assertTrue(isAudioResponse(mime))
        for (mime in listOf("text/html", "application/json", "audio/x-mpegurl", "application/vnd.apple.mpegurl"))
            assertFalse(isAudioResponse(mime))
    }

    @Test fun publicEditionIsUnambiguousAndNeverUsesPersonalFeedsOrTrailers() {
        val page = FAZ_PODCASTS + "meine-sendung/folge.html"
        val plus = PublisherEpisode(page, original.title, feed.name, page)
        val rss = original.copy(page = FAZ_PODCASTS + "meine-sendung/")
        assertEquals(rss, matchingFeedEpisode(plus, listOf(rss)))
        assertNull(matchingFeedEpisode(plus, listOf(original)))
        assertNull(matchingFeedEpisode(plus, listOf(rss.copy(preview = true))))
        assertNull(matchingFeedEpisode(plus, listOf(rss, rss.copy(id = "b"))))
        assertNull(matchingFeedEpisode(plus, listOf(rss.copy(page = FAZ_PODCASTS + "other.html"))))
    }
}
