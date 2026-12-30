package de.hoerraum

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.mediarouter.media.MediaRouteDescriptor
import androidx.mediarouter.media.MediaRouteDiscoveryRequest
import androidx.mediarouter.media.MediaRouteProvider
import androidx.mediarouter.media.MediaRouteProviderDescriptor
import androidx.mediarouter.media.MediaRouter
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.cast.CastMediaControlIntent
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Devices that only exist here. Nothing is sent and nothing sounds. */
private class PretendSpeakers(context: Context) : MediaRouteProvider(context) {
    class Device(val id: String, val name: String, val model: String, val type: Int, var state: Int = 0, var volume: Int = 8)
    /** Other room names for pictures: -e rooms "Kitchen,Living room,Whole flat,Study,Group" */
    private val rooms = InstrumentationRegistry.getArguments().getString("rooms")?.split(",") ?: listOf("Küche", "Wohnzimmer", "Ganze Wohnung", "Büro", "Gruppe")
    private val devices = listOf(Device("a", rooms[0], "Google Nest Mini", 2), Device("b", rooms[1], "Google Nest Hub", 1),
        Device("c", rooms[2], rooms[4], MediaRouter.RouteInfo.DEVICE_TYPE_GROUP), Device("d", rooms[3], "Nest Audio", 2))
    private val main = Handler(Looper.getMainLooper())

    init { publish() }
    override fun onDiscoveryRequestChanged(request: MediaRouteDiscoveryRequest?) = Unit
    private fun publish() {
        val filter = IntentFilter().apply { addCategory(CastMediaControlIntent.categoryForCast("A12D4273")) }
        descriptor = MediaRouteProviderDescriptor.Builder().apply { devices.forEach { addRoute(MediaRouteDescriptor.Builder(it.id, it.name)
            .setDescription(it.model).setDeviceType(it.type).addControlFilter(filter).setPlaybackType(MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE)
            .setVolumeHandling(MediaRouter.RouteInfo.PLAYBACK_VOLUME_VARIABLE).setVolumeMax(20).setVolume(it.volume).setConnectionState(it.state).build()) } }.build()
    }

    override fun onCreateRouteController(routeId: String) = object : RouteController() {
        private val device = devices.first { it.id == routeId }
        private val answer = Runnable { device.state = 2; publish() }
        override fun onSelect() { device.state = 1; publish(); main.postDelayed(answer, 1800) }
        override fun onUnselect(reason: Int) { main.removeCallbacks(answer); device.state = 0; publish() }
        override fun onSetVolume(volume: Int) { device.volume = volume; publish() }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class SpeakerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun onMain(work: () -> Unit) = instrumentation.runOnMainSync(work)
    private fun until(what: String, holds: () -> Boolean) {
        val end = System.currentTimeMillis() + 8_000
        var ok = false
        while (!ok && System.currentTimeMillis() < end) { onMain { ok = holds() }; if (!ok) Thread.sleep(50) }
        assertTrue(what, ok)
    }

    @Test fun devicesAppearConnectAndLetGo() {
        lateinit var pretend: PretendSpeakers
        onMain {
            Speakers.start(context)
            pretend = PretendSpeakers(context)
            MediaRouter.getInstance(context).addProvider(pretend)
            Speakers.search(true)
        }
        try {
            until("vier Geräte") { Speakers.all.size == 4 }
            onMain {
                assertEquals(listOf(SpeakerKind.Speaker, SpeakerKind.Group, SpeakerKind.Speaker, SpeakerKind.Hub), Speakers.all.map { it.kind })
                assertNull(Speakers.active)
                Speakers.choose(Speakers.all.first { it.name == "Küche" })
                assertEquals(SpeakerState.Connecting, Speakers.active?.state)
            }
            until("verbunden") { Speakers.active?.state == SpeakerState.Connected }
            onMain { Speakers.volume(15) }
            until("lauter") { Speakers.active?.volume == 15 }
            onMain { Speakers.choose(Speakers.all.first { it.name == "Wohnzimmer" }) }
            until("gewechselt") { Speakers.active?.name == "Wohnzimmer" && Speakers.active?.state == SpeakerState.Connected }
            onMain { Speakers.choose(null); assertNull(Speakers.active); assertTrue(Speakers.wantsHome()) }
        } finally { onMain { Speakers.search(false); MediaRouter.getInstance(context).removeProvider(pretend) } }
    }

    @Test fun queuePlaceAndSpeedGoAlongAndComeBack() {
        val list = (1..3).map { Episode("s$it", "Folge $it", "Wissen", "https://audio.example.invalid/$it.mp3", "", "https://www.faz.net/podcasts/s$it", 0, 0, "") } +
            Episode("own", "Aufnahme", OWN_RECORDINGS, "content://datei/1", "", "", 0, 0, "")
        onMain {
            val phone = ExoPlayer.Builder(context).build()
            val speaker = ExoPlayer.Builder(context).build()
            try {
                var refused = 0
                val moves = mutableListOf<Boolean>()
                val handover = Handover({ it.buildUpon().setUri(Uri.parse("file:///data/${it.mediaId}.mp3")).build() }, { 1.5f }, { refused++ }, { it === speaker }) { moves += it }
                // The second one is a download: the phone plays the file, a speaker gets the address.
                phone.setMediaItems(list.map { Origins.take(playItem(context, it, Uri.parse(if (it.id == "s2") "file:///data/s2.mp3" else it.audio), "https://bild.example.invalid/1.jpg")) }, 1, 42_000)
                val sent = CastItems.outward(phone.currentMediaItem!!)
                assertEquals("https://audio.example.invalid/2.mp3", sent.localConfiguration!!.uri.toString())
                assertEquals("audio/mpeg", sent.localConfiguration!!.mimeType)
                assertEquals("https://bild.example.invalid/1.jpg", sent.mediaMetadata.artworkUri.toString())
                handover.transferState(phone, speaker)
                assertEquals(listOf("s1", "s2", "s3"), (0 until speaker.mediaItemCount).map { speaker.getMediaItemAt(it).mediaId })
                assertEquals("s2", speaker.currentMediaItem!!.mediaId); assertEquals(42_000, speaker.currentPosition)
                assertEquals(1.5f, speaker.playbackParameters.speed)

                // Switched off at the wall: the list is gone, but the phone still knows where it was, and stays quiet.
                speaker.playWhenReady = true
                handover.transferState(phone.also { it.playWhenReady = true }, speaker)
                speaker.clearMediaItems()
                handover.transferState(speaker, phone)
                assertEquals("s2", phone.currentMediaItem!!.mediaId); assertEquals(42_000, phone.currentPosition)
                assertEquals("file", phone.currentMediaItem!!.localConfiguration!!.uri.scheme)
                assertFalse(phone.playWhenReady)

                phone.seekTo(3, 0)
                handover.transferState(phone, speaker)
                assertEquals(1, refused); assertEquals(0, speaker.mediaItemCount)
                assertEquals(listOf(true, true, false, true), moves)
            } finally { phone.release(); speaker.release() }
        }
    }

    /** Keeps the app open with these devices for looking at it: -e hold 60 */
    @Test fun showroom() {
        val hold = InstrumentationRegistry.getArguments().getString("hold")?.toLongOrNull() ?: 0L
        assumeTrue(hold > 0)
        onMain { MediaRouter.getInstance(context).addProvider(PretendSpeakers(context)) }
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(hold * 1000)
    }
}
