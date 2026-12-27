package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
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

enum class Panel { None, Details, Transcript, Timer, Speed, Settings, Queue, AddLink, Licenses }

@Stable
class Pages {
    var show by mutableStateOf("")
    var player by mutableStateOf(false)
    var panel by mutableStateOf(Panel.None)
    var detail by mutableStateOf("")
    var goTo by mutableIntStateOf(-1)
    // Only keep the entry page in memory. Web history and authentication stay in WebView.
    var publisher by mutableStateOf<String?>(FAZ_PODCASTS)

    fun openFaz(page: String) {
        publisher = publisherLink(page) ?: FAZ_PODCASTS
        show = ""
        player = false
        panel = Panel.None
        goTo = 2
    }

    fun info(ep: Episode) {
        detail = ep.id
        panel = Panel.Details
    }

    fun listen(library: Library, ep: Episode, offset: Long? = null) {
        if (ep.audio.isBlank()) { info(ep); return }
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
                panel = Panel.valueOf(it[2] as String)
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
    val nav = rememberSaveable(saver = Pages.saver) { Pages() }
    val sheetSource = rememberGlassBackdrop()
    val backdrop = rememberGlassBackdrop()
    val bg = MaterialTheme.colorScheme.background
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val pager = rememberPagerState { places.size }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    var swiped by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) swiped = true }
    LaunchedEffect(pager.currentPage) { focus.clearFocus() }
    val select: (Int) -> Unit = {
        swiped = false
        nav.show = ""
        if (it == 2 && pager.settledPage != 2 && nav.publisher == null) nav.publisher = FAZ_PODCASTS
        scope.launch { pager.animateScrollToPage(it) }
    }
    LaunchedEffect(nav.goTo) {
        if (nav.goTo >= 0) { select(nav.goTo); nav.goTo = -1 }
    }
    val plusActive = pager.settledPage == 2
    val publisher = nav.publisher
    val webActive = plusActive && publisher != null && nav.show.isEmpty()
    LaunchedEffect(plusActive) {
        if (plusActive) library.refreshIfStale()
    }
    val full = nav.player && library.current != null
    val playerVisible = remember { MutableTransitionState(full) }
    playerVisible.targetState = full
    val browsing = rememberSaveableStateHolder()
    BackHandler(enabled = full || nav.show.isNotEmpty() || pager.currentPage != 0) {
        when {
            full -> nav.player = false
            nav.show.isNotEmpty() -> nav.show = ""
            else -> select(0)
        }
    }
    val sheetConsumesBackdrop = nav.panel != Panel.None && nav.panel != Panel.Transcript &&
        nav.panel != Panel.Licenses && nav.panel != Panel.AddLink
    val recording = if (sheetConsumesBackdrop) Modifier.glassBackdrop(sheetSource, bg) else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(recording).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val wide = maxWidth >= 600.dp && maxHeight >= 430.dp
        // Give the controls their own measured space, even with a larger system font.
        val pad = PaddingValues(top = 4.dp, bottom = 56.dp)
        // Keep the list under the entering player until it covers the screen.
        if (!full || !playerVisible.isIdle) browsing.SaveableStateProvider("browse") {
            val page = rememberGlassBackdrop()
            Box(Modifier.fillMaxSize().glassBackdrop(backdrop, bg))
            Column(Modifier.fillMaxSize().systemBarsPadding()
                .padding(start = if (wide) 94.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // AndroidView must leave the hierarchy outside LazyLayout measurement.
                    // Keep the pager mounted so its scroll position survives web navigation.
                    Box(Modifier.fillMaxSize().then(if (webActive) Modifier else Modifier.glassBackdrop(page, bg)),
                        contentAlignment = Alignment.TopCenter) {
                        HorizontalPager(pager, Modifier.widthIn(max = 700.dp).fillMaxSize()) { page ->
                            when (page) {
                                0 -> Today(library, nav, pad)
                                1 -> SearchPage(library, nav, pad)
                                2 -> if (publisher == null) PlusPage(library, nav, pad)
                                    else Spacer(Modifier.fillMaxSize())
                                else -> LibraryPage(library, nav, pad, pager.currentPage == page)
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(nav.show.isNotEmpty(),
                            enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
                            var last by remember { mutableStateOf(nav.show) }
                            if (nav.show.isNotEmpty()) SideEffect { last = nav.show }
                            val name = nav.show.ifBlank { last }
                            Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.TopCenter) {
                                ShowsPage(library, nav, pad, name)
                            }
                        }
                    }
                    if (webActive && !full && publisher != null) {
                        PublisherPlayer(library, nav, publisher)
                    } else {
                        ProgressiveBlurEdge(page, bg, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp), fromTop = false)
                    }
                }
                if (!webActive) library.current?.let {
                    Spacer(Modifier.height(8.dp))
                    MiniPlayer(library, nav, it, backdrop)
                    if (wide) Spacer(Modifier.height(10.dp))
                }
                if (!wide) {
                    Spacer(Modifier.height(9.dp))
                    LiquidTabBar(places, pager.targetPage, select, backdrop,
                        Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(horizontal = 16.dp),
                        position = if (swiped) ({ pager.currentPage + pager.currentPageOffsetFraction }) else null,
                        onDrag = { at -> pager.scrollToPage(at.roundToInt(), at - at.roundToInt()) })
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (wide) {
                LiquidRail(places, pager.targetPage, select, backdrop,
                    Modifier.align(Alignment.CenterStart).padding(start = 12.dp), RailStyle.Labelled)
            }
        }
        AnimatedVisibility(playerVisible, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            library.current?.let { PlayerPage(library, nav, it) }
        }
    }
    Panels(library, nav, sheetSource)
    library.sharedUrl?.let { url ->
        AlertDialog(onDismissRequest = { library.sharedUrl = null },
            title = { Text("Bei FAZ+ speichern?") },
            text = { Text(linkLabel(url)) },
            confirmButton = { TextButton(onClick = {
                library.saveLink(url)
                library.sharedUrl = null
                nav.panel = Panel.None
                nav.player = false
                nav.openFaz(url)
            }) { Text("Speichern") } },
            dismissButton = { TextButton(onClick = { library.sharedUrl = null }) { Text("Abbrechen") } })
    }
}

@Composable
private fun MiniPlayer(lib: Library, nav: Pages, ep: Episode, backdrop: GlassBackdrop) {
    val shape = RoundedCornerShape(32.dp)
    Row(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(horizontal = 16.dp)
        .liquidTug(maxX = 10.dp, maxY = 6.dp)
        .liquidGlass(backdrop, 32.dp, glassTint(), GlassStyle.Bar).clip(shape).clickable { nav.player = true }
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
