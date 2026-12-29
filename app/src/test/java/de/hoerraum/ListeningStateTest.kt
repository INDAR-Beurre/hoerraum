package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningStateTest {
    private fun episode(id: String, show: String, date: Long) = Episode(
        id, id, show, "https://cdn.example.org/$id.mp3", "", "https://www.faz.net/podcasts/x/",
        date, 60_000, "", preview = false,
    )

    @Test fun newestTwoStayOpenIndependentlyAndRollForwardWhenAnEpisodeArrives() {
        val feed = listOf(
            episode("old", "A", 1), episode("middle", "A", 2), episode("new", "A", 3),
            episode("other-old", "B", 1), episode("other-new", "B", 2),
        )
        assertEquals(setOf("old"), olderEpisodeIds(feed, emptyMap()))
        val refreshed = feed + episode("next", "A", 4) + episode("other-next", "B", 3)
        assertEquals(setOf("old", "middle", "other-old"), olderEpisodeIds(refreshed, emptyMap()))
    }

    @Test fun importsPreviewsAndDuplicatesNeverDisplaceFullEpisodes() {
        val feed = listOf(episode("first", "A", 0), episode("first", "A", 0), episode("second", "A", 0),
            episode("third", "A", 0), episode("sample", "A", 3).copy(preview = true),
            episode("import", "A", 4).copy(audio = "content://file/abc"),
            episode("link", "A", 6).copy(audio = ""))
        assertEquals(setOf("third"), olderEpisodeIds(feed, emptyMap()))
    }

    @Test fun publisherOrderIsIndependentOfPublicAvailability() {
        val publisher = listOf("A", "B").associateWith { name ->
            (1..3).map { PublisherEpisode("$name$it", "Title", name, "page-$it") }
        }
        val feed = listOf(episode("free", "A", 5), episode("free2", "A", 4))
        assertEquals(setOf("A3", "B3"), olderEpisodeIds(feed, publisher))
    }

    @Test fun automaticHeardStateCanBeOverriddenPerEpisode() {
        val older = setOf("older")
        assertTrue(resolveHeard("older", false, emptySet(), emptySet(), older, true))
        assertFalse(resolveHeard("new", false, emptySet(), emptySet(), older, true))
        assertFalse(resolveHeard("older", false, emptySet(), setOf("older"), older, true))
        assertTrue(resolveHeard("new", false, setOf("new"), emptySet(), older, true))
        assertFalse(resolveHeard("older", false, emptySet(), emptySet(), older, false))
        assertTrue(resolveHeard("older", true, emptySet(), setOf("older"), older, true))
    }

    @Test fun halfHeardEpisodesStayOpenWhenTheyGetOld() {
        val older = setOf("older")
        assertFalse(resolveHeard("older", false, emptySet(), emptySet(), older, true, started = true))
        assertTrue(resolveHeard("older", false, setOf("older"), emptySet(), older, true, started = true))
        assertTrue(resolveHeard("older", true, emptySet(), emptySet(), older, true, started = true))
    }

    @Test fun ownEpisodesGoBeforeSuggestions() {
        assertEquals(0, ownPlace(emptyList(), emptySet()))
        assertEquals(2, ownPlace(listOf("a", "b"), emptySet()))
        assertEquals(1, ownPlace(listOf("a", "s1", "s2"), setOf("s1", "s2")))
        assertEquals(2, ownPlace(listOf("a", "b"), setOf("gone")))
    }
}
