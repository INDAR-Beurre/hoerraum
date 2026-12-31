package de.hoerraum

import kotlinx.coroutines.flow.mapLatest
import androidx.compose.animation.core.animateFloatAsState
import de.hoerraum.ui.QuietButton
import de.hoerraum.ui.GlassDialog
import androidx.compose.animation.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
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
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.ui.*
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt

enum class Panel { None, Details, Notes, Chapters, Transcript, Timer, Speed, ShowSpeed, Settings, Swipe, Queue, Licenses, Glass, Speakers }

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

    private var onTop by mutableStateOf("")
    /** The list of all shows lies under a show that was opened from it. */
    private var fromList by mutableStateOf(false)
    /** The page over the tabs: a show, "*" for the list of all of them, or nothing. */
    var show: String
        get() = onTop
        set(value) {
            fromList = value.isNotEmpty() && value != "*" && (onTop == "*" || fromList)
            onTop = value
        }
    val allShows get() = onTop == "*" || fromList
    fun closeShow() { show = if (fromList) "*" else "" }
    /** The part of the Mediathek that is open, or -1. */
    var shelf by mutableIntStateOf(-1)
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
    var speedShow by mutableStateOf("")
    var goTo by mutableIntStateOf(-1)

    fun info(ep: Episode) {
        detail = ep.id
        panel = Panel.Details
    }

    fun openShowSpeed(showName: String) {
        speedShow = showName
        panel = Panel.ShowSpeed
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
            save = { listOf(it.show, it.player, it.panel.name, it.detail, it.parent.name, it.allShows, it.shelf, it.speedShow) },
            restore = { Pages().apply {
                if (it[5] as Boolean) show = "*"
                show = it[0] as String
                shelf = it[6] as Int
                player = it[1] as Boolean
                fun named(name: Any) = Panel.entries.firstOrNull { entry -> entry.name == name } ?: Panel.None
                panel = named(it[2])
                parent = named(it[4])
                detail = it[3] as String
                speedShow = it.getOrNull(7) as? String ?: ""
            } }
        )
    }
}

private fun tabs() = listOf(
    LiquidItem(tr(R.string.tab_today), Icons.Rounded.Home),
    LiquidItem(tr(R.string.tab_search), Icons.Rounded.Search),
    LiquidItem("FAZ+", Icons.Rounded.Headphones),
    LiquidItem(tr(R.string.tab_library), Icons.Rounded.LibraryMusic)
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
fun Hoerraum(library: Library) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, tween(350)) }
    val nav = rememberSaveable(saver = Pages.saver) { Pages() }
    val bg = MaterialTheme.colorScheme.background
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val places = remember { tabs() }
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
        nav.shelf = -1
        scope.launch {
            val delta = it - pager.currentPage
            if (abs(delta) > 1) {
                // Skip intermediate lazy lists on long jumps. Swipes still track the finger.
                pager.scrollToPage(it)
                jump.snapTo(if (delta > 0) 1f else -1f)
                jump.animateTo(0f, spring(dampingRatio = .86f, stiffness = 420f, visibilityThreshold = .001f))
            } else {
                jump.snapTo(0f)
                pager.animateScrollToPage(it, animationSpec = spring(dampingRatio = 1f, stiffness = 480f))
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
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(plusActive, nav.show, owner) {
        if (!plusActive && nav.show.isEmpty()) return@LaunchedEffect
        // Again each time the app comes back, and while it stays open. What is still fresh is not fetched twice.
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                library.refreshIfStale()
                if (plusActive) library.loadPublisherAll()
                else library.shows.firstOrNull { it.name == nav.show }?.let { library.loadPublisher(it) }
                kotlinx.coroutines.delay(CATALOG_CHECK)
            }
        }
    }
    LaunchedEffect(library.openShow) {
        val name = library.openShow ?: return@LaunchedEffect
        // Own feeds are read from the disk first.
        kotlinx.coroutines.withTimeoutOrNull(3000) { snapshotFlow { library.shows.any { it.name == name } }.first { it } }
        library.openShow = null
        if (library.shows.none { it.name == name }) return@LaunchedEffect
        nav.player = false
        // What plays goes on in the mini player. A page that is only being read makes way.
        nav.publisher?.let { if (it.compact) it.showControls = false else if (it.started) it.minimized = true else nav.publisher = null }
        nav.panel = Panel.None
        nav.show = name
    }
    val askForNews = rememberNewsRequest(library, insist = false)
    LaunchedEffect(library.askForNews) {
        if (!library.askForNews) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        library.newsAsked()
        askForNews()
    }
    val session = nav.publisher
    // The colours follow whatever is heard, the web player included.
    LaunchedEffect(session?.episode) { library.plusShow = session?.episode?.let { it.art to it.show } }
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
            // Not under a finger or while a list still runs on: building a page would be felt there.
            snapshotFlow { pager.isScrollInProgress || Touch.down }.mapLatest { if (!it) kotlinx.coroutines.delay(700); it }.first { !it }
            ready++
        }
    }
    // Back out of the player is handled by its own stage, with a preview while the finger is down.
    BackHandler(enabled = pager.currentPage != 0 && nav.show.isEmpty() && nav.shelf < 0) { select(0) }
    val shelf = remember { Push(nav.shelf >= 0) }
    val all = remember { Push(nav.allShows) }
    val one = remember { Push(nav.show.isNotEmpty() && nav.show != "*") }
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
            if (mini && refracts) Spacer(Modifier.fillMaxSize().glassSource(floor, { false }) { drawRect(bg) })
            Box(Modifier.fillMaxSize().then(if (refracts) Modifier.glassSource(source) { drawRect(bg) } else Modifier)) {
                Box(Modifier.fillMaxSize().beneath({ maxOf(shelf.progress, all.progress, one.progress) }) {
                    shelf.covering || all.covering || one.covering
                }.background(bg).statusBarsPadding().padding(start = railSpace),
                    contentAlignment = Alignment.TopCenter) {
                    HorizontalPager(pager, beyondViewportPageCount = ready, modifier = Modifier.widthIn(max = 700.dp).fillMaxSize().graphicsLayer {
                        translationX = jump.value * 44.dp.toPx()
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
                            val inView = remember(page) { { pager.settledPage == page && !covered.value && nav.show.isEmpty() && nav.shelf < 0 } }
                            CompositionLocalProvider(LocalPageActive provides inView) { when (page) {
                                0 -> Today(library, nav, pad)
                                1 -> SearchPage(library, nav, pad)
                                2 -> PlusPage(library, nav, pad)
                                else -> LibraryPage(library, nav, pad)
                            } }
                        }
                    }
                }
                // Each page is covered by the ones after it, and by nothing else.
                val overAll = { one.progress }
                val overShelf = { maxOf(all.progress, one.progress) }
                PushPage(shelf, nav.shelf.takeIf { it >= 0 }, nav.show.isEmpty(), { nav.shelf = -1 },
                    Modifier.beneath(overShelf) { all.covering || one.covering }) {
                    Pushed(railSpace) {
                        CompositionLocalProvider(LocalPageActive provides { !covered.value && nav.show.isEmpty() }) {
                            ShelfPage(library, nav, pad, it)
                        }
                    }
                }
                PushPage(all, "*".takeIf { nav.allShows }, nav.show == "*", nav::closeShow, Modifier.beneath(overAll) { one.covering }) {
                    Pushed(railSpace) {
                        CompositionLocalProvider(LocalPageActive provides { !covered.value && nav.show == "*" }) { ShowsPage(library, nav, pad, it) }
                    }
                }
                PushPage(one, nav.show.takeIf { it.isNotEmpty() && it != "*" }, true, nav::closeShow) {
                    CoverPage(library.showArt(it), it) {
                        Pushed(railSpace) {
                            CompositionLocalProvider(LocalPageActive provides { !covered.value }) { ShowsPage(library, nav, pad, it) }
                        }
                    }
                }
                // Just enough to keep the bars apart from the text that passes under them.
                ScrollFade(bg, Modifier.graphicsLayer { alpha = 1f - one.progress.coerceIn(0f, 1f) }.fillMaxWidth().statusBarsPadding().height(10.dp))
                // With a mini player the list ends behind it, so no half line is left over between the two bars.
                val under = with(density) { bars.toDp() } - MiniHeight
                // Both grounds are there at once while the mini player comes or goes, one fading into the other.
                val solid = animateFloatAsState(if (mini) 1f else 0f, tween(200), label = "Grund")
                val both by remember { derivedStateOf { if (solid.value <= 0f) 0 else if (solid.value >= 1f) 2 else 1 } }
                if (both < 2) ScrollFade(bg.copy(alpha = .88f), Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = 1f - solid.value }
                    .fillMaxWidth().height((under + if (mini) 0.dp else MiniHeight).coerceAtLeast(MiniHeight) * .8f), fromTop = false)
                if (both > 0) Column(Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = solid.value }.fillMaxWidth()) {
                    ScrollFade(bg, Modifier.fillMaxWidth().height(MiniHeight), fromTop = false)
                    Box(Modifier.fillMaxWidth().height(under.coerceAtLeast(0.dp)).background(bg))
                }
            }
            CompositionLocalProvider(LocalGlassSource provides source) {
                Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { bars = it.height }.navigationBarsPadding()
                    .padding(start = railSpace, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    // The first episode brings it up from below, and the last one takes it down again.
                    AnimatedContent(session?.takeIf { it.compact } ?: current, transitionSpec = {
                        (slideInVertically(spring(.8f, 360f)) { it } + scaleIn(spring(.8f, 360f), .92f) + fadeIn(tween(170)))
                            .togetherWith(slideOutVertically(spring(1f, 420f)) { it } + scaleOut(tween(220), .95f) + fadeOut(tween(160))).using(null)
                    }, contentAlignment = Alignment.BottomCenter, contentKey = { if (it is Episode) "own" else it }, label = "Mini-Player") { playing ->
                        when (playing) {
                            is PublisherSession -> {
                                // One that leaves no longer has a player it could open into.
                                val idle = remember { PlayerStage(false) }
                                val here = playing === session
                                PublisherMiniPlayer(playing, if (here) plusStage else idle, if (here) Modifier.playerDock(plusStage, !playing.preparing) {
                                    playing.showControls = true
                                } else Modifier) { if (nav.publisher === playing) nav.publisher = null }
                            }
                            is Episode -> MiniPlayer(library, nav, playing, stage, Modifier.miniPlayer().playerDock(stage) { nav.player = true })
                            else -> Unit
                        }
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
        if (current != null) PlayerHost(stage, full, current.artwork(library), current.show, { nav.player = it }, {
            MiniWords(current.title, whereOr(current.origin))
            MiniKey(if (library.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow)
            MiniKey(Icons.Rounded.Forward30)
        }) { handle, wash ->
            PlayerPage(library, nav, current, stage, handle, wash)
        }
        val plusEpisode = session?.episode
        if (session != null && plusEpisode != null) key(session) {
            PlayerHost(plusStage, plusFull, plusEpisode.art, plusEpisode.show, { session.showControls = it }, {
                PublisherWords(session, plusEpisode)
                MiniKey(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow)
                MiniKey(Icons.Rounded.Close)
            }) { handle, wash ->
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
                Access.Free -> tr(R.string.plus_none_title)
                Access.SignedOut -> tr(R.string.plus_signed_out)
                else -> tr(R.string.plus_unknown)
            }) },
            text = { Text(when (access) {
                Access.Free -> tr(R.string.plus_none_text)
                Access.SignedOut -> tr(R.string.plus_signed_out_text)
                else -> tr(R.string.plus_unknown_text)
            }) },
            confirmButton = { QuietButton(onClick = {
                library.access = Access.Unknown
                nav.publisher = PublisherSession(FAZ_ACCOUNT, null)
            }) { Text(if (access == Access.Free) tr(R.string.plus_other_account) else tr(R.string.retry)) } },
            dismissButton = { QuietButton(onClick = ::dismissCheck) { Text(tr(R.string.close)) } })
    }
    library.sharedUrl?.let { url ->
        GlassDialog(onDismissRequest = { library.sharedUrl = null },
            title = { Text(tr(R.string.plus_save_title)) },
            text = { Text(linkLabel(url)) },
            confirmButton = { QuietButton(onClick = {
                library.saveLink(url)
                library.sharedUrl = null
                nav.panel = Panel.None
                nav.player = false
                nav.goTo = 2
            }) { Text(tr(R.string.save)) } },
            dismissButton = { QuietButton(onClick = { library.sharedUrl = null }) { Text(tr(R.string.cancel)) } })
    }
}

private val MiniHeight = 64.dp

/** A page that wears the colours of the cover at [url], from under the status bar to the end. */
@Composable
private fun CoverPage(url: String, name: String, content: @Composable () -> Unit) {
    val wash = rememberCoverWash(url, name)
    val ground = ink.background
    val page = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val paint: DrawScope.(LayoutCoordinates?) -> Unit = remember(wash, ground) { { part ->
        val all = page[0]?.takeIf { it.isAttached }
        if (all == null) drawRect(ground) else {
            val at = if (part?.isAttached == true) all.localPositionOf(part, androidx.compose.ui.geometry.Offset.Zero) else androidx.compose.ui.geometry.Offset.Zero
            translate(-at.x, -at.y) { drawWash(wash, ground, Size(all.size.width.toFloat(), all.size.height.toFloat())) }
        }
    } }
    CoverTheme(url, name) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { page[0] = it }.drawBehind { drawWash(wash, ground, size) }) {
            CompositionLocalProvider(LocalPageGround provides paint, content = content)
            // The list ends softly under the status bar, on the same colours.
            val edge = remember { arrayOfNulls<LayoutCoordinates>(1) }
            Box(Modifier.statusBarsPadding().fillMaxWidth().height(10.dp).onGloballyPositioned { edge[0] = it }
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind {
                    paint(edge[0])
                    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent)), blendMode = BlendMode.DstIn)
                })
        }
    }
}

/** The room of a page that lies over the tabs, under the status bar and beside a side rail. */
@Composable
private fun Pushed(railSpace: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(start = railSpace), contentAlignment = Alignment.TopCenter) { content() }

@Composable
private fun RowScope.MiniWords(title: String, show: String) = Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.titleSmall)
    Text(show, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.bodySmall, color = ink.onSurfaceVariant)
}

/** The speaker it plays on, or else the show. */
private fun whereOr(show: String) = Speakers.active?.let { tr(R.string.on_speaker, it.name) } ?: show

/** A key of the mini player as it looks on the way there. */
@Composable
private fun MiniKey(icon: androidx.compose.ui.graphics.vector.ImageVector) =
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { SwapIcon(icon, null, tint = ink.onSurface) }

/** Both mini players share one place and one size, which is where the full player folds into. */
internal fun Modifier.miniPlayer() = padding(horizontal = 16.dp).widthIn(max = 548.dp).fillMaxWidth()

@Composable
private fun MiniPlayer(lib: Library, nav: Pages, episode: Episode, stage: PlayerStage, modifier: Modifier) {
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
        .handedOver(stage).padding(start = 11.dp, end = 6.dp).heightIn(min = MiniHeight),
        verticalAlignment = Alignment.CenterVertically) {
        val reduced = LocalReducedMotion.current
        AnimatedContent(episode, Modifier.weight(1f), transitionSpec = {
            if (reduced) EnterTransition.None togetherWith ExitTransition.None
            else (slideInVertically { height -> height / 2 } + fadeIn(tween(180))) togetherWith
                (slideOutVertically { height -> -height / 2 } + fadeOut(tween(120)))
        }, contentKey = { ep -> ep.id }, label = "Mini-Player") { ep ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(ep.artwork(lib), ep.show, 42, 8)
                MiniWords(ep.title, whereOr(ep.origin))
            }
        }
        Action(if (lib.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (lib.playing) tr(R.string.pause) else tr(R.string.play)) { lib.toggle(episode) }
        Action(Icons.Rounded.Forward30, tr(R.string.forward_30)) { lib.seek(lib.position + 30_000) }
    }
}
