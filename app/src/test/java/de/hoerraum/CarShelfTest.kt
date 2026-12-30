package de.hoerraum

import org.junit.Assert.*
import org.junit.Test

class CarShelfTest {
    private fun episode(id: String, show: String = "Wissen", date: Long = 0, title: String = "Folge $id", audio: String = "https://a.example/$id.mp3") =
        Episode(id, title, show, audio, "", "https://www.faz.net/podcasts/$id", date, 1_000_000, "")

    private val shows = listOf(Show("Wissen", "https://w", "https://p/w/", "https://bild/w.jpg"), Show("Frühdenker", "https://f", "https://p/f/"),
        Show("Nur FAZ+", "", "https://p/n/"))
    private val own = episode("own", OWN_RECORDINGS, audio = "content://datei/1")
    private val list = listOf(episode("w3", date = 30), episode("f2", "Frühdenker", 25), episode("w2", date = 20), episode("f1", "Frühdenker", 15), episode("w1", date = 10), own)

    @Test fun todayLeadsWithWhatIsOpen() {
        val shelf = CarShelf(list, shows, listOf("Wissen"), mapOf("history" to listOf("w2")), progress = { if (it == "w2") 90_000L else 0L })
        assertEquals("w2", shelf.lead?.id)
        assertEquals(listOf("w2", "w3", "w1"), shelf.rows(Places.TODAY)!!.map { it.id })
    }

    @Test fun whatWasBegunStandsTogether() {
        val at = mapOf("w1" to 90_000L, "f1" to 200_000L, "f2" to 300_000L, "w3" to 2_000L)
        val shelf = CarShelf(list, shows, lists = mapOf("history" to listOf("w1", "f2", "f1", "w3")), heard = { it == "f2" }, progress = { at[it] ?: 0L })
        assertEquals(listOf("w1", "f1"), shelf.begun.map { it.id })
        assertEquals(listOf("w1", "f1", "w3", "w2"), shelf.rows(Places.TODAY)!!.map { it.id })
        assertEquals(emptyList<Episode>(), CarShelf(list, shows).begun)
    }

    @Test fun todayLeavesOutWhatWasHeard() {
        assertEquals(listOf("f2", "w2", "f1", "w1"), CarShelf(list, shows, heard = { it == "w3" }).rows(Places.TODAY)!!.map { it.id })
        val hiding = CarShelf(list, shows, hideHeard = true, heard = { it == "w3" })
        assertFalse(hiding.rows(Places.TODAY)!!.any { it.id == "w3" })
        assertEquals("f2", hiding.lead?.id)
    }

    @Test fun theSameEpisodeInTwoShowsComesOnce() {
        val twice = listOf(episode("a", date = 30).copy(title = "Gleich"), episode("b", "Frühdenker", 25).copy(title = "Gleich "),
            episode("c", "Frühdenker", 25 - 2 * 86_400_000L).copy(title = "Gleich"))
        assertEquals(listOf("a", "c"), CarShelf(twice, shows).rows(Places.TODAY)!!.map { it.id })
    }

    @Test fun everythingHeardHasNoLead() {
        val shelf = CarShelf(list, shows, heard = { true })
        assertNull(shelf.lead)
        assertEquals(5, shelf.rows(Places.TODAY)!!.size)
    }

    @Test fun showsThatCannotPlayStayOutAndFollowedComeFirst() {
        assertEquals(listOf("Frühdenker", "Wissen"), CarShelf(list, shows, listOf("Frühdenker")).playable.map { it.name })
        assertEquals(listOf("f2", "f1"), CarShelf(list, shows).rows(Places.SHOW + "Frühdenker")!!.map { it.id })
    }

    @Test fun shelvesHoldWhatTheyNameAndSkipWhatIsGone() {
        val shelf = CarShelf(list, shows, lists = mapOf("saved" to listOf("w1", "weg", "f1"), "upnext" to listOf("f2")), files = setOf("w2"))
        assertEquals(listOf("w1", "f1"), shelf.rows(Places.SAVED)!!.map { it.id })
        assertEquals(listOf("f2"), shelf.rows(Places.QUEUE)!!.map { it.id })
        assertEquals(listOf("w2"), shelf.rows(Places.DOWNLOADS)!!.map { it.id })
        assertEquals(listOf("own"), shelf.rows(Places.OWN)!!.map { it.id })
        assertEquals(listOf(Places.DOWNLOADS, Places.QUEUE, Places.SAVED, Places.OWN), shelf.shelves())
        assertEquals(emptyList<String>(), CarShelf(list - own, shows).shelves())
        assertNull(shelf.rows("unbekannt"))
    }

    @Test fun spokenWordsFindShowThenTitleThenGoOn() {
        val shelf = CarShelf(list + episode("x", title = "Die Rückkehr der Wölfe"), shows, heard = { it == "f2" })
        assertEquals("f1", shelf.spoken("den Frühdenker")?.id)
        assertEquals("w3", shelf.spoken("wissen")?.id)
        assertEquals("x", shelf.spoken("Rückkehr der Wölfe")?.id)
        assertEquals(shelf.lead, shelf.spoken(""))
        assertEquals(shelf.lead, shelf.spoken("xyz unbekannt"))
    }

    @Test fun aLongDriveGoesOnWithWhatIsNew() {
        val shelf = CarShelf(list, shows, heard = { it == "f2" })
        assertEquals(listOf("w2", "f1", "w1"), shelf.onwards(list[0]).map { it.id })
        assertTrue(CarShelf(listOf(own), shows).empty); assertFalse(shelf.empty)
    }

    @Test fun theNumberInFrontGivesWay() {
        assertEquals("Der juristische Jahresrückblick", short("#422: Der juristische Jahresrückblick"))
        for (kept in listOf("#MeToo und die Folgen", "2026: Ein Rückblick", "Folge #12", "#7")) assertEquals(kept, short(kept))
    }

    @Test fun anEmptyLibraryAnswersToo() {
        val shelf = CarShelf(emptyList(), shows)
        assertNull(shelf.spoken("Wissen")); assertNull(shelf.lead)
        assertEquals(emptyList<Episode>(), shelf.rows(Places.TODAY))
        assertEquals(emptyList<Show>(), shelf.playable)
    }

    @Test fun theListenersQueueStaysAndSuggestionsGiveWay() {
        val find = { id: String -> list.firstOrNull { it.id == id } }
        fun next(id: String, current: String?, queue: List<String>, suggested: Set<String>, auto: Boolean = true) =
            upNext(find(id)!!, current, queue, suggested, auto, list, find) { false }
        next("w3", null, listOf("f1"), emptySet()).let { assertEquals(listOf("f1"), it.episodes.map { e -> e.id }); assertTrue(it.suggested.isEmpty()) }
        next("w3", "f2", listOf("f1"), setOf("f1")).let { assertEquals(listOf("w2", "w1"), it.episodes.map { e -> e.id }); assertEquals(setOf("w2", "w1"), it.suggested) }
        next("w2", "w3", listOf("w2", "w1"), setOf("w2", "w1")).let { assertEquals(listOf("w1"), it.episodes.map { e -> e.id }); assertEquals(setOf("w1"), it.suggested) }
        assertTrue(next("w3", null, emptyList(), emptySet(), auto = false).episodes.isEmpty())
    }
}
