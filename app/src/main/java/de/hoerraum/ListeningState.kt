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

/** True when "Play next" has a distinct effect: either the episode sits behind another in the queue,
 * or adding it now would place it behind at least one manually queued item. */
internal fun canPlayNext(id: String, currentId: String?, queue: List<String>, suggested: Set<String>): Boolean {
    if (id == currentId) return false
    val index = queue.indexOf(id)
    return if (index >= 0) index > 0 else ownPlace(queue, suggested) > 0
}

/** Places [id] at the front of the queue, moving it if already queued. */
internal fun insertPlayNext(queue: List<String>, id: String): List<String> {
    val index = queue.indexOf(id)
    return when {
        index == 0 -> queue
        index > 0 -> queue.moved(index, 0)
        else -> listOf(id) + queue
    }
}

/** Total remaining audio duration across [episodes], accounting for partial playback progress. */
internal fun queueRemainingMs(episodes: List<Episode>, progress: (String) -> Long): Long {
    var total = 0L
    for (ep in episodes) {
        if (ep.duration <= 0L) continue
        val pos = progress(ep.id).coerceAtLeast(0L)
        total += (ep.duration - pos).coerceAtLeast(0L)
    }
    return total
}

internal const val MIN_SPEED = 0.5f
internal const val MAX_SPEED = 3.0f
internal const val CAST_MAX_SPEED = 2.0f

internal fun normalizeSpeed(rate: Float, casting: Boolean = false): Float {
    val top = if (casting) CAST_MAX_SPEED else MAX_SPEED
    if (!rate.isFinite()) return 1f
    return (Math.round(rate * 20f) / 20f).coerceIn(MIN_SPEED, top)
}

internal fun isValidShowKey(show: String?): Boolean =
    !show.isNullOrBlank() && show != "*" && show != OWN_RECORDINGS && show.none(Char::isISOControl)

/** Persists per-show speed overrides as locale-independent "rate\tshow" lines. */
internal fun encodeShowSpeeds(speeds: Map<String, Float>): String {
    if (speeds.isEmpty()) return ""
    val sb = StringBuilder(speeds.size * 24)
    for ((show, rate) in speeds) {
        if (!isValidShowKey(show) || !rate.isFinite()) continue
        if (sb.isNotEmpty()) sb.append('\n')
        val h = Math.round(normalizeSpeed(rate) * 100f)
        val frac = h % 100
        sb.append(h / 100).append('.')
            .append(('0'.code + frac / 10).toChar())
            .append(('0'.code + frac % 10).toChar())
            .append('\t').append(show)
    }
    return sb.toString()
}

internal fun decodeShowSpeeds(raw: String?): Map<String, Float> {
    if (raw.isNullOrBlank()) return emptyMap()
    val out = LinkedHashMap<String, Float>()
    var start = 0
    while (start < raw.length) {
        val end = raw.indexOf('\n', start).let { if (it < 0) raw.length else it }
        val tab = raw.indexOf('\t', start)
        if (tab in (start + 1) until end) {
            val rate = raw.substring(start, tab).toFloatOrNull()
            val show = raw.substring(tab + 1, end)
            if (rate != null && rate.isFinite() && rate in (MIN_SPEED - 0.001f)..(MAX_SPEED + 0.001f) && isValidShowKey(show)) {
                out[show] = normalizeSpeed(rate)
            }
        }
        start = end + 1
    }
    return out
}

internal fun effectiveSpeed(
    show: String?,
    defaultSpeed: Float,
    showSpeeds: Map<String, Float>,
    casting: Boolean = false,
): Float {
    val override = if (isValidShowKey(show)) showSpeeds[show] else null
    return normalizeSpeed(override ?: defaultSpeed, casting)
}

internal fun updateShowSpeed(
    speeds: Map<String, Float>,
    show: String,
    rate: Float?,
): Map<String, Float> {
    if (!isValidShowKey(show)) return speeds
    if (rate == null) return if (show in speeds) speeds - show else speeds
    val clean = normalizeSpeed(rate)
    return if (speeds[show] == clean) speeds else speeds + (show to clean)
}
