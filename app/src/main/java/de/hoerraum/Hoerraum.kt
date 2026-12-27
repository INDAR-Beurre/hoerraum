package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
        scope.launch { pager.animateScrollToPage(it) }
    }
    LaunchedEffect(nav.goTo) {
        if (nav.goTo >= 0) { select(nav.goTo); nav.goTo = -1 }
    }
    val full = nav.player && library.current != null
    BackHandler(enabled = full || nav.show.isNotEmpty() || pager.currentPage != 0) {
        when {
            full -> nav.player = false
            nav.show.isNotEmpty() -> nav.show = ""
            else -> select(0)
        }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val wide = maxWidth >= 600.dp && maxHeight >= 430.dp
        val endPadding = bottom + (if (wide) 24.dp else 98.dp) + if (library.current == null) 0.dp else 78.dp
        val pad = PaddingValues(top = top + 8.dp, bottom = endPadding)
        Box(Modifier.fillMaxSize().glassBackdrop(backdrop, bg).padding(start = if (wide) 94.dp else 0.dp),
            contentAlignment = Alignment.TopCenter) {
            HorizontalPager(pager, Modifier.widthIn(max = 700.dp).fillMaxSize()) { page ->
                when (page) {
                    0 -> Today(library, nav, pad)
                    1 -> SearchPage(library, nav, pad)
                    2 -> PlusPage(library, nav, pad)
                    else -> LibraryPage(library, nav, pad)
                }
            }
            AnimatedVisibility(nav.show.isNotEmpty(),
                enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
                var last by remember { mutableStateOf(nav.show) }
                if (nav.show.isNotEmpty()) SideEffect { last = nav.show }
                val name = nav.show.ifBlank { last }
                Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.TopCenter) {
                    ShowsPage(library, nav, pad, name)
                }
            }
        }
        ProgressiveBlurEdge(backdrop, bg, Modifier.fillMaxWidth().height(top + 6.dp))
        ProgressiveBlurEdge(backdrop, bg,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom + if (wide) 22.dp else 88.dp), fromTop = false)
        if (wide) {
            LiquidRail(places, pager.targetPage, select, backdrop,
                Modifier.align(Alignment.CenterStart).padding(start = 12.dp), RailStyle.Labelled)
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(start = if (wide) 106.dp else 16.dp, end = 16.dp, bottom = 12.dp)
            .widthIn(max = 580.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            library.current?.let { MiniPlayer(library, nav, it, backdrop) }
            if (!wide) {
                LiquidTabBar(places, pager.targetPage, select, backdrop, Modifier.fillMaxWidth(),
                    position = if (swiped) ({ pager.currentPage + pager.currentPageOffsetFraction }) else null,
                    onDrag = { at -> pager.scrollToPage(at.roundToInt(), at - at.roundToInt()) })
            }
        }
        AnimatedVisibility(full, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            library.current?.let { PlayerPage(library, nav, it) }
        }
    }
    Panels(library, nav)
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
private fun MiniPlayer(lib: Library, nav: Pages, ep: Episode, backdrop: GlassBackdrop) {
    val colors = MaterialTheme.colorScheme
    val radius = 30.dp
    Row(Modifier.fillMaxWidth().liquidGlass(backdrop, radius, glassTint(), GlassStyle.Frosted)
        .clip(RoundedCornerShape(radius)).clickable { nav.player = true }
        .padding(start = 10.dp, end = 5.dp).heightIn(min = 66.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Artwork(ep.art, ep.show, 46, 20)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(ep.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(ep.show, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (lib.duration > 0) LinearProgressIndicator(
                progress = { (lib.position.toFloat() / lib.duration.coerceAtLeast(1)).coerceIn(0f,1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp).height(3.dp), gapSize = 0.dp, drawStopIndicator = {})
        }
        PlayIcon(lib, ep) { lib.toggle(ep) }
        Action(Icons.Rounded.Forward30, "30 Sekunden vor") { lib.seek(lib.position + 30_000) }
    }
}
