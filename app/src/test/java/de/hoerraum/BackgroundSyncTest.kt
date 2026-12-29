package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundSyncTest {
    private fun episode(id: String, show: String = "Sendung", page: String = "https://www.faz.net/podcasts/x/",
                        audio: String = "https://cdn.example.org/$id.mp3") = Episode(
        id, id, show, audio, "", page, 0, 60_000, "", preview = false,
    )

    @Test fun refreshKeepsPinnedAndLocalEpisodes() {
        val old = listOf(episode("old"), episode("pinned"), episode("local",
            show = OWN_RECORDINGS, page = "", audio = "content://local/one"))
        val merged = backgroundMergedEpisodes(old, listOf(episode("new")), emptySet(), setOf("pinned"))
        assertEquals(setOf("new", "pinned", "local"), merged.map { it.id }.toSet())
        assertFalse(merged.any { it.id == "old" })
    }

    @Test fun removedRssSubscriptionDropsUnpinnedEntries() {
        val rss = episode("rss", show = "Mein Feed", page = "")
        val saved = episode("saved", show = "Mein Feed", page = "")
        val merged = backgroundMergedEpisodes(listOf(rss, saved), emptyList(), emptySet(), setOf("saved"))
        assertEquals(listOf("saved"), merged.map { it.id })
    }

    @Test fun activeSubscriptionSurvivesAFailedFeedFetch() {
        val cached = episode("cached", show = "Mein Feed", page = "")
        val merged = backgroundMergedEpisodes(listOf(cached), emptyList(), setOf("Mein Feed"), emptySet())
        assertTrue(merged.any { it.id == "cached" })
    }
}
