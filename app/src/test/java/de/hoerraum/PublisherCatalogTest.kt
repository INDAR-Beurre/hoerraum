package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublisherCatalogTest {
    private val show = stations.first { it.name == "Die VW-Story" }

    private fun article(href: String, title: String, plus: Boolean = true, podcast: Boolean = true): String {
        val podcastBadge = if (podcast) """<div data-selector="teaser-podcast-label"><p>Podcast</p></div>""" else ""
        val plusBadge = if (plus) """<svg class="multi-color-icon-fplus"><title>FAZ+</title></svg>""" else ""
        return """<article class="listed">
          <button><span>Abspielen</span></button>
          """ + podcastBadge + plusBadge +
            "<a href=\"" + href + "\"><h3><div data-selector=\"teaser-object-title\">" + title +
            """</div></h3></a></article>"""
    }

    @Test fun keepsOnlySubscriberPodcastLinksWithSafeCanonicalTitles() {
        val html = article(
            "https://www.faz.net/podcasts/vw-story/geflecht-200852342.html?utm=x#play",
            "Das <strong>Geflecht</strong> &amp; mehr",
        ) + article("https://www.faz.net/podcasts/vw-story/frei-200899999.html", "Frei", plus = false) +
            article("https://www.faz.net/podcasts/vw-story/kein-podcast-200800001.html", "Andere", podcast = false) +
            article("https://example.org/podcasts/vw-story/fremd-200800002.html", "Fremd")
        val result = parsePublisherEpisodes(show, html)
        assertEquals(1, result.size)
        assertEquals("Das Geflecht & mehr", result.single().title)
        assertEquals("https://www.faz.net/podcasts/vw-story/geflecht-200852342.html", result.single().page)
        assertEquals(show.name, result.single().show)
    }

    @Test fun duplicatesAreCollapsedAndMalformedEntriesAreIgnored() {
        val url = "https://www.faz.net/podcasts/vw-story/geflecht-200852342.html"
        val html = article(url, "Das Geflecht") + article(url + "?tracking=1", "Das Geflecht") +
            article("javascript:alert(1)", "Ungültig") +
            """<article><svg class="multi-color-icon-fplus"></svg><div data-selector="teaser-podcast-label"></div></article>"""
        val result = parsePublisherEpisodes(show, html)
        assertEquals(1, result.size)
        assertTrue(result.all { fazOrigin(it.page) == "www.faz.net" })
    }
}
