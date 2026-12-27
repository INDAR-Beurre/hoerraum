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

    @Test fun openingAShowSwitchesToItsPublisherPage() {
        val pages = Pages().apply { player = true; panel = Panel.Details; show = "Frühdenker" }
        val link = stations.first().page
        pages.openFaz(link + "?tracking=abc#time")
        assertEquals(link, pages.publisher)
        assertEquals(2, pages.goTo)
        assertEquals("", pages.show)
        assertFalse(pages.player)
        assertEquals(Panel.None, pages.panel)
        pages.openFaz("https://invalid.example/")
        assertEquals(FAZ_PODCASTS, pages.publisher)
    }
}
