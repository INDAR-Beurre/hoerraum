package de.hoerraum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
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
import androidx.compose.ui.unit.dp
import android.net.Uri
import de.hoerraum.ai.Transcription
import de.hoerraum.ui.*
import de.hoerraum.glass.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Panels(lib: Library, nav: Pages) {
    val context = LocalContext.current
    val episode = lib.find(nav.detail)
    val dismiss = { nav.panel = Panel.None }
    var last by remember { mutableStateOf(Panel.None) }
    if (nav.panel != Panel.None) SideEffect { last = nav.panel }
    val modal = if (nav.panel == Panel.None) last else nav.panel
    val title = when (modal) {
        Panel.Details -> "Folge"
        Panel.Transcript -> "Transkript"
        Panel.Notes -> "Shownotes"
        Panel.Timer -> "Schlaftimer"
        Panel.Speed -> "Wiedergabe"
        Panel.Settings -> "Einstellungen"
        Panel.Swipe -> "Wischgesten"
        Panel.Queue -> "Warteschlange"
        Panel.Licenses -> "Lizenzen"
        Panel.None -> ""
    }
    LiquidSheet(nav.panel != Panel.None, dismiss, title,
        expanded = modal == Panel.Notes || modal == Panel.Transcript || modal == Panel.Licenses || modal == Panel.Swipe) {
        androidx.compose.animation.Crossfade(modal, label = "Panel") { current ->
            when (current) {
                Panel.Details -> episode?.let { Details(lib, nav, it) }
                Panel.Notes -> episode?.let { ep ->
                    ShowNotes(lib, ep, if (ep.audio.isBlank()) null else { time -> nav.listen(lib, ep, time) })
                }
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
                Panel.Timer -> Sheet {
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
                Panel.Speed -> Sheet {
                    Text("Geschwindigkeit", Modifier.gutter(), style = type.titleMedium)
                    val speeds = listOf(.5f, .75f, 1f, 1.1f, 1.2f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
                    Options(speeds.map { rateLabel(it) }, speeds.indexOf(lib.speed).coerceAtLeast(0)) { lib.setRate(speeds[it]) }
                    ToggleRow("Voice Boost", lib.voiceBoost, lib::toggleVoiceBoost)
                    ToggleRow("Stille überspringen", lib.silence) { lib.toggleSilence() }
                }
                Panel.Settings -> Sheet {
                    Options(listOf("System", "Hell", "Dunkel"), lib.night, lib::appearance)
                    Text("Glasstärke", Modifier.gutter().padding(top = 14.dp), style = type.titleMedium)
                    GlassSlider(lib.opacity, lib::glass, "Glasstärke", Modifier.gutter(), range = .35f..1f)
                    ToggleRow("Voice Boost", lib.voiceBoost, lib::toggleVoiceBoost)
                    ToggleRow("Stille überspringen", lib.silence) { lib.toggleSilence() }
                    ToggleRow("Automatisch weiterspielen", lib.autoQueue) { lib.toggleAutoQueue() }
                    ToggleRow("„Alle herunterladen“ auf Heute anzeigen", lib.todayDownloads, lib::toggleTodayDownloads)
                    ToggleRow("Gehörte auf Heute ausblenden", lib.hideHeard) { lib.toggleHideHeard() }
                    ToggleRow("Nur die zwei neuesten Folgen offen lassen", lib.autoHeard) { lib.toggleAutoHeard() }
                    OptionRow(Icons.Rounded.Tune, "Wischgesten · rechts ${lib.swipeStart.label}, links ${lib.swipeEnd.label}") {
                        nav.panel = Panel.Swipe
                    }
                    OptionRow(Icons.Rounded.Refresh, if (lib.syncing) "Aktualisierung läuft …" else "Folgen aktualisieren") {
                        lib.refresh()
                        dismiss()
                    }
                    OptionRow(Icons.Rounded.Headphones, "FAZ+ öffnen") { nav.openFaz(FAZ_PODCASTS) }
                    HorizontalDivider(Modifier.gutter().padding(vertical = 12.dp))
                    TextButton(onClick = { nav.panel = Panel.Licenses }, Modifier.padding(start = 8.dp)) {
                        Text("Hörraum ${BuildConfig.VERSION_NAME} · Lizenzen")
                    }
                }
                Panel.Swipe -> SwipeSettings(lib)
                Panel.Licenses -> Sheet {
                    for (license in listOf("NOTICE.txt", "Material-Glass.txt", "PlusJakartaSans-OFL.txt")) {
                        val contents = remember(license) {
                            context.assets.open(license).bufferedReader().use { it.readText() }
                        }
                        Text(contents, Modifier.gutter().padding(bottom = 20.dp), style = type.bodySmall)
                    }
                }
                Panel.None -> Unit
            }
        }
    }
}

@Composable
private fun Sheet(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 26.dp)) {
        content()
    }
}

@Composable
private fun SwipeSettings(lib: Library) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 26.dp)) {
        ToggleRow("Wischgesten verwenden", lib.swipeEnabled) { lib.toggleSwipe() }
        SwipeChoices("Nach rechts", lib.swipeStart, lib::configureSwipeStart)
        SwipeChoices("Nach links", lib.swipeEnd, lib::configureSwipeEnd)
        Text("Die Aktion wird nach dem Wischen ausgeführt und die Folge federt an ihren Platz zurück. In den Folgendetails stehen dieselben Befehle auch als Schaltflächen bereit.",
            Modifier.gutter().padding(top = 10.dp), style = type.bodySmall, color = ink.onSurfaceVariant)
    }
}

@Composable
private fun SwipeChoices(title: String, selected: SwipeAction, choose: (SwipeAction) -> Unit) {
    Text(title, Modifier.gutter().padding(top = 18.dp, bottom = 4.dp), style = type.titleMedium)
    SwipeAction.entries.forEach { action ->
        Row(Modifier.fillMaxWidth().clickable { choose(action) }.gutter().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected == action, onClick = null)
            Text(action.label, Modifier.padding(start = 10.dp), style = type.titleSmall)
        }
    }
}

@Composable
private fun ToggleRow(text: String, checked: Boolean, change: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change() }.gutter().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = type.titleSmall)
        GlassSwitch(checked, { change() }, text)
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
    val isCurrent = lib.currentId == ep.id
    val playing = isCurrent && lib.playing
    val saved = ep.id in lib.saved
    val heard = lib.isHeard(ep.id)
    val queued = ep.id in lib.queue
    val downloaded = ep.id in lib.offline
    val progress = lib.downloadProgress[ep.id]
    var deleting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Artwork(ep.art, ep.show, 56, 8)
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
            SoftButton(onClick = { if (playing) lib.pause() else nav.listen(lib, ep) },
                modifier = Modifier.fillMaxWidth().gutter().heightIn(min = 50.dp)) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text(if (playing) "Pause" else if (lib.progress(ep.id) > 0) "Weiterhören" else "Abspielen")
            }
        }
        OptionRow(if (heard) Icons.Rounded.Replay10 else Icons.Rounded.CheckCircle,
            if (heard) "Als ungehört markieren" else "Als gehört markieren") {
            if (heard) lib.markUnheard(ep.id) else lib.markHeard(ep.id)
        }
        if (ep.showNotes.isNotBlank()) OptionRow(Icons.Rounded.Info, "Shownotes") { nav.panel = Panel.Notes }
        if (ep.local || ep.transcript.isNotEmpty()) OptionRow(Icons.Rounded.Subtitles,
            if (ep.local) "KI-Transkript" else "Transkript") { nav.panel = Panel.Transcript }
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
                progress != null -> "Download abbrechen · " + downloadLabel(progress)
                ep.id in lib.failedDownloads -> "Download erneut versuchen"
                else -> "Herunterladen"
            }) { if (downloaded) deleting = true else lib.download(ep) }
        }
        if (ep.local) {
            OptionRow(Icons.Rounded.DeleteOutline, "Aus Mediathek entfernen", ink.error) { deleting = true }
        } else if (ep.page.isNotEmpty()) {
            OptionRow(Icons.Rounded.Headphones, "Sendung auf FAZ.NET") { nav.openFaz(ep.page) }
        }
        val marks = lib.marks.filter { it.id == ep.id }
        if (marks.isNotEmpty()) {
            Section("Zeitmarken")
            marks.forEach { MarkRow(lib, nav, it) }
        }
    }
    if (deleting && !ep.local) RemoveDownloadDialog(lib, ep) { deleting = false }
    if (deleting && ep.local) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Aufnahme entfernen?") },
        text = { Text("Das Transkript wird gelöscht. Die Originaldatei bleibt erhalten.") },
        confirmButton = { TextButton(onClick = {
            deleting = false
            nav.panel = Panel.None; if (isCurrent) nav.player = false; lib.forget(ep)
        }) { Text("Entfernen", color = ink.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Abbrechen") } })
}

@Composable
private fun QueuePanel(lib: Library, nav: Pages) {
    val group = lib.byId(lib.queue)
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 28.dp)) {
        lib.current?.let { ep ->
            item { EpisodeRow(lib, nav, ep) }
        }
        if (group.isEmpty()) item {
            Note(Icons.AutoMirrored.Rounded.QueueMusic, "Keine weiteren Folgen")
        } else {
            item {
                SoftButton(onClick = { nav.listen(lib, group.first()) }, modifier = Modifier.fillMaxWidth().gutter().padding(vertical = 8.dp)) {
                    Icon(Icons.Rounded.SkipNext, null)
                    Text(if (lib.current == null) "Warteschlange starten" else "Nächste Folge")
                }
            }
            itemsIndexed(group, key = { _, e -> e.id }) { index, ep ->
                MovingRow {
                    EpisodeRow(lib, nav, ep) {
                        if (index > 0) Action(Icons.Rounded.KeyboardArrowUp, "Nach oben") { lib.moveUp(ep.id) }
                        Action(Icons.Rounded.Close, "Aus Warteschlange entfernen") { lib.removeQueue(ep.id) }
                    }
                }
            }
        }
    }
}
