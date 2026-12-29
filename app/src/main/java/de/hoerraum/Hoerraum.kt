package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import kotlin.math.abs
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.*
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.platform.LocalFocusManager
import kotlin.math.roundToInt

enum class Panel { None, Details, Notes, Transcript, Timer, Speed, Settings, Swipe, Queue, Licenses }

@Stable
class Pages {
    // Never put WebView history, redirects or sign-in details in the state saver.
    var publisher by mutableStateOf<PublisherSession?>(null)

    // A failed check can be retried from the account page without losing the selected episode.
    // This transient reference never enters the state saver or a browser redirect.
    var pendingEpisode: PublisherEpisode? = null

    internal fun finishCheck(session: PublisherSession, result: Access) {
        if (publisher !== session) return
        val selected = if (session.playable) session.episode else pendingEpisode
        pendingEpisode = selected.takeUnless { result == Access.Plus }
        publisher = if (result == Access.Plus && selected != null) PublisherSession(selected.page, selected) else null
    }

    fun openFaz(url: String, episode: PublisherEpisode? = null) {
        pendingEpisode = null
        val page = if (url == FAZ_ACCOUNT) url else publisherLink(url) ?: FAZ_PODCASTS
        player = false
        panel = Panel.None
        val current = publisher
        if (current != null && current.page == page && current.compact) {
            current.request(true)
        } else publisher = PublisherSession(page, episode?.takeIf { it.page == page })
    }

    var show by mutableStateOf("")
    var player by mutableStateOf(false)
    var panel by mutableStateOf(Panel.None)
    var detail by mutableStateOf("")
    var goTo by mutableIntStateOf(-1)

    fun info(ep: Episode) {
        detail = ep.id
        panel = Panel.Details
    }

    fun listen(library: Library, ep: Episode, offset: Long? = null) {
        if (ep.audio.isBlank()) { info(ep); return }
        publisher = null
        if (offset != null || ep.id != library.currentId || !library.playing) library.play(ep, offset)
        panel = Panel.None
        player = true
    }

    companion object {
        val saver = listSaver<Pages, Any>(
            save = { listOf(it.show, it.player, it.panel.name, it.detail) },
            restore = { Pages().apply {
                show = it[0] as String
                player = it[1] as Boolean
                panel = Panel.entries.firstOrNull { entry -> entry.name == it[2] } ?: Panel.None
                detail = it[3] as String
            } }
        )
    }
}

private val places = listOf(
    LiquidItem("Heute", Icons.Rounded.Home),
    LiquidItem("Suche", Icons.Rounded.Search),
    LiquidItem("FAZ+", Icons.Rounded.Headphones),
    LiquidItem("Mediathek", Icons.Rounded.LibraryMusic)
)

@Composable
fun Hoerraum(library: Library) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, tween(350)) }
    val nav = rememberSaveable(saver = Pages.saver) { Pages() }
    val bg = MaterialTheme.colorScheme.background
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val pager = rememberPagerState { places.size }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    var swiped by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) swiped = true }
    LaunchedEffect(pager.currentPage) { focus.clearFocus() }
    val jump = remember { Animatable(0f) }
    val select: (Int) -> Unit = {
        swiped = false
        nav.show = ""
        scope.launch {
            val delta = it - pager.currentPage
            if (abs(delta) > 1) {
                // Skip intermediate lazy lists on long jumps. Swipes still track the finger.
                pager.scrollToPage(it)
                jump.snapTo(if (delta > 0) 1f else -1f)
                jump.animateTo(0f, tween(235, easing = LinearOutSlowInEasing))
            } else {
                jump.snapTo(0f)
                pager.animateScrollToPage(it, animationSpec = tween(250, easing = FastOutSlowInEasing))
            }
        }
    }
    LaunchedEffect(nav.goTo) {
        if (nav.goTo >= 0) { select(nav.goTo); nav.goTo = -1 }
    }
    val plusActive = pager.settledPage == 2
    LaunchedEffect(plusActive) {
        if (plusActive) {
            library.refreshIfStale()
            library.loadPublisherAll()
        }
    }
    val session = nav.publisher
    LaunchedEffect(library.playing, session) {
        if (session != null) {
            if (session.minimized && library.playing) nav.publisher = null else library.pause()
        }
    }
    val plusFull = session?.showControls == true
    val full = nav.player && library.current != null
    val playerVisible = remember { MutableTransitionState(full) }
    playerVisible.targetState = full
    val browsing = rememberSaveableStateHolder()
    BackHandler(enabled = plusFull || full || nav.show.isNotEmpty() || pager.currentPage != 0) {
        when {
            plusFull -> session?.showControls = false
            full -> nav.player = false
            nav.show.isNotEmpty() -> nav.show = ""
            else -> select(0)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
        translationY = (1f - entrance.value) * 16.dp.toPx()
        scaleX = .985f + .015f * entrance.value
        scaleY = scaleX
    }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val wide = maxWidth >= 600.dp && maxHeight >= 430.dp
        // Give the controls their own measured space, even with a larger system font.
        val pad = PaddingValues(top = 4.dp, bottom = 56.dp)
        // Keep the list under the entering player until it covers the screen.
        if (!full || !playerVisible.isIdle) browsing.SaveableStateProvider("browse") {
            Column(Modifier.fillMaxSize().systemBarsPadding()
                .padding(start = if (wide) 94.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        HorizontalPager(pager, Modifier.widthIn(max = 700.dp).fillMaxSize().graphicsLayer {
                            translationX = jump.value * 32.dp.toPx()
                            alpha = 1f - .28f * abs(jump.value)
                        }) { page ->
                            Box(Modifier.fillMaxSize().graphicsLayer {
                                val away = abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f)
                                scaleX = 1f - .035f * away
                                scaleY = scaleX
                                alpha = 1f - .24f * away
                            }) {
                                when (page) {
                                    0 -> Today(library, nav, pad)
                                    1 -> SearchPage(library, nav, pad)
                                    2 -> PlusPage(library, nav, pad)
                                    else -> LibraryPage(library, nav, pad, pager.currentPage == page)
                                }
                            }
                        }
                        AnimatedContent(nav.show, modifier = Modifier.fillMaxSize(), transitionSpec = {
                            val back = targetState.isEmpty() || targetState == "*"
                            val direction = if (back) -1 else 1
                            (slideInHorizontally(tween(320, easing = LinearOutSlowInEasing)) { direction * it / 3 } +
                                fadeIn(tween(200))) togetherWith (slideOutHorizontally(tween(235)) { -direction * it / 4 } +
                                fadeOut(tween(180)))
                        }, label = "Sendung") { name ->
                            if (name.isEmpty()) return@AnimatedContent
                            Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.TopCenter) {
                                ShowsPage(library, nav, pad, name)
                            }
                        }
                    }
                    ScrollFade(bg, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp), fromTop = false)
                }
                if (session != null && session.compact) {
                    Spacer(Modifier.height(8.dp))
                    PublisherMiniPlayer(session) { nav.publisher = null }
                } else library.current?.let {
                    Spacer(Modifier.height(8.dp))
                    AnimatedContent(it, transitionSpec = {
                        (slideInVertically { height -> height / 2 } + fadeIn(tween(180))) togetherWith
                            (slideOutVertically { height -> -height / 2 } + fadeOut(tween(120)))
                    }, contentKey = { ep -> ep.id }, label = "Mini-Player") { current ->
                        MiniPlayer(library, nav, current)
                    }
                    if (wide) Spacer(Modifier.height(10.dp))
                }
                if (!wide) {
                    Spacer(Modifier.height(9.dp))
                    LiquidTabBar(places, pager.targetPage, select,
                        Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(horizontal = 16.dp),
                        position = if (swiped) ({ pager.currentPage + pager.currentPageOffsetFraction }) else null,
                        onDrag = { at -> pager.scrollToPage(at.roundToInt(), at - at.roundToInt()) })
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (wide) {
                LiquidRail(places, pager.targetPage, select,
                    Modifier.align(Alignment.CenterStart).padding(start = 12.dp), RailStyle.Labelled)
            }
        }
        val enterPlayer = slideInVertically(tween(300, easing = LinearOutSlowInEasing)) { it } +
            scaleIn(tween(300, easing = LinearOutSlowInEasing), initialScale = .94f)
        val exitPlayer = slideOutVertically(tween(255)) { it } + scaleOut(tween(235), targetScale = .93f)
        AnimatedVisibility(playerVisible, enter = enterPlayer, exit = exitPlayer) {
            library.current?.let { ep ->
                PlayerSurface({ nav.player = false }) { handle -> PlayerPage(library, nav, ep, handle) }
            }
        }
        if (session != null) AnimatedVisibility(plusFull, enter = enterPlayer, exit = exitPlayer) {
            PlayerSurface({ session.showControls = false }) { handle -> PublisherControls(library, session, handle) }
        }
    }
    session?.let { key(it) { PublisherPlayer(library, nav, it) } }
    Panels(library, nav)
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        ListeningFeedback(library)
    }
    val access = library.access
    if (access in listOf(Access.Free, Access.SignedOut, Access.Unavailable) && session == null) {
        fun dismissCheck() {
            library.access = Access.Unknown
            nav.pendingEpisode = null
        }
        AlertDialog(onDismissRequest = ::dismissCheck,
            title = { Text(when (access) {
                Access.Free -> "Kein FAZ+ Abonnement"
                Access.SignedOut -> "Noch nicht angemeldet"
                else -> "FAZ+ nicht prüfbar"
            }) },
            text = { Text(when (access) {
                Access.Free -> "Dieses Konto hat keinen FAZ+ Zugang. Kostenlose Folgen bleiben verfügbar."
                Access.SignedOut -> "Bitte schließe die Anmeldung bei FAZ.NET ab."
                else -> "Der Zugriff ließ sich gerade nicht bestätigen. Bitte versuche es erneut."
            }) },
            confirmButton = { TextButton(onClick = {
                library.access = Access.Unknown
                nav.publisher = PublisherSession(FAZ_ACCOUNT, null)
            }) { Text(if (access == Access.Free) "Anderes Konto" else "Erneut versuchen") } },
            dismissButton = { TextButton(onClick = ::dismissCheck) { Text("Schließen") } })
    }
    library.sharedUrl?.let { url ->
        AlertDialog(onDismissRequest = { library.sharedUrl = null },
            title = { Text("Bei FAZ+ speichern?") },
            text = { Text(linkLabel(url)) },
            confirmButton = { TextButton(onClick = {
                library.saveLink(url)
                library.sharedUrl = null
                nav.panel = Panel.None
                nav.player = false
                nav.goTo = 2
            }) { Text("Speichern") } },
            dismissButton = { TextButton(onClick = { library.sharedUrl = null }) { Text("Abbrechen") } })
    }
}

@Composable
private fun MiniPlayer(lib: Library, nav: Pages, ep: Episode) {
    val shape = RoundedCornerShape(32.dp)
    Row(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(horizontal = 16.dp)
        .liquidTug(maxX = 10.dp, maxY = 6.dp)
        .liquidGlass(32.dp, glassTint()).clip(shape).clickable { nav.player = true }
        .padding(start = 11.dp, end = 6.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Artwork(ep.art, ep.show, 42, 15)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(ep.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.titleSmall)
            if (lib.duration > 0) LinearProgressIndicator(
                progress = { (lib.position.toFloat() / lib.duration.coerceAtLeast(1)).coerceIn(0f,1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(2.dp), gapSize = 0.dp, drawStopIndicator = {})
        }
        Action(if (lib.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (lib.playing) "Pausieren" else "Abspielen") { lib.toggle(ep) }
        Action(Icons.Rounded.Forward30, "30 Sekunden vor") { lib.seek(lib.position + 30_000) }
    }
}
