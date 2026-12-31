package de.hoerraum

import java.util.Locale

private val querySpaces = Regex("""\s+""")

/** Splits a user search string into distinct lowercase tokens. */
internal fun searchTerms(query: String): List<String> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return emptyList()
    return trimmed.lowercase(Locale.ROOT).split(querySpaces).filter { it.isNotEmpty() }.distinct()
}

private fun allTermsIn(terms: List<String>, first: String, second: String): Boolean {
    for (i in terms.indices) {
        val term = terms[i]
        if (term !in first && term !in second) return false
    }
    return true
}

internal fun filterShows(shows: List<Show>, query: String): List<Show> {
    val terms = searchTerms(query)
    if (terms.isEmpty()) return emptyList()
    return shows.filter { show ->
        val name = show.name.lowercase(Locale.ROOT)
        terms.all { it in name }
    }
}

internal fun filterPublisherEpisodes(
    catalog: Map<String, List<PublisherEpisode>>,
    query: String,
): List<PublisherEpisode> {
    val terms = searchTerms(query)
    if (terms.isEmpty()) return emptyList()
    val seen = HashSet<String>()
    val found = mutableListOf<PublisherEpisode>()
    for (list in catalog.values) {
        for (ep in list) {
            if (allTermsIn(terms, ep.title.lowercase(Locale.ROOT), ep.show.lowercase(Locale.ROOT)) &&
                seen.add(ep.page)
            ) {
                found += ep
            }
        }
    }
    return found
}

/**
 * Immutable search index over one episode snapshot.
 *
 * Titles and show names are lowercased once; HTML tags and entities in show notes are stripped
 * lazily on first need and cached across subsequent keystrokes so typing does not re-parse HTML
 * or match raw markup like `href` or `strong`.
 */
internal class EpisodeSearchIndex(val episodes: List<Episode>) {
    private class Entry(val episode: Episode) {
        val title = episode.title.lowercase(Locale.ROOT)
        val show = episode.show.lowercase(Locale.ROOT)
        val body: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
            val rawNotes = episode.notes
            val cleanNotes = when {
                rawNotes.isBlank() || rawNotes == episode.description -> ""
                else -> plainNotes(rawNotes)
            }
            when {
                cleanNotes.isBlank() -> episode.description.lowercase(Locale.ROOT)
                episode.description.isBlank() -> cleanNotes.lowercase(Locale.ROOT)
                else -> "${episode.description}\n$cleanNotes".lowercase(Locale.ROOT)
            }
        }
    }

    private val entries = episodes.map(::Entry)

    fun search(query: String, mode: Int, offline: Set<String>): List<Episode> {
        val terms = searchTerms(query)
        if (terms.isEmpty()) {
            if (mode == 0) return episodes
            return episodes.filter { matchesCategory(it, mode, offline) }
        }
        val headline = mutableListOf<Episode>()
        val notes = mutableListOf<Episode>()
        for (entry in entries) {
            val ep = entry.episode
            if (!matchesCategory(ep, mode, offline)) continue
            if (allTermsIn(terms, entry.title, entry.show)) {
                headline += ep
                continue
            }
            val body = entry.body
            var matched = true
            for (i in terms.indices) {
                val term = terms[i]
                if (term !in entry.title && term !in entry.show && term !in body) {
                    matched = false
                    break
                }
            }
            if (matched) notes += ep
        }
        return if (notes.isEmpty()) headline else headline + notes
    }
}

private fun matchesCategory(ep: Episode, mode: Int, offline: Set<String>): Boolean = when (mode) {
    1 -> ep.transcript.isNotBlank()
    2 -> ep.duration in 1..900_000L
    3 -> ep.id in offline || ep.local
    else -> true
}

/** Single-pass map of the newest episode timestamp per show name. */
internal fun newestEpisodeDates(episodes: List<Episode>): Map<String, Long> {
    if (episodes.isEmpty()) return emptyMap()
    val newest = HashMap<String, Long>()
    for (ep in episodes) {
        val prev = newest[ep.show]
        if (prev == null || ep.date > prev) newest[ep.show] = ep.date
    }
    return newest
}
