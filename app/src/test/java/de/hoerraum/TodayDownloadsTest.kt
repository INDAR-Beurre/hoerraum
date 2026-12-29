package de.hoerraum

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TodayDownloadsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val lead = Episode("lead", "Weiterhören", "Meine Sendung", "https://example.org/a.mp3",
        "", "", 0, 0, "")
    private val other = lead.copy(id = "other", show = "Andere Sendung")

    @Test fun todayIncludesTheFeaturedEpisodeAndSkipsUnavailableOrHiddenRows() {
        val all = listOf(lead, lead.copy(id = "heard"), other, other.copy(id = "preview", preview = true),
            other.copy(id = "local", audio = "content://file"), lead, other.copy(id = "web", audio = ""))
        assertEquals(listOf("lead", "heard", "other"), todayEpisodes(all, emptyList()).map { it.id })
        val visible = todayEpisodes(all, listOf(lead.show)).filter { it.id != "heard" }
        assertEquals(listOf(lead), pendingEpisodes(visible, emptySet(), emptySet()))
    }

    @Test fun activeDownloadsDoNotBlockTheRestOfToday() {
        val today = todayEpisodes(listOf(lead, other, lead.copy(id = "stored")), emptyList())
        assertEquals(listOf(other), pendingEpisodes(today, setOf("stored"), setOf(lead.id)))
        assertTrue(pendingEpisodes(today, setOf("stored", other.id), setOf(lead.id)).isEmpty())
    }

    @Test fun removalCleansOnlyThisEpisodeIncludingInterruptedWrites() {
        val dir = tmp.newFolder()
        val keep = listOf("other.mp3", "other.vtt", "other.mp3.part", "lead-extra.vtt", "lead-extra.mp3.part")
        val files = listOf("lead.mp3", "lead.vtt", "lead.mp3.part", "lead.vtt.part", "lead.part",
            "lead1234567890.part", "lead987654321.vtt.part")
        (keep + files).forEach { File(dir, it).writeText("content") }
        removeDownloadFiles(dir, "lead")
        assertEquals(keep.toSet(), dir.list()!!.toSet())
        removeDownloadFiles(dir, "lead")
        assertTrue(keep.all { File(dir, it).readText() == "content" })
    }

    @Test fun startupRemovesOrphansWithoutTouchingCompletePairs() {
        val dir = tmp.newFolder()
        listOf("a.mp3", "a.vtt", "b.vtt", "b.mp3.part", "c.vtt.part", "d.mp3", "other.bin")
            .forEach { File(dir, it).writeText("test") }
        cleanOrphanedDownloads(dir)
        assertEquals(setOf("a.mp3", "a.vtt", "d.mp3", "other.bin"), dir.list()!!.toSet())
    }

    @Test fun failedCleanupKeepsDownloadAvailableForRetry() {
        val dir = tmp.newFolder()
        val audio = File(dir, "lead.mp3").apply { writeText("audio") }
        val blocked = File(dir, "lead.vtt").apply { mkdir() }
        File(blocked, "occupied").writeText("test")
        assertThrows(IOException::class.java) { removeDownloadFiles(dir, "lead") }
        assertTrue(audio.exists())
        blocked.deleteRecursively()
        removeDownloadFiles(dir, "lead")
        assertTrue(dir.list()!!.isEmpty())
    }
}
