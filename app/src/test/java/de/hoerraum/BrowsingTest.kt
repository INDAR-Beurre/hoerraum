package de.hoerraum

import de.hoerraum.glass.edgeOpacity
import org.junit.Assert.*
import org.junit.Test

class BrowsingTest {
    private val first = Episode("a", "One", "News", "https://cdn.example/one.mp3",
        "", FAZ_PODCASTS, 10, 1000, "")

    @Test fun fadeStartsClearAndEndsBeforeTheClip() {
        val samples = (0..100).map { edgeOpacity(it / 100f) }
        assertEquals(0f, samples.first(), 0f)
        assertTrue(samples.zipWithNext().all { (left, right) -> right >= left })
        assertTrue(samples.drop(88).all { it == 1f })
        assertTrue(samples.zipWithNext().all { (left, right) -> right - left < .02f })
    }

    @Test fun newestPublicEpisodeExcludesPreviewsAndLocalFiles() {
        val second = first.copy(id = "b", date = 20)
        val episodes = listOf(second, first, first.copy(id = "c", date = 40, preview = true),
            first.copy(id = "d", date = 60, audio = "content://recording"),
            first.copy(id = "e", date = 80, audio = ""))
        assertEquals(mapOf("News" to second), latestPublicEpisodes(episodes))
    }

    @Test fun publisherAccountIsNeverSavedOrAcceptedFromShares() {
        assertNull(publisherLink(FAZ_ACCOUNT))
        assertNull(publisherLink("$FAZ_ACCOUNT?next=abc"))
        assertEquals(FAZ_PODCASTS, publisherLink(FAZ_PODCASTS))
    }

    @Test fun refreshPreservesOfflineAndFailedShowsAndReplacesChangedTitles() {
        val pinned = first.copy(id = "saved", date = 5)
        val other = first.copy(id = "other", show = "Other", date = 4)
        val local = first.copy(id = "local", show = OWN_RECORDINGS, date = 3, audio = "content://audio")
        val old = listOf(first, pinned, other, local, first.copy(id = "stale"))
        val corrected = first.copy(title = "Updated")
        assertEquals(listOf(corrected, pinned, other, local),
            mergeFeeds(old, listOf(corrected), setOf("saved")))
        assertSame(old, mergeFeeds(old, emptyList(), emptySet()))
    }
}
