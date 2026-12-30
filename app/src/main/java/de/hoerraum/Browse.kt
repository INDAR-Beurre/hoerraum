package de.hoerraum

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.withContext
import de.hoerraum.ui.*
import de.hoerraum.glass.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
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
    val shows = remember(term, lib.shows) { lib.shows.filter { it.name.contains(term, true) } }
    val browsing = mode == 0 && term.isEmpty()
    LaunchedEffect(browsing, mode) { if (!browsing && mode == 0) lib.loadPublisherAll() }
    val episodes = lib.episodes
    val offline = lib.offline
    // Null until the first answer is there: nothing found is only said once that is known.
    val results by produceState<List<Episode>?>(null, term, episodes, mode, offline) {
        if (browsing) { value = null; return@produceState }
        if (term.isNotEmpty()) delay(100)
        value = withContext(Dispatchers.Default) {
            episodes.filter { ep ->
                val category = when (mode) {
                    1 -> ep.transcript.isNotBlank()
                    2 -> ep.duration in 1..900_000L
                    3 -> ep.id in offline || ep.local
                    else -> true
                }
                category && (ep.title.contains(term, true) || ep.show.contains(term, true) || ep.description.contains(term, true) || ep.notes.contains(term, true))
            }
        }
    }
    val plus = if (browsing || mode != 0 || term.isEmpty()) emptyList() else remember(term, lib.publisherEpisodes) {
        lib.publisherEpisodes.values.asSequence().flatten().filter { it.title.contains(term, true) || it.show.contains(term, true) }
            .distinctBy { it.page }.toList()
    }
    val list = rememberLazyListState()
    val columns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 480) 3 else 4
    val rows = remember(columns, lib.shows) { lib.shows.chunked(columns) }
    val active = LocalPageActive.current
    // Back first undoes the search, then leaves the page.
    BackHandler(enabled = (mode != 0 || query.isNotEmpty()) && active() && !(nav.player && lib.current != null) &&
        nav.publisher?.showControls != true) { mode = 0; query = "" }
    // Covers and results rise in place of each other instead of flipping over.
    val first = remember { booleanArrayOf(true) }
    val arrival = remember(browsing, mode) { Animatable(if (first[0]) 1f else 0f).also { first[0] = false } }
    LaunchedEffect(arrival) { arrival.animateTo(1f, tween(260, easing = LinearOutSlowInEasing)) }
    val arriving = Modifier.graphicsLayer {
        alpha = arrival.value
        translationY = (1f - arrival.value) * 18.dp.toPx()
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = list, contentPadding = pad) {
        item {
            SearchField(query, "Folgen oder Sendungen") { query = it; list.requestScrollToItem(0) }
            Options(listOf("Alle", "Transkript", "≤ 15 Min.", "Offline"), mode) { mode = it; list.requestScrollToItem(0) }
        }
        if (browsing) {
            itemsIndexed(rows, key = { _, row -> row.first().name }) { index, row ->
                CoverRow(row, if (row.size == 3 && index % 2 == 0) index / 2 % 2 else -1, columns,
                    arriving.gutter().fillMaxWidth().padding(top = 10.dp)) { show, side ->
                    Box(Modifier.clip(SmoothShape(18.dp)).clickable { Haptics.play(Buzz.Tap); nav.show = show.name }) {
                        Artwork(show.art, show.name, side, 18, Modifier.fillMaxSize())
                        if (show.name in lib.following) {
                            Icon(Icons.Rounded.Check, "Abonniert", Modifier.align(Alignment.BottomEnd)
                                .padding(8.dp).background(ink.surface, androidx.compose.foundation.shape.CircleShape)
                                .padding(4.dp).size(16.dp), tint = ink.primary)
                        }
                    }
                }
            }
        } else {
            if (mode == 0 && shows.isNotEmpty()) {
                item { Section("Sendungen") }
                items(shows) {
                    ShowRow(it, if (it.name in lib.following) "Abonniert" else "") { nav.show = it.name }
                }
            }
            if (plus.isNotEmpty()) {
                item { Section("FAZ+") }
                items(plus, key = { it.page }) { MovingRow { Box(arriving) { PublisherEpisodeRow(lib, nav, it) } } }
            }
            val found = results
            if (!found.isNullOrEmpty()) {
                item { Section("Folgen") }
                items(found, key = { it.id }) { MovingRow { Box(arriving) { EpisodeRow(lib, nav, it) } } }
            } else if (plus.isEmpty() && lib.syncing) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(top = 20.dp)) }
            } else if (plus.isEmpty() && found != null) item {
                Note(Icons.Rounded.SearchOff, "Keine passenden Folgen",
                    action = "Zurücksetzen") { mode = 0; query = "" }
            }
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
        lib.access = Access.Unknown
        nav.openFaz(FAZ_ACCOUNT)
    }
    GlassChrome(listOf(ToolbarAction(Icons.Rounded.Podcasts, "Podcast-Übersicht") { nav.openFaz(FAZ_PODCASTS) },
        ToolbarAction(if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.AccountCircle,
            if (connected) "FAZ+ verbunden" else "FAZ+ anmelden", onClick = account))) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(lib.manualRefresh, lib::refresh) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = Margin, end = 10.dp).heightIn(min = 68.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("FAZ+", Modifier.weight(1f), style = type.headlineMedium)
                    if (!LocalFloatingChrome.current) {
                        Action(Icons.Rounded.Podcasts, "Podcast-Übersicht", ink.primary) { nav.openFaz(FAZ_PODCASTS) }
                        Action(if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.AccountCircle,
                            if (connected) "FAZ+ verbunden" else "FAZ+ anmelden", ink.primary, account)
                    }
                }
                if (lib.publisherLoading.isNotEmpty() && catalog.values.all { it.isEmpty() }) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().gutter())
                }
            }
            if (lib.links.isNotEmpty()) {
                item { Section("Gemerkt") }
                items(lib.links, key = { it }) { url -> PublisherEpisodeRow(lib, nav, lib.linkEpisode(url), plus = false) }
            }
            for (show in shows) {
                val episodes = catalog[show.name].orEmpty()
                if (episodes.isEmpty()) continue
                item(key = show.name) { PlusCard(lib, nav, show, episodes) }
            }
            if (lib.publisherLoading.isEmpty() && catalog.values.all { it.isEmpty() }) {
                item {
                    Note(Icons.Rounded.Headphones, "Keine FAZ+ Folgen geladen", action = "Erneut laden") {
                        lib.refresh()
                    }
                }
                items(shows) { show ->
                    ShowRow(show, "", Icons.Rounded.Headphones) { nav.openFaz(show.page) }
                }
            }
        }
    } }
}

/** The newest FAZ+ episodes of one show, on a card in the colour of its cover. */
@Composable
private fun PlusCard(lib: Library, nav: Pages, show: Show, episodes: List<PublisherEpisode>) = CoverTheme(show.art, show.name) {
    val shape = SmoothShape(28.dp)
    Column(Modifier.fillMaxWidth().gutter().padding(bottom = 14.dp).clip(shape).background(ink.primaryContainer.copy(alpha = .62f)).glassEdge(shape)
        .padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Sendung öffnen") { Haptics.play(Buzz.Tap); nav.show = show.name }
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(show.art, show.name, 52, 13)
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
    val episodes = when (mode) {
        0 -> lib.byId(lib.saved)
        1 -> lib.byId(lib.downloadProgress.keys + lib.failedDownloads + lib.offline)
        2 -> lib.byId(lib.history)
        5 -> lib.episodes.filter { it.local }
        else -> emptyList()
    }
    Box(Modifier.widthIn(max = 700.dp)) { GlassChrome(listOf(ToolbarAction(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings }),
        { nav.shelf = -1 }) { LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item { TitleRow(shelves[mode], nav) { nav.shelf = -1 } }
        if (mode == 5 && episodes.isNotEmpty()) item { OptionRow(Icons.Rounded.Add, "Audio importieren", ink.primary, selectFile) }
        when (mode) {
            3 -> {
                val groups = lib.marks.groupBy { it.id }.mapNotNull { (id, marks) -> lib.find(id)?.let { it to marks.sortedBy(Mark::time) } }
                if (groups.isEmpty()) item {
                    EmptyShelf(3, "Noch keine Zeitmarken", "Die Flagge im Player merkt sich eine Stelle.")
                }
                items(groups, key = { it.first.id }) { (ep, marks) -> MovingRow { MarkCard(lib, nav, ep, marks) } }
            }
            4 -> {
                val shows = lib.shows.filter { it.name in lib.following }.sortedBy { !it.custom }
                if (shows.isEmpty()) item {
                    EmptyShelf(4, "Noch keine Abos", "Neue Folgen deiner Sendungen stehen dann auf „Heute“.", "Sendungen entdecken") { nav.show = "*" }
                }
                items(shows.chunked(2), key = { it.first().name }) { row ->
                    Row(Modifier.gutter().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { show -> ShowTile(lib, show, Modifier.weight(1f)) { nav.show = show.name } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                item { Box(Modifier.gutter()) { AddButton("RSS-Feed", addFeed) } }
            }
            else -> {
                if (mode == 2 && episodes.isNotEmpty()) item { WeekCard() }
                if (mode == 1 && lib.offline.isNotEmpty()) item { StorageLine(lib) }
                if (mode == 0) {
                    items(lib.links, key = { it }) { url -> PublisherEpisodeRow(lib, nav, lib.linkEpisode(url)) }
                }
                if (episodes.isEmpty() && (mode != 0 || lib.links.isEmpty())) item {
                    when (mode) {
                        0 -> EmptyShelf(0, "Noch nichts gemerkt", "Das Lesezeichen legt eine Folge hierher.", "Folgen entdecken") { nav.goTo = 1 }
                        1 -> EmptyShelf(1, "Noch keine Downloads", "Geladene Folgen spielen auch ohne Netz.", "Neue Folgen ansehen") { nav.goTo = 0 }
                        2 -> EmptyShelf(2, "Noch nichts gehört", "Hier siehst du, was du wann gehört hast.", "Neue Folgen ansehen") { nav.goTo = 0 }
                        5 -> EmptyShelf(5, "Noch keine Aufnahmen", "Spiele eigene Audiodateien in Hörraum ab.", "Audio auswählen", selectFile)
                    }
                }
                items(episodes, key = { it.id }) { MovingRow { EpisodeRow(lib, nav, it) } }
            }
        }
    } } }
}

@Composable
private fun ShowTile(lib: Library, show: Show, modifier: Modifier, click: () -> Unit) {
    val newest = remember(lib.episodes, show) { lib.episodes.filter { it.show == show.name }.maxOfOrNull { it.date } ?: 0L }
    Column(modifier.clip(SmoothShape(22.dp)).clickable { Haptics.play(Buzz.Tap); click() }.padding(bottom = 4.dp)) {
        Artwork(show.art, show.name, 260, 22, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(show.name, Modifier.padding(start = 4.dp, top = 8.dp), style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val facts = fields(published(newest), if (show.custom) "RSS" else "")
        if (facts.isNotEmpty()) Text(facts, Modifier.padding(start = 4.dp, top = 1.dp), style = type.bodySmall, color = ink.onSurfaceVariant)
    }
}

/** The week as the head of the history. */
@Composable
private fun WeekCard() {
    val days = rememberWeek()
    if (days.sum() < 60_000) return
    val shape = SmoothShape(28.dp)
    Column(Modifier.fillMaxWidth().gutter().padding(bottom = 10.dp).clip(shape).background(ink.primaryContainer).glassEdge(shape)
        .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp)) {
        Text(lengthLabel(days.sum()), style = type.headlineSmall, color = ink.onPrimaryContainer)
        Text("in den letzten 7 Tagen", style = type.bodySmall, color = ink.onPrimaryContainer.copy(alpha = .78f))
        WeekBars(days, Modifier.fillMaxWidth().padding(top = 14.dp).height(112.dp))
    }
}

@Composable
private fun StorageLine(lib: Library) {
    val bytes by produceState(0L, lib.offline) { value = lib.offlineBytes() }
    val time = remember(lib.offline, lib.episodes) { lib.byId(lib.offline).sumOf { it.duration } }
    if (bytes > 0) Text(fields(sizeLabel(bytes), if (time > 0) lengthLabel(time) + " ohne Netz" else ""),
        Modifier.gutter().padding(bottom = 8.dp), style = type.bodyMedium, color = ink.onSurfaceVariant)
}

/** An episode with every place that was marked in it, on a line as long as the episode. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkCard(lib: Library, nav: Pages, ep: Episode, marks: List<Mark>) = CoverTheme(ep.artwork(lib), ep.show) {
    val shape = SmoothShape(26.dp)
    Column(Modifier.fillMaxWidth().gutter().padding(bottom = 12.dp).clip(shape).background(ink.primaryContainer.copy(alpha = .62f)).glassEdge(shape)
        .padding(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Artwork(ep.artwork(lib), ep.show, 52, 12)
            Column(Modifier.weight(1f)) {
                Text(ep.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = ink.onPrimaryContainer)
                Text(ep.show, Modifier.padding(top = 2.dp), style = type.bodySmall, maxLines = 1, color = ink.onPrimaryContainer.copy(alpha = .78f))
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
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (mark in marks) Row(Modifier.padding(vertical = 4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ink.surface.copy(alpha = .72f)),
                verticalAlignment = Alignment.CenterVertically) {
                Text(clock(mark.time), Modifier.clickable(onClickLabel = "Ab hier abspielen") { Haptics.play(Buzz.Play); nav.listen(lib, ep, mark.time) }
                    .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), color = ink.primary, style = type.titleSmall)
                Box(Modifier.size(44.dp).clickable { Haptics.play(Buzz.Tap); lib.removeMark(mark) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Zeitmarke ${clock(mark.time)} entfernen", Modifier.size(17.dp), tint = ink.onSurfaceVariant)
                }
            }
        }
    }
}
@Composable
fun MarkRow(lib: Library, nav: Pages, mark: Mark) {
    val ep = lib.find(mark.id) ?: return
    Row(Modifier.fillMaxWidth().clickable { Haptics.play(Buzz.Tap); nav.listen(lib, ep, mark.time) }.padding(start = Margin, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(clock(mark.time), color = ink.primary, style = type.titleSmall)
        Text(ep.title, Modifier.weight(1f).padding(horizontal = 12.dp), style = type.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Action(Icons.Rounded.Close, "Zeitmarke entfernen") { lib.removeMark(mark) }
    }
}

@Composable
private fun RssDialog(lib: Library, close: () -> Unit, added: (Show) -> Unit) {
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun submit() {
        if (busy) return
        if (rssUrl(url).isEmpty()) {
            error = "Bitte einen HTTPS-Feed-Link eingeben."
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                added(lib.subscribe(url))
            } catch (e: CancellationException) {
                throw e
            } catch (_: java.io.IOException) {
                error = "Feed nicht erreichbar. Adresse und Verbindung prüfen."
            } catch (_: Exception) {
                error = "Kein RSS-Podcast mit abspielbaren HTTPS-Folgen gefunden."
            } finally {
                busy = false
            }
        }
    }
    GlassDialog(onDismissRequest = close, title = { Text("RSS-Feed hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Öffentlicher oder persönlicher RSS-Link, etwa von Podigee.", style = type.bodyMedium)
                OutlinedTextField(value = url, onValueChange = { url = it.take(8192); error = null },
                    singleLine = true, enabled = !busy, isError = error != null,
                    label = { Text("Feed-Adresse") }, placeholder = { Text("https://…") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = ink.error, style = type.bodySmall) }
            }
        },
        confirmButton = { QuietButton(enabled = url.isNotBlank() && !busy, onClick = ::submit) { Text("Abonnieren") } },
        dismissButton = { QuietButton(onClick = close) { Text("Abbrechen") } })
}
