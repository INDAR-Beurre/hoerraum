package de.hoerraum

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
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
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

/** Fallback for devices where the publisher cannot load in WebView. */
fun openPublisher(context: Context, library: Library, url: String) {
    val safe = publisherLink(url) ?: return library.notice("Dieser Link lässt sich nicht öffnen.")
    launchPublisherTab(context, library, safe)
}

fun openPublisherAccount(context: Context, library: Library) {
    launchPublisherTab(context, library, FAZ_ACCOUNT)
}

private fun launchPublisherTab(context: Context, library: Library, safe: String) {
    library.pause()
    try {
        val tab = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(if (safe == FAZ_ACCOUNT) CustomTabsIntent.SHARE_STATE_OFF else CustomTabsIntent.SHARE_STATE_ON)
            .build()
        CustomTabsClient.getPackageName(context, null)?.let { tab.intent.setPackage(it) }
        tab.launchUrl(context, Uri.parse(safe))
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safe)))
        } catch (_: Exception) { library.notice("Kein Browser verfügbar.") }
    }
}
