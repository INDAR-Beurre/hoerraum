package de.hoerraum

/** Keep the two newest full episodes of each feed and each FAZ+ listing open.
 * Only known older entries are inferred heard, never imports or unrelated saved links. */
internal fun olderEpisodeIds(
    episodes: List<Episode>,
    publisher: Map<String, List<PublisherEpisode>>,
): Set<String> = buildSet {
    episodes.asSequence()
        .filter { it.audio.startsWith("https://") && !it.preview }
        .groupBy { it.show }.values.forEach { entries ->
            entries.sortedByDescending { it.date }.distinctBy { it.id }.drop(2).forEach { add(it.id) }
        }
    // Publisher listings are already newest first and don't carry dates.
    publisher.values.forEach { entries ->
        entries.distinctBy { it.id }.drop(2).forEach { add(it.id) }
    }
}

internal fun resolveHeard(
    id: String,
    done: Boolean,
    explicitHeard: Set<String>,
    explicitUnheard: Set<String>,
    older: Set<String>,
    autoHeard: Boolean,
): Boolean = done || id in explicitHeard || (autoHeard && id in older && id !in explicitUnheard)
