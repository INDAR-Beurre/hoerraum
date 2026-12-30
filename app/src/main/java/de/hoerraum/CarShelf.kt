package de.hoerraum

import androidx.media3.common.util.UnstableApi
import androidx.annotation.OptIn
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants

/** Where the car's screen can go. A show is [SHOW] and its name. */
internal object Places {
    const val ROOT = "root"
    const val TODAY = "today"
    const val SHOWS = "shows"
    const val LIBRARY = "library"
    const val DOWNLOADS = "downloads"
    const val QUEUE = "queue"
    const val SAVED = "saved"
    const val HISTORY = "history"
    const val OWN = "own"
    const val SHOW = "show:"
}

/** What plays after an episode, and which of it the app only suggested. */
internal class UpNext(val episodes: List<Episode>, val suggested: Set<String>)

/** Another episode brings its own suggestions. What the listener queued stays. */
internal fun upNext(ep: Episode, current: String?, queue: List<String>, suggested: Set<String>, autoQueue: Boolean,
    feed: List<Episode>, find: (String) -> Episode?, heard: (String) -> Boolean): UpNext {
    val own = if (ep.id == current || ep.id in suggested) queue - ep.id else queue.filter { it != ep.id && it !in suggested }
    if (own.isEmpty() && ep.id != current && autoQueue) return suggestedNext(ep, feed, heard).let { found ->
        UpNext(found, found.mapTo(hashSetOf()) { it.id })
    }
    return UpNext(own.mapNotNull(find), suggested intersect own.toSet())
}

/** The library as it lies on the disk, for screens that open without the app. */
internal class CarShelf(
    val episodes: List<Episode>,
    val shows: List<Show>,
    val following: List<String> = emptyList(),
    val lists: Map<String, List<String>> = emptyMap(),
    val files: Set<String> = emptySet(),
    val hideHeard: Boolean = false,
    val heard: (String) -> Boolean = { false },
    val progress: (String) -> Long = { 0L },
) {
    private val index = episodes.associateBy { it.id }
    private val covers = shows.associate { it.name to it.art }
    fun find(id: String) = index[id]
    fun cover(ep: Episode) = ep.art.ifBlank { covers[ep.show].orEmpty() }
    private fun byId(key: String) = lists[key].orEmpty().mapNotNull(index::get).filter { it.audio.isNotBlank() }

    private val open by lazy { todayEpisodes(episodes, following).filterNot { hideHeard && heard(it.id) } }
    val empty get() = episodes.none { !it.local }
    /** What is new and unheard, for a drive that is longer than one show has to offer. */
    fun onwards(from: Episode) = open.filter { it.id != from.id && !heard(it.id) }.take(3)

    /** The same episode the start page leads with. */
    val lead: Episode? by lazy {
        val unheard = open.filterNot { heard(it.id) }.associateBy { it.id }
        lists["playlist"]?.firstOrNull()?.let(unheard::get)
            ?: lists["history"].orEmpty().firstNotNullOfOrNull { id -> unheard[id]?.takeIf { progress(id) > 0 } }
            ?: unheard.values.firstOrNull()
    }

    /** Begun and not finished, the latest first. */
    val begunAll: List<Episode> by lazy {
        (listOfNotNull(lead) + byId("history")).filter { !heard(it.id) && progress(it.id) > STARTED_MS }.distinctBy { it.id }
    }
    val begun: List<Episode> by lazy { begunAll.take(3) }

    /**
     * What is new and not heard yet. Two shows may carry the same episode on the same day, once is enough.
     * Whoever has heard it all gets the newest again instead of an empty page.
     */
    private val fresh by lazy {
        val rest = open.filterNot(begun::contains)
        rest.filterNot { heard(it.id) }.ifEmpty { rest }.distinctBy { it.title.trim() to it.date / DAY_MS }.take(NEWEST)
    }

    fun rows(place: String): List<Episode>? = when {
        place == Places.TODAY -> begun + fresh
        place == Places.QUEUE -> byId("upnext")
        place == Places.SAVED -> byId("saved")
        place == Places.HISTORY -> byId("history")
        place == Places.OWN -> episodes.filter { it.local }
        place == Places.DOWNLOADS -> episodes.filter { it.id in files }
        place.startsWith(Places.SHOW) -> place.removePrefix(Places.SHOW).let { name -> episodes.filter { it.show == name && it.downloadable }.take(MOST) }
        else -> null
    }

    /** Only shows that can play here. What FAZ+ keeps for itself needs its own page. */
    val playable: List<Show> by lazy {
        val named = episodes.filter { it.downloadable }.mapTo(hashSetOf()) { it.show }
        shows.filter { it.name in named }.sortedBy { it.name !in following }
    }

    fun follows(show: Show) = show.name in following

    /** An empty shelf would only be a wrong turn. */
    fun shelves() = listOf(Places.DOWNLOADS, Places.QUEUE, Places.SAVED, Places.HISTORY, Places.OWN).filter { !rows(it).isNullOrEmpty() }

    fun search(words: String): Pair<List<Show>, List<Episode>> {
        val term = words.trim()
        if (term.isEmpty()) return emptyList<Show>() to emptyList()
        return playable.filter { it.name.contains(term, true) } to
            episodes.filter { it.audio.isNotBlank() && (it.title.contains(term, true) || it.show.contains(term, true)) }.take(MOST)
    }

    /** "Spiel den Frühdenker": the newest one not heard yet. Without words it goes on where it was. */
    fun spoken(words: String): Episode? {
        val said = key(words)
        if (said.isEmpty()) return lead
        val show = playable.filter { key(it.name).let { name -> name in said || said in name } }.maxByOrNull { it.name.length }
        if (show != null) return rows(Places.SHOW + show.name)?.let { list -> list.firstOrNull { !heard(it.id) } ?: list.firstOrNull() }
        return episodes.firstOrNull { it.audio.isNotBlank() && said in key(it.title) } ?: lead
    }

    private fun key(text: String) = text.lowercase().filter(Char::isLetterOrDigit)

    companion object {
        /** A car is no place to scroll. */
        const val MOST = 60
        const val NEWEST = 30
        private const val DAY_MS = 86_400_000L

        // Read again only when it was written, a tap in the car should not wait for it.
        private var stamp = -1
        private var stored: List<Episode> = emptyList()

        @Synchronized private fun episodes(archive: Archive): List<Episode> {
            val now = archive.stamp
            if (now != stamp) { stored = archive.read(); stamp = now }
            return stored
        }

        /** Reads files. Never on the main thread. */
        fun read(archive: Archive): CarShelf {
            val prefs = archive.prefs
            val directory = restoreShows(prefs.getString("shows", null))
            val episodes = episodes(archive)
            val done = archive.ids("heard").toSet()
            val undone = archive.ids("unheard").toSet()
            val older = olderEpisodeIds(episodes, emptyMap())
            val auto = prefs.getBoolean("autoHeard", true)
            val progress = { id: String -> prefs.getLong("time.$id", 0L) }
            return CarShelf(episodes, directory + restoreSubscriptions(prefs.getString("rss", null), directory), archive.ids("following"),
                listOf("upnext", "saved", "history", "playlist").associateWith(archive::ids), archive.files(),
                prefs.getBoolean("hideHeard", false),
                { id -> resolveHeard(id, prefs.getBoolean("done.$id", false), done, undone, older, auto, progress(id) > STARTED_MS) }, progress)
        }
    }
}

/** "#422: The year in court" leaves more room for the year in court. */
internal fun short(title: String) = title.replace(count, "").ifBlank { title }
private val count = Regex("""^\s*#\s?\d+\s*[:.–—-]\s*""")

internal fun dayLabel(date: Long) =
    published(date).takeIf { it == tr(R.string.date_today) || it == tr(R.string.date_yesterday) } ?: tr(R.string.earlier)

/** The shelf as pages for the car. */
@OptIn(UnstableApi::class)
internal class CarPages(private val context: Context, private val shelf: CarShelf) {
    fun children(place: String): List<MediaItem>? = when (place) {
        Places.ROOT -> listOf(Places.TODAY, Places.SHOWS, Places.LIBRARY).map { folder(it) }
        Places.LIBRARY -> shelf.shelves().map { folder(it, trCount(R.plurals.episodes_count, shelf.rows(it).orEmpty().size)) }
        Places.SHOWS -> shelf.playable.let { all ->
            // Headings only where there are two kinds to tell apart.
            val split = all.any(shelf::follows) && !all.all(shelf::follows)
            all.map { show(it, if (!split) null else tr(if (shelf.follows(it)) R.string.subscriptions else R.string.more_shows)) }
        }
        Places.TODAY -> shelf.rows(place).orEmpty().map { ep ->
            row(ep, if (ep in shelf.begun) tr(R.string.continue_listening) else dayLabel(ep.date))
        }
        else -> place.startsWith(Places.SHOW).let { own -> shelf.rows(place)?.map { row(it, among = own) } }
    }

    fun item(id: String): MediaItem? = when {
        id == Places.ROOT || id in names -> folder(id)
        id.startsWith(Places.SHOW) -> shelf.shows.firstOrNull { it.name == id.removePrefix(Places.SHOW) }?.let { show(it) }
        else -> shelf.find(id)?.let { row(it) }
    }

    fun found(words: String): List<MediaItem> = shelf.search(words).let { (shows, episodes) -> shows.map { show(it, tr(R.string.shows)) } + episodes.map { row(it, tr(R.string.episodes)) } }

    private fun folder(place: String, below: String? = null): MediaItem {
        val (name, icon) = names[place]?.let { tr(it.first) to it.second } ?: ("Hörraum" to 0)
        val style = Bundle()
        if (place == Places.ROOT) {
            style.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            style.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        if (place == Places.SHOWS) style.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        // Plain symbols, drawn small and in the colours of the car.
        if (place == Places.LIBRARY) style.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM)
        val meta = MediaMetadata.Builder().setTitle(name).setSubtitle(below).setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS).setExtras(style)
        if (icon != 0) meta.setArtworkUri(Uri.Builder().scheme("android.resource").authority(context.packageName)
            .appendPath(context.resources.getResourceTypeName(icon)).appendPath(context.resources.getResourceEntryName(icon)).build())
        return MediaItem.Builder().setMediaId(place).setMediaMetadata(meta.build()).build()
    }

    private fun show(show: Show, group: String? = null) = MediaItem.Builder().setMediaId(Places.SHOW + show.name).setMediaMetadata(
        MediaMetadata.Builder().setTitle(show.name).setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST).setArtworkUri(Covers.uri(context, show.art))
            .setExtras(Bundle().apply { group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) } }).build()).build()

    /** Two short lines, read at a glance. On the page of its show an episode needs neither its name nor its cover again. */
    private fun row(ep: Episode, group: String? = null, among: Boolean = false): MediaItem {
        val at = shelf.progress(ep.id)
        val heard = shelf.heard(ep.id)
        val left = ep.duration - at
        val length = if (at > 0 && !heard && left > 0 && ep.duration > 0) tr(R.string.time_left, lengthLabel(left)) else lengthLabel(ep.duration)
        val extras = Bundle()
        if (group != null) extras.putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, group)
        // Nothing for the new ones: most are, and a dot on every line says nothing.
        if (heard) extras.putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED)
        else if (at > 0) extras.putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED)
        if (at > 0 && !heard && ep.duration > 0) extras.putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE, (at.toDouble() / ep.duration).coerceIn(0.0, 1.0))
        if (ep.id in shelf.files) extras.putLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS, MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
        return MediaItem.Builder().setMediaId(ep.id).setMediaMetadata(MediaMetadata.Builder().setTitle(short(ep.title))
            // Without it older cars leave our second line out and put the name of the show there.
            .setDisplayTitle(short(ep.title))
            .setArtist(ep.origin).setSubtitle(fields(if (among) published(ep.date) else ep.origin, length))
            .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
            .setArtworkUri(if (among) null else Covers.uri(context, shelf.cover(ep))).setExtras(extras).build()).build()
    }

    companion object {
        val names = mapOf(
            Places.TODAY to (R.string.tab_today to R.drawable.ic_car_today), Places.SHOWS to (R.string.shows to R.drawable.ic_car_shows),
            Places.LIBRARY to (R.string.tab_library to R.drawable.ic_car_library), Places.DOWNLOADS to (R.string.downloads to R.drawable.ic_car_downloads),
            Places.QUEUE to (R.string.queue to R.drawable.ic_car_queue), Places.SAVED to (R.string.saved to R.drawable.ic_car_saved),
            Places.HISTORY to (R.string.history to R.drawable.ic_car_history), Places.OWN to (R.string.own_recordings to R.drawable.ic_car_own))
    }
}
