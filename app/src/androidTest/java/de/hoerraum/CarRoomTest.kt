package de.hoerraum

import android.content.Intent
import android.content.res.Configuration
import androidx.car.app.ScreenManager
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.TabTemplate
import androidx.car.app.testing.SessionController
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Every designed car page, built the way the car asks for it. The library throws where a car would close the app. */
@RunWith(AndroidJUnit4::class)
class CarRoomTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val archive = Archive(context)
    private lateinit var before: List<Episode>
    private lateinit var prefs: Map<String, String?>
    private lateinit var visit: CarVisit
    private lateinit var drive: SessionController
    private val home get() = visit.carContext.getCarService(ScreenManager::class.java).screenStack.first { it is CarHome } as CarHome

    private fun episode(n: Int, title: String, show: String, length: Long = 600_000) = Episode("room-$n", title, show, "https://audio.example.invalid/$n.mp3",
        "", "https://www.faz.net/podcasts/test-$n", System.currentTimeMillis() - n * 3_600_000L, length, "")

    @Before fun keep() {
        before = archive.read().filterNot { it.id.startsWith("room-") }
        prefs = listOf("saved", "upnext", "history", "following").associateWith { archive.prefs.getString(it, null) }
    }

    @After fun restore() {
        onMain { drive.moveToState(Lifecycle.State.DESTROYED); Words.from(context.applicationContext) }
        archive.write(before)
        archive.prefs.edit().apply { prefs.forEach { (key, value) -> putString(key, value) }; remove("time.room-1") }.commit()
    }

    private fun onMain(work: () -> Unit) = instrumentation.runOnMainSync(work)

    private fun start(episodes: List<Episode>) {
        archive.write(episodes)
        archive.prefs.edit().putString("following", "Frühdenker").putString("history", "room-1").putString("saved", "room-2").putString("upnext", "room-3")
            .putLong("time.room-1", 90_000).putLong("refresh", System.currentTimeMillis()).commit()
        onMain {
            visit = CarVisit()
            drive = SessionController(visit, TestCarContext.createCarContext(context), Intent()).moveToState(Lifecycle.State.RESUMED)
        }
        val end = System.currentTimeMillis() + 10_000
        var ready = false
        while (!ready && System.currentTimeMillis() < end) { onMain { ready = visit.shelf != null }; if (!ready) Thread.sleep(50) }
        assertTrue("shelf read", ready)
    }

    private fun page(tab: String) = home.let { it.tab = tab; (it.onGetTemplate() as TabTemplate).tabContents.template }

    @Test fun everyPageInEveryLanguage() {
        val odd = listOf(episode(1, "Begonnen", "Frühdenker"), episode(2, "", "Wissen", 0), episode(3, "#12: Gezählt", "Frühdenker"), episode(4, "   ", "", 0),
            episode(5, "Sehr lang ".repeat(60), "Wissen", Long.MAX_VALUE / 4)) + (6..90).map { episode(it, "Folge $it", "Einspruch") }
        start(odd)
        val tongues = context.resources.assets.locales.map(Locale::forLanguageTag).distinct()
        assertTrue(tongues.size >= 30)
        for (tongue in tongues) onMain {
            Words.from(context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(tongue) }))
            for (tab in listOf(Places.TODAY, Places.SHOWS, Places.LIBRARY, CarHome.SEARCH)) page(tab)
            home.words = "folge"; page(CarHome.SEARCH); home.words = ""
            val shelf = visit.shelf!!
            for (place in shelf.shelves() + shelf.playable.map { Places.SHOW + it.name } + Places.OWN) CarList(visit, place, "").onGetTemplate()
            CarPlaying(visit).onGetTemplate()
        }
    }

    @Test fun nothingLoadedOffersAnotherTry() {
        start(emptyList())
        onMain { assertTrue(page(Places.TODAY) is MessageTemplate); assertTrue(page(Places.LIBRARY) is SectionedItemTemplate) }
    }

    @Test fun threeScreensAtMostHoweverOftenSomethingIsPlayed() {
        start((1..5).map { episode(it, "Folge $it", "Frühdenker") })
        onMain {
            val screens = visit.carContext.getCarService(ScreenManager::class.java)
            // The fake car never says that the app is open.
            val field = ScreenManager::class.java.getDeclaredField("mAppLifecycle").apply { isAccessible = true }
            (field.get(screens) as LifecycleRegistry).currentState = Lifecycle.State.RESUMED
            repeat(12) { visit.open(Places.QUEUE, "x"); visit.showPlayer() }
            assertTrue("${screens.stackSize}", screens.stackSize <= 3)
            assertTrue(screens.top is CarPlaying)
        }
    }

    @Test fun theSwitchTakesTheServiceAway() {
        start(emptyList())
        val ask = Intent("androidx.car.app.CarAppService").setPackage(context.packageName)
        try {
            CarRoom.turn(context, false)
            assertFalse(CarRoom.isOn(context)); assertTrue(context.packageManager.queryIntentServices(ask, 0).isEmpty())
        } finally { CarRoom.turn(context, true) }
        assertTrue(CarRoom.isOn(context)); assertEquals(1, context.packageManager.queryIntentServices(ask, 0).size)
    }
}
