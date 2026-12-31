package de.hoerraum

import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.Process
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The steps of the speed button in the car and in the notification. */
internal val quickRates = listOf(1f, 1.2f, 1.5f, 1.8f, 2f)
internal fun nextRate(now: Float) = quickRates.firstOrNull { it > now + .01f } ?: quickRates.first()

/** Everything that asks from outside the app: the car, the headphones, the notification and the voice. */
@OptIn(UnstableApi::class)
internal class LibraryCalls(private val context: Context, private val archive: Archive, private val scope: CoroutineScope) : MediaLibrarySession.Callback {
    private val save = SessionCommand("de.hoerraum.SAVE", Bundle.EMPTY)
    private val rate = SessionCommand("de.hoerraum.RATE", Bundle.EMPTY)
    /** For [CarVisit] alone. */
    private val key = SessionCommand(KEY, Bundle.EMPTY)

    /** Speech is rewound and skipped, not changed track by track. */
    fun buttons(player: Player?): List<CommandButton> {
        val id = player?.currentMediaItem?.mediaId
        val saved = id != null && id in archive.ids("saved")
        val speeds = decodeShowSpeeds(archive.prefs.getString("showSpeeds", null))
        val speed = effectiveSpeed(mediaItemShow(player?.currentMediaItem), archive.prefs.getFloat("speed", 1f), speeds)
        return listOf(
            CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10).setDisplayName(tr(R.string.back_10))
                .setPlayerCommand(Player.COMMAND_SEEK_BACK).setSlots(CommandButton.SLOT_BACK).build(),
            CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30).setDisplayName(tr(R.string.forward_30))
                .setPlayerCommand(Player.COMMAND_SEEK_FORWARD).setSlots(CommandButton.SLOT_FORWARD).build(),
            CommandButton.Builder(when {
                abs(speed - 1f) < .01f -> CommandButton.ICON_PLAYBACK_SPEED_1_0
                abs(speed - 1.2f) < .01f -> CommandButton.ICON_PLAYBACK_SPEED_1_2
                abs(speed - 1.5f) < .01f -> CommandButton.ICON_PLAYBACK_SPEED_1_5
                abs(speed - 1.8f) < .01f -> CommandButton.ICON_PLAYBACK_SPEED_1_8
                abs(speed - 2f) < .01f -> CommandButton.ICON_PLAYBACK_SPEED_2_0
                else -> CommandButton.ICON_PLAYBACK_SPEED
            }).setDisplayName(tr(R.string.speed_is, rateLabel(speed))).setSessionCommand(rate).setSlots(CommandButton.SLOT_OVERFLOW).build(),
            CommandButton.Builder(if (saved) CommandButton.ICON_BOOKMARK_FILLED else CommandButton.ICON_BOOKMARK_UNFILLED)
                .setDisplayName(if (saved) tr(R.string.now_saved) else tr(R.string.save_short)).setSessionCommand(save).setSlots(CommandButton.SLOT_OVERFLOW).build())
    }

    private fun mayBrowse(who: ControllerInfo): Boolean {
        if (who.uid == Process.myUid() || who.isTrusted) return true
        // What someone listens to is nobody else's business. The system, the car and the assistant come with the phone or from the store.
        val app = runCatching { context.packageManager.getApplicationInfo(who.packageName, 0) }.getOrNull() ?: return false
        if (who.uid > 0 && app.uid != who.uid) return false
        if (app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return true
        @Suppress("DEPRECATION")
        return who.packageName in guests && runCatching { context.packageManager.getInstallerPackageName(who.packageName) }.getOrNull() == "com.android.vending"
    }

    override fun onConnect(session: MediaSession, controller: ControllerInfo): MediaSession.ConnectionResult {
        // The older kind only gets here with a key to the session. What it may look at is asked again below.
        if (controller.controllerVersion != ControllerInfo.LEGACY_CONTROLLER_VERSION && !mayBrowse(controller)) return MediaSession.ConnectionResult.reject()
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(save).add(rate)
        if (controller.uid == Process.myUid()) commands.add(key)
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).setAvailableSessionCommands(commands.build())
            .setMediaButtonPreferences(buttons(session.player)).build()
    }

    override fun onCustomCommand(session: MediaSession, controller: ControllerInfo, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
        when (command.customAction) {
            save.customAction -> {
                val id = session.player.currentMediaItem?.mediaId ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_INVALID_STATE))
                val saved = archive.ids("saved")
                archive.save("saved", if (id in saved) saved - id else listOf(id) + saved)
            }
            rate.customAction -> {
                val show = mediaItemShow(session.player.currentMediaItem)
                val speeds = decodeShowSpeeds(archive.prefs.getString("showSpeeds", null))
                val current = effectiveSpeed(show, archive.prefs.getFloat("speed", 1f), speeds)
                val next = nextRate(current)
                session.player.setPlaybackSpeed(next)
                if (show != null && show in speeds) {
                    val updated = updateShowSpeed(speeds, show, next)
                    archive.prefs.edit().putString("showSpeeds", encodeShowSpeeds(updated)).apply()
                } else {
                    archive.prefs.edit().putFloat("speed", next).apply()
                }
            }
            key.customAction -> if (controller.uid == Process.myUid())
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putParcelable(KEY, session.platformToken) }))
            else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    /** The track keys on headphones and in cars skip within the episode, like the buttons on screen. */
    override fun onMediaButtonEvent(session: MediaSession, controllerInfo: ControllerInfo, intent: Intent): Boolean {
        val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
        if (key.keyCode != KeyEvent.KEYCODE_MEDIA_NEXT && key.keyCode != KeyEvent.KEYCODE_MEDIA_PREVIOUS) return false
        if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
            if (key.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) session.player.seekForward() else session.player.seekBack()
        }
        return true
    }

    // ---- Looking around

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> {
        if (!mayBrowse(browser)) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        if (browser.uid != Process.myUid() && params?.isRecent != true) {
            freshen()
            if (drives(browser)) layOut(session)
        }
        // Answered at once: the older interface holds the main thread until the answer is there.
        return Futures.immediateFuture(LibraryResult.ofItem(CarPages(context, CarShelf(emptyList(), emptyList())).item(Places.ROOT)!!, params))
    }

    override fun onGetItem(session: MediaLibrarySession, browser: ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
        if (!mayBrowse(browser)) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        return pages { page -> page.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) }
    }

    override fun onGetChildren(session: MediaLibrarySession, browser: ControllerInfo, parentId: String, page: Int, pageSize: Int,
        params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (!mayBrowse(browser)) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        if (drives(browser)) layOut(session)
        return pages(parentId == Places.TODAY || parentId == Places.SHOWS) { all -> all.children(parentId)?.let { LibraryResult.ofItemList(it.page(page, pageSize), params) }
            ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) }
    }

    override fun onSearch(session: MediaLibrarySession, browser: ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
        if (!mayBrowse(browser)) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        scope.launch {
            val count = withContext(Dispatchers.IO) { CarPages(context, CarShelf.read(archive)).found(query).size }
            session.notifySearchResultChanged(browser, query, count, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(session: MediaLibrarySession, browser: ControllerInfo, query: String, page: Int, pageSize: Int,
        params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (!mayBrowse(browser)) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        return pages { LibraryResult.ofItemList(it.found(query).page(page, pageSize), params) }
    }

    private fun List<MediaItem>.page(page: Int, size: Int): List<MediaItem> {
        val from = page.toLong() * size
        return if (from >= this.size) emptyList() else drop(from.toInt()).take(size)
    }

    /** The very first time there is nothing to show yet. The car waits with its own sign while it loads. */
    private fun <T : Any> pages(patient: Boolean = false, read: (CarPages) -> T) = later { withContext(Dispatchers.IO) {
        var shelf = CarShelf.read(archive)
        if (patient && shelf.empty) {
            withTimeoutOrNull(25_000) { refresh().join() }
            shelf = CarShelf.read(archive)
        }
        read(CarPages(context, shelf))
    } }

    private var refreshing: Job? = null
    @Synchronized private fun refresh(): Job = refreshing?.takeIf { it.isActive }
        ?: scope.launch(Dispatchers.IO) {
            try { CatalogRefresh.update(context) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { }
        }.also { refreshing = it }

    /** Whoever only ever listens in the car gets new episodes too. */
    private fun freshen() {
        if (isFresh(archive.prefs.getLong("refresh", 0), System.currentTimeMillis())) return
        refresh()
    }

    // ---- Playing

    override fun onAddMediaItems(session: MediaSession, controller: ControllerInfo, items: List<MediaItem>): ListenableFuture<List<MediaItem>> {
        if (items.all { it.localConfiguration != null }) return Futures.immediateFuture(items.map(Origins::take))
        return later { shelf().let { shelf -> items.mapNotNull { item -> find(shelf, item)?.let { playable(shelf, it) } } } }
    }

    override fun onSetMediaItems(session: MediaSession, controller: ControllerInfo, items: List<MediaItem>, startIndex: Int,
        startPositionMs: Long): ListenableFuture<MediaItemsWithStartPosition> {
        if (items.all { it.localConfiguration != null }) return Futures.immediateFuture(
            MediaItemsWithStartPosition(items.map(Origins::take), startIndex, startPositionMs))
        val current = session.player.currentMediaItem?.mediaId
        return later {
            val shelf = shelf()
            val wanted = items.mapNotNull { find(shelf, it) }
            if (wanted.size == 1) from(shelf, wanted[0], current, startPositionMs)
            else MediaItemsWithStartPosition(wanted.map { playable(shelf, it) }, if (startIndex in wanted.indices) startIndex else 0, startPositionMs)
        }
    }

    /** The play key while nothing is loaded: go on with what was on last. */
    override fun onPlaybackResumption(session: MediaSession, controller: ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaItemsWithStartPosition> = later {
        lastOn(shelf()) ?: throw UnsupportedOperationException()
    }

    private fun lastOn(shelf: CarShelf): MediaItemsWithStartPosition? {
        val list = shelf.lists["playlist"].orEmpty().mapNotNull(shelf::find).filter { it.audio.isNotBlank() }
        val first = list.firstOrNull()
        return when {
            first != null -> MediaItemsWithStartPosition(list.map { playable(shelf, it) }, 0, shelf.progress(first.id))
            shelf.lead != null -> from(shelf, shelf.lead!!, null, C.TIME_UNSET)
            else -> null
        }
    }

    private fun drives(who: ControllerInfo) = who.packageName == "com.google.android.projection.gearhead" ||
        who.uid != Process.myUid() && context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)

    /** Puts on what was on last without starting it, or the car shows an empty bar with a play button. */
    private var laying: Job? = null
    private fun layOut(session: MediaSession) {
        if (laying?.isActive == true) return
        laying = scope.launch {
            var shelf = shelf()
            if (shelf.empty) { withTimeoutOrNull(25_000) { refresh().join() }; shelf = shelf() }
            if (session.player.mediaItemCount > 0) return@launch
            lastOn(shelf)?.let { session.player.setMediaItems(it.mediaItems, it.startIndex, it.startPositionMs) }
        }
    }

    private suspend fun shelf() = withContext(Dispatchers.IO) { CarShelf.read(archive) }

    private fun find(shelf: CarShelf, item: MediaItem) = item.requestMetadata.searchQuery?.let(shelf::spoken)
        ?: shelf.find(item.mediaId)?.takeIf { it.audio.isNotBlank() }

    private fun playable(shelf: CarShelf, ep: Episode) = Origins.take(playItem(context, ep, archive.location(ep), shelf.cover(ep)))

    /** The same order of things as a tap in the app. */
    private fun from(shelf: CarShelf, ep: Episode, current: String?, at: Long): MediaItemsWithStartPosition {
        val auto = archive.prefs.getBoolean("autoQueue", true)
        var next = upNext(ep, current, shelf.lists["upnext"].orEmpty(), archive.ids("suggested").toSet(),
            auto, shelf.episodes, shelf::find, shelf.heard)
        // Nobody should have to reach for the screen when an episode ends on the motorway.
        if (auto && next.episodes.isEmpty() && !ep.local) next = shelf.onwards(ep).let { more -> UpNext(more, more.mapTo(hashSetOf()) { it.id }) }
        archive.save("suggested", next.suggested)
        return MediaItemsWithStartPosition((listOf(ep) + next.episodes).map { playable(shelf, it) }, 0,
            if (at == C.TIME_UNSET || at == 0L) shelf.progress(ep.id) else at)
    }

    private fun <T : Any> later(work: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try { result.set(work()) } catch (e: Throwable) { result.setException(e) }
        }
        return result
    }

    companion object {
        const val KEY = "de.hoerraum.KEY"
        /** Android Auto and Google come from the store on older phones. */
        private val guests = setOf("com.google.android.projection.gearhead", "com.google.android.googlequicksearchbox",
            "com.google.android.wearable.app", "com.google.android.apps.googleassistant", "com.google.android.autosimulator")
    }
}
