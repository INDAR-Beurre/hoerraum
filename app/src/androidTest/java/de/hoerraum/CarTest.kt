package de.hoerraum

import android.content.ComponentName
import android.graphics.BitmapFactory
import android.media.browse.MediaBrowser as PlatformBrowser
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaConstants
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The way a car sees the app: no window, only the service. */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class CarTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val archive = Archive(context)
    private lateinit var before: List<Episode>
    private lateinit var prefs: Map<String, String?>
    private lateinit var browser: MediaBrowser
    private val kept = listOf("saved", "upnext", "history", "playlist", "following", "suggested", "unheard")

    private fun episode(n: Int, show: String, audio: String = "https://audio.example.invalid/$n.mp3") = Episode("car-$n", "Testfolge $n", show, audio,
        "", "https://www.faz.net/podcasts/test-$n", System.currentTimeMillis() + n * 1000L, 600_000, "")

    @Before fun fill() {
        before = archive.read().filterNot { it.id.startsWith("car-") }
        prefs = kept.associateWith { archive.prefs.getString(it, null) }
        archive.write((4 downTo 1).map { episode(it, "Frühdenker") } + episode(5, "Wissen") + before)
        archive.prefs.edit().putString("following", "Frühdenker").putString("saved", "car-5").putString("upnext", "").putString("unheard", "car-1\ncar-2").putString("playlist", "")
            .putString("history", "").putLong("time.car-3", 90_000).putLong("refresh", System.currentTimeMillis()).commit()
        lateinit var connecting: ListenableFuture<MediaBrowser>
        onMain { connecting = MediaBrowser.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync() }
        browser = connecting.get(20, TimeUnit.SECONDS)
    }

    @After fun restore() {
        onMain { browser.pause(); browser.clearMediaItems(); browser.release() }
        Thread.sleep(300)
        archive.write(before)
        archive.prefs.edit().apply { prefs.forEach { (key, value) -> putString(key, value) }
            (1..5).forEach { remove("time.car-$it"); remove("done.car-$it") } }.commit()
    }

    private fun onMain(work: () -> Unit) = instrumentation.runOnMainSync(work)
    private fun <T> ask(work: () -> ListenableFuture<T>): T { lateinit var f: ListenableFuture<T>; onMain { f = work() }; return f.get(20, TimeUnit.SECONDS) }
    private fun children(id: String) = ask { browser.getChildren(id, 0, 200, null) }.value!!
    private fun until(what: String, holds: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        var ok = false
        while (!ok && System.currentTimeMillis() < end) { onMain { ok = holds() }; if (!ok) Thread.sleep(50) }
        assertTrue(what, ok)
    }

    @Test fun theThreeTabsAndWhatIsInThem() {
        val root = ask { browser.getLibraryRoot(null) }.value!!
        val tabs = children(root.mediaId)
        assertEquals(listOf(R.string.tab_today, R.string.shows, R.string.tab_library).map { tr(it) }, tabs.map { it.mediaMetadata.title.toString() })
        tabs.forEach { tab ->
            assertEquals(true, tab.mediaMetadata.isBrowsable)
            val (kind, name) = tab.mediaMetadata.artworkUri!!.also { assertEquals(context.packageName, it.authority) }.pathSegments
            assertNotNull(context.getDrawable(context.resources.getIdentifier(name, kind, context.packageName)))
        }
        val today = children("today")
        fun headings() = children("today").map { it.mediaMetadata.extras!!.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE) }.distinct()
        assertEquals(tr(R.string.date_today), headings().first())
        archive.prefs.edit().putString("history", "car-3").commit()
        assertEquals("car-3", children("today").first().mediaId)
        assertEquals(listOf(tr(R.string.continue_listening), tr(R.string.date_today)), headings().take(2))
        assertTrue(today.all { it.mediaMetadata.isPlayable == true })
        val begun = children("show:Frühdenker").first { it.mediaId == "car-3" }.mediaMetadata.extras!!
        assertEquals(.15, begun.getDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE), .001)
        assertEquals(listOf("car-5"), children("saved").map { it.mediaId })
        val shelves = children("library").associateBy { it.mediaId }
        assertEquals(trCount(R.plurals.episodes_count, 1), shelves["saved"]!!.mediaMetadata.subtitle.toString())
        assertFalse("leer", "queue" in shelves)
        assertTrue(children("shows").first().mediaId == "show:Frühdenker")
        assertNotEquals(0, ask { browser.getChildren("gibt es nicht", 0, 10, null) }.resultCode)
        assertEquals(2, ask { browser.getChildren("today", 1, 2, null) }.value!!.size)
    }

    @Test fun aTapPlaysFromWhereItStoppedAndGoesOn() {
        onMain { browser.setMediaItem(MediaItem.Builder().setMediaId("car-3").build()); browser.prepare() }
        until("spielt car-3") { browser.currentMediaItem?.mediaId == "car-3" && browser.mediaItemCount == 3 }
        onMain {
            assertEquals(90_000, browser.currentPosition)
            assertEquals(listOf("car-3", "car-2", "car-1"), (0 until 3).map { browser.getMediaItemAt(it).mediaId })
            assertEquals("Frühdenker", browser.mediaMetadata.artist); assertEquals("", browser.mediaMetadata.albumTitle.toString())
            // The address stays inside, a private feed's can carry a token.
            assertNull(browser.currentMediaItem!!.requestMetadata.mediaUri)
        }
        assertEquals("https://audio.example.invalid/3.mp3", Origins["car-3"]!!.audio)
    }

    @Test fun onlyWhatWasStartedIsInTheHistory() {
        onMain { browser.setMediaItem(MediaItem.Builder().setMediaId("car-3").build()) }
        until("liegt bereit") { browser.mediaItemCount == 3 }
        Thread.sleep(300)
        assertEquals(emptyList<String>(), archive.ids("history"))
        onMain { browser.play() }
        until("im Verlauf") { archive.ids("history") == listOf("car-3") }
    }

    @Test fun thePlayerShowsACoverACarCanOpen() {
        val shown = before.firstOrNull { it.art.startsWith("https://") && it.audio.isNotBlank() } ?: return
        onMain { browser.setMediaItem(MediaItem.Builder().setMediaId(shown.id).build()) }
        until("mit Bild") { browser.currentMediaItem?.mediaId == shown.id && browser.mediaMetadata.artworkUri != null }
        lateinit var cover: Uri
        onMain { cover = browser.mediaMetadata.artworkUri!! }
        assertEquals("content", cover.scheme)
        assertEquals(context.packageName + ".covers", cover.authority)
    }

    @Test fun theFirstWishForASpeakerDoesNotInterrupt() {
        val wanted = archive.prefs.getBoolean("cast", false)
        try {
            onMain { browser.setMediaItem(MediaItem.Builder().setMediaId("car-3").build()) }
            until("car-3") { browser.mediaItemCount == 3 }
            onMain { Speakers.turnOn(context) }
            Thread.sleep(800)
            onMain {
                assertEquals("car-3", browser.currentMediaItem?.mediaId); assertEquals(90_000, browser.currentPosition)
                assertEquals(3, browser.mediaItemCount); assertEquals(10_000, browser.seekBackIncrement)
                browser.seekTo(1, 5_000)
            }
            until("car-2") { browser.currentMediaItem?.mediaId == "car-2" && browser.currentPosition == 5_000L }
        } finally { archive.prefs.edit().putBoolean("cast", wanted).commit() }
    }

    @Test fun aSpokenWishFindsTheShow() {
        onMain { browser.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("Frühdenker").build()).build()) }
        until("Neueste Folge") { browser.currentMediaItem?.mediaId == "car-4" }
    }

    @Test fun searchCountsAndDelivers() {
        ask { browser.search("Testfolge", null) }
        assertTrue(ask { browser.getSearchResult("Testfolge", 0, 50, null) }.value!!.size >= 5)
        assertEquals("show:Wissen", ask { browser.getSearchResult("Wissen", 0, 50, null) }.value!!.first().mediaId)
    }

    @Test fun buttonsSaveAndChangeTheSpeed() {
        val speed = archive.prefs.getFloat("speed", 1f)
        archive.prefs.edit().putFloat("speed", 1f).commit()
        try {
            onMain { browser.setMediaItem(MediaItem.Builder().setMediaId("car-1").build()) }
            until("car-1") { browser.currentMediaItem?.mediaMetadata?.title == "Testfolge 1" }
            onMain { assertEquals(4, browser.mediaButtonPreferences.size) }
            ask { browser.sendCustomCommand(SessionCommand("de.hoerraum.SAVE", Bundle.EMPTY), Bundle.EMPTY) }
            assertEquals(listOf("car-1", "car-5"), archive.ids("saved"))
            until("Zeichen gefüllt") { browser.mediaButtonPreferences.any { it.displayName == tr(R.string.now_saved) } }
            ask { browser.sendCustomCommand(SessionCommand("de.hoerraum.RATE", Bundle.EMPTY), Bundle.EMPTY) }
            until("1,2-fach") { browser.playbackParameters.speed == 1.2f }
        } finally { archive.prefs.edit().putFloat("speed", speed).commit() }
    }

    @Test fun theOldInterfaceCarsUseWorksToo() {
        val connected = CompletableFuture<String>()
        val loaded = CompletableFuture<List<PlatformBrowser.MediaItem>>()
        lateinit var old: PlatformBrowser
        onMain {
            old = PlatformBrowser(context, ComponentName(context, PlaybackService::class.java), object : PlatformBrowser.ConnectionCallback() {
                override fun onConnected() { connected.complete(old.root) }
                override fun onConnectionFailed() { connected.completeExceptionally(AssertionError("abgelehnt")) }
            }, null)
            old.connect()
        }
        val root = connected.get(20, TimeUnit.SECONDS)
        onMain { old.subscribe(root, object : PlatformBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(parent: String, items: MutableList<PlatformBrowser.MediaItem>) { loaded.complete(items) }
        }) }
        assertEquals(listOf(R.string.tab_today, R.string.shows, R.string.tab_library).map { tr(it) }, loaded.get(20, TimeUnit.SECONDS).map { it.description.title.toString() })
        val rows = CompletableFuture<List<PlatformBrowser.MediaItem>>()
        onMain { old.subscribe("show:Wissen", object : PlatformBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(parent: String, items: MutableList<PlatformBrowser.MediaItem>) { rows.complete(items) }
        }) }
        rows.get(20, TimeUnit.SECONDS).first { it.mediaId == "car-5" }.description.let {
            assertEquals("Testfolge 5", it.title.toString())
            assertEquals(fields(tr(R.string.date_today), lengthLabel(600_000)), it.subtitle.toString())
        }
        onMain { old.disconnect() }
    }

    @Test fun coversAreHandedOutAndNothingElse() {
        val base = Uri.parse("content://${context.packageName}.covers")
        for (bad in listOf("abc", "../library", "0".repeat(32))) {
            assertTrue(bad, runCatching { context.contentResolver.openFileDescriptor(base.buildUpon().appendPath(bad).build(), "r") }.isFailure)
        }
        assertTrue(runCatching { context.contentResolver.openFileDescriptor(base.buildUpon().appendPath("0".repeat(32)).build(), "w") }.isFailure)
        if (InstrumentationRegistry.getArguments().getString("network") != "true") return
        val cover = Covers.uri(context, stations.first().art)!!
        val picture = context.contentResolver.openInputStream(cover).use(BitmapFactory::decodeStream)
        assertTrue("${picture.width}", picture.width in 200..960)
    }

    @Test fun theSeekButtonsGoTenBackAndThirtyOn() {
        onMain { browser.setMediaItem(MediaItem.Builder().setMediaId("car-3").build()) }
        until("car-3") { browser.currentMediaItem?.mediaId == "car-3" }
        onMain { assertEquals(10_000, browser.seekBackIncrement); assertEquals(30_000, browser.seekForwardIncrement) }
    }
}
