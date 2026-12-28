package de.hoerraum

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import de.hoerraum.glass.LocalGlassOpacity
import de.hoerraum.theme.MaterialGlassTheme

class MainActivity : ComponentActivity() {
    private val library by viewModels<Library>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receive(intent)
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
            }
            MaterialGlassTheme(dark) {
                CompositionLocalProvider(LocalGlassOpacity provides library.opacity) {
                    Surface(color = MaterialTheme.colorScheme.background) { Hoerraum(library) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val safe = publisherLink(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
        if (safe == null) library.notice("Nur Podcast- und Artikellinks von FAZ.NET lassen sich speichern.")
        else library.sharedUrl = safe
    }
}

/** FAZ+ sign-in and subscriber playback stay in the user's external browser. */
fun openPublisher(context: Context, library: Library, url: String) {
    val safe = publisherLink(url) ?: return library.notice("Dieser Link lässt sich nicht öffnen.")
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        library.pause()
    } catch (_: android.content.ActivityNotFoundException) {
        library.notice("Kein Browser verfügbar.")
    } catch (_: SecurityException) {
        library.notice("FAZ.NET lässt sich nicht öffnen.")
    }
}
