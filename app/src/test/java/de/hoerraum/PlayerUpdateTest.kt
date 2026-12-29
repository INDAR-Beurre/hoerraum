package de.hoerraum

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class PlayerUpdateTest {
    private val show = stations.first()
    private val page = show.page + "episode-123456789.html"
    private val episode = PublisherEpisode(page, "Title", show.name, page, show.art)

    @Test fun skipsAccumulateAndLateResultsCannotClearANewerSeek() {
        val state = PublisherSession(page, episode)
        state.durationMs = 90_000
        state.seek(10_000)
        assertNull(state.seekMs)
        state.started = true
        state.skip(30_000)
        state.skip(30_000)
        state.acknowledgeSeek(30_000)
        assertEquals(60_000L, state.seekMs)
        state.skip(120_000)
        assertEquals(90_000L, state.seekMs)
        state.skip(-120_000)
        assertEquals(0L, state.seekMs)
    }
    @Test fun earlyAndFinishedEpisodesRestart() {
        assertEquals(0L, resumePosition(4000, 90000))
        assertEquals(0L, resumePosition(83000, 90000))
        assertEquals(0L, resumePosition(80000, 0))
        assertEquals(32000L, resumePosition(32000, 90000))
    }
    @Test fun landingIsLimitedToPublisherHomeAndPodcastIndex() {
        assertTrue(isReturnLanding(FAZ_PODCASTS + "?from=login"))
        assertTrue(isReturnLanding("https://www.faz.net/"))
        assertFalse(isReturnLanding("https://invalid.example/podcasts/"))
        assertFalse(isReturnLanding(FAZ_ACCOUNT))
        assertFalse(isReturnLanding(page))
    }
    @Test fun cacheIsBoundToTheRightShow() {
        val data = Listing(123, listOf(episode))
        val bytes = ByteArrayOutputStream()
        writeListing(DataOutputStream(bytes), show, data)
        fun input() = DataInputStream(bytes.toByteArray().inputStream())
        assertEquals(data, readListing(input(), show))
        assertThrows(IllegalArgumentException::class.java) { readListing(input(), stations.last()) }
    }
    @Test fun splitHtmlMarkersAndTrailingData() {
        val html = "x".repeat(8190) + "<article>title</article></main>ignore"
        assertEquals("<article>title</article>", listingHtml(html.reader()))
    }
    @Test fun expiredAndFutureCacheTimesRefresh() {
        assertFalse(isFresh(0, 100))
        assertFalse(isFresh(100, 90))
        assertTrue(isFresh(100, 101))
        assertFalse(isFresh(100, 100 + CATALOG_TTL))
    }

    @Test fun rateChangesMustBeConfirmedByTheCurrentPlayer() {
        val state = PublisherSession(page, episode)
        state.requestRate(1.25f)
        state.requestRate(1.5f)
        state.acknowledgeRate(1.25f, true)
        assertEquals(1.5f, state.rateRequest)
        state.acknowledgeRate(1.5f, false)
        assertEquals(1f, state.rate, 0f)
        assertFalse(state.rateAvailable)
        state.requestRate(2f)
        state.acknowledgeRate(2f, true)
        assertEquals(2f, state.rate, 0f)
        state.requestRate(Float.NaN)
        assertNull(state.rateRequest)
        val login = PublisherSession(FAZ_ACCOUNT, null)
        login.requestRate(2f)
        assertNull(login.rateRequest)
    }

    @Test fun onlyUnambiguousFullEpisodesCanSupplyCaptions() {
        val source = Episode("a", "Das lange Gespräch", show.name, "", "", page, 0, 0, "",
            "https://cdn.podigee-cdn.net/episode.vtt")
        assertEquals(source, matchingTranscript(episode, listOf(source)))
        val byTitle = episode.copy(title = "Das lange Gespräch!")
        val fallback = source.copy(page = show.page)
        assertEquals(fallback, matchingTranscript(byTitle, listOf(fallback)))
        assertNull(matchingTranscript(byTitle, listOf(fallback, fallback.copy(id = "b"))))
        assertNull(matchingTranscript(byTitle, listOf(source.copy(preview = true))))
        assertNull(matchingTranscript(byTitle, listOf(source.copy(page = show.page + "other.html"))))
        assertNull(matchingTranscript(byTitle, listOf(source.copy(transcript = ""))))
        assertNull(matchingTranscript(byTitle, listOf(source.copy(show = "Andere Sendung"))))
    }

    @Test fun htmlBelongsOnlyToThePublisherReader() {
        assertTrue(acceptsResponse("faz.net", "text/html; charset=utf-8"))
        assertFalse(acceptsResponse("podigee.io", "Text/HTML; charset=UTF-8"))
        assertFalse(acceptsResponse("podigee-cdn.net", "text/html"))
        assertTrue(acceptsResponse("podigee.io", "application/rss+xml"))
        val url = "https://audio.podigee-cdn.net/file.mp3"
        assertEquals(url, url.httpsOn("podigee-cdn.net"))
        assertEquals("", "https://podigee-cdn.net.invalid/file".httpsOn("podigee-cdn.net"))
        assertEquals("", "https://podigee-cdn.net:8443/file".httpsOn("podigee-cdn.net"))
    }

    @Test fun audioRedirectsAreConfinedToTheHttpsCdn() {
        val root = "https://audio.podigee-cdn.net"
        val base = "$root/path/start"
        assertEquals("$root/path/file.mp3", enclosureDestination(base, "file.mp3"))
        val alternate = "https://adswizz.podigee-cdn.net/podcast.mp3"
        assertEquals(alternate, enclosureDestination(base, alternate))
        for (location in listOf("", "//other.example/file", "http://audio.podigee-cdn.net/file",
            "https://audio.podigee-cdn.net.invalid/file", "file:///tmp/file", "https://audio.podigee-cdn.net:81/")) {
            assertEquals("", enclosureDestination(base, location))
        }
    }
}
