package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.*
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction

@Composable
fun SearchPage(lib: Library, nav: Pages, pad: PaddingValues) {
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    val term = query.trim()
    val shows = remember(term) { stations.filter { it.name.contains(term, true) } }
    val results = remember(term, lib.episodes, mode, lib.offline) {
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
    LaunchedEffect(query, mode) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
        TitleRow("Suche", nav)
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().gutter().padding(bottom = 10.dp), shape = CircleShape,
            placeholder = { Text("Folgen und Sendungen") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) Action(Icons.Rounded.Close, "Suche leeren") { query = "" } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
        Options(listOf("Alle", "Mit Transkript", "Bis 15 Min.", "Offline"), mode) { mode = it }
        LazyColumn(Modifier.fillMaxSize().imePadding(), state = list,
            contentPadding = PaddingValues(bottom = pad.calculateBottomPadding())) {
            if (mode == 0 && shows.isNotEmpty()) {
                item { Section("Sendungen", if (term.isBlank()) "Alle" else null) { nav.show = "*" } }
                items(if (term.isEmpty()) shows.take(3) else shows) {
                    ShowRow(it, if (it.name in lib.following) "Abonniert" else "") { nav.show = it.name }
                }
            }
            if (results.isNotEmpty()) {
                item { Section("Folgen (" + results.size + ")") }
                items(results, key = { it.id }) { EpisodeRow(lib, nav, it) }
            } else if (lib.syncing) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(top = 20.dp)) }
            } else item {
                Note(Icons.Rounded.SearchOff, "Keine passenden Folgen",
                    if (mode == 3) "Lade eine Folge herunter oder importiere eine Audiodatei." else "Versuche einen anderen Suchbegriff oder Filter.",
                    "Zurücksetzen") { mode = 0; query = "" }
            }
        }
    }
}

@Composable
fun PlusPage(lib: Library, nav: Pages, pad: PaddingValues) {
    val context = LocalContext.current
    val shows = remember(lib.following) { stations.sortedBy { it.name !in lib.following } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item {
            TitleRow("FAZ+", nav)
            Column(Modifier.fillMaxWidth().gutter().clip(RoundedCornerShape(26.dp))
                .background(ink.primaryContainer).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Headphones, null, tint = ink.onPrimaryContainer)
                    Text("Exklusive Folgen", style = type.titleLarge, color = ink.onPrimaryContainer)
                }
                Text("Melde dich auf FAZ.NET mit deinem bestehenden Abo an. Exklusive Folgen laufen im Browser. Deine Anmeldung bleibt dort.",
                    style = type.bodyMedium, color = ink.onPrimaryContainer)
                Button(onClick = { openPublisher(context, lib, FAZ_PODCASTS) }) {
                    Text("FAZ.NET öffnen")
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                }
            }
            Section("Meine Links", "Hinzufügen") { nav.panel = Panel.AddLink }
            if (lib.links.isEmpty()) Text("Teile einen Link von FAZ.NET mit Hörraum, um direkt zur Folge zurückzukehren.",
                Modifier.gutter(), style = type.bodyMedium, color = ink.onSurfaceVariant)
        }
        items(lib.links, key = { it }) { url ->
            Row(Modifier.fillMaxWidth().clickable { openPublisher(context, lib, url) }
                .padding(start = Margin, end = 10.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = ink.primary)
                Text(linkLabel(url), Modifier.weight(1f).padding(horizontal = 12.dp), style = type.titleSmall,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                Action(Icons.Rounded.Close, "Link entfernen") { lib.removeLink(url) }
            }
        }
        item { Section("Sendungen auf FAZ.NET") }
        items(shows) { show ->
            ShowRow(show, if (show.name in lib.following) "Abonniert" else "", Icons.AutoMirrored.Rounded.OpenInNew) {
                openPublisher(context, lib, show.page)
            }
        }
    }
}

@Composable
fun LibraryPage(lib: Library, nav: Pages, pad: PaddingValues) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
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
        item {
            TitleRow("Mediathek", nav)
            Row(Modifier.gutter().fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                FilledTonalButton(onClick = { nav.panel = Panel.Queue }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Warteschlange", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(onClick = selectFile, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Rounded.AudioFile, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Audio importieren", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(14.dp))
            Options(choices, mode) { mode = it }
        }
        when (mode) {
            3 -> {
                if (lib.marks.isEmpty()) item {
                    Note(Icons.Rounded.BookmarkBorder, "Noch keine Zeitmarken", "Tippe im Player auf „Zeitmarke“, um eine Stelle zu speichern.")
                }
                items(lib.marks) { mark -> MarkRow(lib, nav, mark) }
            }
            4 -> {
                if (lib.following.isEmpty()) item {
                    Note(Icons.Rounded.Podcasts, "Deine Abos", "Abonnierte Sendungen bestimmen die Auswahl unter „Heute“.",
                        "Sendungen entdecken") { nav.show = "*" }
                }
                items(stations.filter { it.name in lib.following }) { ShowRow(it, "Abonniert") { nav.show = it.name } }
            }
            else -> {
                if (episodes.isEmpty()) item {
                    when (mode) {
                        0 -> Note(Icons.Rounded.BookmarkBorder, "Deine Merkliste", "Tippe bei einer Folge auf das Lesezeichen, um sie später zu hören.",
                            "Folgen entdecken") { nav.goTo = 1 }
                        1 -> Note(Icons.Rounded.Download, "Noch keine Downloads", "Tippe auf den Titel einer Folge und wähle „Herunterladen“.")
                        2 -> Note(Icons.Rounded.History, "Dein Hörverlauf", "Hier findest du zuletzt gehörte Folgen.")
                        5 -> Note(Icons.Rounded.GraphicEq, "Eigene Aufnahmen transkribieren", "Importiere eine Audiodatei und erstelle auf dem Gerät ein deutsches KI-Transkript.",
                            "Audio auswählen", selectFile)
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
