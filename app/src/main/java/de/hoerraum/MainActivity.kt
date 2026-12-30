package de.hoerraum

import android.content.Intent
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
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
import de.hoerraum.theme.HoerraumTheme
import de.hoerraum.ui.Haptics
import androidx.compose.ui.platform.LocalHapticFeedback

class MainActivity : ComponentActivity() {
    private val library by viewModels<Library>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CatalogRefresh.schedule(applicationContext)
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context).components {
                add(OkHttpNetworkFetcherFactory(callFactory = { podcastClient }))
            }.build()
        }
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
            LaunchedEffect(dark) {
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
                CompositionLocalProvider(LocalHapticFeedback provides Haptics.feedback, LocalGlassLook provides
                    if (settled) library.glass else library.glass.copy(liquid = false)) {
                    Surface(color = MaterialTheme.colorScheme.background) { Hoerraum(library) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        library.visible = true
        library.checkNews()
    }

    override fun onStop() {
        library.visible = false
        super.onStop()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) Touch.down = true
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
        if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val safe = publisherLink(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
        if (safe == null) library.notice("Nur Podcast- und Artikellinks von FAZ.NET lassen sich speichern.")
        else library.sharedUrl = safe
    }
}
