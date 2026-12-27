package de.hoerraum

import androidx.activity.compose.BackHandler
import de.hoerraum.ui.*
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
    val shows = remember(term) { stations.filter { it.name.contains(term, true) } }
    val browsing = mode == 0 && term.isEmpty()
    val results = if (browsing) emptyList() else remember(term, lib.episodes, mode, lib.offline) {
        lib.episodes.filter { ep ->
            val category = when (mode) {
                1 -> ep.transcript.isNotBlank()
                2 -> ep.duration in 1..900_000L
                3 -> ep.id in lib.offline || ep.local
                else -> true
            }
            category && (ep.title.contains(term, true) || ep.show.contains(term, true) || ep.description.contains(term, true))
        }
    }
    val list = rememberLazyListState()
    val columns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 480) 2 else 3
    val rows = remember(columns) { stations.chunked(columns) }
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = list, contentPadding = pad) {
        item {
            SearchField(query, "Folgen oder Sendungen") { query = it; list.requestScrollToItem(0) }
            Options(listOf("Alle", "Mit Text", "≤ 15 Min.", "Offline"), mode) { mode = it; list.requestScrollToItem(0) }
        }
        if (browsing) {
            items(rows, key = { it.first().name }) { row ->
                Row(Modifier.gutter().fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { show ->
                        Box(Modifier.weight(1f).aspectRatio(1f)
                            .clip(SmoothShape(16.dp)).clickable { nav.show = show.name }) {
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
            if (results.isNotEmpty()) {
                item { Section("Folgen") }
                items(results, key = { it.id }) { EpisodeRow(lib, nav, it) }
            } else if (lib.syncing) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(top = 20.dp)) }
            } else item {
                Note(Icons.Rounded.SearchOff, "Keine passenden Folgen",
                    action = "Zurücksetzen") { mode = 0; query = "" }
            }
        }
    }
}

@Composable
fun PlusPage(lib: Library, nav: Pages, pad: PaddingValues) {
    val latest = remember(lib.episodes) { latestPublicEpisodes(lib.episodes) }
    val shows = remember(lib.following) { stations.sortedBy { it.name !in lib.following } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item {
            Row(Modifier.fillMaxWidth().gutter().heightIn(min = 68.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("FAZ+", Modifier.weight(1f), style = type.headlineMedium)
                SoftButton(onClick = { nav.openFaz(FAZ_PODCASTS) }) {
                    Icon(Icons.Rounded.Headphones, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("FAZ.NET")
                }
            }
            OptionRow(Icons.Rounded.Add, "Link speichern", ink.primary) { nav.panel = Panel.AddLink }
        }
        items(lib.links, key = { it }) { url ->
            Row(Modifier.fillMaxWidth().clickable { nav.openFaz(url) }
                .padding(start = Margin, end = 10.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Headphones, null, tint = ink.primary)
                Text(linkLabel(url), Modifier.weight(1f).padding(horizontal = 12.dp), style = type.titleSmall,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                Action(Icons.Rounded.Close, "Link entfernen") { lib.removeLink(url) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = Margin, end = 10.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Öffentliche Folgen", Modifier.weight(1f), style = type.titleMedium)
                if (lib.syncing) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                } else Action(Icons.Rounded.Refresh, "Folgen aktualisieren", click = lib::refresh)
            }
        }
        items(shows, key = { it.name }) { show ->
            Row(Modifier.fillMaxWidth().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { nav.show = show.name }
                    .padding(start = Margin, end = 8.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Artwork(show.art, show.name, 48, 9)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(show.name, style = type.titleMedium)
                        latest[show.name]?.let {
                            Text(it.title, style = type.bodySmall, color = ink.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Action(Icons.Rounded.Headphones, "${show.name} bei FAZ+", ink.primary) {
                    nav.openFaz(show.page)
                }
            }
        }
    }
}

@Composable
fun LibraryPage(lib: Library, nav: Pages, pad: PaddingValues, active: Boolean) {
    var mode by rememberSaveable { mutableIntStateOf(-1) }
    BackHandler(enabled = active && mode >= 0 && !nav.player && nav.show.isEmpty()) { mode = -1 }
    val list = rememberLazyListState()
    val choices = listOf("Gemerkt", "Downloads", "Verlauf", "Zeitmarken", "Abos", "Eigene Audios")
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lib.addRecording(uri) { ep -> mode = 5; nav.info(ep) }
    }
    val selectFile = { pick.launch(arrayOf("audio/*")) }
    val episodes = when (mode) {
        0 -> lib.byId(lib.saved)
        1 -> lib.byId((lib.offline + lib.downloadProgress.keys).toList())
        2 -> lib.byId(lib.history)
        5 -> lib.episodes.filter { it.local }
        else -> emptyList()
    }
    LaunchedEffect(mode) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pad) {
        if (mode < 0) {
            item { TitleRow("Mediathek", nav) }
            val icons = listOf(Icons.Rounded.BookmarkBorder, Icons.Rounded.Download, Icons.Rounded.History,
                Icons.Rounded.BookmarkAdd, Icons.Rounded.Podcasts, Icons.Rounded.AudioFile)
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
                Spacer(Modifier.height(18.dp))
                OptionRow(Icons.AutoMirrored.Rounded.QueueMusic, "Warteschlange") { nav.panel = Panel.Queue }
                OptionRow(Icons.Rounded.Add, "Audio importieren", ink.primary, selectFile)
            }
            return@LazyColumn
        }
        item { TitleRow(choices[mode], nav) { mode = -1 } }
        if (mode == 5 && episodes.isNotEmpty()) item { OptionRow(Icons.Rounded.Add, "Audio importieren", ink.primary, selectFile) }
        when (mode) {
            3 -> {
                if (lib.marks.isEmpty()) item {
                    Note(Icons.Rounded.BookmarkBorder, "Noch keine Zeitmarken")
                }
                items(lib.marks) { mark -> MarkRow(lib, nav, mark) }
            }
            4 -> {
                if (lib.following.isEmpty()) item {
                    Note(Icons.Rounded.Podcasts, "Noch keine Abos", action = "Sendungen entdecken") { nav.show = "*" }
                }
                items(stations.filter { it.name in lib.following }) { ShowRow(it, "Abonniert") { nav.show = it.name } }
            }
            else -> {
                if (episodes.isEmpty()) item {
                    when (mode) {
                        0 -> Note(Icons.Rounded.BookmarkBorder, "Noch nichts gemerkt", action = "Folgen entdecken") { nav.goTo = 1 }
                        1 -> Note(Icons.Rounded.Download, "Noch keine Downloads")
                        2 -> Note(Icons.Rounded.History, "Noch nichts gehört")
                        5 -> Note(Icons.Rounded.GraphicEq, "Keine Aufnahmen", action = "Audio auswählen", click = selectFile)
                    }
                }
                items(episodes, key = { it.id }) { EpisodeRow(lib, nav, it) }
            }
        }
    }
}

@Composable
fun MarkRow(lib: Library, nav: Pages, mark: Mark) {
    val ep = lib.find(mark.id) ?: return
    Row(Modifier.fillMaxWidth().clickable { nav.listen(lib, ep, mark.time) }.padding(start = Margin, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(clock(mark.time), color = ink.primary, style = type.titleSmall)
        Text(ep.title, Modifier.weight(1f).padding(horizontal = 12.dp), style = type.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Action(Icons.Rounded.Close, "Zeitmarke entfernen") { lib.removeMark(mark) }
    }
}
