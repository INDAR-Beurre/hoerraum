package de.hoerraum

import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Test

class RssTest {
    private val source = Show("", "https://feeds.example.org/rss", "")
    private fun podcast(items: String, channel: String = "<title>Talk &amp; News</title>") =
        parsePodcast(source, """<rss xmlns:itunes="urn:itunes"><channel>$channel$items</channel></rss>""".byteInputStream(),
            "https://cdn.example.org/directory/feed.xml")

    @Test fun readsPodcastArtDurationAndRelativeAudioWithStableGuid() {
        fun entry(path: String) = """<item><guid>one</guid><title>Start</title>
            <itunes:duration>1:32</itunes:duration><enclosure url="$path" type="audio/mpeg"/>
            <link>https://www.faz.net/podcasts/other/</link></item>"""
        val result = podcast("""<itunes:image href="/cover.jpg"/>""" + entry("a.mp3") + entry("b.mp3"))
        val ep = result.episodes.single()
        assertTrue(result.show.custom)
        assertEquals("Talk & News", result.show.name)
        assertEquals("https://cdn.example.org/cover.jpg", result.show.art)
        assertEquals(result.show.art, ep.art)
        assertEquals("https://cdn.example.org/directory/a.mp3", ep.audio)
        assertEquals("", ep.page)
        assertEquals(92000L, ep.duration)
        assertEquals(ep.id, podcast(entry("b.mp3")).episodes.single().id)
    }

    @Test fun ignoresNonAudioAndUnsafeEnclosures() {
        val result = podcast("""
            <item><title>No audio</title></item>
            <item><title>Private</title><enclosure type="audio/mpeg" url="https://localhost/file"/></item>
            <item><title>Bad</title><enclosure type="audio/mpeg" url="file:///secret"/></item>
            <item><title>Other</title><enclosure type="video/mp4" url="https://media.example.org/1.mp4"/></item>
            <item><title>Good</title><enclosure url="https://example.org/1.m4a?download=1"/></item>
        """, "<image><title>Artwork</title><url>cover.png</url></image><title>Feed</title>")
        assertEquals("Feed", result.show.name)
        assertEquals("https://cdn.example.org/directory/cover.png", result.show.art)
        assertEquals("Good", result.episodes.single().title)
    }

    @Test fun invalidAndEmptyFeedsAreNotSubscriptions() {
        assertThrows(IllegalArgumentException::class.java) { podcast("") }
        assertThrows(IllegalArgumentException::class.java) { podcast("<item><title>X</title></item>") }
        assertThrows(org.xml.sax.SAXException::class.java) {
            parsePodcast(source, "<html><title>Error</title></html>".byteInputStream())
        }
    }

    @Test fun rejectsLocalOrCleartextSourcesAndKeepsQuery() {
        assertEquals("https://example.org/feed?q=1", rssUrl("https://EXAMPLE.ORG:443/feed?q=1#top"))
        for (url in listOf("http://example.org/a", "https://user@example.org/", "file:/audio",
            "https://example.org:9000/rss", "https://127.0.0.1/rss", "https://printer.local/")) {
            assertEquals("", rssUrl(url))
        }
        for (ip in listOf("0.0.0.0", "192.168.0.1", "127.0.0.1", "100.64.0.1", "10.0.0.1",
            "169.254.169.254", "::1", "fc00::1", "fe80::1")) assertFalse(isPublicAddress(InetAddress.getByName(ip)))
        assertTrue(isPublicAddress(InetAddress.getByName("1.1.1.1")))
    }

    @Test fun identicalTitlesAreKeptSeparate() {
        val names = listOf("News", "News · RSS")
        assertEquals("News · RSS 2", uniqueShowName("News", names))
        assertNotEquals(OWN_RECORDINGS, uniqueShowName(OWN_RECORDINGS, names))
        assertNotEquals("*", uniqueShowName("*", names))
    }

    @Test fun capsImportsAndKeepsDifferentFeedsWithTheSameGuidSeparate() {
        val items = (1..35).joinToString("") {
            """<item><guid>$it</guid><title>Episode $it</title><enclosure url="audio.mp3"/></item>"""
        }
        val first = podcast(items).episodes
        assertEquals(30, first.size)
        val other = parsePodcast(source.copy(feed = "https://other.example.org/feed"),
            "<rss><channel><title>Other</title>$items</channel></rss>".byteInputStream())
        assertNotEquals(first.first().id, other.episodes.first().id)
    }
}
