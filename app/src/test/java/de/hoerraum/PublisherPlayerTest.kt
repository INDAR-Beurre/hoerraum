package de.hoerraum

import org.junit.Assert.*
import org.junit.Test

class PublisherPlayerTest {
    @Test fun firstPartyPagesLoadWithThePublisherSession() {
        assertEquals("www.faz.net", fazOrigin(FAZ_PODCASTS))
        assertEquals("abo.faz.net", fazOrigin(FAZ_ACCOUNT))
        assertEquals("faz.net", fazOrigin("https://FAZ.NET:443/podcasts/"))
        assertTrue(stations.all { fazOrigin(it.page) == "www.faz.net" })
    }

    @Test fun foreignAndLocalNavigationIsBlocked() {
        for (page in listOf("https://notfaz.net", "https://faz.net.example", "https://user@faz.net",
            "http://www.faz.net/podcasts/", "https://faz.net:8080/", "file:///data/example",
            "javascript:alert(1)", "intent://www.faz.net", "content://faz.net", "https://faz.net@invalid.example",
            "https://faz.net%2eexample.org", "https://invalid.example\\@faz.net", "", "//www.faz.net/"))
            assertNull(page, fazOrigin(page))
    }

    @Test fun openingAnEpisodeKeepsTheOriginatingListAndHidesNativePlayer() {
        val pages = Pages().apply { player = true; panel = Panel.Details; show = "Frühdenker" }
        val url = FAZ_PODCASTS + "fruehdenker/folge-122222222.html"
        val ep = PublisherEpisode(url, "Folge", pages.show, url)
        pages.openFaz(url + "?tracking=x", ep)
        val session = pages.publisher!!
        assertTrue(session.playable)
        assertEquals(url, session.page)
        assertEquals("Frühdenker", pages.show)
        assertFalse(pages.player)
        assertEquals(Panel.None, pages.panel)
        assertTrue(session.compact)
        assertTrue(session.preparing)
        session.preparing = false
        session.minimized = true
        pages.openFaz(url, ep)
        assertSame(session, pages.publisher)
        assertTrue(session.minimized)
        assertEquals("play", session.command)
    }

    @Test fun onlyAnExplicitMatchingEpisodeRequestsPlayback() {
        val pages = Pages()
        val url = FAZ_PODCASTS + "vw-story/folge-123456789.html"
        val ep = PublisherEpisode(url, "Folge", "Show", url)
        pages.openFaz(url)
        assertFalse(pages.publisher!!.playable)
        pages.openFaz(FAZ_ACCOUNT, ep)
        assertEquals(FAZ_ACCOUNT, pages.publisher!!.page)
        assertFalse(pages.publisher!!.compact)
        assertFalse(pages.publisher!!.playable)
        pages.openFaz("https://invalid.example/", ep)
        assertEquals(FAZ_PODCASTS, pages.publisher!!.page)
        assertFalse(pages.publisher!!.playable)
        pages.openFaz(stations.first().page, ep)
        assertFalse(pages.publisher!!.playable)
    }

    @Test fun loginRearmsOnlyTheOriginalArticle() {
        val page = FAZ_PODCASTS + "vw-story/folge-123456789.html"
        val session = PublisherSession(page, PublisherEpisode(page, "Folge", "Show", page))
        session.command = ""
        session.pageStarted("https://id.faz.net/login")
        assertFalse(session.compact)
        session.pageStarted(FAZ_PODCASTS)
        assertEquals("", session.command)
        session.pageStarted(page + "?tracking=x")
        assertTrue(session.preparing)
        assertEquals("play", session.command)
        session.request(false)
        session.pageStarted(page)
        assertEquals("pause", session.command)
    }

    @Test fun accountPagesIgnoreMediaCommands() {
        val session = PublisherSession(FAZ_ACCOUNT, null)
        session.request(true)
        assertEquals("", session.command)
        assertFalse(session.compact)
    }

    @Test fun signingInCountsAsDoneOnEveryPageItMayEndOn() {
        for (url in listOf("https://www.faz.net/", "https://www.faz.net", "https://www.faz.net/podcasts", "https://abo.faz.net/", "https://abo.faz.net"))
            assertTrue(url, isReturnLanding(url))
        for (url in listOf("https://abo.faz.net/checkout", "https://www.faz.net/aktuell/politik/", "https://abo.faz.net.example.com/", "http://abo.faz.net/", ""))
            assertFalse(url, isReturnLanding(url))
    }
}
