package de.hoerraum

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.xml.sax.SAXException

class FeedsTest {
    private val show = stations.first()
    private val prefix = """
        <rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"
             xmlns:podcast="https://podcastindex.org/namespace/1.0">
          <channel>
            <itunes:image href="https://images.podigee-cdn.net/cover.png"/>
    """.trimIndent()

    private fun parse(items: String) =
        parseFeed(show, (prefix + items + "</channel></rss>").byteInputStream())

    @Test fun publicEpisodeUsesEnclosureAndPublishedCaptions() {
        val ep = parse("""
            <item>
                <title>Politik &amp; Kultur</title>
                <itunes:title>Duplicate title</itunes:title>
                <guid isPermaLink="false">unique</guid>
                <description><![CDATA[<p>Nachrichten für <b>alle</b> &amp; mehr</p>]]></description>
                <pubDate>Sat, 26 Dec 2026 15:00:00 +0000</pubDate>
                <link>https://example.podigee.io/public-item</link>
                <enclosure url="https://audio.podigee-cdn.net/42.mp3?source=feed" type="audio/mpeg"/>
                <itunes:duration>1840</itunes:duration>
                <podcast:transcript type="application/json" url="https://main.podigee-cdn.net/a.json"/>
                <podcast:transcript type="text/vtt" url="https://main.podigee-cdn.net/a.vtt"/>
            </item>
        """).single()
        assertEquals("Politik & Kultur", ep.title)
        assertEquals("Nachrichten für alle & mehr", ep.description)
        assertEquals("https://images.podigee-cdn.net/cover.png", ep.art)
        assertEquals("https://main.podigee-cdn.net/a.vtt", ep.transcript)
        assertEquals("https://audio.podigee-cdn.net/42.mp3?source=feed", ep.audio)
        assertEquals(1_840_000L, ep.duration)
        assertEquals(Instant.parse("2026-12-26T15:00:00Z").toEpochMilli(), ep.date)
        assertEquals(show.page, ep.page)
        assertFalse(ep.preview)
    }

    @Test fun doesNotInventPublicAudioAndOnlyHandsOffToFaz() {
        val ep = parse("""
            <item><title>Nur für Abonnenten</title>
                <link>https://www.faz.net/podcasts/episode.html</link>
            </item>
        """).single()
        assertTrue(ep.audio.isEmpty())
        assertEquals("https://www.faz.net/podcasts/episode.html", ep.page)
        for (link in listOf(
            "https://www.faz.net.example.org/", "http://www.faz.net/", "https://www.faz.net@outside.example/",
            "https://outside.example@www.faz.net/", "javascript:alert(1)", "https://www.faz.net:8080/a"
        )) {
            val item = parse("""
                <item><title>External site</title><link>$link</link>
                    <enclosure url="https://audio.podigee-cdn.net.fake.example/p.mp3" type="audio/mp3"/>
                    <podcast:transcript url="file:///not-allowed" type="text/vtt"/>
                </item>
            """).single()
            assertEquals(show.page, item.page)
            assertTrue(item.audio.isEmpty())
            assertTrue(item.transcript.isEmpty())
        }
    }

    @Test fun flagsExplicitPreviewsButNotShortNewsWithPromotion() {
        val episodes = parse("""
            <item><title>Hörprobe – Geschichte</title><itunes:duration>05:30</itunes:duration></item>
            <item><title>Willkommen</title><itunes:episodeType>trailer</itunes:episodeType></item>
            <item><title>Nachrichten</title><description>Hören Sie mit FAZ+ unsere exklusiven Folgen.</description>
                <itunes:duration>63</itunes:duration></item>
        """)
        assertTrue(episodes[0].preview)
        assertTrue(episodes[1].preview)
        assertEquals(330_000L, episodes[0].duration)
        assertFalse(episodes[2].preview)
    }

    @Test fun firstThirtyDistinctItemsAreEnoughEvenForAnUnfinishedStream() {
        val items = (0..30).joinToString("") { "<item><title>Show $it</title><guid>$it</guid></item>" }
        val text = prefix + "<item><guid>1</guid><title>First title</title></item>" + items
        val parsed = parseFeed(show, text.byteInputStream())
        assertEquals(30, parsed.size)
        assertEquals(30, parsed.distinctBy { it.id }.size)
        assertEquals("First title", parsed[0].title)
        assertEquals("Show 29", parsed.last().title)
        assertEquals(parsed.first().id, parse("<item><title>Updated</title><guid>1</guid></item>").single().id)
    }

    @Test fun invalidDatesDoNotHideOtherEpisodes() {
        val episodes = parse("""
            <item><title>Unknown</title><pubDate>bad</pubDate><itunes:duration>NaN</itunes:duration></item>
            <item><title>First</title><pubDate>Thu, 4 Jun 2026 15:00:00 +0200</pubDate>
                <itunes:duration>1:03:05</itunes:duration></item>
            <item><description>Missing title</description></item>
        """)
        assertEquals(2, episodes.size)
        assertEquals("First", episodes[0].title)
        assertEquals(3_785_000L, episodes[0].duration)
        assertEquals(0L, episodes[1].duration)
        assertEquals(0L, episodes[1].date)
    }

    @Test(expected = SAXException::class)
    fun rejectsExternalEntities() {
        val xml = """<!DOCTYPE rss [<!ENTITY x SYSTEM "file:///nonexistent">]>
            <rss><channel><item><title>&x;</title></item></channel></rss>"""
        parseFeed(show, xml.byteInputStream())
    }

    @Test fun handlesNumberedMultilineCuesAndSkipsInvalidTimes() {
        val cues = parseCaptions("""
            WEBVTT

            1
            00:00:03.740 --> 00:00:09.050 align:start
            Speaker 1: <b>Das ist</b>
            ein Test &amp; mehr.

            00:00:18.000 --> 00:00:10.000
            Invalid

            09.370 --> 00:26.830
            Zweiter Satz.
        """.trimIndent().replace("\n", "\r\n"))
        assertEquals(listOf(
            Caption(3740, 9050, "Speaker 1: Das ist ein Test & mehr."),
            Caption(9370, 26830, "Zweiter Satz."),
        ), cues)
    }

    @Test fun catalogueHasNoDuplicateFeedsOrNames() {
        assertEquals(stations.size, stations.distinctBy { it.name }.size)
        assertEquals(stations.size, stations.distinctBy { it.feed }.size)
        assertTrue(stations.all { it.page.startsWith("https://www.faz.net/podcasts/") })
    }
}
