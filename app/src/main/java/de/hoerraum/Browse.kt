package de.hoerraum

import androidx.activity.compose.BackHandler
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
    val results by produceState(emptyList<Episode>(), term, episodes, mode, offline) {
        if (browsing) { value = emptyList(); return@produceState }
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
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = list, contentPadding = pad) {
        item {
            SearchField(query, "Folgen oder Sendungen") { query = it; list.requestScrollToItem(0) }
            Options(listOf("Alle", "Transkript", "≤ 15 Min.", "Offline"), mode) { mode = it; list.requestScrollToItem(0) }
        }
        if (browsing) {
            items(rows, key = { it.first().name }) { row ->
                Row(Modifier.gutter().fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                items(plus, key = { it.page }) { MovingRow { PublisherEpisodeRow(lib, nav, it) } }
            }
            if (results.isNotEmpty()) {
                item { Section("Folgen") }
                items(results, key = { it.id }) { MovingRow { EpisodeRow(lib, nav, it) } }
            } else if (plus.isEmpty() && lib.syncing) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(top = 20.dp)) }
            } else if (plus.isEmpty()) item {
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

@Composable
fun LibraryPage(lib: Library, nav: Pages, pad: PaddingValues, active: () -> Boolean) {
    var mode by rememberSaveable { mutableIntStateOf(-1) }
    BackHandler(enabled = active() && mode >= 0 && !(nav.player && lib.current != null) && nav.show.isEmpty() &&
        nav.publisher?.showControls != true) { mode = -1 }
    val list = rememberLazyListState()
    var addingFeed by rememberSaveable { mutableStateOf(false) }
    if (addingFeed) RssDialog(lib, { addingFeed = false }) { show ->
        addingFeed = false
        mode = 4
        nav.show = show.name
    }
    val choices = listOf("Gemerkt", "Downloads", "Verlauf", "Zeitmarken", "Abos", "Eigene Audios")
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lib.addRecording(uri) { ep -> mode = 5; nav.info(ep) }
    }
    val selectFile = { pick.launch(arrayOf("audio/*")) }
    val episodes = when (mode) {
        0 -> lib.byId(lib.saved)
        1 -> lib.byId(lib.downloadProgress.keys + lib.failedDownloads + lib.offline)
        2 -> lib.byId(lib.history)
        5 -> lib.episodes.filter { it.local }
        else -> emptyList()
    }
    LaunchedEffect(mode) { list.scrollToItem(0) }
    GlassChrome(listOf(ToolbarAction(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings }),
        if (mode < 0) null else ({ mode = -1 })) { LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pad) {
        if (mode < 0) {
            item { TitleRow("Mediathek", nav) }
            val icons = listOf(Icons.Rounded.BookmarkBorder, Icons.Rounded.Download, Icons.Rounded.History,
                Icons.Rounded.Flag, Icons.Rounded.Podcasts, Icons.Rounded.AudioFile)
            item {
                GroupedList(Modifier.gutter()) {
                    choices.forEachIndexed { index, name ->
                        ListRow(name, index == 0, index == choices.lastIndex, onClick = { mode = index },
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
                    ListRow("RSS-Feed hinzufügen", false, false, onClick = { addingFeed = true },
                        leading = { Icon(Icons.Rounded.Add, null, tint = ink.primary) })
                    ListRow("Audio importieren", false, true, onClick = selectFile,
                        leading = { Icon(Icons.Rounded.Add, null, tint = ink.primary) })
                }
            }
            return@LazyColumn
        }
        item { TitleRow(choices[mode], nav) { mode = -1 } }
        if (mode == 5 && episodes.isNotEmpty()) item { OptionRow(Icons.Rounded.Add, "Audio importieren", ink.primary, selectFile) }
        when (mode) {
            3 -> {
                if (lib.marks.isEmpty()) item {
                    Note(Icons.Rounded.Flag, "Noch keine Zeitmarken")
                }
                items(lib.marks) { mark -> MarkRow(lib, nav, mark) }
            }
            4 -> {
                item { OptionRow(Icons.Rounded.Add, "RSS-Feed hinzufügen", ink.primary) { addingFeed = true } }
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
    } }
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
