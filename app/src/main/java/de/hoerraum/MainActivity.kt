package de.hoerraum

import androidx.compose.ui.platform.LocalConfiguration
import android.provider.MediaStore
import android.provider.Settings
import android.app.SearchManager
import de.hoerraum.glass.Phone
import android.content.res.Configuration
import kotlinx.coroutines.Dispatchers
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import de.hoerraum.glass.LocalGlassLook
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.motion.isReducedMotion
import de.hoerraum.theme.HoerraumTheme
import de.hoerraum.ui.Haptics
import androidx.compose.ui.platform.LocalHapticFeedback

class MainActivity : ComponentActivity() {
    private val library by viewModels<Library>()
    private var reducedMotion by mutableStateOf(false)

    private fun readReducedMotion() {
        val scale = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        reducedMotion = isReducedMotion(scale)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readReducedMotion()
        CatalogRefresh.schedule(applicationContext)
        Phone.settle(applicationContext)
        val night = when (library.night) { 1 -> false; 2 -> true
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
        lifecycleScope.launch(Dispatchers.Default) { CoverSeeds.warm(applicationContext, night); CoverSeeds.warm(applicationContext, !night) }
        if (savedInstanceState == null) receive(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    while (true) {
                        library.refreshIfStale()
                        delay(CATALOG_CHECK)
                    }
                }
                snapshotFlow { library.playing && !library.buffering }.collectLatest { active ->
                    if (active) library.trackPosition()
                }
            }
        }
        setContent {
            val dark = when (library.night) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            // Asked for again after a turn: the system then goes back to the icons of the light theme.
            LaunchedEffect(dark, LocalConfiguration.current) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
                // Shows for a moment when the window turns or resizes, which no longer starts the activity anew.
                window.setBackgroundDrawable(ColorDrawable(if (dark) 0xFF141218.toInt() else 0xFFFDF7FF.toInt()))
            }
            LaunchedEffect(library.restored, library.colourCover) { library.keepColour() }
            HoerraumTheme(dark, library.accent, library.colourCover) {
                // Building the glass shader would hold up the very first frame, so the bars start out painted.
                var settled by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(450); settled = true }
                val look = remember(library.glass, settled, Phone.power) {
                    library.glass.copy(liquid = library.glass.liquid && settled, power = Phone.power)
                }
                CompositionLocalProvider(
                    LocalHapticFeedback provides Haptics.feedback,
                    LocalGlassLook provides look,
                    LocalReducedMotion provides reducedMotion,
                ) {
                    Surface(color = MaterialTheme.colorScheme.background) { Hoerraum(library) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        readReducedMotion()
        library.visible = true
        Phone.settle(applicationContext)
        Phone.watch(this)
        library.checkNews()
    }

    override fun onStop() {
        library.visible = false
        Phone.rest(this)
        super.onStop()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) Touch.down = true
        Touch.moved(event.x, event.y)
        return try { super.dispatchTouchEvent(event) } finally {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) Touch.down = false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        if (intent.action == News.ACTION) {
            // Reopened from the recent apps, the old tap says nothing any more.
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) library.openShow = intent.getStringExtra(News.SHOW)
            return
        }
        if (intent.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) library.playSpoken(intent.getStringExtra(SearchManager.QUERY).orEmpty())
            return
        }
        if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val safe = publisherLink(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
        if (safe == null) library.notice(tr(R.string.faz_only_links))
        else library.sharedUrl = safe
    }
}
