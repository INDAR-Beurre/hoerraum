package de.hoerraum

import de.hoerraum.ui.QuietButton
import de.hoerraum.ui.GlassDialog
import androidx.compose.animation.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import kotlin.math.abs
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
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
import de.hoerraum.ui.*
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt

enum class Panel { None, Details, Notes, Transcript, Timer, Speed, Settings, Swipe, Queue, Licenses, Glass }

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
    private var shown by mutableStateOf(Panel.None)
    /** Where back leads from a page that was opened inside another one. */
    var parent by mutableStateOf(Panel.None)
        private set
    /** Counts what is opened from outside, so a panel only keeps its place while it is part of the way back. */
    var visit = 0
        private set
    var panel: Panel
        get() = shown
        set(value) {
            if (value != Panel.None && value != shown) visit++
            shown = value
            parent = Panel.None
        }

    fun deeper(to: Panel) { val from = shown; shown = to; parent = from }
    fun up() { shown = parent; parent = Panel.None }
    var detail by mutableStateOf("")
    var goTo by mutableIntStateOf(-1)

    fun info(ep: Episode) {
        detail = ep.id
        panel = Panel.Details
    }

    fun listen(library: Library, ep: Episode, offset: Long? = null) {
        if (ep.audio.isBlank()) { info(ep); return }
        publisher = null
        if ((offset != null || ep.id != library.currentId || !library.playing) && !library.play(ep, offset)) return
        panel = Panel.None
        player = true
    }

    companion object {
        val saver = listSaver<Pages, Any>(
            save = { listOf(it.show, it.player, it.panel.name, it.detail, it.parent.name) },
            restore = { Pages().apply {
                show = it[0] as String
                player = it[1] as Boolean
                fun named(name: Any) = Panel.entries.firstOrNull { entry -> entry.name == name } ?: Panel.None
                panel = named(it[2])
                parent = named(it[4])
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
    var gripped by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) swiped = true }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect {
            focus.clearFocus()
            // Under a finger the pages can be felt changing over. A tapped tab has answered already.
            if (swiped && !gripped) Haptics.play(Buzz.Press)
        }
    }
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
    // Whatever broke off a swipe or a jump: with no finger on them, the pages come to rest on one.
    LaunchedEffect(pager) {
        snapshotFlow { !gripped && !pager.isScrollInProgress && abs(pager.currentPageOffsetFraction) > .001f }.collectLatest {
            if (!it) return@collectLatest
            kotlinx.coroutines.delay(90)
            // On its own, as this animation itself ends the condition it was started for.
            scope.launch { pager.animateScrollToPage(pager.currentPage) }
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
    val current = library.current
    val full = nav.player && current != null
    val stage = remember { PlayerStage(full) }
    val plusStage = remember(session) { PlayerStage(plusFull) }
    LaunchedEffect(current == null, library.restored) {
        if (current != null) return@LaunchedEffect
        stage.close()
        if (library.restored) nav.player = false
    }
    LaunchedEffect(full, plusFull) { if (full || plusFull) focus.clearFocus() }
    val covered = remember(plusStage) { derivedStateOf { stage.covering || plusStage.covering } }
    // The other tabs are composed one by one while nothing moves, so changing tabs never has to build one.
    var ready by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (ready < places.lastIndex) {
            kotlinx.coroutines.delay(if (ready == 0) 900 else 350)
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            ready++
        }
    }
    // Back out of the player is handled by its own stage, with a preview while the finger is down.
    BackHandler(enabled = nav.show.isNotEmpty() || pager.currentPage != 0) {
        if (nav.show.isNotEmpty()) nav.show = "" else select(0)
    }
    var bars by remember { mutableIntStateOf(0) }
    // A sheet is the only thing on screen for a screen reader while it is open.
    val modal = nav.panel != Panel.None
    // Everything below the sheets, as their glass sees it.
    val behind = remember { GlassSource() }
    val refracts = LocalGlassLook.current.refracts
    // Only recorded while something stands over it, and a little longer, for a sheet on its way out.
    val looked = remember { mutableStateOf(false) }
    val modalNow = rememberUpdatedState(modal || library.lastChange != null)
    val over = modalNow.value
    LaunchedEffect(over) {
        if (!over) kotlinx.coroutines.delay(1200)
        looked.value = over
    }
    BoxWithConstraints(Modifier.fillMaxSize().then(if (modal) Modifier.clearAndSetSemantics { } else Modifier).graphicsLayer {
        translationY = (1f - entrance.value) * 16.dp.toPx()
        scaleX = .985f + .015f * entrance.value
        scaleY = scaleX
    }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .onGloballyPositioned { stage.rootAt(it); plusStage.rootAt(it) }
        .then(if (refracts) Modifier.glassSource(behind, needed = { looked.value || modalNow.value }) { drawRect(bg) } else Modifier)) {
        // A phone on its side has no height to give to two bars.
        val wide = maxWidth >= 600.dp || maxWidth >= 480.dp && maxHeight < 430.dp
        val rail = if (maxHeight >= 430.dp) RailStyle.Labelled else RailStyle.Icons
        val railSpace = if (wide) rail.width + 18.dp else 0.dp
        val density = LocalDensity.current
        val source = remember { GlassSource() }
        // Behind the tab bar only plain ground is left while a mini player stands above it. Looking at that
        // instead of the page saves bending the whole list a second time on every scrolled frame.
        val floor = remember { GlassSource(flat = true) }
        // The lists run on under the floating bars, so they end with as much room as the bars take.
        val pad = PaddingValues(top = 4.dp, bottom = with(density) { bars.toDp() } + 18.dp)
        // The lists stay composed under the player, so folding it back only has to move it.
        val mini = session?.compact == true || current != null
        Box(Modifier.fillMaxSize().whileTrue { !covered.value }) {
            if (mini) Spacer(Modifier.fillMaxSize().glassSource(floor, { false }) { drawRect(bg) })
            Box(Modifier.fillMaxSize().glassSource(source) { drawRect(bg) }) {
                Box(Modifier.fillMaxSize().statusBarsPadding().padding(start = railSpace),
                    contentAlignment = Alignment.TopCenter) {
                    HorizontalPager(pager, beyondViewportPageCount = ready, modifier = Modifier.widthIn(max = 700.dp).fillMaxSize().graphicsLayer {
                        translationX = jump.value * 32.dp.toPx()
                        alpha = 1f - .28f * abs(jump.value)
                        // Fades each part on its own, not a picture of the whole screen.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }) { page ->
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            val away = abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f)
                            scaleX = 1f - .035f * away
                            scaleY = scaleX
                            alpha = 1f - .24f * away
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }) {
                            val inView = remember(page) { { pager.settledPage == page && !covered.value } }
                            CompositionLocalProvider(LocalPageActive provides inView) { when (page) {
                                0 -> Today(library, nav, pad)
                                1 -> SearchPage(library, nav, pad)
                                2 -> PlusPage(library, nav, pad)
                                else -> LibraryPage(library, nav, pad) { pager.currentPage == page }
                            } }
                        }
                    }
                }
                AnimatedContent(nav.show, modifier = Modifier.fillMaxSize(), transitionSpec = {
                    val back = targetState.isEmpty() || targetState == "*"
                    val direction = if (back) -1 else 1
                    (slideInHorizontally(spring(1f, 380f)) { direction * it / 3 } +
                        fadeIn(tween(200))) togetherWith (slideOutHorizontally(spring(1f, 420f)) { -direction * it / 4 } +
                        fadeOut(tween(180)))
                }, label = "Sendung") { name ->
                    if (name.isEmpty()) return@AnimatedContent
                    Box(Modifier.fillMaxSize().background(bg).statusBarsPadding().padding(start = railSpace),
                        contentAlignment = Alignment.TopCenter) {
                        CompositionLocalProvider(LocalPageActive provides { !covered.value }) { ShowsPage(library, nav, pad, name) }
                    }
                }
                // Just enough to keep the bars apart from the text that passes under them.
                ScrollFade(bg, Modifier.fillMaxWidth().statusBarsPadding().height(10.dp))
                // With a mini player the list ends behind it, so no half line is left over between the two bars.
                val under = with(density) { bars.toDp() } - MiniHeight
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    ScrollFade(bg.copy(alpha = if (mini) .97f else .88f), Modifier.fillMaxWidth()
                        .height(if (mini) MiniHeight else (under + MiniHeight) * .8f), fromTop = false)
                    if (mini) Box(Modifier.fillMaxWidth().height(under.coerceAtLeast(0.dp)).background(bg.copy(alpha = .97f)))
                }
            }
            CompositionLocalProvider(LocalGlassSource provides source) {
                Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { bars = it.height }.navigationBarsPadding()
                    .padding(start = railSpace, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (session != null && session.compact) {
                        PublisherMiniPlayer(session, Modifier.playerDock(plusStage, !session.preparing) {
                            session.showControls = true
                        }) { nav.publisher = null }
                    } else current?.let {
                        MiniPlayer(library, nav, it, Modifier.miniPlayer().playerDock(stage) { nav.player = true })
                    }
                    if (!wide) {
                        Spacer(Modifier.height(8.dp))
                        CompositionLocalProvider(LocalGlassSource provides if (mini) floor else source) {
                            LiquidTabBar(places, pager.targetPage, select,
                                Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(horizontal = 16.dp),
                                position = if (swiped) ({ pager.currentPage + pager.currentPageOffsetFraction }) else null,
                                onDrag = { at -> pager.scrollToPage(at.roundToInt(), at - at.roundToInt()) },
                                onHold = { gripped = it })
                        }
                    }
                }
                if (wide) {
                    LiquidRail(places, pager.targetPage, select,
                        Modifier.align(Alignment.CenterStart).padding(start = 12.dp), rail)
                }
            }
        }
        if (current != null) PlayerHost(stage, full, current.artwork(library), current.show, { nav.player = it }) { handle, wash ->
            PlayerPage(library, nav, current, stage, handle, wash)
        }
        val plusEpisode = session?.episode
        if (session != null && plusEpisode != null) key(session) {
            PlayerHost(plusStage, plusFull, plusEpisode.art, plusEpisode.show, { session.showControls = it }) { handle, wash ->
                PublisherControls(library, session, plusStage, handle, wash)
            }
        }
    }
    session?.let { key(it) { PublisherPlayer(library, nav, it) } }
    CompositionLocalProvider(LocalGlassSource provides behind) { Panels(library, nav) }
    // Over the bars, where nothing is covered but the end of the list. Over a sheet it moves to the top.
    val above = nav.panel == Panel.None
    Box(Modifier.fillMaxSize().then(if (above) Modifier.padding(bottom = with(LocalDensity.current) { bars.toDp() } + 10.dp)
        else Modifier.systemBarsPadding().padding(top = 8.dp)),
        contentAlignment = if (above) Alignment.BottomCenter else Alignment.TopCenter) {
        // Over a sheet it would look through to the page below, so there it stays solid.
        CompositionLocalProvider(LocalGlassSource provides behind.takeIf { above }) { ListeningFeedback(library) }
    }
    val access = library.access
    if (access in listOf(Access.Free, Access.SignedOut, Access.Unavailable) && session == null) {
        fun dismissCheck() {
            library.access = Access.Unknown
            nav.pendingEpisode = null
        }
        GlassDialog(onDismissRequest = ::dismissCheck,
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
            confirmButton = { QuietButton(onClick = {
                library.access = Access.Unknown
                nav.publisher = PublisherSession(FAZ_ACCOUNT, null)
            }) { Text(if (access == Access.Free) "Anderes Konto" else "Erneut versuchen") } },
            dismissButton = { QuietButton(onClick = ::dismissCheck) { Text("Schließen") } })
    }
    library.sharedUrl?.let { url ->
        GlassDialog(onDismissRequest = { library.sharedUrl = null },
            title = { Text("Bei FAZ+ speichern?") },
            text = { Text(linkLabel(url)) },
            confirmButton = { QuietButton(onClick = {
                library.saveLink(url)
                library.sharedUrl = null
                nav.panel = Panel.None
                nav.player = false
                nav.goTo = 2
            }) { Text("Speichern") } },
            dismissButton = { QuietButton(onClick = { library.sharedUrl = null }) { Text("Abbrechen") } })
    }
}

private val MiniHeight = 64.dp

/** Both mini players share one place and one size, which is where the full player folds into. */
internal fun Modifier.miniPlayer() = padding(horizontal = 16.dp).widthIn(max = 548.dp).fillMaxWidth()

@Composable
private fun MiniPlayer(lib: Library, nav: Pages, episode: Episode, modifier: Modifier) {
    val shape = RoundedCornerShape(32.dp)
    val line = ink.primary
    // The glass stays where it is. Only what is written on it changes with the episode.
    Row(modifier.liquidTug(maxX = 10.dp, maxY = 6.dp)
        .liquidGlass(32.dp, glassTint()).clip(shape).clickable { Haptics.play(Buzz.Tap); nav.player = true }
        .drawBehind {
            // Progress runs along the bottom edge, between the round ends, and only this line is redrawn.
            val total = lib.duration
            if (total <= 0) return@drawBehind
            val from = 32.dp.toPx()
            val y = size.height - 2.dp.toPx()
            val width = size.width - 2 * from
            drawLine(line.copy(.18f), Offset(from, y), Offset(from + width, y), 2.dp.toPx(), StrokeCap.Round)
            drawLine(line, Offset(from, y), Offset(from + width * (lib.position.toFloat() / total).coerceIn(0f, 1f), y),
                2.dp.toPx(), StrokeCap.Round)
        }
        .padding(start = 11.dp, end = 6.dp).heightIn(min = MiniHeight),
        verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(episode, Modifier.weight(1f), transitionSpec = {
            (slideInVertically { height -> height / 2 } + fadeIn(tween(180))) togetherWith
                (slideOutVertically { height -> -height / 2 } + fadeOut(tween(120)))
        }, contentKey = { ep -> ep.id }, label = "Mini-Player") { ep ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(ep.artwork(lib), ep.show, 42, 15)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(ep.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.titleSmall)
                    Text(ep.show, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.bodySmall, color = ink.onSurfaceVariant)
                }
            }
        }
        Action(if (lib.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (lib.playing) "Pausieren" else "Abspielen") { lib.toggle(episode) }
        Action(Icons.Rounded.Forward30, "30 Sekunden vor") { lib.seek(lib.position + 30_000) }
    }
}
