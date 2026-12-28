package de.hoerraum

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.hoerraum.glass.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import org.json.JSONObject
import java.net.URI

internal fun fazOrigin(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return null
    val host = uri.host?.lowercase() ?: return null
    return host.takeIf { it == "faz.net" || it.endsWith(".faz.net") }
}

class PublisherSession(val page: String, val episode: PublisherEpisode?) {
    var minimized by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var toggle by mutableIntStateOf(0)
    var resumeAfterLogin by mutableStateOf(false)
    val playable = episode?.page == page && publisherLink(page) == page &&
        page.startsWith(FAZ_PODCASTS) && page.endsWith(".html")
    var preparing by mutableStateOf(playable)
    val compact get() = preparing || minimized
    fun queueResume() { resumeAfterLogin = true; preparing = true }
    fun expand() {
        preparing = false
        minimized = false
    }
}

// Only the selected article's own podcast control can receive a play/pause command.
// Never read form fields, account data, cookies, media sources or the page body.
private fun publisherState(page: String, command: String): String = """
    (() => {
        if (location.origin + location.pathname !== ${JSONObject.quote(page)}) return JSON.stringify({code:0,playing:false,position:0,duration:0});
        const audio = Array.from(document.querySelectorAll('audio')).find(item => item.getClientRects().length || !item.paused) || document.querySelector('audio');
        const button = Array.from(document.querySelectorAll('button[track-label="Podcast"]')).find(item => item.getClientRects().length) || document.querySelector('button[track-label="Podcast"]');
        const label = button?.querySelector('svg title')?.textContent.trim() || '';
        const playing = audio ? (!audio.paused && !audio.ended) : label === 'Pausieren';
        const position = audio && Number.isFinite(audio.currentTime) ? Math.round(audio.currentTime * 1000) : 0;
        const duration = audio && Number.isFinite(audio.duration) ? Math.round(audio.duration * 1000) : 0;
        let code = playing ? 2 : (button ? 1 : 0);
        if (button && !button.disabled && '$command' === 'play' && !playing) { button.click(); code = 3;
        } else if (button && !button.disabled && '$command' === 'pause' && playing) { button.click(); code = 3;
        }
        return JSON.stringify({code,playing,position,duration});
    })()
""".trimIndent()

@Composable
fun PublisherMiniPlayer(session: PublisherSession, close: () -> Unit) {
    val ep = session.episode ?: return
    Row(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(horizontal = 16.dp)
        .liquidGlass(32.dp, glassTint()).clip(RoundedCornerShape(32.dp))
        .clickable { session.expand() }
        .padding(start = 11.dp, end = 6.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Artwork(ep.art, ep.show, 42, 15)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(ep.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.titleSmall)
            Text(fields("FAZ+", ep.show), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = type.bodySmall, color = ink.onSurfaceVariant)
            if (session.durationMs > 0) {
                LinearProgressIndicator(
                    progress = { (session.positionMs.toFloat() / session.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp).height(2.dp),
                    gapSize = 0.dp, drawStopIndicator = {})
            }
        }
        if (session.preparing) {
            CircularProgressIndicator(Modifier.padding(12.dp).size(22.dp), strokeWidth = 2.dp)
        } else Action(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (session.playing) "FAZ+ pausieren" else "FAZ+ abspielen") { session.toggle++ }
        Action(Icons.Rounded.Close, "FAZ+ beenden", click = close)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PublisherPlayer(lib: Library, nav: Pages, session: PublisherSession) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var host by remember { mutableStateOf(fazOrigin(session.page)) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(WebView.getCurrentWebViewPackage() == null) }
    var retry by remember { mutableIntStateOf(0) }
    var canControl by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(if (session.playable) "play" else "") }
    var article by remember { mutableStateOf(false) }
    val mini = session.compact
    fun close() { nav.publisher = null }
    fun leave() {
        when {
            failed -> close()
            canControl -> session.minimized = true
            web?.canGoBack() == true -> web?.goBack()
            else -> close()
        }
    }
    BackHandler(enabled = !mini) { leave() }
    LaunchedEffect(failed) { if (failed) session.expand() }
    LaunchedEffect(session.preparing, loading) {
        if (session.preparing) {
            // A login prompt, consent screen or changed player must never leave a stuck spinner.
            delay(if (loading) 15_000L else 4_000L)
            session.expand()
        }
    }
    LaunchedEffect(session.toggle) {
        if (session.toggle > 0) pending = if (session.playing) "pause" else "play"
    }
    LaunchedEffect(web, loading, article, pending, failed) {
        val view = web ?: return@LaunchedEffect
        if (failed || loading || !article) return@LaunchedEffect
        // Wait for the publisher's interactive control to mount. Dispatch once per request.
        var attempts = 0
        if (pending == "play" && !canControl) delay(450)
        while (true) {
            val command = pending
            val value = suspendCancellableCoroutine<String?> { result ->
                view.evaluateJavascript(publisherState(session.page, command)) { result.resume(it) }
            }
            if (web !== view || !article || loading || pending != command) return@LaunchedEffect
            val state = runCatching { JSONObject(value ?: "{}") }.getOrNull()
            val code = state?.optInt("code", 0) ?: 0
            val playing = state?.optBoolean("playing", false) ?: false
            session.positionMs = state?.optLong("position", 0L)?.coerceAtLeast(0L) ?: 0L
            session.durationMs = state?.optLong("duration", 0L)?.coerceAtLeast(0L) ?: 0L
            if (playing && !canControl) {
                session.minimized = true
                session.preparing = false
                canControl = true
            }
            session.playing = playing
            if (code == 3 || command.isNotEmpty() && code > 0) pending = ""
            if (code == 0 && session.minimized && attempts >= 3) {
                session.expand()
                canControl = false
            }
            attempts++
            delay(if (attempts < 8) 350 else 900)
            if (attempts == 12 && pending.isNotEmpty()) {
                pending = ""
                session.preparing = false
            }
        }
    }
    // Keep a single attached WebView while browsing. No WebView lives inside a pager or lazy list.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        Column(Modifier.fillMaxSize().offset { IntOffset(if (mini) width else 0, 0) }
            .background(ink.background).systemBarsPadding().imePadding()) {
            if (!mini) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Action(if (canControl) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.ArrowBack,
                    if (canControl) "FAZ+ minimieren" else "Zurück", click = ::leave)
                Text(host ?: "FAZ.NET", Modifier.weight(1f), style = type.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                session.episode?.let { ep ->
                    val saved = ep.page in lib.links
                    Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (saved) "Von Merkliste entfernen" else "FAZ+ merken", ink.primary) { lib.toggleLink(ep) }
                }
                Action(Icons.Rounded.Close, "FAZ+ schließen", click = ::close)
            }
            if (failed) {
                Note(Icons.Rounded.CloudOff, "FAZ.NET nicht verfügbar", action = "Erneut versuchen") {
                    if (WebView.getCurrentWebViewPackage() != null) {
                        retry++
                        loading = true
                        failed = false
                    } else lib.notice("Android System WebView fehlt.")
                }
            } else key(retry) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { activity ->
                        WebView.setWebContentsDebuggingEnabled(false)
                        WebView(activity).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowContentAccess = false
                                allowFileAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                mediaPlaybackRequiresUserGesture = !session.playable
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                    request.isForMainFrame && fazOrigin(request.url.toString()) == null

                                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                    if (view !== web) return
                                    host = fazOrigin(url)
                                    if (host == null) {
                                        view.stopLoading()
                                        failed = true
                                        return
                                    }
                                    loading = true
                                    article = false
                                    canControl = false
                                    if (publisherLink(url) != session.page) session.expand()
                                    else session.minimized = false
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    if (view !== web || view.url != url) return
                                    loading = false
                                    article = session.playable && publisherLink(url) == session.page
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (web === view && request.isForMainFrame) failed = true
                                }

                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                    if (web === view && request.isForMainFrame && response.statusCode >= 500) failed = true
                                }

                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    if (web === view) failed = true
                                    return true
                                }
                            }
                            web = this
                            loadUrl(session.page)
                        }
                    }, onRelease = { view ->
                        if (web === view) web = null
                        view.destroy()
                    }, update = { view ->
                        view.importantForAccessibility = if (mini) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        if (mini) view.clearFocus()
                    })
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
