package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val a = "Wissen"
    private val b = "Einspruch"

    private fun episode(id: String, show: String = a, hours: Int = 1, preview: Boolean = false, title: String = "Folge $id") =
        Episode(id, title, show, "https://cdn.example.org/$id.mp3", "", "https://www.faz.net/podcasts/x/",
            now - hours * hour, 60_000, "", preview = preview)

    private fun plus(id: String, show: String = a, title: String = "Artikel $id") =
        "https://www.faz.net/podcasts/x/$id.html".let { PublisherEpisode(it, title, show, it) }

    private fun shelf(vararg episodes: Episode, plus: List<PublisherEpisode> = emptyList()) =
        Shelf(episodes.toList(), plus.groupBy { it.show })

    private fun titles(before: Shelf, after: Shelf, vararg following: String) =
        newEpisodes(before, after, following.toList(), now).map { it.title }

    @Test fun onlySubscribedShowsAreTold() {
        val before = shelf(episode("a1", hours = 30), episode("b1", b, 30), plus = listOf(plus("pa1"), plus("pb1", b)))
        val after = shelf(episode("a2"), episode("a1", hours = 30), episode("b2", b), episode("b1", b, 30),
            plus = listOf(plus("pa2"), plus("pa1"), plus("pb2", b), plus("pb1", b)))
        assertEquals(listOf("Artikel pa2", "Folge a2"), titles(before, after, a))
        assertTrue(titles(before, after).isEmpty())
    }

    @Test fun nothingChangedIsNoNews() {
        val same = shelf(episode("a1"), plus = listOf(plus("p1")))
        assertTrue(titles(same, same, a, b).isEmpty())
    }

    @Test fun aShowSeenForTheFirstTimeHasNoNews() {
        assertTrue(titles(shelf(), shelf(episode("a1"), plus = listOf(plus("p1"))), a).isEmpty())
    }

    @Test fun oldEpisodesThatMoveUpAreNotNew() {
        val before = shelf(episode("a2", hours = 5), episode("a1", hours = 20), plus = listOf(plus("p2"), plus("p1")))
        val after = shelf(episode("a2", hours = 5), episode("a0", hours = 50), plus = listOf(plus("p2"), plus("p0")))
        assertTrue(titles(before, after, a).isEmpty())
        // After a long time offline only the last days are told.
        val late = shelf(episode("a4"), episode("a3", hours = 100), episode("a2", hours = 200))
        assertEquals(listOf("Folge a4"), titles(shelf(episode("a2", hours = 200)), late, a))
    }

    @Test fun anEpisodeInBothPlacesIsToldOnce() {
        val name = "Warum der Himmel nachts dunkel ist"
        val old = episode("a1", hours = 30)
        val public = episode("a2", title = name)
        val article = plus("p2", title = name)
        val before = shelf(old, plus = listOf(plus("p1")))
        val both = shelf(public, old, plus = listOf(article, plus("p1")))
        val first = newEpisodes(before, both, listOf(a), now)
        assertEquals(listOf(name to false), first.map { it.title to it.plus })
        // First in FAZ+, public hours later.
        val early = shelf(old, plus = listOf(article, plus("p1")))
        assertEquals(listOf(name), titles(before, early, a))
        assertTrue(titles(early, both, a).isEmpty())
    }

    @Test fun trailersAreNotTold() {
        val old = episode("a1", hours = 30)
        assertTrue(titles(shelf(old), shelf(episode("t", preview = true), old), a).isEmpty())
    }

    @Test fun theNextLookComesAfterTheLastAnswerWentStale() {
        val answered = now + 20_000
        assertTrue(!isFresh(answered, now + CATALOG_CHECK))
    }
}
