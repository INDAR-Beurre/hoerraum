package de.hoerraum

import android.widget.Toast
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.cast.Cast
import androidx.media3.cast.DefaultCastOptionsProvider
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.app.SystemOutputSwitcherDialogController
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener

internal enum class SpeakerKind { Speaker, Group, Hub, Screen }
internal enum class SpeakerState { Free, Connecting, Connected }

/** A Cast device as the lists show it. [steps] is 0 where the volume cannot be set. */
internal data class Speaker(val id: String, val name: String, val model: String, val kind: SpeakerKind,
    val state: SpeakerState, val volume: Int, val steps: Int)

internal fun speakerKind(deviceType: Int, model: String) = when {
    deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_GROUP -> SpeakerKind.Group
    model.contains("hub", true) || model.contains("display", true) -> SpeakerKind.Hub
    deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV -> SpeakerKind.Screen
    else -> SpeakerKind.Speaker
}

/** The Cast devices in this Wi-Fi and the one that plays. Lives as long as the process, on the main thread. */
@OptIn(UnstableApi::class)
internal object Speakers {
    var all by mutableStateOf<List<Speaker>>(emptyList())
        private set
    /** Where it plays, or is about to. Null means this phone. */
    var active by mutableStateOf<Speaker?>(null)
        private set

    private val selector by lazy { MediaRouteSelector.Builder()
        .addControlCategory(CastMediaControlIntent.categoryForCast(DefaultCastOptionsProvider.APP_ID_DEFAULT_RECEIVER_WITH_DRM)).build() }
    private var router: MediaRouter? = null
    private var homeAt = 0L

    private class Watch(val changed: () -> Unit, val left: (Int) -> Unit) : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = changed()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = changed()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = changed()
        override fun onRouteVolumeChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = changed()
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = changed()
        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) { left(reason); changed() }
    }
    private val watch = Watch(::refresh) { reason ->
        // Android's own picker moved it back to the phone. A lost connection looks different.
        if (reason == MediaRouter.UNSELECT_REASON_ROUTE_CHANGED) homeAt = SystemClock.elapsedRealtime()
    }
    private val scan = Watch({ }, { })

    /**
     * Google Cast reports to Google how it is used, and no app can turn that off. So nothing of it runs
     * until someone asks for a speaker. From then on it starts with the player.
     */
    fun wanted(context: Context) = Archive(context).prefs.getBoolean("cast", false)

    fun turnOn(context: Context) {
        Archive(context).prefs.edit().putBoolean("cast", true).apply()
        PlaybackService.reachSpeakers()
    }

    /** Follows the devices without searching for them. Also tells Android which ones to list in its own picker. */
    fun start(context: Context) {
        if (router != null) return
        Cast.getSingletonInstance(context.applicationContext).initialize()
        val app = context.applicationContext
        val found = MediaRouter.getInstance(app)
        router = found
        found.addCallback(selector, watch)
        Cast.getSingletonInstance(context.applicationContext).addSessionManagerListener(object : SessionEnds() {
            override fun onSessionStartFailed(session: CastSession, error: Int) {
                val name = active?.name ?: return
                found.unselect(MediaRouter.UNSELECT_REASON_DISCONNECTED)
                refresh()
                Toast.makeText(app, tr(R.string.cast_failed, name), Toast.LENGTH_SHORT).show()
            }
        })
        refresh()
    }

    /** Only while the list is on screen: looking for devices costs battery. */
    fun search(on: Boolean) {
        val router = router ?: return
        if (on) router.addCallback(selector, scan, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN or MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        else router.removeCallback(scan)
        refresh()
    }

    private fun refresh() {
        val router = router ?: return
        val selected = router.selectedRoute
        val routes = router.routes.filter { it.isEnabled && !it.isDefault && it.matchesSelector(selector) }
        all = routes.map { it.speaker(it == selected) }.sortedBy { it.name.lowercase() }
        active = all.firstOrNull { it.id == selected.id }
    }

    private fun MediaRouter.RouteInfo.speaker(chosen: Boolean) = Speaker(id, name, description.orEmpty().takeIf { it != name }.orEmpty(),
        speakerKind(deviceType, description.orEmpty()), when {
            !chosen -> SpeakerState.Free
            connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTED -> SpeakerState.Connected
            // Just chosen, it does not even say yet that it is connecting.
            else -> SpeakerState.Connecting
        }, volume, if (volumeHandling == MediaRouter.RouteInfo.PLAYBACK_VOLUME_VARIABLE) volumeMax else 0)

    /** Plays on [speaker], or on this phone again. */
    fun choose(speaker: Speaker?) {
        val router = router ?: return
        if (speaker?.id == active?.id) return
        if (speaker == null) {
            homeAt = SystemClock.elapsedRealtime()
            router.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
        } else router.routes.firstOrNull { it.id == speaker.id }?.let(router::selectRoute)
        refresh()
    }

    fun volume(value: Int) { router?.selectedRoute?.takeIf { active != null }?.requestSetVolume(value) }

    /** Someone chose to go on listening here, so the phone may play aloud. */
    fun wantsHome() = SystemClock.elapsedRealtime() - homeAt < 12_000 && homeAt > 0
    /** Already on the way to another device. */
    fun movesOn() = active != null

    fun available(context: Context) = router == null || Cast.getSingletonInstance(context.applicationContext).castContextLoadFailure == null

    /** Android's own picker with Bluetooth and the headphones. From Android 17 on, only it may look around the Wi-Fi without asking. */
    val systemFirst = Build.VERSION.SDK_INT >= 37
    val hasSystemPicker = Build.VERSION.SDK_INT >= 30
    fun systemPicker(context: Context) = runCatching { SystemOutputSwitcherDialogController.showDialog(context) }.getOrDefault(false)
}

private abstract class SessionEnds : SessionManagerListener<CastSession> {
    override fun onSessionStarting(session: CastSession) = Unit
    override fun onSessionStarted(session: CastSession, id: String) = Unit
    override fun onSessionEnding(session: CastSession) = Unit
    override fun onSessionEnded(session: CastSession, error: Int) = Unit
    override fun onSessionResuming(session: CastSession, id: String) = Unit
    override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = Unit
    override fun onSessionResumeFailed(session: CastSession, error: Int) = Unit
    override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
}
