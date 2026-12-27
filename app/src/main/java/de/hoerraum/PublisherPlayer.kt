package de.hoerraum

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.net.URI

// Only first-party HTTPS pages may replace the page displaying the account UI.
// Media, consent frames and other embedded resources remain browser-managed.
internal fun fazOrigin(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return null
    val host = uri.host?.lowercase() ?: return null
    return host.takeIf { it == "faz.net" || it.endsWith(".faz.net") }
}

private enum class PageProblem { Connection, Navigation, Renderer }

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PublisherPlayer(lib: Library, nav: Pages, entry: String) = key(entry) {
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var origin by remember { mutableStateOf(fazOrigin(entry)) }
    var canGoBack by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var problem by remember {
        mutableStateOf(if (WebView.getCurrentWebViewPackage() == null) PageProblem.Renderer else null)
    }
    var retry by remember { mutableIntStateOf(0) }
    var fallback by remember { mutableStateOf(entry) }

    fun restart() {
        if (WebView.getCurrentWebViewPackage() == null) {
            openPublisher(context, lib, entry)
            return
        }
        web = null
        origin = fazOrigin(entry)
        loading = true
        canGoBack = false
        problem = null
        retry++
    }

    fun leave() {
        if (problem == null && canGoBack) web?.goBack() else nav.publisher = null
    }

    fun openBrowser() {
        if (fallback == FAZ_ACCOUNT) openPublisherAccount(context, lib)
        else openPublisher(context, lib, fallback)
    }

    BackHandler(enabled = nav.panel == Panel.None) { leave() }
    LaunchedEffect(Unit) { lib.pause() }
    LaunchedEffect(problem) {
        // Retry a transient catalogue load once. Never resubmit a login form.
        if (problem == PageProblem.Connection && retry == 0 && fallback == entry) {
            delay(1800)
            restart()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Action(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück") { leave() }
            Text(origin ?: "FAZ.NET", Modifier.weight(1f).clickable(onClickLabel = "Podcast-Übersicht") {
                if (problem == null) web?.loadUrl(FAZ_PODCASTS) else restart()
            }.padding(vertical = 14.dp), style = type.titleSmall,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Action(Icons.Rounded.Podcasts, "Sendungen und gespeicherte Links") { nav.publisher = null }
            Action(Icons.Rounded.AccountCircle, "Bei FAZ.NET anmelden") {
                fallback = FAZ_ACCOUNT
                if (problem == null) web?.loadUrl(FAZ_ACCOUNT) else openBrowser()
            }
            Action(Icons.AutoMirrored.Rounded.OpenInNew, "Im Browser öffnen") { openBrowser() }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (problem == null) key(retry) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { activity ->
                        // This sideload build is debuggable, but account pages must stay private.
                        WebView.setWebContentsDebuggingEnabled(false)
                        WebView(activity).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowContentAccess = false
                                allowFileAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                mediaPlaybackRequiresUserGesture = true
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    if (!request.isForMainFrame) return false
                                    if (fazOrigin(request.url.toString()) != null) return false
                                    lib.notice("Externe Seite im Browser öffnen.")
                                    return true
                                }

                                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                    if (web !== view) return
                                    val host = fazOrigin(url)
                                    if (host == null) {
                                        view.stopLoading()
                                        problem = PageProblem.Navigation
                                        return
                                    }
                                    loading = true
                                    origin = host
                                    // Only remember a canonical page for the optional browser fallback.
                                    fallback = publisherLink(url) ?: if (host == "abo.faz.net") FAZ_ACCOUNT else entry
                                }

                                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                    if (web === view) canGoBack = view.canGoBack()
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    if (web !== view) return
                                    loading = false
                                    canGoBack = view.canGoBack()
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (web === view && request.isForMainFrame) problem = PageProblem.Connection
                                }

                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                    if (web === view && request.isForMainFrame && response.statusCode >= 500)
                                        problem = PageProblem.Connection
                                }

                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    if (web === view) problem = PageProblem.Renderer
                                    return true
                                }
                            }
                            web = this
                            loadUrl(publisherLink(entry) ?: FAZ_PODCASTS)
                        }
                    },
                    onRelease = { view ->
                        if (web === view) web = null
                        view.destroy()
                    }
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            } else {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Note(Icons.Rounded.CloudOff, "FAZ.NET nicht verfügbar", action = "Erneut versuchen") { restart() }
                    TextButton(onClick = { openBrowser() }) { Text("Im Browser öffnen") }
                }
            }
        }
    }
}
