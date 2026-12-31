package de.hoerraum

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.session.MediaSession as PlatformSession
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.session.MediaSessionCompat
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.annotations.RequiresCarApi
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.media.MediaPlaybackManager
import androidx.car.app.media.model.MediaPlaybackTemplate
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridSection
import androidx.car.app.model.Header
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Row
import androidx.car.app.model.RowSection
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Section
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.Tab
import androidx.car.app.model.TabContents
import androidx.car.app.model.TabTemplate
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.os.BundleCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Hörraum laid out for the car itself: shelves of covers, short lists and the car's own player.
 * Cars that cannot draw this yet get the plain lists of [LibraryCalls].
 */
class CarRoom : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(sessionInfo: SessionInfo): Session = CarVisit()

    /** Without this service every car falls back to the plain lists. */
    companion object {
        private fun name(context: Context) = ComponentName(context, CarRoom::class.java)
        fun isOn(context: Context) = context.packageManager.getComponentEnabledSetting(name(context)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        fun turn(context: Context, on: Boolean) = context.packageManager.setComponentEnabledSetting(name(context),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
}

/** One drive. Holds the library and the player for all its screens. */
@OptIn(UnstableApi::class)
@RequiresCarApi(8)
internal class CarVisit : Session(), DefaultLifecycleObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var archive: Archive
    private var connecting: ListenableFuture<MediaController>? = null
    private var player: MediaController? = null
    /** Null until the disk was read. */
    var shelf: CarShelf? = null
        private set

    init { lifecycle.addObserver(this) }

    private val screens get() = carContext.getCarService(ScreenManager::class.java)

    override fun onCreateScreen(intent: Intent): Screen {
        archive = Archive(carContext.applicationContext)
        archive.prefs.registerOnSharedPreferenceChangeListener(changes)
        read()
        if (!isFresh(archive.prefs.getLong("refresh", 0), System.currentTimeMillis())) fetch()
        scope.launch { try { connect() } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
        val home = CarHome(this)
        if (intent.action != PLAYING) return home
        screens.push(home)
        return CarPlaying(this)
    }

    override fun onNewIntent(intent: Intent) { if (intent.action == PLAYING) showPlayer() }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) = redraw()

    override fun onDestroy(owner: LifecycleOwner) {
        if (::archive.isInitialized) archive.prefs.unregisterOnSharedPreferenceChangeListener(changes)
        scope.cancel()
        connecting?.let(MediaController::releaseFuture)
    }

    /** Looking for new episodes. Only matters on screen while there are none at all. */
    var fetching = false
        private set
    fun fetch() {
        if (fetching) return
        fetching = true
        scope.launch {
            withContext(Dispatchers.IO) {
                try { CatalogRefresh.update(carContext.applicationContext) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { }
            }
            fetching = false
            read()
        }
        redraw()
    }

    /** The car draws the player from the session, so it needs the key to it. */
    private suspend fun connect() {
        val app = carContext.applicationContext
        val found = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        connecting = found
        val controller = found.await()
        player = controller
        controller.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) redraw()
            }
        })
        redraw()
        val key = controller.sendCustomCommand(SessionCommand(LibraryCalls.KEY, Bundle.EMPTY), Bundle.EMPTY).await()
        BundleCompat.getParcelable(key.extras, LibraryCalls.KEY, PlatformSession.Token::class.java)?.let {
            carContext.getCarService(MediaPlaybackManager::class.java).registerMediaPlaybackToken(MediaSessionCompat.Token.fromToken(it))
        }
    }

    /** What the player holds, and whether it is running. */
    val loaded get() = player?.currentMediaItem?.mediaId?.ifEmpty { null }
    val playing get() = loaded.takeIf { player?.isPlaying == true }

    private var reading: Job? = null
    /** Several things tend to change at once. The screen is drawn again after the last of them. */
    fun read(after: Long = 0) {
        reading?.cancel()
        reading = scope.launch {
            delay(after)
            shelf = withContext(Dispatchers.IO) { CarShelf.read(archive) }
            redraw()
        }
    }

    private fun redraw() = screens.screenStack.forEach(Screen::invalidate)

    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when {
            // The list itself is written just after the time.
            key == "refresh" -> read(2_000)
            key == null || key in shown || key.startsWith("done.") -> read(300)
        }
    }

    fun play(ep: Episode) {
        val on = player
        if (on != null && on.currentMediaItem?.mediaId == ep.id) on.play()
        else scope.launch {
            val controller = on ?: runCatching { connecting?.await() }.getOrNull() ?: return@launch
            controller.setMediaItem(MediaItem.Builder().setMediaId(ep.id).build())
            controller.prepare()
            controller.play()
        }
        showPlayer()
    }

    /** Only ever one player on the pile: the car allows five screens. */
    fun showPlayer() {
        if (screens.screenStack.any { it is CarPlaying }) screens.popTo(CarPlaying.MARK) else screens.push(CarPlaying(this))
    }

    fun open(place: String, title: String) = screens.push(CarList(this, place, title))

    private companion object {
        const val PLAYING = "androidx.car.app.media.action.SHOW_MEDIA_PLAYBACK"
        val shown = setOf("saved", "upnext", "history", "following", "heard", "unheard", "hideHeard")
    }
}

private suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { waiting ->
    addListener({ waiting.resumeWith(runCatching { get() }) }, Runnable::run)
}

/** What the screens are made of. */
@RequiresCarApi(8)
internal abstract class CarScreen(protected val visit: CarVisit) : Screen(visit.carContext) {
    /** The car says how much it allows, usually far more than anyone reads at the wheel. */
    protected val most by lazy { carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST) }

    private val purple = CarColor.createCustom(0xFF7A3FE0.toInt(), 0xFF7A3FE0.toInt())
    protected fun icon(@DrawableRes id: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, id)).build()
    protected fun picture(uri: Uri?) = uri?.let { CarIcon.Builder(IconCompat.createWithContentUri(it)).build() } ?: icon(R.drawable.ic_car_shows)

    /** The car refuses the whole page over one empty title. */
    private fun name(ep: Episode) = short(ep.title).ifBlank { ep.show }.ifBlank { " " }

    private fun left(ep: Episode, shelf: CarShelf): String {
        val at = shelf.progress(ep.id)
        return when {
            shelf.heard(ep.id) -> tr(R.string.heard)
            at > 0 && ep.duration > at -> tr(R.string.time_left, lengthLabel(ep.duration - at))
            else -> lengthLabel(ep.duration)
        }
    }

    protected fun row(ep: Episode, shelf: CarShelf, among: Boolean = false) = Row.Builder().setTitle(name(ep))
        .addText(fields(if (among) published(ep.date) else ep.origin, left(ep, shelf)).ifBlank { " " })
        .setOnClickListener { visit.play(ep) }
        .apply { if (visit.playing == ep.id) addAction(Action.MEDIA_PLAYBACK) }
        .apply { if (!among) setImage(picture(Covers.uri(carContext, shelf.cover(ep))), Row.IMAGE_TYPE_LARGE) }.build()

    protected fun row(show: Show) = Row.Builder().setTitle(show.name.ifBlank { " " }).setBrowsable(true)
        .setImage(picture(Covers.uri(carContext, show.art)), Row.IMAGE_TYPE_LARGE)
        .setOnClickListener { visit.open(Places.SHOW + show.name, show.name) }.build()

    protected fun tile(ep: Episode, shelf: CarShelf) = GridItem.Builder().setTitle(name(ep)).setText(left(ep, shelf).ifBlank { " " })
        .setImage(picture(Covers.uri(carContext, shelf.cover(ep), if (ep.duration > 0) (shelf.progress(ep.id) * 100 / ep.duration).toInt() else 0)), GridItem.IMAGE_TYPE_LARGE)
        .setOnClickListener { visit.play(ep) }.build()

    protected fun tile(show: Show) = GridItem.Builder().setTitle(show.name.ifBlank { " " })
        .setImage(picture(Covers.uri(carContext, show.art)), GridItem.IMAGE_TYPE_LARGE)
        .setOnClickListener { visit.open(Places.SHOW + show.name, show.name) }.build()

    protected fun rows(title: String?, items: List<Row>) = RowSection.Builder().setTitle(title).setItems(items).build()
    protected fun tiles(title: String?, size: Int, items: List<GridItem>) =
        GridSection.Builder().setTitle(title).setItemSize(size).setItems(items).build()

    protected fun page(header: Header?, sections: List<Section<*>>?, stay: Boolean = true) = SectionedItemTemplate.Builder().setHeader(header).apply {
        if (sections == null) setLoading(true) else setSections(sections)
        // Back to the player from anywhere.
        if (sections != null && visit.loaded != null) addAction(Action.Builder(Action.MEDIA_PLAYBACK).setBackgroundColor(purple).setOnClickListener { visit.showPlayer() }.build())
        setScrollStatePersistenceStrategy(if (stay) SectionedItemTemplate.SCROLL_STATE_PRESERVE_INDEX else SectionedItemTemplate.SCROLL_STATE_RESET_TO_TOP)
    }.build()
}

/** Today, shows, library and search, side by side. */
@RequiresCarApi(8)
internal class CarHome(visit: CarVisit) : CarScreen(visit), DefaultLifecycleObserver {
    internal var tab = Places.TODAY
    internal var words = ""
    private var drawn = ""

    init { lifecycle.addObserver(this) }
    /** Back from the player: what is left of an episode has changed. */
    override fun onStart(owner: LifecycleOwner) = visit.read()

    private val turn = object : TabTemplate.TabCallback {
        override fun onTabSelected(tabContentId: String) { tab = tabContentId; invalidate() }
    }

    override fun onGetTemplate(): Template {
        val shelf = visit.shelf
        val bare = shelf != null && shelf.empty && tab != Places.LIBRARY
        val content: Template = when {
            bare && !visit.fetching -> lost()
            tab == SEARCH -> search(shelf)
            // Same tab again: something changed, but nobody wants to be thrown back to the top for it.
            else -> page(null, shelf?.takeUnless { bare }?.let {
                when (tab) {
                    Places.TODAY -> today(it)
                    Places.SHOWS -> shows(it)
                    else -> library(it)
                }
            }, stay = tab == drawn)
        }
        drawn = tab
        return TabTemplate.Builder(turn).setHeaderAction(Action.APP_ICON).setTabContents(TabContents.Builder(content).build()).setActiveTabContentId(tab).apply {
            for ((id, name, sign) in tabs) addTab(Tab.Builder().setContentId(id).setTitle(tr(name)).setIcon(icon(sign)).build())
        }.build()
    }

    /** On a flat display large covers would push everything else off the page. */
    private val size get() = if (carContext.resources.configuration.screenHeightDp < 700) GridSection.ITEM_SIZE_MEDIUM else GridSection.ITEM_SIZE_LARGE

    private fun lost() = MessageTemplate.Builder(tr(R.string.check_connection)).setIcon(icon(R.drawable.ic_car_shows))
        .addAction(Action.Builder().setTitle(tr(R.string.retry)).setOnClickListener { visit.fetch() }.build()).build()

    private fun today(shelf: CarShelf): List<Section<*>> {
        val begun = shelf.begunAll.take((carContext.resources.configuration.screenWidthDp / 260).coerceIn(3, 6))
        val fresh = shelf.rows(Places.TODAY).orEmpty().filterNot(begun::contains).take(most - begun.size)
        return listOfNotNull(begun.takeIf { it.isNotEmpty() }?.let { list ->
            tiles(tr(R.string.continue_listening), size, list.map { tile(it, shelf) })
        }) + fresh.groupBy { dayLabel(it.date) }.map { (day, list) -> rows(day, list.map { row(it, shelf) }) }
    }

    private fun shows(shelf: CarShelf): List<Section<*>> {
        val (followed, others) = shelf.playable.take(most).partition(shelf::follows)
        return listOfNotNull(
            followed.takeIf { it.isNotEmpty() }?.let { tiles(tr(R.string.subscriptions), size, it.map(::tile)) },
            others.takeIf { it.isNotEmpty() }?.let { tiles(if (followed.isEmpty()) null else tr(R.string.more_shows), size, it.map(::tile)) })
    }

    private fun library(shelf: CarShelf): List<Section<*>> = listOf(RowSection.Builder().setNoItemsMessage(tr(R.string.none_yet)).setItems(shelf.shelves().map { place ->
        val (name, sign) = CarPages.names.getValue(place)
        Row.Builder().setTitle(tr(name)).addText(trCount(R.plurals.episodes_count, shelf.rows(place).orEmpty().size)).setBrowsable(true)
            .setImage(icon(sign), Row.IMAGE_TYPE_ICON).setOnClickListener { visit.open(place, tr(name)) }.build()
    }).build())

    private fun search(shelf: CarShelf?): Template {
        val list = ItemList.Builder()
        if (shelf != null) {
            // Before the first letter: one tap instead of typing.
            if (words.isBlank()) shelf.playable.take(6).forEach { list.addItem(row(it)) }
            else shelf.search(words).let { (shows, episodes) ->
                shows.take(most).forEach { list.addItem(row(it)) }
                episodes.take((most - shows.size).coerceAtLeast(0)).forEach { list.addItem(row(it, shelf)) }
            }
            list.setNoItemsMessage(tr(R.string.no_matches))
        }
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) { words = searchText; invalidate() }
            override fun onSearchSubmitted(searchText: String) { words = searchText; invalidate() }
        }).setSearchHint(tr(R.string.search_hint)).setInitialSearchText(words).setShowKeyboardByDefault(false).apply {
            if (shelf == null) setLoading(true) else setItemList(list.build())
        }.build()
    }

    companion object {
        const val SEARCH = "search"
        private val tabs = listOf(Triple(Places.TODAY, R.string.tab_today, R.drawable.ic_car_today), Triple(Places.SHOWS, R.string.shows, R.drawable.ic_car_shows),
            Triple(Places.LIBRARY, R.string.tab_library, R.drawable.ic_car_library), Triple(SEARCH, R.string.tab_search, R.drawable.ic_car_search))
    }
}

/** A show or a shelf. */
@RequiresCarApi(8)
internal class CarList(visit: CarVisit, private val place: String, private val title: String) : CarScreen(visit) {
    override fun onGetTemplate(): Template {
        val shelf = visit.shelf
        val list = shelf?.rows(place)?.take(most)
        return page(Header.Builder().setStartHeaderAction(Action.BACK).setTitle(title.ifBlank { " " }).build(), if (list == null) null
            else listOf(RowSection.Builder().setNoItemsMessage(tr(R.string.no_episodes)).setItems(list.map { row(it, shelf, place.startsWith(Places.SHOW)) }).build()))
    }
}

/** The car's own player, with a way to what comes next. */
@RequiresCarApi(8)
internal class CarPlaying(visit: CarVisit) : CarScreen(visit) {
    init { marker = MARK }

    override fun onGetTemplate(): Template = MediaPlaybackTemplate.Builder().setHeader(Header.Builder().setStartHeaderAction(Action.BACK).setTitle("Hörraum")
        .addEndHeaderAction(Action.Builder().setIcon(icon(R.drawable.ic_car_queue)).setOnClickListener { visit.open(Places.QUEUE, tr(R.string.queue)) }.build())
        .build()).build()

    companion object { const val MARK = "playing" }
}
