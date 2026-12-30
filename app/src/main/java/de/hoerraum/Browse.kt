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
    val columns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 480) 2 else 3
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
            items(rows, key = { it.first().name }) { row ->
                Row(arriving.gutter().fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { show ->
                        Box(Modifier.weight(1f).aspectRatio(1f)
                            .clip(SmoothShape(16.dp)).clickable { Haptics.play(Buzz.Tap); nav.show = show.name }) {
                            Artwork(show.art, show.name, 260, 16, Modifier.fillMaxSize())
                            if (show.name in lib.following) {
                                Icon(Icons.Rounded.Check, "Abonniert", Modifier.align(Alignment.BottomEnd)
                                    .padding(8.dp).background(ink.surface, androidx.compose.foundation.shape.CircleShape)
                                    .padding(4.dp).size(16.dp), tint = ink.primary)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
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
                item(key = show.name) { Section(show.name, "Alle") { nav.show = show.name } }
                items(episodes.take(3), key = { show.name + it.id }) { MovingRow { PublisherEpisodeRow(lib, nav, it, plus = false, show = false) } }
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

private val shelves = listOf("Gemerkt", "Downloads", "Verlauf", "Zeitmarken", "Abos", "Eigene Audios")

@Composable
private fun rememberFileImport(lib: Library, nav: Pages): () -> Unit {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lib.addRecording(uri) { ep -> nav.shelf = 5; nav.info(ep) }
    }
    return { pick.launch(arrayOf("audio/*")) }
}

@Composable
private fun rememberFeedImport(lib: Library, nav: Pages): () -> Unit {
    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) RssDialog(lib, { adding = false }) { show ->
        adding = false
        nav.shelf = 4
        nav.show = show.name
    }
    return { adding = true }
}

@Composable
fun LibraryPage(lib: Library, nav: Pages, pad: PaddingValues) {
    val selectFile = rememberFileImport(lib, nav)
    val addFeed = rememberFeedImport(lib, nav)
    GlassChrome(listOf(ToolbarAction(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings })) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { TitleRow("Mediathek", nav) }
            val icons = listOf(Icons.Rounded.BookmarkBorder, Icons.Rounded.Download, Icons.Rounded.History,
                Icons.Rounded.Flag, Icons.Rounded.Podcasts, Icons.Rounded.AudioFile)
            item {
                GroupedList(Modifier.gutter()) {
                    shelves.forEachIndexed { index, name ->
                        ListRow(name, index == 0, index == shelves.lastIndex, onClick = { nav.shelf = index },
                            leading = { Icon(icons[index], null, tint = ink.primary) },
                            trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = ink.onSurfaceVariant) })
                    }
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                GroupedList(Modifier.gutter()) {
                    ListRow("Warteschlange", true, false, onClick = { nav.panel = Panel.Queue },
                        leading = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = ink.primary) })
                    ListRow("RSS-Feed hinzufügen", false, false, onClick = addFeed,
                        leading = { Icon(Icons.Rounded.Add, null, tint = ink.primary) })
                    ListRow("Audio importieren", false, true, onClick = selectFile,
                        leading = { Icon(Icons.Rounded.Add, null, tint = ink.primary) })
                }
            }
        }
    }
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
                if (lib.marks.isEmpty()) item {
                    Note(Icons.Rounded.Flag, "Noch keine Zeitmarken")
                }
                items(lib.marks) { mark -> MarkRow(lib, nav, mark) }
            }
            4 -> {
                item { OptionRow(Icons.Rounded.Add, "RSS-Feed hinzufügen", ink.primary, addFeed) }
                if (lib.following.isEmpty()) item {
                    Note(Icons.Rounded.Podcasts, "Noch keine Abos", action = "Sendungen entdecken") { nav.show = "*" }
                }
                items(lib.shows.filter { it.name in lib.following }.sortedBy { !it.custom }) { ShowRow(it, if (it.custom) "RSS" else "Abonniert") { nav.show = it.name } }
            }
            else -> {
                if (mode == 0) {
                    items(lib.links, key = { it }) { url -> PublisherEpisodeRow(lib, nav, lib.linkEpisode(url)) }
                }
                if (episodes.isEmpty() && (mode != 0 || lib.links.isEmpty())) item {
                    when (mode) {
                        0 -> Note(Icons.Rounded.BookmarkBorder, "Noch nichts gemerkt", action = "Folgen entdecken") { nav.goTo = 1 }
                        1 -> Note(Icons.Rounded.Download, "Noch keine Downloads")
                        2 -> Note(Icons.Rounded.History, "Noch nichts gehört")
                        5 -> Note(Icons.Rounded.GraphicEq, "Keine Aufnahmen", action = "Audio auswählen", click = selectFile)
                    }
                }
                items(episodes, key = { it.id }) { MovingRow { EpisodeRow(lib, nav, it) } }
            }
        }
    } } }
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
