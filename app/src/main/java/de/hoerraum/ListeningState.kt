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
    started: Boolean = false,
): Boolean = done || id in explicitHeard || (autoHeard && !started && id in older && id !in explicitUnheard)

/** From here on an episode counts as begun, and age alone no longer marks it as heard. */
internal const val STARTED_MS = 60_000L

/** Where an episode the listener queued goes: behind their own, ahead of what the app only suggested. */
internal fun ownPlace(queue: List<String>, suggested: Set<String>): Int =
    queue.indexOfFirst { it in suggested }.let { if (it < 0) queue.size else it }
