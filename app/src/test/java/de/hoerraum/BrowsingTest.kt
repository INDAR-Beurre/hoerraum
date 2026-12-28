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

    @Test fun queueSkipsPreviewsOtherShowsCompletedItemsAndDuplicates() {
        val firstNext = first.copy(id = "b", date = 9)
        val secondNext = first.copy(id = "c", date = 8)
        val feed = listOf(first.copy(id = "newer", date = 12), first, first.copy(id = "done"),
            first.copy(id = "other", show = "Other"), first.copy(id = "preview", preview = true),
            first.copy(id = "empty", audio = ""), firstNext, firstNext, secondNext, first.copy(id = "last", date = 7))
        assertEquals(listOf(firstNext, secondNext), suggestedNext(first, feed) { it == "done" })
    }

    @Test fun neverContinueAfterPreviewOrLocalFile() {
        for (source in listOf(first.copy(preview = true), first.copy(audio = "content://local"))) {
            assertTrue(suggestedNext(source, listOf(first.copy(id = "b"))) { false }.isEmpty())
        }
    }

    @Test fun everyExternalShowUsesAnAllowedCanonicalPage() {
        stations.forEach { assertEquals(it.page, publisherLink(it.page)) }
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
