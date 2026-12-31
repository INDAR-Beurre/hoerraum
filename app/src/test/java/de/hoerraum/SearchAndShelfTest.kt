package de.hoerraum

import org.junit.Assert.*
import org.junit.Test

class SearchAndShelfTest {
    private fun episode(
        id: String,
        title: String,
        show: String,
        date: Long = 1_000L,
        duration: Long = 1_200_000L,
        description: String = "",
        notes: String = "",
        transcript: String = "",
        audio: String = "https://audio.podigee-cdn.net/$id.mp3",
    ) = Episode(
        id = id,
        title = title,
        show = show,
        audio = audio,
        art = "",
        page = "",
        date = date,
        duration = duration,
        description = description,
        transcript = transcript,
        notes = notes,
    )

    @Test fun multiWordSearchMatchesAcrossTitleShowAndCleanNotes() {
        val einspruch = episode(
            id = "e1",
            title = "BGH-Urteil zu Mietpreisen",
            show = "Einspruch",
            date = 300,
            notes = "<p>Besprechung mit <strong>R&amp;D</strong>-Fokus und <a href=\"https://example.org/hidden\">weiterem Text</a>.</p>",
        )
        val wirtschaft = episode(
            id = "e2",
            title = "Wochenrückblick",
            show = "Wirtschaftspodcast",
            date = 200,
            description = "Kurzüberblick",
            notes = "<p>In dieser Folge geht es um Zölle &amp; BGH-Rechtsprechung.</p>",
        )
        val index = EpisodeSearchIndex(listOf(einspruch, wirtschaft))

        // Multi-word across show + title
        assertEquals(listOf(einspruch), index.search("einspruch mietpreisen", 0, emptySet()))
        // Decoded HTML entities are searchable
        assertEquals(listOf(einspruch), index.search("r&d", 0, emptySet()))
        assertEquals(listOf(wirtschaft), index.search("zölle & bgh", 0, emptySet()))
        // Raw HTML markup & attribute values do not pollute results
        assertTrue(index.search("href", 0, emptySet()).isEmpty())
        assertTrue(index.search("strong", 0, emptySet()).isEmpty())
        assertTrue(index.search("hidden", 0, emptySet()).isEmpty())
        assertTrue(index.search("amp", 0, emptySet()).isEmpty())
    }

    @Test fun titleAndShowMatchesRankAheadOfShowNotesMentions() {
        val notesMention = episode(
            id = "newest-notes",
            title = "Allgemeiner Rückblick",
            show = "Frühdenker",
            date = 500,
            notes = "<p>Am Ende sprechen wir kurz über Zölle in Europa.</p>",
        )
        val titleNewest = episode(
            id = "title-new",
            title = "Neue Zölle in den USA",
            show = "Wirtschaftspodcast",
            date = 400,
        )
        val titleOlder = episode(
            id = "title-old",
            title = "Zölle und Handel",
            show = "Wirtschaftspodcast",
            date = 300,
        )
        val notesOlder = episode(
            id = "older-notes",
            title = "Wochenende",
            show = "Wissen",
            date = 200,
            description = "Nebenbei auch Zölle.",
        )

        val index = EpisodeSearchIndex(listOf(notesMention, titleNewest, titleOlder, notesOlder))
        assertEquals(
            listOf("title-new", "title-old", "newest-notes", "older-notes"),
            index.search("zölle", 0, emptySet()).map { it.id },
        )
    }

    @Test fun categoryFiltersWorkWithAndWithoutQuery() {
        val withTranscript = episode("t", "Analyse", "Wissen", duration = 1_800_000L, transcript = "https://cdn/t.vtt")
        val shortEp = episode("s", "Kurznachrichten", "Frühdenker", duration = 600_000L)
        val offlineEp = episode("o", "Offline Analyse", "Einspruch", duration = 2_400_000L)
        val localEp = episode("l", "Eigene Aufnahme", OWN_RECORDINGS, duration = 1_500_000L, audio = "content://local/1")
        val index = EpisodeSearchIndex(listOf(withTranscript, shortEp, offlineEp, localEp))

        assertEquals(listOf(withTranscript), index.search("", 1, setOf("o")))
        assertEquals(listOf(shortEp), index.search("", 2, setOf("o")))
        assertEquals(listOf(offlineEp, localEp), index.search("", 3, setOf("o")))
        assertEquals(listOf(offlineEp), index.search("analyse", 3, setOf("o")))
    }

    @Test fun showAndPublisherFiltersSupportMultiWordAndDedup() {
        val shows = listOf(
            Show("Podcast für Deutschland", "https://a.podigee.io/feed/mp3", ""),
            Show("Wirtschaftspodcast", "https://b.podigee.io/feed/mp3", ""),
        )
        assertEquals(listOf(shows[0]), filterShows(shows, "podcast deutschland"))
        assertTrue(filterShows(shows, "   ").isEmpty())

        val ep1 = PublisherEpisode("p1", "Urteil in Karlsruhe", "Einspruch", "https://www.faz.net/podcasts/e/1")
        val epDup = ep1.copy(id = "p1-dup")
        val ep2 = PublisherEpisode("p2", "Haushalt", "Frühdenker", "https://www.faz.net/podcasts/f/2")
        val catalog = mapOf("Einspruch" to listOf(ep1), "Extra" to listOf(epDup, ep2))
        assertEquals(listOf(ep1), filterPublisherEpisodes(catalog, "einspruch karlsruhe"))
    }

    @Test fun newestEpisodeDatesComputesMaxPerShowInSinglePass() {
        val episodes = listOf(
            episode("a1", "Old", "A", date = 100),
            episode("b1", "Only", "B", date = 500),
            episode("a2", "New", "A", date = 900),
            episode("a3", "Mid", "A", date = 400),
        )
        assertEquals(mapOf("A" to 900L, "B" to 500L), newestEpisodeDates(episodes))
        assertEquals(emptyMap<String, Long>(), newestEpisodeDates(emptyList()))
    }

    @Test fun searchAndShelfOptimizationsAreMeasurable() {
        val htmlNotes = "<p>Ausführliche <strong>Sendungsnotizen</strong> mit <a href=\"https://www.faz.net/podcasts/folge\">FAZ-Link</a> " +
            "und vielen Details zu Wirtschaft, Politik &amp; Recht.</p>".repeat(20)
        val shows = (1..20).map { "Show $it" }
        val episodes = (1..500).map { i ->
            episode(
                id = "ep$i",
                title = if (i % 15 == 0) "Wirtschaftsdebatte Folge $i" else "Tagesgespräch Nummer $i",
                show = shows[i % shows.size],
                date = 1_700_000_000_000L - i * 3_600_000L,
                description = "Zusammenfassung der Folge $i über aktuelle Themen.",
                notes = htmlNotes,
            )
        }
        val keystrokes = listOf("w", "wi", "wir", "wirt", "wirts", "wirtsch", "wirtschaft", "wirtschaftsdebatte")
        val index = EpisodeSearchIndex(episodes)

        // Warm up JIT and lazy body cache once for steady-state typing measurement
        var warmup = 0
        repeat(10) {
            for (q in keystrokes) {
                warmup += episodes.filter { it.title.contains(q, true) || it.show.contains(q, true) || it.description.contains(q, true) || it.notes.contains(q, true) }.size
                warmup += index.search(q, 0, emptySet()).size
            }
        }
        assertTrue(warmup > 0)

        val t0 = System.nanoTime()
        var oldCount = 0
        repeat(40) {
            for (q in keystrokes) {
                oldCount += episodes.filter {
                    it.title.contains(q, true) || it.show.contains(q, true) || it.description.contains(q, true) || it.notes.contains(q, true)
                }.size
            }
        }
        val oldSearchMs = (System.nanoTime() - t0) / 1e6

        val t1 = System.nanoTime()
        var newCount = 0
        repeat(40) {
            for (q in keystrokes) {
                newCount += index.search(q, 0, emptySet()).size
            }
        }
        val newSearchMs = (System.nanoTime() - t1) / 1e6
        assertTrue(oldCount > 0 && newCount > 0)

        // Compare ShowTile O(shows * episodes) scan vs single-pass newestEpisodeDates
        var shelfWarmup = 0L
        repeat(20) {
            for (name in shows) shelfWarmup += episodes.filter { it.show == name }.maxOfOrNull { it.date } ?: 0L
            shelfWarmup += newestEpisodeDates(episodes).size
        }
        assertTrue(shelfWarmup > 0L)
        val t2 = System.nanoTime()
        var oldSum = 0L
        repeat(200) {
            for (name in shows) oldSum += episodes.filter { it.show == name }.maxOfOrNull { it.date } ?: 0L
        }
        val oldShelfMs = (System.nanoTime() - t2) / 1e6

        val t3 = System.nanoTime()
        var newSum = 0L
        repeat(200) {
            val map = newestEpisodeDates(episodes)
            for (name in shows) newSum += map[name] ?: 0L
        }
        val newShelfMs = (System.nanoTime() - t3) / 1e6
        assertEquals(oldSum, newSum)

        println(
            String.format(
                "PERF_ROUND2 search_keystrokes_ms=%.2f->%.2f shelf_newest_ms=%.2f->%.2f",
                oldSearchMs, newSearchMs, oldShelfMs, newShelfMs,
            )
        )
    }
}
