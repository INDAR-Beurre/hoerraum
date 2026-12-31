package de.hoerraum

import de.hoerraum.ui.pop
import kotlinx.coroutines.launch
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.motion.Motion
import de.hoerraum.motion.Glide
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import de.hoerraum.ui.QuietButton
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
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
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.hoerraum.glass.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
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

internal fun resumePosition(position: Long, duration: Long): Long =
    if (duration > 30_000 && position in 5_000L until duration - 15_000) position else 0L

/** Where FAZ.NET leaves someone after the login: on its front page, or on the one of its subscription shop. */
internal fun isReturnLanding(url: String): Boolean = when (fazOrigin(url)) {
    "www.faz.net" -> URI(url).rawPath in listOf("", "/", "/podcasts", "/podcasts/")
    "abo.faz.net" -> URI(url).rawPath in listOf("", "/")
    else -> false
}

class PublisherSession(val page: String, val episode: PublisherEpisode?) {
    var minimized by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    val playable = episode?.page == page && isPodcastArticle(page)
    var preparing by mutableStateOf(playable)
    val compact get() = preparing || minimized
    var command = if (playable) "play" else ""
    var showControls by mutableStateOf(false)
    var started = false
    var seekMs: Long? = null
        private set
    var rate by mutableFloatStateOf(1f)
        private set
    var rateAvailable by mutableStateOf(true)
        private set
    var rateRequest: Float? = null
        private set
    fun requestRate(value: Float) {
        if (!playable || value !in .5f..3f) return
        rateRequest = value
        wakePlayer()
    }
    fun acknowledgeRate(value: Float, accepted: Boolean) {
        if (rateRequest != value) return
        if (accepted) rate = value
        rateAvailable = accepted
        rateRequest = null
    }
    internal var sheet by mutableStateOf<PublisherSheet?>(null)
    var sleepUntil by mutableLongStateOf(0L)
    var pausedByTimer by mutableStateOf(false)
    fun seek(ms: Long) {
        if (!playable || !started || durationMs <= 0) return
        seekMs = ms.coerceIn(0, durationMs)
        wakePlayer()
    }
    fun skip(delta: Long) { seek((seekMs ?: positionMs) + delta) }
    fun acknowledgeSeek(ms: Long) { if (seekMs == ms) seekMs = null }
    var returningFromLogin = false
    private val wake = Channel<Unit>(Channel.CONFLATED)

    suspend fun awaitChange(timeoutMs: Long) {
        withTimeoutOrNull(timeoutMs) { wake.receive() }
    }

    fun wakePlayer() { wake.trySend(Unit) }

    fun request(play: Boolean) {
        if (!playable) return
        if (play) pausedByTimer = false
        command = if (play) "play" else "pause"
        wakePlayer()
    }

    fun pageStarted(url: String) {
        val origin = fazOrigin(url)
        if (origin == "id.faz.net" || origin == "abo.faz.net") returningFromLogin = true
        if (!playable) return
        if (publisherLink(url) == page) {
            if (returningFromLogin) {
                returningFromLogin = false
                request(true)
                preparing = true
            }
        } else expand()
    }
    fun expand() {
        sheet = null
        showControls = false
        preparing = false
        minimized = false
        rateRequest = null
    }
}

// Only the selected article's own podcast control can receive a play/pause command.
// Never read form fields, account data, cookies, media sources or the page body.
private fun publisherState(page: String, command: String, seek: Long? = null, speed: Float? = null): String = """
    (() => {
        if (location.origin + location.pathname !== ${JSONObject.quote(page)}) return null;
        const first = document.querySelector('audio');
        const audio = first?.paused ? Array.from(document.querySelectorAll('audio')).find(item => !item.paused) || first : first;
        const button = document.querySelector('[data-selector="media-label"] button[track-label="Podcast"]') ||
            document.querySelector('button[track-label="Podcast"]');
        const label = button?.querySelector('svg title')?.textContent.trim() || '';
        const playing = label === 'Pausieren' || !!(audio && !audio.paused && !audio.ended);
        let position = audio && Number.isFinite(audio.currentTime) ? Math.round(audio.currentTime * 1000) : 0;
        const duration = audio && Number.isFinite(audio.duration) ? Math.round(audio.duration * 1000) : 0;
        let code = playing ? 2 : (button ? 1 : 0);
        if (document.readyState === 'loading' && !playing) return null;
        const target = $seek;
        const speed = $speed;
        let adjusted = false;
        if (speed !== null && audio && Number.isFinite(speed) && speed >= .25 && speed <= 3) {
            try { audio.playbackRate = speed; adjusted = true; } catch (_) {}
        }
        let sought = false;
        if (target !== null && audio && duration > 0 && audio.seekable.length) {
            try {
                audio.currentTime = Math.min(target, duration) / 1000;
                position = Math.round(audio.currentTime * 1000);
                sought = true;
            } catch (_) {}
        }
        if (button && !button.disabled && '$command' === 'play' && !playing) { button.click(); code = 3;
        } else if (button && !button.disabled && '$command' === 'pause' && playing) { button.click(); code = 3;
        }
        // evaluateJavascript encodes the return value as JSON once.
        const login = !playing && !!document.querySelector('#faz-paywall [data-external-selector="paywall-login-button"]');
        return {code,playing,position,duration,sought,login,rate: audio?.playbackRate || 1,adjusted};
    })()
""".trimIndent()

@Composable
internal fun RowScope.PublisherWords(session: PublisherSession, ep: PublisherEpisode) {
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(ep.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.titleSmall)
        Text(fields("FAZ+", if (session.durationMs > 0) clock(session.positionMs) else ep.show), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = type.bodySmall, color = ink.onSurfaceVariant)
        if (session.durationMs > 0) {
            LinearProgressIndicator(
                progress = { (session.positionMs.toFloat() / session.durationMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp).height(2.dp),
                gapSize = 0.dp, drawStopIndicator = {})
        }
    }
}

@Composable
internal fun PublisherMiniPlayer(session: PublisherSession, stage: PlayerStage, dock: Modifier, close: () -> Unit) {
    val ep = session.episode ?: return
    Row(Modifier.miniPlayer().then(dock).liquidTug(maxX = 10.dp, maxY = 6.dp)
        .liquidGlass(32.dp, glassTint()).clip(RoundedCornerShape(32.dp))
        .clickable(enabled = !session.preparing) { Haptics.play(Buzz.Tap); session.showControls = true }
        .handedOver(stage).padding(start = 11.dp, end = 6.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Artwork(ep.art, ep.show, 42, 8)
        PublisherWords(session, ep)
        if (session.preparing) {
            CircularProgressIndicator(Modifier.padding(12.dp).size(22.dp), strokeWidth = 2.dp)
        } else Action(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (session.playing) tr(R.string.plus_pause) else tr(R.string.plus_play)) { session.request(!session.playing) }
        Action(Icons.Rounded.Close, tr(R.string.plus_stop), click = close)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PublisherPlayer(lib: Library, nav: Pages, session: PublisherSession) {
    LaunchedEffect(session.sleepUntil) {
        val end = session.sleepUntil
        if (end > 0) {
            delay((end - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
            if (session.sleepUntil == end) {
                session.sleepUntil = 0L
                session.pausedByTimer = session.playing
                session.request(false)
            }
        }
    }
    var web by remember { mutableStateOf<WebView?>(null) }
    var host by remember { mutableStateOf(fazOrigin(session.page)) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(WebView.getCurrentWebViewPackage() == null) }
    var retry by remember { mutableIntStateOf(0) }
    var canControl by remember { mutableStateOf(false) }
    var article by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val mini = session.compact && !checking
    // Where the page is: 0 fills the screen, 1 is below it. It comes up like a sheet and goes down again.
    val away = remember { Glide(1f) }
    val seen by remember { derivedStateOf { away.value < 1f } }
    val scope = rememberCoroutineScope()
    LaunchedEffect(mini) {
        if (!mini) { withFrameNanos { }; withFrameNanos { } }
        away.glideTo(if (mini) 1f else 0f, Motion.push())
    }
    fun gone() {
        if (nav.publisher === session) {
            nav.pendingEpisode = null
            nav.publisher = null
        }
    }
    var leaving by remember { mutableStateOf(false) }
    fun close() {
        if (leaving) return
        if (!seen) return gone()
        leaving = true
        scope.launch {
            away.glideTo(1f, Motion.push())
            gone()
        }
    }
    fun confirm() {
        if (web == null || checking) return
        session.expand()
        article = false
        checking = true
        lib.access = Access.Checking
    }
    DisposableEffect(session) {
        onDispose { if (lib.access == Access.Checking) lib.access = Access.Unknown }
    }
    LaunchedEffect(checking, web, failed) {
        if (!checking) return@LaunchedEffect
        val view = web
        val candidates = buildList {
            if (session.playable) add(session.page) else nav.pendingEpisode?.let { add(it.page) }
            lib.publisherEpisodes.values.forEach { entries -> entries.firstOrNull()?.let { add(it.page) } }
        }
        val result = if (failed || view == null) Access.Unavailable else try {
            withTimeoutOrNull(35_000) {
                val pages = candidates.ifEmpty {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        readPublisherEpisodes(stations.first()).map { it.page }
                    }
                }
                checkAccess(view, pages)
            } ?: Access.Unavailable
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { Access.Unavailable }
        if (nav.publisher !== session) return@LaunchedEffect
        away.glideTo(1f, Motion.push())
        if (nav.publisher !== session) return@LaunchedEffect
        lib.access = result
        checking = false
        nav.finishCheck(session, result)
        if (result == Access.Plus && nav.publisher == null) lib.notice(tr(R.string.plus_connected))
    }
    fun leave() {
        when {
            checking || failed -> close()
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
            delay(if (loading) 40_000L else 20_000L)
            session.expand()
        }
    }
    val scripts = remember(session.page) {
        listOf("", "play", "pause").associateWith { publisherState(session.page, it) }
    }
    DisposableEffect(session) {
        onDispose { lib.savePlusPosition(session) }
    }
    LaunchedEffect(web, article, failed) {
        val view = web ?: return@LaunchedEffect
        if (failed || !article) return@LaunchedEffect
        // Poll the selected article only. Read commands directly so a stopped Activity
        // need not recompose for a media button to work.
        var misses = 0
        var asked = 0
        var waiting = 0
        var clicks = 0
        var lastSaved = 0L
        var heardAt = 0L
        var resumeChecked = false
        var seekAttempts = 0
        // The article may already be interactive while secondary resources are loading.
        while (true) {
            val command = session.command
            val seek = session.seekMs
            val rate = session.rateRequest
            val script = if (seek == null && rate == null) scripts.getValue(command)
                else publisherState(session.page, command, seek, rate)
            val value = suspendCancellableCoroutine<String?> { result ->
                view.evaluateJavascript(script) {
                    if (result.isActive) result.resume(it)
                }
            }
            if (web !== view || !article || failed) return@LaunchedEffect
            val state = runCatching { JSONObject(value ?: "null") }.getOrNull()
            val code = state?.optInt("code") ?: 0
            // A login prompt from the server can disappear again while the page wakes up. One that stays is meant.
            asked = if (state?.optBoolean("login") == true && view.progress == 100) asked + 1 else 0
            if (asked == 10 && lib.access == Access.Plus) lib.loginExpired()
            if (state == null || code == 0) {
                if (++misses >= 12 && !loading) {
                    session.expand()
                    canControl = false
                    PublisherKeepAliveService.release(session)
                    session.playing = false
                }
                session.awaitChange(if (misses < 12) 300 else 1500)
                continue
            }
            misses = 0
            val playing = state.optBoolean("playing")
            val previousRate = session.rate
            if (rate != null) session.acknowledgeRate(rate,
                state.optBoolean("adjusted") && kotlin.math.abs(state.optDouble("rate", 1.0).toFloat() - rate) < .02f)
            val duration = state.optLong("duration").coerceAtLeast(0L)
            val changed = previousRate != session.rate || session.playing != playing || session.durationMs != duration
            session.positionMs = state.optLong("position").coerceAtLeast(0L)
            session.durationMs = duration
            session.playing = playing
            val now = android.os.SystemClock.elapsedRealtime()
            if (playing && heardAt > 0) ListeningWeek.add(view.context.applicationContext, now - heardAt)
            heardAt = if (playing) now else 0L
            if (playing) session.started = true
            val sought = state.optBoolean("sought")
            if (seek != null && (sought || ++seekAttempts >= 4)) {
                session.acknowledgeSeek(seek)
                seekAttempts = 0
            }
            if (!resumeChecked && playing && duration > 0) {
                resumeChecked = true
                val saved = resumePosition(lib.plusPosition(session.page), duration)
                if (saved > 0 && session.positionMs < 5_000 && seek == null) session.seek(saved)
            }
            if (session.started && (changed || sought || kotlin.math.abs(session.positionMs - lastSaved) >= 15_000)) {
                lib.savePlusPosition(session)
                lastSaved = session.positionMs
            }
            if (playing && !canControl) {
                session.minimized = true
                session.preparing = false
                canControl = true
            }
            if ((changed || sought) && !PublisherKeepAliveService.sync(view.context.applicationContext, session)) {
                lib.notice(tr(R.string.faz_no_background))
            }
            if (command.isNotEmpty() && command == session.command &&
                (code == 3 || playing == (command == "play"))) {
                session.command = ""
                if (code == 3) clicks++
            }
            // A server-rendered button can precede its click listener. Bound retries to startup.
            if (session.preparing && !playing && clicks in 1..2) {
                waiting++
                if (waiting == 7 || waiting == 25) session.request(true)
            }
            session.awaitChange(when {
                code == 3 || session.seekMs != null -> 120L
                session.preparing -> 300L
                view.windowVisibility != View.VISIBLE -> 5000L
                !playing && session.minimized -> 4000L
                else -> 1000L
            })
        }
    }
    // Keep a single attached WebView while browsing. No WebView lives inside a pager or lazy list.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        // Out of sight it stands beside the screen, where it is still drawn and goes on playing.
        Column(Modifier.fillMaxSize().offset { if (away.value >= 1f) IntOffset(width, 0) else IntOffset(0, (height * away.value).toInt().coerceAtLeast(0)) }
            .background(ink.background).systemBarsPadding().imePadding()) {
            if (!mini || seen) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Action(if (canControl) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.ArrowBack,
                    if (canControl) tr(R.string.plus_minimise) else tr(R.string.back), click = ::leave)
                Text(host ?: "FAZ.NET", Modifier.weight(1f), style = type.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (!checking && !failed && !canControl) {
                    QuietButton(onClick = ::confirm) { Text(tr(R.string.done)) }
                }
                session.episode?.takeIf { canControl }?.let { ep ->
                    val saved = ep.page in lib.links
                    Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (saved) tr(R.string.unsave_episode) else tr(R.string.plus_save), ink.primary) { lib.toggleLink(ep) }
                }
                Action(Icons.Rounded.Close, tr(R.string.plus_close), click = ::close)
            }
            if (failed) {
                Note(Icons.Rounded.CloudOff, tr(R.string.faz_unavailable), action = tr(R.string.retry)) {
                    if (WebView.getCurrentWebViewPackage() != null) {
                        session.request(true)
                        session.preparing = session.playable
                        retry++
                        loading = true
                        failed = false
                    } else lib.notice(tr(R.string.faz_no_webview))
                }
            } else key(retry) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // Until its first frame a WebView fills whatever it may draw on, which without a clip is the window.
                    AndroidView(modifier = Modifier.fillMaxSize().clipToBounds(), factory = { activity ->
                        WebView.setWebContentsDebuggingEnabled(false)
                        WebView(activity).apply {
                            settings.apply {
                                setGeolocationEnabled(false)
                                setSupportMultipleWindows(false)
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowContentAccess = false
                                allowFileAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                mediaPlaybackRequiresUserGesture = !session.playable
                                loadsImagesAutomatically = !mini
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
                                    PublisherKeepAliveService.release(session)
                                    session.playing = false
                                    if (!checking) session.pageStarted(url)
                                }

                                override fun onPageCommitVisible(view: WebView, url: String) {
                                    if (!checking && view === web && session.playable && publisherLink(url) == session.page) {
                                        article = true
                                    }
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    if (view !== web || view.url != url) return
                                    loading = false
                                    if (checking) return
                                    article = session.playable && publisherLink(url) == session.page
                                    if (session.returningFromLogin && !article && isReturnLanding(url)) {
                                        confirm()
                                    }
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (web === view && request.isForMainFrame) failed = true
                                }

                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                    if (web === view && request.isForMainFrame && response.statusCode >= 500) failed = true
                                }

                                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                                    handler.cancel()
                                    if (web === view && error.url == view.url) failed = true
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
                        PublisherKeepAliveService.release(session)
                        view.destroy()
                    }, update = { view ->
                        view.importantForAccessibility = if (mini || checking) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        // Account pages and expanded articles retain normal images.
                        if (view.settings.loadsImagesAutomatically == mini) {
                            view.settings.loadsImagesAutomatically = !mini
                        }
                        if (mini && view.hasFocus()) view.clearFocus()
                    })
                    val reduced = LocalReducedMotion.current
                    androidx.compose.animation.AnimatedVisibility(checking,
                        enter = if (reduced) EnterTransition.None else fadeIn(tween(160)),
                        exit = if (reduced) ExitTransition.None else fadeOut(tween(160))) {
                        Surface(Modifier.fillMaxSize(), color = ink.background) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(Modifier.size(28.dp))
                                Text(tr(R.string.plus_checking), Modifier.padding(top = 12.dp), style = type.bodyMedium)
                            }
                        }
                    }
                    val busy = loading && !checking
                    Box(Modifier.pop(busy)) { if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}
