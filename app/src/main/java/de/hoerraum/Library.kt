package de.hoerraum

import kotlinx.coroutines.flow.first
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import de.hoerraum.ai.deleteTranscript
import de.hoerraum.glass.GlassLook
import de.hoerraum.theme.CoverColours
import de.hoerraum.theme.Wallpaper
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import java.util.UUID
import java.util.concurrent.Executor
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Mark(val id: String, val time: Long) {
    override fun toString() = "$id:$time"
}

/** How long a speaker may take to start an episode before its own word counts again. */
private const val SPEAKER_PATIENCE = 12_000L

class Library(private val app: Application) : AndroidViewModel(app), Player.Listener {
    private val store = Archive(app)
    private val prefs = store.prefs
    private val writes = Mutex()
    private val fetchers = Dispatchers.IO.limitedParallelism(3)
    private val catalogFetchers = Dispatchers.IO.limitedParallelism(2)
    private var standing by mutableStateOf(if (prefs.getBoolean("plus", false)) Access.Plus else Access.Unknown)
    /** What the last check of the account said. That it is a FAZ+ account is still known after a restart, and nothing else about it. */
    internal var access: Access
        get() = standing
        set(value) {
            standing = value
            when (value) {
                Access.Plus -> prefs.edit().putBoolean("plus", true).apply()
                Access.Free, Access.SignedOut -> prefs.edit().remove("plus").apply()
                else -> Unit
            }
        }

    /** An article asks for the login although there was one: it has run out. */
    internal fun loginExpired() {
        standing = Access.Unknown
        prefs.edit().remove("plus").apply()
    }
    private var directoryShows by mutableStateOf(stations)
    private var subscriptions by mutableStateOf(emptyList<Show>())
    val shows by derivedStateOf { directoryShows + subscriptions }
    val catalogShows get() = directoryShows.filter { it.page != FAZ_PODCASTS }.distinctBy { it.page }
    private val catalogReady = CompletableDeferred<Unit>()
    private val listingJobs = mutableMapOf<String, Job>()
    private var requestedFullRefresh = false
    private var lastAttempt = 0L
    private var refreshJob: Job? = null
    var manualRefresh by mutableStateOf(false)
        private set
    private val downloads = Downloads(app)
    private val offlineChanges = Mutex()
    private var loaded = false
    /** The saved playlist has been looked at. Before that, no current episode means nothing yet. */
    var restored by mutableStateOf(false)
        private set
    private var controller: MediaController? = null
    private val connection = MediaController.Builder(app,
        SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()

    var episodes by mutableStateOf<List<Episode>>(emptyList())
        private set
    var syncing by mutableStateOf(true)
        private set
    var errors by mutableStateOf<Set<String>>(emptySet())
        private set
    var saved by mutableStateOf(store.ids("saved"))
        private set
    private var heard by mutableStateOf(store.ids("heard").toSet())
    private var unheard by mutableStateOf(store.ids("unheard").toSet())
    var heardVersion by mutableIntStateOf(0)
        private set
    var autoHeard by mutableStateOf(prefs.getBoolean("autoHeard", true))
        private set
    var swipeStart by mutableStateOf(swipeAction(prefs.getString("swipeStart", null), defaultSwipeStart))
        private set
    var swipeEnd by mutableStateOf(swipeAction(prefs.getString("swipeEnd", null), defaultSwipeEnd))
        private set
    var swipeEnabled by mutableStateOf(prefs.getBoolean("swipeEnabled", true))
        private set
    var hideHeard by mutableStateOf(prefs.getBoolean("hideHeard", false))
        private set
    var todayDownloads by mutableStateOf(prefs.getBoolean("todayDownloads", true))
        private set
    var wifiOnlyDownloads by mutableStateOf(prefs.getBoolean("wifiOnlyDownloads", false))
        private set
    var following by mutableStateOf(store.ids("following"))
        private set
    var links by mutableStateOf(store.ids("links").mapNotNull(::publisherLink).distinct())
        private set
    var marks by mutableStateOf(store.ids("marks").mapNotNull {
        val time = it.substringAfter(':').toLongOrNull() ?: return@mapNotNull null
        Mark(it.substringBefore(':'), time)
    })
        private set
    var night by mutableIntStateOf(prefs.getInt("night", 0))
        private set
    var glass by mutableStateOf(GlassLook().let { GlassLook.of(prefs.getBoolean("glass.liquid", it.liquid),
        prefs.getFloat("glass.tint", prefs.getFloat("glass", it.tint)), prefs.getFloat("glass.bend", it.bend),
        prefs.getFloat("glass.blur", it.blur), prefs.getFloat("glass.fringe", it.fringe),
        prefs.getFloat("glass.sway", it.sway)) })
        private set
    var haptics by mutableIntStateOf(prefs.getInt("haptics", 2))
        private set
    fun changeHaptics(level: Int) {
        haptics = level
        Haptics.choose(level)
        prefs.edit().putInt("haptics", level).apply()
        Haptics.play(Buzz.On)
    }
    var defaultSpeed by mutableFloatStateOf(prefs.getFloat("speed", 1f))
        private set
    var showSpeeds by mutableStateOf(decodeShowSpeeds(prefs.getString("showSpeeds", null)))
        private set
    var speed by mutableFloatStateOf(prefs.getFloat("speed", 1f))
        private set
    fun showSpeed(show: String): Float? = showSpeeds[show]
    fun effectiveSpeedFor(show: String?): Float = effectiveSpeed(show, defaultSpeed, showSpeeds, casting = false)
    private fun currentShowName(): String? = current?.takeUnless { it.local }?.show?.takeIf(::isValidShowKey)
    private fun syncActiveSpeed() {
        speed = effectiveSpeed(currentShowName(), defaultSpeed, showSpeeds, casting = false)
    }
    var autoQueue by mutableStateOf(prefs.getBoolean("autoQueue", true))
        private set
    fun toggleAutoQueue() {
        autoQueue = !autoQueue
        prefs.edit().putBoolean("autoQueue", autoQueue).apply()
    }
    var voiceBoost by mutableStateOf(prefs.getBoolean("voiceBoost", false))
        private set
    var silence by mutableStateOf(prefs.getBoolean("silence", false))
        private set
    var lastSleepTimer by mutableIntStateOf(prefs.getInt("sleep.last", 0))
        private set
    fun rememberSleepTimer(minutes: Int) {
        if (minutes == 0) return
        lastSleepTimer = minutes
        prefs.edit().putInt("sleep.last", minutes).apply()
    }
    var history by mutableStateOf(store.ids("history"))
        private set
    var offline by mutableStateOf<Set<String>>(emptySet())
        private set
    var downloadProgress by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    var failedDownloads by mutableStateOf<Set<String>>(emptySet())
        private set
    var currentId by mutableStateOf<String?>(null)
        private set
    private val episodeIndex by derivedStateOf { episodes.associateBy { it.id } }
    val current get() = find(currentId)
    private val covers by derivedStateOf { shows.associate { it.name to it.art } }
    fun showArt(name: String) = covers[name].orEmpty()
    var queue by mutableStateOf<List<String>>(store.ids("upnext"))
        private set
    var playing by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var playbackError by mutableStateOf<String?>(null)
        private set
    var sharedUrl by mutableStateOf<String?>(null)
    /** The show a tapped notification asks for. */
    var openShow by mutableStateOf<String?>(null)
    @Volatile internal var visible = false
    private var wantsNews by mutableStateOf(prefs.getBoolean("news", true))
    private var newsAllowed by mutableStateOf(News.allowed(app))
    val news get() = wantsNews && newsAllowed
    /** Asked once by itself, as soon as there is a show to tell about. After that only the switch asks. */
    val askForNews get() = wantsNews && following.isNotEmpty() && !newsAllowed && !News.permitted(app) &&
        !prefs.getBoolean("newsAsked", false)
    fun newsAsked() = prefs.edit().putBoolean("newsAsked", true).apply()
    fun checkNews() { newsAllowed = News.allowed(app) }
    fun changeNews(on: Boolean) {
        wantsNews = on
        prefs.edit().putBoolean("news", on).apply()
    }
    var publisherEpisodes by mutableStateOf<Map<String, List<PublisherEpisode>>>(emptyMap())
        private set
    private val olderIds by derivedStateOf { olderEpisodeIds(episodes, publisherEpisodes) }
    var publisherLoading by mutableStateOf<Set<String>>(emptySet())
        private set
    var publisherFailed by mutableStateOf<Set<String>>(emptySet())
        private set
    private val publisherFresh = mutableMapOf<String, Long>()

    private val completionListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key?.startsWith("done.") == true) heardVersion++
        // The car and the notification change these too.
        if (key == "saved") saved = store.ids("saved")
        if (key == "speed") {
            defaultSpeed = prefs.getFloat("speed", 1f)
            syncActiveSpeed()
        }
        if (key == "showSpeeds") {
            showSpeeds = decodeShowSpeeds(prefs.getString("showSpeeds", null))
            syncActiveSpeed()
        }
        if (key == "suggested") suggestedState = store.ids("suggested").toSet()
    }

    init {
        Haptics.start(app, haptics)
        prefs.registerOnSharedPreferenceChangeListener(completionListener)
        connection.addListener({
            try {
                controller = connection.get().also { it.addListener(this) }
                if (loaded) restore()
            } catch (_: Exception) { notice(tr(R.string.player_unavailable)) }
        }, Executor { viewModelScope.launch { it.run() } })
        viewModelScope.launch {
            CatalogRefresh.attach(this@Library)
            // The largest file by far, and the first thing on screen: read it beside everything else.
            val stored = async(Dispatchers.IO) { store.read() to store.files() }
            val directory = withContext(Dispatchers.IO) { restoreShows(prefs.getString("shows", null)) }
            directoryShows = directory
            subscriptions = restoreSubscriptions(prefs.getString("rss", null), directory)
            val cached = async(Dispatchers.IO) {
                directory.filter { it.page != FAZ_PODCASTS }.distinctBy { it.page }.mapNotNull { show ->
                    store.cachedListing(show)?.let { show.name to it }
                }.toMap()
            }
            val (cache, localFiles) = stored.await()
            downloadProgress = downloads.pendingIds().associateWith { WAITING }
            offline = localFiles
            episodes = (episodes + cache).distinctBy { it.id }
            launch { observeDownloads() }
            loaded = true
            restore()
            val listings = cached.await()
            publisherEpisodes = listings.mapValues { it.value.episodes }
            publisherFresh.putAll(listings.mapValues { it.value.fetched })
            catalogReady.complete(Unit)
            syncing = false
            if (requestedFullRefresh) refresh() else {
                catalogShows.filter { it.name in following }.forEach { loadPublisher(it) }
                refreshIfStale()
            }
        }
    }

    /** The service handles background playback. Only visible controls need a ticking clock. */
    suspend fun trackPosition() {
        while (currentCoroutineContext().isActive) {
            controller?.let { position = it.currentPosition.coerceAtLeast(0) }
            delay(500)
        }
    }

    private fun restore() {
        val player = controller ?: return
        if (player.mediaItemCount == 0) {
            val playlist = store.ids("playlist").mapNotNull(::find).filter { it.audio.isNotBlank() }
            val first = playlist.firstOrNull()
            if (first != null) {
                player.setMediaItems(playlist.map(::item), 0, progress(first.id))
                val remote = player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE
                player.setPlaybackSpeed(effectiveSpeed(first.takeUnless { it.local }?.show, defaultSpeed, showSpeeds, remote))
            }
        }
        if (player.mediaItemCount > 0) reflect(player)
        restored = true
    }

    fun notice(message: String) = Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    fun find(id: String?) = id?.let { episodeIndex[it] }
    fun progress(id: String) = prefs.getLong("time.$id", 0L)
    fun done(id: String) = prefs.getBoolean("done.$id", false)
    fun isHeard(id: String, page: String = ""): Boolean {
        heardVersion
        val started = progress(id) > STARTED_MS || page.isNotEmpty() && plusPosition(page) > STARTED_MS
        return resolveHeard(id, done(id), heard, unheard, olderIds, autoHeard, started)
    }
    fun byId(ids: Collection<String>) = ids.mapNotNull(::find)
    suspend fun offlineBytes() = withContext(Dispatchers.IO) { offline.sumOf { store.file(it).length() } }
    suspend fun captions(ep: Episode) = withContext(Dispatchers.IO) { store.captions(ep) }

    fun plusPosition(page: String) = prefs.getLong("plus.time.$page", 0L)

    fun savePlusPosition(session: PublisherSession) {
        if (!session.playable || session.durationMs <= 0 || !session.started || session.seekMs != null) return
        val value = resumePosition(session.positionMs, session.durationMs)
        val page = session.page
        if (plusPosition(page) != value) prefs.edit().putLong("plus.time.$page", value).apply()
    }

    private fun persist() {
        val snapshot = episodes
        viewModelScope.launch {
            try {
                writes.withLock { withContext(Dispatchers.IO) { store.write(snapshot) } }
            } catch (_: java.io.IOException) { notice(tr(R.string.library_not_saved)) }
        }
    }

    fun loadPublisherAll(force: Boolean = false) {
        viewModelScope.launch {
            catalogReady.await()
            catalogShows.sortedBy { it.name !in following }.forEach { requestListing(it, force) }
        }
    }

    fun loadPublisher(show: Show, force: Boolean = false) {
        viewModelScope.launch {
            catalogReady.await()
            requestListing(show, force)
        }
    }

    // Only one fetch per listing. Pull-to-refresh joins a running request for the same show.
    private fun requestListing(show: Show, force: Boolean): Job? {
        if (show.custom || show.page == FAZ_PODCASTS) return null
        listingJobs[show.name]?.let { return it }
        if (!force && isFresh(publisherFresh[show.name] ?: 0L, System.currentTimeMillis())) return null
        val hadEntries = !publisherEpisodes[show.name].isNullOrEmpty()
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            publisherLoading = publisherLoading + show.name
            publisherFailed = publisherFailed - show.name
            try {
                val listing = withContext(catalogFetchers) {
                    val entries = readPublisherEpisodes(show)
                    if (entries.isEmpty() && hadEntries) throw java.io.IOException("Keine Episoden in der Antwort")
                    val result = Listing(System.currentTimeMillis(), entries)
                    try { store.cacheListing(show, result) } catch (_: java.io.IOException) { }
                    result
                }
                if (publisherEpisodes[show.name] != listing.episodes) {
                    publisherEpisodes = publisherEpisodes + (show.name to listing.episodes)
                }
                publisherFresh[show.name] = listing.fetched
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { publisherFailed = publisherFailed + show.name }
            finally {
                publisherLoading = publisherLoading - show.name
                listingJobs.remove(show.name)
            }
        }
        listingJobs[show.name] = job
        job.start()
        return job
    }

    fun refreshIfStale() {
        val now = System.currentTimeMillis()
        if (!loaded || syncing || now - lastAttempt in 0 until 60_000L) return
        if (episodes.none { !it.local } || !isFresh(prefs.getLong("refresh", 0), now)) startRefresh()
    }

    fun refresh() {
        manualRefresh = true
        requestedFullRefresh = true
        if (!syncing) startRefresh()
    }

    internal suspend fun shelf() = withContext(Dispatchers.Main.immediate) {
        catalogReady.await()
        Shelf(episodes, publisherEpisodes)
    }

    /** Use the current library while the activity is retained, even when stopped. */
    internal suspend fun refreshForWorker(): Boolean = withContext(Dispatchers.Main.immediate) {
        catalogReady.await()
        if (!viewModelScope.isActive) return@withContext false
        if (!syncing) startRefresh()
        val job = refreshJob ?: return@withContext false
        val pages = catalogShows.mapNotNull { requestListing(it, false) }
        job.join()
        pages.joinAll()
        writes.withLock { /* Await the last queued archive write. */ }
        !job.isCancelled && viewModelScope.isActive && shows.any { it.feed.isNotEmpty() && it.name !in errors }
    }

    private fun startRefresh() {
        syncing = true
        lastAttempt = System.currentTimeMillis()
        errors = emptySet()
        refreshJob = viewModelScope.launch {
            try {
                val failed = mutableSetOf<String>()
                val initial = directoryShows
                val directory = listOf(::readDirectoryPages, ::readDirectoryFeeds).map { source ->
                    async {
                        try { withContext(catalogFetchers) { source() } }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed += "Podcast-Verzeichnis"; emptyList() }
                    }
                }
                // Do not wait for directory providers before updating existing RSS feeds.
                val existing = async { refreshFeeds(initial + subscriptions, failed) }
                val preloaded = if (requestedFullRefresh) {
                    catalogShows.associate { it.page to requestListing(it, true) }
                } else emptyMap()
                val merged = mergeShows(initial, directory.awaitAll().flatten().filter { candidate ->
                    subscriptions.none { it.name == candidate.name || it.feed == candidate.feed }
                })
                if (merged != initial) {
                    directoryShows = merged
                    prefs.edit().putString("shows", encodeShows(merged)).apply()
                }
                val known = initial.mapTo(hashSetOf()) { it.feed }
                val added = merged.filter { it.feed.isNotEmpty() && it.feed !in known }
                val newFeeds = async { refreshFeeds(added, failed) }
                val newPages = catalogShows.filter { show -> initial.none { it.page == show.page } }
                val plusJobs = if (requestedFullRefresh) emptyList() else
                    newPages.mapNotNull { requestListing(it, false) }
                existing.await()
                newFeeds.await()
                plusJobs.joinAll()
                if (requestedFullRefresh) {
                    catalogShows.mapNotNull { preloaded[it.page] ?: requestListing(it, true) }.joinAll()
                    failed.addAll(publisherFailed)
                }
                errors = failed.toSet()
                if (failed.isEmpty()) prefs.edit().putLong("refresh", System.currentTimeMillis()).apply()
                if (requestedFullRefresh && failed.isNotEmpty()) notice(tr(R.string.refresh_partly))
            } finally {
                requestedFullRefresh = false
                manualRefresh = false
                syncing = false
            }
        }
    }

    private suspend fun refreshFeeds(batch: List<Show>, failed: MutableSet<String>) {
        val fresh = mutableListOf<Episode>()
        val cacheWasEmpty = episodes.none { !it.local }
        coroutineScope {
            batch.filter { it.feed.isNotEmpty() }.sortedBy { it.name !in following }.forEach { show ->
                launch {
                    try {
                        var art = show.art
                        val entries = withContext(fetchers) {
                            if (show.custom) readRss(show).also { art = it.show.art.ifBlank { art } }.episodes else readFeed(show)
                        }
                        if (show.custom && show !in subscriptions) return@launch
                        if (art != show.art) {
                            subscriptions = subscriptions.map { if (it == show) it.copy(art = art) else it }
                            saveSubscriptions()
                        }
                        if (entries.isEmpty()) throw java.io.IOException()
                        if (fresh.isEmpty() && episodes.none { !it.local }) {
                            episodes = mergeFeeds(episodes, entries, emptySet())
                            persist()
                        }
                        fresh.addAll(entries)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed += show.name }
                }
            }
        }
        // A subscription may have been removed while the other feeds were loading.
        val active = subscriptions.mapTo(hashSetOf()) { it.name }
        val merged = mergeFeeds(episodes, fresh.filter { it.page.isNotEmpty() || it.show in active }, pinnedIds())
        if (merged != episodes || fresh.isNotEmpty() && cacheWasEmpty) {
            episodes = merged
            persist()
        }
    }

    private fun pinnedIds() = (saved + history + queue + offline + downloadProgress.keys +
        marks.map { it.id } + heard + unheard + listOfNotNull(currentId)).toSet()

    private fun saveSubscriptions() {
        prefs.edit().putString("rss", encodeSubscriptions(subscriptions))
            .putString("following", following.joinToString("\n")).apply()
    }

    suspend fun subscribe(raw: String): Show {
        catalogReady.await()
        val url = rssUrl(raw)
        require(url.isNotBlank())
        fun existing() = shows.firstOrNull { it.feed == url }?.also {
            if (it.name !in following) follow(it)
        }
        existing()?.let { return it }
        val podcast = withContext(fetchers) { readRss(Show("", url, "")) }
        existing()?.let { return it }
        val name = uniqueShowName(podcast.show.name, shows.map { it.name })
        val show = podcast.show.copy(name = name)
        subscriptions = listOf(show) + subscriptions
        following = listOf(name) + following
        saveSubscriptions()
        episodes = mergeFeeds(episodes, podcast.episodes.map { it.copy(show = name) }, pinnedIds())
        persist()
        return show
    }

    fun removeSubscription(show: Show) {
        if (show !in subscriptions) return
        subscriptions = subscriptions - show
        following = following - show.name
        errors = errors - show.name
        setShowRate(show.name, null)
        saveSubscriptions()
        val pinned = pinnedIds()
        episodes = episodes.filter { it.show != show.name || it.id in pinned }
        persist()
    }

    fun save(ep: Episode) {
        saved = if (ep.id in saved) saved - ep.id else listOf(ep.id) + saved
        store.save("saved", saved)
    }

    private fun saveListeningState() = prefs.edit()
        .putString("heard", heard.joinToString("\n"))
        .putString("unheard", unheard.joinToString("\n"))

    internal var lastChange by mutableStateOf<ListeningChange?>(null)

    private fun rememberListening(id: String, value: Boolean) {
        val manual = when (id) {
            in heard -> true
            in unheard -> false
            else -> null
        }
        lastChange = ListeningChange(id, value, manual, done(id))
    }

    internal fun undoListening(change: ListeningChange) {
        if (change !== lastChange) return
        lastChange = null
        val id = change.id
        heard = if (change.manual == true) heard + id else heard - id
        unheard = if (change.manual == false) unheard + id else unheard - id
        heardVersion++
        val editor = saveListeningState()
        if (!change.heard && change.completed) editor.putBoolean("done.$id", true)
        editor.apply()
    }

    fun markHeard(id: String) {
        rememberListening(id, true)
        heard = heard + id
        unheard = unheard - id
        heardVersion++
        saveListeningState().apply()
    }

    fun markUnheard(id: String) {
        rememberListening(id, false)
        heard = heard - id
        unheard = unheard + id
        heardVersion++
        saveListeningState().putBoolean("done.$id", false).apply()
    }

    fun toggleAutoHeard() {
        autoHeard = !autoHeard
        heardVersion++
        prefs.edit().putBoolean("autoHeard", autoHeard).apply()
    }

    fun configureSwipeStart(action: SwipeAction) {
        swipeStart = action
        prefs.edit().putString("swipeStart", action.id).apply()
    }

    fun configureSwipeEnd(action: SwipeAction) {
        swipeEnd = action
        prefs.edit().putString("swipeEnd", action.id).apply()
    }

    fun toggleSwipe() {
        swipeEnabled = !swipeEnabled
        prefs.edit().putBoolean("swipeEnabled", swipeEnabled).apply()
    }

    fun toggleHideHeard() {
        hideHeard = !hideHeard
        prefs.edit().putBoolean("hideHeard", hideHeard).apply()
    }

    fun toggleTodayDownloads() {
        todayDownloads = !todayDownloads
        prefs.edit().putBoolean("todayDownloads", todayDownloads).apply()
    }

    fun toggleWifiOnlyDownloads() {
        val on = !wifiOnlyDownloads
        wifiOnlyDownloads = on
        prefs.edit().putBoolean("wifiOnlyDownloads", on).apply()
        val pending = (downloadProgress.keys - offline).toList()
        if (pending.isNotEmpty()) {
            viewModelScope.launch {
                writes.withLock { withContext(Dispatchers.IO) { downloads.reapply(pending, on) } }
            }
        }
    }

    fun follow(show: Show) {
        following = if (show.name in following) following - show.name else listOf(show.name) + following
        store.save("following", following)
    }

    fun linkEpisode(url: String): PublisherEpisode {
        val match = publisherEpisodes.values.firstNotNullOfOrNull { list -> list.find { it.page == url } }
        if (match != null) return match
        val show = prefs.getString("show.$url", null).orEmpty()
        return PublisherEpisode(url, prefs.getString("title.$url", null) ?: linkLabel(url),
            show, url, shows.firstOrNull { it.name == show }?.art.orEmpty())
    }

    fun toggleLink(episode: PublisherEpisode) {
        if (episode.page in links) removeLink(episode.page) else saveLink(episode.page, episode)
    }

    fun saveLink(url: String, episode: PublisherEpisode? = null) {
        val safe = publisherLink(url) ?: return notice(tr(R.string.faz_need_link))
        if (episode != null) prefs.edit().putString("title.$safe", episode.title)
            .putString("show.$safe", episode.show).apply()
        links = (listOf(safe) + links).distinct()
        store.save("links", links)
    }

    fun removeLink(url: String) {
        prefs.edit().remove("title.$url").remove("show.$url").apply()
        links = links - url
        store.save("links", links)
    }

    fun bookmark() {
        val id = currentId ?: return
        val mark = Mark(id, position / 1000 * 1000)
        marks = (listOf(mark) + marks).distinct()
        store.save("marks", marks.map { it.toString() })
        notice(tr(R.string.mark_saved))
    }

    fun removeMark(mark: Mark) {
        marks = marks - mark
        store.save("marks", marks.map { it.toString() })
    }

    fun appearance(choice: Int) {
        night = choice
        prefs.edit().putInt("night", choice).apply()
    }

    /** [keep] is false while a slider is still moving, so a drag is written once. */
    fun changeGlass(value: GlassLook, keep: Boolean = true) {
        glass = value
        if (keep) prefs.edit().putBoolean("glass.liquid", value.liquid).putFloat("glass.tint", value.tint)
            .putFloat("glass.bend", value.bend).putFloat("glass.blur", value.blur).putFloat("glass.fringe", value.fringe)
            .putFloat("glass.sway", value.sway).apply()
    }

    /** The full player with its keys under the bar, instead of as glass over the cover. */
    var classicPlayer by mutableStateOf(prefs.getBoolean("player.classic", false))
        private set

    fun choosePlayer(classic: Boolean) {
        classicPlayer = classic
        prefs.edit().putBoolean("player.classic", classic).apply()
    }

    /** Where the colours come from: the covers, the phone, or one chosen by hand. */
    var accent by mutableStateOf(prefs.getString("accent", null) ?: CoverColours)
        private set
    /** The last colour chosen by hand, for the way back to it. */
    val ownAccent get() = prefs.getString("accent.own", null) ?: accent.takeIf { it != CoverColours && it != Wallpaper }.orEmpty()
    /** Cover and name of what the FAZ+ player shows. */
    var plusShow by mutableStateOf<Pair<String, String>?>(null)
    /** The cover the whole app takes its colour from: what plays, or the first show that is followed. */
    val colourCover: Pair<String, String> get() = if (!restored && plusShow == null) lastCover else plusShow
        ?: current?.let { it.artwork(this) to it.show }
        ?: shows.firstOrNull { it.name in following }?.let { it.art to it.name } ?: ("" to "")

    /** The one from last time, so the app does not start in another colour while everything is read. */
    private val lastCover = prefs.getString("colour.cover", null).orEmpty().let { it.substringBefore('\n') to it.substringAfter('\n', "") }

    fun keepColour() {
        if (restored) prefs.edit().putString("colour.cover", colourCover.let { it.first + "\n" + it.second }).apply()
    }

    fun chooseAccent(id: String, keep: Boolean = true) {
        accent = id
        if (!keep) return
        prefs.edit().putString("accent", id).apply {
            if (id != CoverColours && id != Wallpaper) putString("accent.own", id)
        }.apply()
    }

    private fun item(ep: Episode): MediaItem = playItem(getApplication(), ep, store.location(ep), ep.artwork(this))

    /** It plays on a speaker in the Wi-Fi, not on this phone. */
    var casting by mutableStateOf(false)
        private set
    /** Asked for on a speaker, which needs a moment. Until it answers it still reports the last one, or nothing. */
    private var awaited: String? = null
    private var waiting: Job? = null

    private fun await(id: String?) {
        awaited = id
        waiting?.cancel()
        waiting = if (id == null) null else viewModelScope.launch {
            delay(SPEAKER_PATIENCE)
            awaited = null
            controller?.let(::reflect)
        }
    }

    private fun reflect(player: Player) {
        val remote = player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE
        if (remote != casting) {
            casting = remote
            await(if (remote) currentId else null)
        }
        if (awaited != null) {
            if (player.currentMediaItem?.mediaId != awaited) {
                currentId = awaited
                buffering = true
                return
            }
            await(null)
        }
        val previousId = currentId
        currentId = player.currentMediaItem?.mediaId
        position = player.currentPosition.coerceAtLeast(0)
        duration = player.duration.takeIf { it > 0 } ?: current?.duration ?: 0L
        playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null
        buffering = player.playbackState == Player.STATE_BUFFERING
        // A speaker only knows speeds up to 2, and none while it loads. The choice itself stays.
        speed = if (!remote) player.playbackParameters.speed
            else effectiveSpeed(currentShowName(), defaultSpeed, showSpeeds, casting = false)
        if (currentId != null) {
            val next = ((player.currentMediaItemIndex + 1) until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
            if (next != queue) { queue = next; store.save("upnext", next) }
            if (previousId != currentId) history = (listOfNotNull(currentId) + store.ids("history")).distinct().take(100)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) { reflect(player) }
    override fun onPlayerError(error: PlaybackException) {
        playbackError = if (current?.local == true) tr(R.string.file_missing)
            else tr(R.string.play_failed)
        playing = false
        buffering = false
        notice(playbackError!!)
    }

    /** False when nothing could be started, so no player opens for it. */
    fun play(ep: Episode, offset: Long? = null): Boolean {
        if (ep.audio.isBlank()) return false
        val player = controller ?: run {
            notice(tr(R.string.player_starting))
            return false
        }
        playbackError = null
        if (casting && ep.local) {
            notice(tr(R.string.own_phone_only))
            return false
        }
        if (ep.id != currentId || player.playbackState == Player.STATE_IDLE || player.playerError != null) {
            val start = offset ?: if (ep.id == currentId) position else progress(ep.id)
            val next = upNext(ep, currentId, queue, suggested, autoQueue, episodes, ::find, ::isHeard)
            suggested = next.suggested
            player.setMediaItems((listOf(ep) + next.episodes).map(::item), 0, start)
            if (casting) { position = start; await(ep.id) }
        } else if (offset != null || player.playbackState == Player.STATE_ENDED) {
            player.seekTo(offset ?: 0)
        }
        val epShow = ep.takeUnless { it.local }?.show
        val applied = effectiveSpeed(epShow, defaultSpeed, showSpeeds, casting)
        speed = if (casting) effectiveSpeed(epShow, defaultSpeed, showSpeeds, casting = false) else applied
        player.setPlaybackSpeed(applied)
        player.prepare()
        player.play()
        reflect(player)
        return true
    }

    /** "Spiel den Frühdenker auf Hörraum". The service knows what is meant, as it does in the car. */
    fun playSpoken(words: String) {
        viewModelScope.launch {
            val player = snapshotFlow { restored }.first { it }.let { controller } ?: return@launch
            player.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(words).build()).build())
            player.prepare()
            player.play()
        }
    }

    fun toggle(ep: Episode) {
        if (ep.id == currentId && playing) controller?.pause() else play(ep)
    }

    fun pause() { controller?.pause() }

    fun seek(ms: Long) {
        position = ms.coerceIn(0L, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        controller?.seekTo(position)
    }

    fun setRate(rate: Float) {
        val clean = normalizeSpeed(rate)
        defaultSpeed = clean
        prefs.edit().putFloat("speed", clean).apply()
        val activeShow = currentShowName()
        if (activeShow == null || activeShow !in showSpeeds) {
            val applied = effectiveSpeed(activeShow, clean, showSpeeds, casting)
            speed = if (casting) clean else applied
            controller?.setPlaybackSpeed(applied)
        }
    }

    fun setShowRate(show: String, rate: Float?) {
        val updated = updateShowSpeed(showSpeeds, show, rate)
        if (updated == showSpeeds) return
        showSpeeds = updated
        val encoded = encodeShowSpeeds(updated)
        prefs.edit().apply {
            if (encoded.isEmpty()) remove("showSpeeds") else putString("showSpeeds", encoded)
        }.apply()
        if (currentShowName() == show) {
            val applied = effectiveSpeed(show, defaultSpeed, updated, casting)
            speed = if (casting) effectiveSpeed(show, defaultSpeed, updated, casting = false) else applied
            controller?.setPlaybackSpeed(applied)
        }
    }

    fun toggleVoiceBoost() {
        voiceBoost = !voiceBoost
        prefs.edit().putBoolean("voiceBoost", voiceBoost).apply()
        PlaybackService.setVoiceBoost(voiceBoost)
    }

    fun toggleSilence() {
        silence = !silence
        prefs.edit().putBoolean("silence", silence).apply()
        PlaybackService.skipSilence(silence)
    }

    fun canPlayNext(ep: Episode): Boolean =
        ep.audio.isNotEmpty() && canPlayNext(ep.id, currentId, queue, suggested)

    fun playNext(ep: Episode) {
        if (currentId == ep.id || ep.audio.isEmpty()) return
        if (casting && ep.local) return notice(tr(R.string.own_phone_only))
        val at = queue.indexOf(ep.id)
        suggested = suggested - ep.id
        if (at == 0) return
        queue = insertPlayNext(queue, ep.id)
        store.save("upnext", queue)
        controller?.takeIf { currentId != null }?.let {
            val first = it.currentMediaItemIndex + 1
            if (at > 0) it.moveMediaItem(first + at, first)
            else it.addMediaItem(first, item(ep))
        }
    }

    fun enqueue(ep: Episode) {
        if (currentId == ep.id || ep.audio.isEmpty()) return
        if (casting && ep.local) return notice(tr(R.string.own_phone_only))
        if (ep.id in queue) { removeQueue(ep.id); return }
        val at = ownPlace(queue, suggested)
        queue = queue.toMutableList().apply { add(at, ep.id) }
        store.save("upnext", queue)
        controller?.takeIf { currentId != null }?.let { it.addMediaItem(it.currentMediaItemIndex + 1 + at, item(ep)) }
    }

    fun removeQueue(id: String) {
        val index = queue.indexOf(id)
        if (index < 0) return
        queue = queue - id
        suggested = suggested - id
        store.save("upnext", queue)
        controller?.takeIf { currentId != null }?.let { it.removeMediaItem(it.currentMediaItemIndex + index + 1) }
    }

    /** Puts [id] in front of [before], or at the end. Named by neighbour, because a list on screen can leave out unknown ids. */
    fun moveQueue(id: String, before: String?) {
        val at = queue.indexOf(id)
        if (at < 0 || id == before) return
        val rest = queue - id
        val target = before?.let(rest::indexOf)?.takeIf { it >= 0 } ?: rest.size
        suggested = suggested - id
        if (at == target) return
        queue = rest.toMutableList().apply { add(target, id) }
        store.save("upnext", queue)
        controller?.takeIf { currentId != null }?.let {
            val first = it.currentMediaItemIndex + 1
            it.moveMediaItem(first + at, first + target)
        }
    }

    fun clearQueue() {
        if (queue.isEmpty()) return
        val count = queue.size
        queue = emptyList()
        suggested = emptySet()
        store.save("upnext", queue)
        controller?.takeIf { currentId != null }?.let {
            val first = it.currentMediaItemIndex + 1
            it.removeMediaItems(first, minOf(first + count, it.mediaItemCount))
        }
    }

    /** Queued by the app to keep playing, not by the listener. Only the ids still in the queue matter. */
    private var suggestedState by mutableStateOf(store.ids("suggested").toSet())
    private var suggested: Set<String>
        get() = suggestedState
        set(value) {
            if (suggestedState == value) return
            suggestedState = value
            store.save("suggested", value)
        }

    private suspend fun observeDownloads() {
        var finished: Set<UUID>? = null
        downloads.states.collect { state ->
            if (finished != state.finished) {
                finished = state.finished
                offlineChanges.withLock {
                    val files = withContext(Dispatchers.IO) { store.files() }
                    val added = files - offline
                    offline = files
                    added.mapNotNull(::find).forEach(::updateQueueLocation)
                }
            }
            downloadProgress = state.active
            failedDownloads = state.failed - offline
        }
    }

    fun download(ep: Episode) {
        if (ep.id in downloadProgress) downloads.cancel(ep.id) else downloadAll(listOf(ep))
    }

    fun downloadAll(items: List<Episode>) {
        val batch = pendingEpisodes(items, offline, downloadProgress.keys)
        if (batch.isEmpty()) return
        val wifiOnly = wifiOnlyDownloads
        viewModelScope.launch {
            // Wait for a newly subscribed or recently refreshed feed to reach the archive.
            writes.withLock { withContext(Dispatchers.IO) { batch.forEach { downloads.enqueue(it, wifiOnly) } } }
        }
    }

    fun cancelDownloads(ids: Collection<String>) {
        ids.filter { it in downloadProgress }.forEach(downloads::cancel)
    }

    private fun updateQueueLocation(ep: Episode) {
        val player = controller ?: return
        // A speaker streams either way, and the way back to the phone looks for the file itself.
        if (casting) return
        val index = queue.indexOf(ep.id)
        if (index >= 0 && currentId != null) player.replaceMediaItem(player.currentMediaItemIndex + 1 + index, item(ep))
        if (currentId == ep.id) {
            val resume = playing && ep.id in offline
            val positionMs = player.currentPosition.coerceAtLeast(0)
            // Release the local file descriptor without starting a mobile stream on deletion.
            if (ep.id !in offline) {
                player.pause()
                player.stop()
            } else playbackError = null
            player.setMediaItems((listOf(ep) + byId(queue)).map(::item), 0, positionMs)
            if (resume) { player.prepare(); player.play() }
        }
    }

    fun deleteDownload(ep: Episode) {
        if (ep.local || ep.id !in offline) return
        viewModelScope.launch {
            offlineChanges.withLock {
                if (ep.id !in offline) return@withLock
                try {
                    store.removeDownload(ep.id)
                } catch (_: java.io.IOException) {
                    notice(tr(R.string.download_not_removed))
                    return@withLock
                }
                offline = offline - ep.id
                updateQueueLocation(ep)
            }
            // Artwork often belongs to the entire podcast. Evict only episode-specific covers.
            if (ep.art.isNotBlank() && shows.none { it.art == ep.art } &&
                episodes.none { it.id != ep.id && it.art == ep.art } &&
                publisherEpisodes.values.none { list -> list.any { it.art == ep.art } }) {
                withContext(Dispatchers.IO) {
                    val loader = coil3.SingletonImageLoader.get(app)
                    loader.memoryCache?.let { cache ->
                        cache.keys.filter { it.key == ep.art }.forEach { cache.remove(it) }
                    }
                    try { loader.diskCache?.remove(ep.art) }
                    catch (_: java.io.IOException) {
                        withContext(Dispatchers.Main) { notice(tr(R.string.cover_not_removed)) }
                    }
                }
            }
        }
    }

    fun addRecording(uri: Uri, onImported: (Episode) -> Unit) {
        if (uri.scheme != "content") return notice(tr(R.string.choose_audio_file))
        viewModelScope.launch {
            try {
                val ep = withContext(Dispatchers.IO) {
                    val resolver = app.contentResolver
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val title = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: tr(R.string.recording)
                    // MediaMetadataRetriever only implements AutoCloseable on API 29+.
                    val metadata = MediaMetadataRetriever()
                    val duration = try {
                        metadata.setDataSource(app, uri)
                        metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    } finally {
                        metadata.release()
                    }
                    Episode(UUID.nameUUIDFromBytes(uri.toString().toByteArray()).toString(),
                        title.substringBeforeLast('.').ifBlank { title }, OWN_RECORDINGS, uri.toString(),
                        "", "", System.currentTimeMillis(), duration, "")
                }
                episodes = listOf(ep) + episodes.filterNot { it.id == ep.id }
                persist()
                onImported(ep)
            } catch (_: Exception) { notice(tr(R.string.file_unreadable)) }
        }
    }

    fun forget(ep: Episode) {
        if (!ep.local) return
        if (ep.id == currentId) {
            controller?.pause()
            controller?.clearMediaItems()
            currentId = null
            store.save("playlist", emptyList())
        }
        removeQueue(ep.id)
        if (ep.id in saved) save(ep)
        history = history - ep.id
        store.save("history", history)
        heard = heard - ep.id
        unheard = unheard - ep.id
        heardVersion++
        saveListeningState().apply()
        marks = marks.filterNot { it.id == ep.id }
        store.save("marks", marks.map { it.toString() })
        prefs.edit().remove("time." + ep.id).remove("done." + ep.id).apply()
        episodes = episodes - ep
        persist()
        viewModelScope.launch {
            runCatching { deleteTranscript(app, ep.id) }.onFailure { notice(tr(R.string.transcript_not_removed)) }
            try { app.contentResolver.releasePersistableUriPermission(Uri.parse(ep.audio), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: Exception) { }
        }
    }

    override fun onCleared() {
        CatalogRefresh.detach(this)
        catalogReady.complete(Unit)
        prefs.unregisterOnSharedPreferenceChangeListener(completionListener)
        controller?.removeListener(this)
        MediaController.releaseFuture(connection)
    }
}
