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
}
