package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.*
import android.net.Uri
import de.hoerraum.ai.Transcription

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Panels(lib: Library, nav: Pages) {
    val context = LocalContext.current
    val episode = lib.find(nav.detail)
    val dismiss = { nav.panel = Panel.None }
    val modal = nav.panel
    if (modal == Panel.None) return
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state,
        containerColor = ink.surface, contentColor = ink.onSurface, shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)) {
        key(modal) {
            when (modal) {
                Panel.Details -> episode?.let { Details(lib, nav, it) }
                Panel.Transcript -> episode?.let { ep ->
                    val seek: (Long) -> Unit = { time ->
                        if (lib.currentId == ep.id && lib.playing) lib.seek(time)
                        else lib.play(ep, time)
                    }
                    val time = if (lib.currentId == ep.id) lib.position else lib.progress(ep.id)
                    if (ep.local) Transcription(Uri.parse(ep.audio), ep.id, time, seek)
                    else PublisherTranscript(lib, ep, time, seek)
                }
                Panel.Queue -> QueuePanel(lib, nav)
                Panel.Timer -> Sheet("Schlaftimer") {
                    val deadline by SleepTimer.deadline.collectAsState()
                    listOf(10, 15, 30, 45, 60, -1, 0).forEach { minutes ->
                        val title = when (minutes) {
                            -1 -> "Am Ende der Folge"
                            0 -> "Timer ausschalten"
                            else -> "$minutes Minuten"
                        }
                        if (minutes != 0 || deadline != 0L) OptionRow(Icons.Rounded.Bedtime, title) {
                            PlaybackService.timer(minutes)
                            dismiss()
                        }
                    }
                }
                Panel.Speed -> Sheet("Wiedergabe") {
                    Text("Geschwindigkeit", Modifier.gutter(), style = type.titleMedium)
                    val speeds = listOf(.5f, .75f, 1f, 1.1f, 1.2f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
                    Options(speeds.map { rateLabel(it) }, speeds.indexOf(lib.speed).coerceAtLeast(0)) { lib.setRate(speeds[it]) }
                    ToggleRow("Stille überspringen", lib.silence) { lib.toggleSilence() }
                }
                Panel.Settings -> Sheet("Einstellungen") {
                    Text("Design", Modifier.gutter(), style = type.titleMedium)
                    Options(listOf("System", "Hell", "Dunkel"), lib.night, lib::appearance)
                    Text("Glasstärke", Modifier.gutter().padding(top = 14.dp), style = type.titleMedium)
                    Slider(lib.opacity, lib::glass, modifier = Modifier.gutter(), valueRange = .35f..1f)
                    ToggleRow("Stille überspringen", lib.silence) { lib.toggleSilence() }
                    OptionRow(Icons.Rounded.Refresh, if (lib.syncing) "Aktualisierung läuft …" else "Folgen aktualisieren") {
                        lib.refresh()
                        dismiss()
                    }
                    OptionRow(Icons.Rounded.Headphones, "FAZ+ im Browser öffnen") { openPublisher(context, lib, FAZ_PODCASTS) }
                    HorizontalDivider(Modifier.gutter().padding(vertical = 12.dp))
                    Text("Hörraum 1.0", Modifier.gutter(), style = type.titleMedium)
                    Text("Unabhängiger Podcast-Player. Die öffentlichen Feeds und Transkripte stammen von der Frankfurter Allgemeinen Zeitung und Podigee. Deine Hörpositionen und Merkliste bleiben auf diesem Gerät.",
                        Modifier.gutter().padding(top = 6.dp), style = type.bodyMedium, color = ink.onSurfaceVariant)
                    TextButton(onClick = { nav.panel = Panel.Licenses }, Modifier.padding(start = 8.dp)) {
                        Text("Open-Source-Lizenzen")
                    }
                }
                Panel.Licenses -> Sheet("Open-Source-Lizenzen") {
                    for (license in listOf("NOTICE.txt", "Material-Glass.txt", "PlusJakartaSans-OFL.txt")) {
                        val contents = remember(license) {
                            context.assets.open(license).bufferedReader().use { it.readText() }
                        }
                        Text(contents, Modifier.gutter().padding(bottom = 20.dp), style = type.bodySmall)
                    }
                }
                Panel.AddLink -> {
                    var value by rememberSaveable { mutableStateOf("") }
                    val safe = publisherLink(value)
                    Sheet("FAZ.NET-Link speichern") {
                        OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Podcast- oder Artikellink") },
                            modifier = Modifier.fillMaxWidth().gutter(), shape = RoundedCornerShape(18.dp),
                            isError = value.isNotBlank() && safe == null, maxLines = 4,
                            supportingText = { Text("Nur https://www.faz.net/podcasts/ oder /aktuell/. Zusätze nach dem ? werden entfernt.") })
                        Button(onClick = { if (safe != null) lib.saveLink(safe); dismiss() }, enabled = safe != null,
                            modifier = Modifier.fillMaxWidth().gutter().padding(top = 12.dp)) { Text("Speichern") }
                    }
                }
                Panel.None -> Unit
            }
        }
    }
}

@Composable
private fun Sheet(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 26.dp)) {
        Text(title, Modifier.gutter().padding(bottom = 18.dp), style = type.headlineSmall)
        content()
    }
}

@Composable
private fun ToggleRow(text: String, checked: Boolean, change: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change() }.gutter().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = type.titleSmall)
        Switch(checked = checked, onCheckedChange = { change() })
    }
}

@Composable
fun OptionRow(icon: ImageVector, text: String, color: Color = ink.onSurface, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).gutter().heightIn(min = 53.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Text(text, style = type.titleSmall, color = color)
    }
}

@Composable
private fun Details(lib: Library, nav: Pages, ep: Episode) {
    val context = LocalContext.current
    val isCurrent = lib.currentId == ep.id
    val playing = isCurrent && lib.playing
    val saved = ep.id in lib.saved
    val queued = ep.id in lib.queue
    val downloaded = ep.id in lib.offline
    val progress = lib.downloadProgress[ep.id]
    var deleting by remember { mutableStateOf(false) }
    var expand by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Artwork(ep.art, ep.show, 74)
            Column(Modifier.weight(1f)) {
                Text(ep.show, style = type.titleMedium)
                Text(fields(if (ep.preview) "Vorschau" else "", published(ep.date), lengthLabel(ep.duration)),
                    style = type.bodySmall, color = ink.onSurfaceVariant)
            }
            Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (saved) "Von Merkliste entfernen" else "Folge merken", ink.primary) { lib.save(ep) }
        }
        Text(ep.title, Modifier.gutter().padding(vertical = 16.dp), style = type.titleLarge)
        if (ep.audio.isNotBlank()) {
            Button(onClick = { if (playing) lib.pause() else nav.listen(lib, ep) },
                modifier = Modifier.fillMaxWidth().gutter().heightIn(min = 50.dp)) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text(if (playing) "Pause" else if (lib.progress(ep.id) > 0) "Weiterhören" else "Abspielen")
            }
        }
        if (ep.description.isNotBlank()) {
            Text(ep.description, Modifier.gutter().padding(top = 14.dp).clickable { expand = !expand },
                maxLines = if (expand) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, style = type.bodyMedium,
                color = ink.onSurfaceVariant)
            if (ep.description.length > 130) TextButton(onClick = { expand = !expand }, Modifier.padding(start = 8.dp)) {
                Text(if (expand) "Weniger" else "Mehr lesen")
            }
        }
        if (ep.local || ep.transcript.isNotEmpty()) OptionRow(Icons.Rounded.Subtitles,
            if (ep.local) "KI-Transkript" else "Transkript öffnen") { nav.panel = Panel.Transcript }
        if (!isCurrent && ep.audio.isNotEmpty()) {
            OptionRow(if (queued) Icons.Rounded.PlaylistRemove else Icons.AutoMirrored.Rounded.PlaylistAdd,
                if (queued) "Aus Warteschlange entfernen" else "Zur Warteschlange") { lib.enqueue(ep) }
        }
        if (!ep.local && ep.audio.isNotEmpty()) {
            OptionRow(when {
                downloaded -> Icons.Rounded.DeleteOutline
                progress != null -> Icons.Rounded.Cancel
                else -> Icons.Rounded.Download
            }, when {
                downloaded -> "Download entfernen"
                progress != null -> "Download abbrechen · $progress %"
                else -> "Herunterladen"
            }) { if (downloaded) deleting = true else lib.download(ep) }
        }
        if (ep.local) {
            OptionRow(Icons.Rounded.DeleteOutline, "Aus Mediathek entfernen", ink.error) { deleting = true }
        } else {
            OptionRow(Icons.AutoMirrored.Rounded.OpenInNew, "Sendung bei FAZ+ öffnen") { openPublisher(context, lib, ep.page) }
        }
        val marks = lib.marks.filter { it.id == ep.id }
        if (marks.isNotEmpty()) {
            Section("Zeitmarken")
            marks.forEach { MarkRow(lib, nav, it) }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(if (ep.local) "Aufnahme entfernen?" else "Download entfernen?") },
        text = { Text(if (ep.local) "Das Transkript wird gelöscht. Die Originaldatei bleibt erhalten."
            else "Danach brauchst du zum Hören wieder eine Internetverbindung.") },
        confirmButton = { TextButton(onClick = {
            deleting = false
            if (ep.local) { nav.panel = Panel.None; if (isCurrent) nav.player = false; lib.forget(ep) }
            else lib.deleteDownload(ep)
        }) { Text("Entfernen", color = ink.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Abbrechen") } })
}

@Composable
private fun QueuePanel(lib: Library, nav: Pages) {
    val group = lib.byId(lib.queue)
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { Text("Warteschlange", Modifier.gutter().padding(bottom = 14.dp), style = type.headlineSmall) }
        lib.current?.let { ep ->
            item { EpisodeRow(lib, nav, ep) }
        }
        if (group.isEmpty()) item {
            Note(Icons.AutoMirrored.Rounded.QueueMusic, "Keine weiteren Folgen", "Tippe auf einen Folgentitel und wähle „Zur Warteschlange“.")
        } else {
            item {
                Button(onClick = { nav.listen(lib, group.first()) }, modifier = Modifier.fillMaxWidth().gutter().padding(vertical = 8.dp)) {
                    Icon(Icons.Rounded.SkipNext, null)
                    Text(if (lib.current == null) "Warteschlange starten" else "Nächste Folge")
                }
            }
            itemsIndexed(group, key = { _, e -> e.id }) { index, ep ->
                EpisodeRow(lib, nav, ep) {
                    if (index > 0) Action(Icons.Rounded.KeyboardArrowUp, "Nach oben") { lib.moveUp(ep.id) }
                    Action(Icons.Rounded.Close, "Aus Warteschlange entfernen") { lib.removeQueue(ep.id) }
                }
            }
        }
    }
}
