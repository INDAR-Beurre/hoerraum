package de.hoerraum

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.withContext
import de.hoerraum.ui.*
import de.hoerraum.glass.*
import de.hoerraum.motion.LocalReducedMotion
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun SearchPage(lib: Library, nav: Pages, pad: PaddingValues) {
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val term = query.trim()
    val browsing = mode == 0 && term.isEmpty()
    val shows = if (browsing || mode != 0 || term.isEmpty()) emptyList() else remember(term, lib.shows) {
        filterShows(lib.shows, term)
    }
    LaunchedEffect(browsing, mode) { if (!browsing && mode == 0) lib.loadPublisherAll() }
    val episodes = lib.episodes
    val offline = lib.offline
    val index = remember(episodes) { EpisodeSearchIndex(episodes) }
    // Null until the first answer is there: nothing found is only said once that is known.
    val results by produceState<List<Episode>?>(null, term, index, mode, offline) {
        if (browsing) { value = null; return@produceState }
        if (term.isNotEmpty()) delay(80)
        value = withContext(Dispatchers.Default) { index.search(term, mode, offline) }
    }
    val plus = if (browsing || mode != 0 || term.isEmpty()) emptyList() else remember(term, lib.publisherEpisodes) {
        filterPublisherEpisodes(lib.publisherEpisodes, term)
    }
    val list = rememberLazyListState()
    val columns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 480) 3 else 4
    val rows = remember(columns, lib.shows) { lib.shows.chunked(columns) }
    val active = LocalPageActive.current
    val reduced = LocalReducedMotion.current
    // Back first undoes the search, then leaves the page.
    BackHandler(enabled = (mode != 0 || query.isNotEmpty()) && active() && !(nav.player && lib.current != null) &&
        nav.publisher?.showControls != true) { mode = 0; query = "" }
    // Covers and results rise in place of each other instead of flipping over.
    val first = remember { booleanArrayOf(true) }
    val arrival = remember(browsing, mode) { Animatable(if (first[0] || reduced) 1f else 0f).also { first[0] = false } }
    LaunchedEffect(arrival, reduced) {
        if (reduced) arrival.snapTo(1f)
        else arrival.animateTo(1f, tween(260, easing = LinearOutSlowInEasing))
    }
    val arriving = Modifier.graphicsLayer {
        alpha = arrival.value
        translationY = if (reduced) 0f else (1f - arrival.value) * 18.dp.toPx()
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = list, contentPadding = pad) {
        item {
            SearchField(query, tr(R.string.search_hint)) { query = it; list.requestScrollToItem(0) }
            Options(listOf(tr(R.string.filter_all), tr(R.string.filter_transcript), tr(R.string.filter_short), tr(R.string.filter_offline)), mode) { mode = it; list.requestScrollToItem(0) }
        }
        if (browsing) {
            itemsIndexed(rows, key = { _, row -> row.first().name }) { index, row ->
                CoverRow(row, if (row.size == 3 && index % 2 == 0) index / 2 % 2 else -1, columns,
                    arriving.gutter().fillMaxWidth().padding(top = 10.dp)) { show, side ->
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable { Haptics.play(Buzz.Tap); nav.show = show.name }) {
                        Artwork(show.art, show.name, side, 12, Modifier.fillMaxSize())
                        val follows = show.name in lib.following
                        Icon(Icons.Rounded.Check, if (follows) tr(R.string.subscribed) else null, Modifier.align(Alignment.BottomEnd)
                            .padding(8.dp).pop(follows).background(ink.surface, androidx.compose.foundation.shape.CircleShape)
                            .padding(4.dp).size(16.dp), tint = ink.primary)
                    }
                }
            }
        } else {
            if (mode == 0 && shows.isNotEmpty()) {
                item(key = "shows") { MovingRow { Section(tr(R.string.shows), count = shows.size) } }
                items(shows, key = { "show " + it.name }) {
                    MovingRow { Box(arriving) { ShowRow(it, if (it.name in lib.following) tr(R.string.subscribed) else "") { nav.show = it.name } } }
                }
            }
            if (plus.isNotEmpty()) {
                item(key = "plus") { MovingRow { Section("FAZ+", count = plus.size) } }
                items(plus, key = { it.page }) { MovingRow { Box(arriving) { PublisherEpisodeRow(lib, nav, it) } } }
            }
            val found = results
            if (!found.isNullOrEmpty()) {
                item(key = "episodes") { MovingRow { Section(tr(R.string.episodes), count = found.size) } }
                items(found, key = { it.id }) { MovingRow { Box(arriving) { EpisodeRow(lib, nav, it) } } }
            } else if (plus.isEmpty() && lib.syncing) {
                item(key = "loading") { MovingRow { LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(top = 20.dp)) } }
            } else if (plus.isEmpty() && found != null) item(key = "none") { MovingRow {
                Note(Icons.Rounded.SearchOff, tr(R.string.no_matching_episodes),
                    action = tr(R.string.reset)) { mode = 0; query = "" }
            } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusPage(lib: Library, nav: Pages, pad: PaddingValues) {
    val shows = remember(lib.shows, lib.following) { lib.catalogShows.sortedBy { it.name !in lib.following } }
    val catalog = lib.publisherEpisodes
    val connected = lib.access == Access.Plus
    val account = {
        if (!connected) lib.access = Access.Unknown
        nav.openFaz(FAZ_ACCOUNT)
    }
    GlassChrome(listOf(ToolbarAction(Icons.Rounded.Podcasts, tr(R.string.podcast_overview)) { nav.openFaz(FAZ_PODCASTS) },
        ToolbarAction(if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.AccountCircle,
            if (connected) tr(R.string.plus_connected) else tr(R.string.plus_sign_in), onClick = account))) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(lib.manualRefresh, lib::refresh) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = Margin, end = 10.dp).heightIn(min = 68.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("FAZ+", Modifier.weight(1f), style = type.headlineMedium)
                    if (!LocalFloatingChrome.current) {
                        Action(Icons.Rounded.Podcasts, tr(R.string.podcast_overview), ink.primary) { nav.openFaz(FAZ_PODCASTS) }
                        Action(if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.AccountCircle,
                            if (connected) tr(R.string.plus_connected) else tr(R.string.plus_sign_in), ink.primary, account)
                    }
                }
                Reveal(lib.publisherLoading.isNotEmpty() && catalog.values.all { it.isEmpty() }) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(vertical = 8.dp))
                }
            }
            if (lib.links.isNotEmpty()) {
                item(key = "saved") { MovingRow { Section(tr(R.string.saved)) } }
                items(lib.links, key = { it }) { url -> MovingRow { PublisherEpisodeRow(lib, nav, lib.linkEpisode(url), plus = false) } }
            }
            for (show in shows) {
                val episodes = catalog[show.name].orEmpty()
                if (episodes.isEmpty()) continue
                item(key = show.name) { MovingRow { PlusCard(lib, nav, show, episodes) } }
            }
            if (lib.publisherLoading.isEmpty() && catalog.values.all { it.isEmpty() }) {
                item(key = "none") { MovingRow {
                    Note(Icons.Rounded.Headphones, tr(R.string.plus_none_loaded), action = tr(R.string.reload)) {
                        lib.refresh()
                    }
                } }
                items(shows, key = { "show " + it.name }) { show ->
                    MovingRow { ShowRow(show, "", Icons.Rounded.Headphones) { nav.openFaz(show.page) } }
                }
            }
        }
    } }
}

/** The newest FAZ+ episodes of one show, on a card in the colour of its cover. */
@Composable
private fun PlusCard(lib: Library, nav: Pages, show: Show, episodes: List<PublisherEpisode>) = CoverTheme(show.art, show.name) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().gutter().padding(bottom = 14.dp).clip(shape).background(ink.primaryContainer.copy(alpha = .62f)).glassEdge(shape)
        .padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = tr(R.string.open_show)) { Haptics.play(Buzz.Tap); nav.show = show.name }
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(show.art, show.name, 52, 8)
            Text(show.name, Modifier.weight(1f).padding(horizontal = 14.dp), style = type.titleMedium, color = ink.onPrimaryContainer,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ChevronRight, null, tint = ink.onPrimaryContainer.copy(alpha = .7f))
        }
        episodes.take(3).forEach { key(it.id) { PublisherEpisodeRow(lib, nav, it, onShowPage = true) } }
    }
}

/**
 * Covers next to each other. With [big] at 0 or 1 the first of three takes two thirds, on the left or on the
 * right, and the other two stand on top of each other beside it.
 */
@Composable
private fun CoverRow(shows: List<Show>, big: Int, columns: Int, modifier: Modifier, cover: @Composable (Show, Int) -> Unit) {
    val large = big >= 0 && columns == 3
    androidx.compose.ui.layout.Layout({ shows.forEachIndexed { index, show -> cover(show, if (large && index == 0) 260 else 130) } }, modifier) { parts, constraints ->
        val gap = 10.dp.roundToPx()
        val width = constraints.maxWidth
        val side = (width - gap * (columns - 1)) / columns
        val double = side * 2 + gap
        val placed = parts.mapIndexed { index, part ->
            val own = if (large && index == 0) double else side
            part.measure(androidx.compose.ui.unit.Constraints.fixed(own, own))
        }
        layout(width, if (large) double else side) {
            placed.forEachIndexed { index, part ->
                if (!large) part.placeRelative(index * (side + gap), 0)
                else if (index == 0) part.placeRelative(if (big == 0) 0 else side + gap, 0)
                else part.placeRelative(if (big == 0) double + gap else 0, (index - 1) * (side + gap))
            }
        }
    }
}

@Composable
internal fun rememberFileImport(lib: Library, nav: Pages): () -> Unit {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lib.addRecording(uri) { ep -> nav.shelf = 5; nav.info(ep) }
    }
    return { pick.launch(arrayOf("audio/*")) }
}

@Composable
internal fun rememberFeedImport(lib: Library, nav: Pages): () -> Unit {
    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) RssDialog(lib, { adding = false }) { show ->
        adding = false
        nav.shelf = 4
        nav.show = show.name
    }
    return { adding = true }
}

/** One part of the Mediathek, as a page of its own. */
@Composable
internal fun ShelfPage(lib: Library, nav: Pages, pad: PaddingValues, mode: Int) {
    val selectFile = rememberFileImport(lib, nav)
    val addFeed = rememberFeedImport(lib, nav)
    val activeDownloads by remember(lib, mode) {
        derivedStateOf { if (mode == 1) lib.downloadProgress.keys.toSet() else emptySet() }
    }
    val episodes = when (mode) {
        0 -> remember(lib.saved, lib.episodes) { lib.byId(lib.saved) }
        1 -> remember(activeDownloads, lib.failedDownloads, lib.offline, lib.episodes) {
            lib.byId(activeDownloads + lib.failedDownloads + lib.offline)
        }
        2 -> remember(lib.history, lib.episodes) { lib.byId(lib.history) }
        5 -> remember(lib.episodes) { lib.episodes.filter { it.local } }
        else -> emptyList()
    }
    val markGroups = if (mode == 3) remember(lib.marks, lib.episodes) {
        lib.marks.groupBy { it.id }.mapNotNull { (id, marks) -> lib.find(id)?.let { it to marks.sortedBy(Mark::time) } }
    } else emptyList()
    val followedRows = if (mode == 4) remember(lib.shows, lib.following) {
        lib.shows.filter { it.name in lib.following }.sortedBy { !it.custom }.chunked(2)
    } else emptyList()
    val newestByShow = if (mode == 4) remember(lib.episodes) { newestEpisodeDates(lib.episodes) } else emptyMap()
    Box(Modifier.widthIn(max = 700.dp)) { GlassChrome(listOf(ToolbarAction(Icons.Rounded.Tune, tr(R.string.settings)) { nav.panel = Panel.Settings }),
        { nav.shelf = -1 }) { LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item { TitleRow(tr(shelves[mode]), nav) { nav.shelf = -1 } }
        if (mode == 5 && episodes.isNotEmpty()) item(key = "import") { MovingRow { OptionRow(Icons.Rounded.Add, tr(R.string.import_audio), ink.primary, selectFile) } }
        when (mode) {
            3 -> {
                if (markGroups.isEmpty()) item(key = "none") { MovingRow {
                    EmptyShelf(3, tr(R.string.no_marks), tr(R.string.no_marks_text))
                } }
                items(markGroups, key = { it.first.id }) { (ep, marks) -> MovingRow { MarkCard(lib, nav, ep, marks) } }
            }
            4 -> {
                if (followedRows.isEmpty()) item(key = "none") { MovingRow {
                    EmptyShelf(4, tr(R.string.no_subscriptions), tr(R.string.no_subscriptions_text), tr(R.string.discover_shows)) { nav.show = "*" }
                } }
                items(followedRows, key = { it.first().name }) { row -> MovingRow {
                    Row(Modifier.gutter().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { show -> ShowTile(show, newestByShow[show.name] ?: 0L, lib.showSpeed(show.name), Modifier.weight(1f)) { nav.show = show.name } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                } }
                item(key = "add") { MovingRow { Box(Modifier.gutter()) { AddButton(tr(R.string.rss_feed), addFeed) } } }
            }
            else -> {
                if (mode == 2 && episodes.isNotEmpty()) item(key = "week") { MovingRow { WeekCard() } }
                if (mode == 1) item(key = "storage") { StorageLine(lib) }
                if (mode == 0) {
                    items(lib.links, key = { it }) { url -> MovingRow { PublisherEpisodeRow(lib, nav, lib.linkEpisode(url)) } }
                }
                if (episodes.isEmpty() && (mode != 0 || lib.links.isEmpty())) item(key = "none") { MovingRow {
                    when (mode) {
                        0 -> EmptyShelf(0, tr(R.string.no_saved), tr(R.string.no_saved_text), tr(R.string.discover_episodes)) { nav.goTo = 1 }
                        1 -> EmptyShelf(1, tr(R.string.no_downloads), tr(R.string.no_downloads_text), tr(R.string.see_new_episodes)) { nav.goTo = 0 }
                        2 -> EmptyShelf(2, tr(R.string.nothing_heard), tr(R.string.no_history_text), tr(R.string.see_new_episodes)) { nav.goTo = 0 }
                        5 -> EmptyShelf(5, tr(R.string.no_recordings), tr(R.string.no_recordings_text), tr(R.string.choose_audio), selectFile)
                    }
                } }
                items(episodes, key = { it.id }) { MovingRow { EpisodeRow(lib, nav, it) } }
            }
        }
    } } }
}

@Composable
private fun ShowTile(show: Show, newest: Long, customSpeed: Float?, modifier: Modifier, click: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).clickable { Haptics.play(Buzz.Tap); click() }.padding(bottom = 4.dp)) {
        Artwork(show.art, show.name, 260, 14, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(show.name, Modifier.padding(start = 4.dp, top = 8.dp), style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val facts = fields(published(newest), customSpeed?.let(::rateLabel).orEmpty(), if (show.custom) "RSS" else "")
        if (facts.isNotEmpty()) Text(facts, Modifier.padding(start = 4.dp, top = 1.dp), style = type.bodySmall.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant)
    }
}

/** The week as the head of the history. */
@Composable
private fun WeekCard() {
    val days = rememberWeek()
    if (days.sum() < 60_000) return
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().gutter().padding(bottom = 10.dp).clip(shape).background(ink.primaryContainer).glassEdge(shape)
        .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp)) {
        Text(lengthLabel(days.sum()), style = type.headlineSmall.copy(fontFeatureSettings = "tnum"), color = ink.onPrimaryContainer)
        Text(tr(R.string.in_last_7_days), style = type.bodySmall, color = ink.onPrimaryContainer.copy(alpha = .78f))
        WeekBars(days, Modifier.fillMaxWidth().padding(top = 14.dp).height(112.dp))
    }
}

@Composable
private fun StorageLine(lib: Library) {
    val bytes by produceState(0L, lib.offline) { value = lib.offlineBytes() }
    val time = remember(lib.offline, lib.episodes) { lib.byId(lib.offline).sumOf { it.duration } }
    val line = fields(sizeLabel(bytes), if (time > 0) tr(R.string.offline_time, lengthLabel(time)) else "")
    val last = remember { arrayOf(line) }
    if (bytes > 0) last[0] = line
    Reveal(bytes > 0) { SwapText(last[0], Modifier.gutter().padding(bottom = 8.dp), style = type.bodyMedium.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant) }
}

/** An episode with every place that was marked in it, on a line as long as the episode. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkCard(lib: Library, nav: Pages, ep: Episode, marks: List<Mark>) = CoverTheme(ep.artwork(lib), ep.show) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().gutter().padding(bottom = 12.dp).clip(shape).background(ink.primaryContainer.copy(alpha = .62f)).glassEdge(shape)
        .padding(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Artwork(ep.artwork(lib), ep.show, 52, 8)
            Column(Modifier.weight(1f)) {
                Text(ep.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = ink.onPrimaryContainer)
                Text(ep.origin, Modifier.padding(top = 2.dp), style = type.bodySmall, maxLines = 1, color = ink.onPrimaryContainer.copy(alpha = .78f))
            }
        }
        if (ep.duration > 0) {
            val line = ink.primary
            Canvas(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp).height(22.dp)) {
                val y = size.height - 3.dp.toPx()
                val from = 3.dp.toPx(); val to = size.width - 12.dp.toPx()
                drawLine(line.copy(alpha = .24f), androidx.compose.ui.geometry.Offset(from, y), androidx.compose.ui.geometry.Offset(size.width - from, y),
                    4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                for (mark in marks) {
                    val x = from + (to - from) * (mark.time.toFloat() / ep.duration).coerceIn(0f, 1f)
                    drawLine(line, androidx.compose.ui.geometry.Offset(x, 1.dp.toPx()), androidx.compose.ui.geometry.Offset(x, y), 2.4.dp.toPx(),
                        androidx.compose.ui.graphics.StrokeCap.Round)
                    drawPath(androidx.compose.ui.graphics.Path().apply {
                        moveTo(x, 0f); lineTo(x + 11.dp.toPx(), 4.5.dp.toPx()); lineTo(x, 9.dp.toPx()); close()
                    }, line)
                }
            }
        }
        FlowRow(Modifier.padding(top = 8.dp)) {
            for (mark in marks) key(mark) { Parting({ lib.removeMark(mark) }) { leave -> Row(Modifier.padding(end = 8.dp).padding(vertical = 4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ink.surface.copy(alpha = .72f)),
                verticalAlignment = Alignment.CenterVertically) {
                Text(clock(mark.time), Modifier.clickable(onClickLabel = tr(R.string.play_from_here)) { Haptics.play(Buzz.Play); nav.listen(lib, ep, mark.time) }
                    .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), color = ink.primary, style = type.titleSmall.copy(fontFeatureSettings = "tnum"))
                Box(Modifier.size(44.dp).clickable { Haptics.play(Buzz.Tap)
                    // The last one leaves together with its card.
                    if (marks.size == 1) lib.removeMark(mark) else leave() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, tr(R.string.remove_mark_at, clock(mark.time)), Modifier.size(17.dp), tint = ink.onSurfaceVariant)
                }
            } } }
        }
    }
}
@Composable
fun MarkRow(lib: Library, nav: Pages, mark: Mark, remove: () -> Unit) {
    val ep = lib.find(mark.id) ?: return
    Row(Modifier.fillMaxWidth().clickable { Haptics.play(Buzz.Tap); nav.listen(lib, ep, mark.time) }.padding(start = Margin, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(clock(mark.time), color = ink.primary, style = type.titleSmall.copy(fontFeatureSettings = "tnum"))
        Text(ep.title, Modifier.weight(1f).padding(horizontal = 12.dp), style = type.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Action(Icons.Rounded.Close, tr(R.string.remove_mark), click = remove)
    }
}

@Composable
private fun RssDialog(lib: Library, close: () -> Unit, added: (Show) -> Unit) {
    val url = rememberTextFieldState()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(url.text) { error = null }
    fun submit() {
        if (busy) return
        val raw = url.text.toString()
        if (rssUrl(raw).isEmpty()) {
            error = tr(R.string.rss_need_https)
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                added(lib.subscribe(raw))
            } catch (e: CancellationException) {
                throw e
            } catch (_: java.io.IOException) {
                error = tr(R.string.rss_failed)
            } catch (_: Exception) {
                error = tr(R.string.rss_no_podcast)
            } finally {
                busy = false
            }
        }
    }
    GlassDialog(onDismissRequest = close, title = { Text(tr(R.string.rss_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr(R.string.rss_add_text), style = type.bodyMedium)
                OutlinedSecureTextField(
                    state = url,
                    enabled = !busy,
                    isError = error != null,
                    label = { Text(tr(R.string.rss_address)) },
                    placeholder = { Text("https://…") },
                    inputTransformation = InputTransformation.maxLengthTrim(8192),
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { submit() },
                )
                // Both have their room from the start: a window that changes its height jumps.
                Box(Modifier.fillMaxWidth().heightIn(min = 36.dp)) {
                    Box(Modifier.pop(busy)) { if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    androidx.compose.animation.Crossfade(error.orEmpty(),
                        animationSpec = if (LocalReducedMotion.current) snap() else tween(), label = "Fehler") { Text(it, color = ink.error, style = type.bodySmall) }
                }
            }
        },
        confirmButton = { QuietButton(enabled = url.text.isNotBlank() && !busy, onClick = ::submit) { Text(tr(R.string.subscribe)) } },
        dismissButton = { QuietButton(onClick = close) { Text(tr(R.string.cancel)) } })
}
