package de.hoerraum

import android.webkit.WebView
import java.net.URI
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import org.json.JSONObject

internal enum class Access { Unknown, Checking, Plus, Free, SignedOut, Unavailable }

// Verify access, not a billing tier. Never look at forms, cookie values, or profile text.
internal fun accessResult(signal: String?): Access = when (signal) {
    "1" -> Access.Plus
    "2" -> Access.Free
    "3" -> Access.SignedOut
    else -> Access.Unavailable
}

internal fun isPodcastArticle(url: String): Boolean =
    url.startsWith(FAZ_PODCASTS) && url.endsWith(".html") && publisherLink(url) == url &&
        runCatching { URI(url).rawPath.endsWith(".html") }.getOrDefault(false)

// Confirm that the public version is actually restricted before checking the same
// article inside the existing browser. An unlocked public episode proves nothing.
internal fun accessProbe(candidates: List<String>): String? {
    for (page in candidates.filter(::isPodcastArticle).distinct().take(2)) {
        val restricted = runCatching {
            val html = readDirectory(page, "faz.net").substringBefore("</main>")
            "id=\"faz-paywall\"" in html && "track-label=\"Podcast\"" in html
        }.getOrDefault(false)
        if (restricted) return page
    }
    return null
}

private fun accessScript(page: String) = """
    (() => {
        if (location.origin + location.pathname !== ${JSONObject.quote(page)} ||
            document.readyState === 'loading' ||
            !document.querySelector('[data-selector="media-label"] button[track-label="Podcast"]')) return 0;
        const wall = document.querySelector('#faz-paywall, .wall.paywall');
        if (wall) {
            if (document.querySelector('.wall--is-logged-in')) return 2;
            if (wall.querySelector('[data-external-selector="paywall-login-button"]')) return 3;
            return 0;
        }
        const content = document.querySelector('.walled-content [data-selector="body-elements-container"]');
        return content && document.querySelector('[data-selector="article-rights"]') ? 1 : 0;
    })()
""".trimIndent()

internal suspend fun checkAccess(web: WebView, candidates: List<String>): Access {
    val page = withContext(Dispatchers.IO) { accessProbe(candidates) } ?: return Access.Unavailable
    val script = accessScript(page)
    web.loadUrl(page)
    var last = Access.Unknown
    var same = 0
    repeat(48) {
        delay(400)
        if (publisherLink(web.url.orEmpty()) != page || web.progress < 65) return@repeat
        val signal = suspendCancellableCoroutine<String?> { result ->
            web.evaluateJavascript(script) { if (result.isActive) result.resume(it) }
        }
        val state = accessResult(signal)
        same = if (state == last) same + 1 else 1
        last = state
        // An initial server-rendered login prompt can disappear during hydration.
        if (state == Access.Plus && same >= 2) return state
        if (state == Access.Free && same >= 4 && web.progress == 100) return state
        if (state == Access.SignedOut && same >= 10 && web.progress == 100) return state
    }
    return Access.Unavailable
}
