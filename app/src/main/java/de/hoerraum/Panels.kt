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
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import android.content.Intent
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
    val places = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var last by remember { mutableStateOf(Panel.None) }
    if (nav.panel != Panel.None) SideEffect { last = nav.panel }
    val modal = if (nav.panel == Panel.None) last else nav.panel
    val title = when (modal) {
        Panel.Details -> "Folge"
        Panel.Transcript -> "Transkript"
        Panel.Notes -> "Shownotes"
        Panel.Timer -> "Schlaftimer"
        Panel.Speed -> "Geschwindigkeit"
        Panel.Settings -> "Einstellungen"
        Panel.Swipe -> "Wischgesten"
        Panel.Queue -> "Warteschlange"
        Panel.Glass -> "Glas"
        Panel.Licenses -> "Lizenzen"
        Panel.None -> ""
    }
    LiquidSheet(nav.panel != Panel.None, dismiss, title,
        when (modal) {
            Panel.Notes, Panel.Transcript, Panel.Licenses, Panel.Settings -> SheetSize.Large
            Panel.Timer, Panel.Speed, Panel.Glass, Panel.Swipe, Panel.Details -> SheetSize.Fit
            else -> SheetSize.Medium
        }, onBack = if (nav.parent == Panel.None) null else nav::up) {
        androidx.compose.animation.Crossfade(modal, animationSpec = androidx.compose.animation.core.tween(180), label = "Panel") { current ->
            // Settings are where they were left after a look at one of their pages.
            places.SaveableStateProvider("${nav.visit} $current") { when (current) {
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
                Panel.Timer -> TimerPanel(dismiss)
                Panel.Speed -> SpeedPanel(lib)
                Panel.Settings -> SettingsPanel(lib, nav, dismiss)
                Panel.Glass -> GlassPanel(lib)
                Panel.Swipe -> SwipeSettings(lib)
                Panel.Licenses -> PanelColumn {
                    for (license in listOf("NOTICE.txt", "Material-Glass.txt", "MaterialGlass-MIT.txt", "PlusJakartaSans-OFL.txt")) {
                        val contents = remember(license) {
                            context.assets.open(license).bufferedReader().use { it.readText() }
                        }
                        Text(contents, Modifier.gutter().padding(bottom = 20.dp), style = type.bodySmall)
                    }
                }
                Panel.None -> Unit
            } }
        }
    }
}

@Composable
private fun SwipeSettings(lib: Library) {
    PanelColumn {
        Group("") { SwitchRow("Wischgesten", lib.swipeEnabled, lib::toggleSwipe) }
        if (lib.swipeEnabled) {
            SwipeChoices("Nach rechts", lib.swipeStart, lib::configureSwipeStart)
            SwipeChoices("Nach links", lib.swipeEnd, lib::configureSwipeEnd)
        }
    }
}

@Composable
private fun SwipeChoices(title: String, selected: SwipeAction, choose: (SwipeAction) -> Unit) {
    Group(title) {
        Card {
            SwipeAction.entries.forEach { action ->
                Row(Modifier.fillMaxWidth().selectable(selected == action, role = Role.RadioButton) { Haptics.play(Buzz.Tap); choose(action) }
                    .padding(horizontal = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(action.label, Modifier.weight(1f), style = type.titleSmall)
                    if (selected == action) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = ink.primary)
                }
            }
        }
    }
}

@Composable
fun OptionRow(icon: ImageVector, text: String, color: Color = ink.onSurface, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = Haptics.with(action = action)).gutter().heightIn(min = 53.dp),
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
    val context = LocalContext.current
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
        if (ep.showNotes.isNotBlank()) OptionRow(Icons.Rounded.Info, "Shownotes") { nav.deeper(Panel.Notes) }
        if (ep.local || ep.transcript.isNotEmpty()) OptionRow(Icons.Rounded.Subtitles,
            if (ep.local) "KI-Transkript" else "Transkript") { nav.deeper(Panel.Transcript) }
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
            // Only the public page. A feed or audio address can carry a personal token.
            val link = publisherLink(ep.page)
            if (link != null) OptionRow(Icons.Rounded.Share, "Teilen") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, ep.title).putExtra(Intent.EXTRA_TEXT, ep.title + "\n" + link)
                context.startActivity(Intent.createChooser(send, null))
            }
            OptionRow(Icons.Rounded.Headphones, "Sendung auf FAZ.NET") { nav.openFaz(ep.page) }
        }
        val marks = lib.marks.filter { it.id == ep.id }
        if (marks.isNotEmpty()) {
            Section("Zeitmarken")
            marks.forEach { MarkRow(lib, nav, it) }
        }
    }
    if (deleting && !ep.local) RemoveDownloadDialog(lib, ep) { deleting = false }
    if (deleting && ep.local) GlassDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Aufnahme entfernen?") },
        text = { Text("Das Transkript wird gelöscht. Die Originaldatei bleibt erhalten.") },
        confirmButton = { QuietButton(onClick = {
            deleting = false
            nav.panel = Panel.None; if (isCurrent) nav.player = false; lib.forget(ep)
        }) { Text("Entfernen", color = ink.error) } },
        dismissButton = { QuietButton(onClick = { deleting = false }) { Text("Abbrechen") } })
}
