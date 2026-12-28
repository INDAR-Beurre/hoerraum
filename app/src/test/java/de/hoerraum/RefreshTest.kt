package de.hoerraum

import org.junit.Assert.*
import org.junit.Test

class RefreshTest {
    private val artist = "Frankfurter Allgemeine Zeitung"
    private val feed = "https://new-series.podigee.io/feed/mp3"
    private val page = FAZ_PODCASTS + "new-series/"
    private val fresh = Show("Neue Serie", feed, FAZ_PODCASTS)
    private val directory = Show("Neue Serie", "", page)

    @Test fun recognizesNavigationButRejectsArticlesDuplicatesAndOtherSites() {
        fun anchor(url: String) = """<a data-selector="department-nav-item" href="$url" title="Neue Serie"><!-- -->Serie</a>"""
        val html = anchor(page) + anchor("/podcasts/new-series/") + anchor(page + "test.html") +
            anchor("https://elsewhere.example/podcasts/bad/") + anchor(FAZ_PODCASTS) +
            """<a href="/podcasts/not-a-show/">Text</a>"""
        assertEquals(listOf(directory), directoryPages(html))
    }

    @Test fun discoveriesKeepTheirFeedAndShowPageInEitherOrder() {
        for ((first, second) in listOf(directory to fresh, fresh to directory)) {
            val current = mergeShows(stations, listOf(first))
            val combined = mergeShows(current, listOf(second))
            assertEquals(stations + fresh.copy(page = page), combined)
            assertEquals(combined, mergeShows(combined, listOf(first, second, second)))
            assertEquals(combined, mergeShows(combined, emptyList()))
        }
    }

    @Test fun validatesPublisherAndPublicFeedUrls() {
        assertEquals(fresh, directoryFeed(artist, 0, "F.A.Z. Neue Serie", feed, ""))
        assertNull(directoryFeed(artist, 99, fresh.name, feed, ""))
        assertNull(directoryFeed("Other", 0, fresh.name, feed, ""))
        for (invalid in listOf(feed + "?x=y", "http://new.podigee.io/feed/mp3",
            "https://example.com/feed/mp3", "https://example.podigee.io.other.org/feed/mp3"))
            assertNull(directoryFeed(artist, 0, fresh.name, invalid, ""))
    }

    @Test fun newEpisodesWithTheSameTitleHaveDifferentStableIds() {
        fun parse(id: String) = parseFeed(fresh, "<rss><channel><item><guid>$id</guid><title>Daily</title></item></channel></rss>".byteInputStream()).single()
        val old = parse("one")
        val next = parse("two")
        assertEquals(listOf(next, old), mergeFeeds(listOf(old), listOf(next, old), emptySet()))
        assertEquals(listOf(old), mergeFeeds(listOf(old), emptyList(), emptySet()))
    }

    @Test fun inconclusiveAccessIsNotFreeOrPaid() {
        assertEquals(Access.Plus, accessResult("1"))
        assertEquals(Access.Free, accessResult("2"))
        assertEquals(Access.SignedOut, accessResult("3"))
        for (value in listOf(null, "0", "null", "true", "")) assertEquals(Access.Unavailable, accessResult(value))
    }

    @Test fun accountAndForeignPagesAreNeverAccessProbes() {
        assertTrue(isPodcastArticle(page + "episode-123.html"))
        assertNull(accessProbe(listOf(FAZ_ACCOUNT, FAZ_PODCASTS, page, "https://elsewhere.example/podcasts/show.html",
            page + "episode.html?auth=invalid")))
    }

    @Test fun failedConfirmationResumesOnlyAfterSuccessfulRetry() {
        val nav = Pages()
        val url = page + "episode.html"
        val episode = PublisherEpisode(url, "Episode", fresh.name, url)
        nav.openFaz(url, episode)
        val original = nav.publisher!!
        nav.finishCheck(original, Access.SignedOut)
        assertNull(nav.publisher)
        assertSame(episode, nav.pendingEpisode)
        val retry = PublisherSession(FAZ_ACCOUNT, null)
        nav.publisher = retry
        nav.finishCheck(original, Access.Plus)
        assertSame(retry, nav.publisher)
        nav.finishCheck(retry, Access.Plus)
        assertNull(nav.pendingEpisode)
        assertTrue(nav.publisher!!.preparing)
        assertSame(episode, nav.publisher!!.episode)
    }

    @Test fun aNewLoginCannotResumeAnUnrelatedEpisode() {
        val nav = Pages()
        val url = page + "episode.html"
        nav.openFaz(url, PublisherEpisode(url, "Episode", fresh.name, url))
        nav.finishCheck(nav.publisher!!, Access.Free)
        assertNull(nav.publisher)
        nav.openFaz(FAZ_ACCOUNT)
        nav.finishCheck(nav.publisher!!, Access.Plus)
        assertNull(nav.publisher)
        assertNull(nav.pendingEpisode)
    }
}
