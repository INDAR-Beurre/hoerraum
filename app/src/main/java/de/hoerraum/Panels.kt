package de.hoerraum

import de.hoerraum.glass.sheetEnd
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import de.hoerraum.motion.LocalReducedMotion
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
        Panel.Details -> tr(R.string.episode)
        Panel.Transcript -> tr(R.string.transcript)
        Panel.Notes -> tr(R.string.show_notes)
        Panel.Chapters -> tr(R.string.chapters)
        Panel.Timer -> tr(R.string.sleep_timer)
        Panel.Speed, Panel.ShowSpeed -> tr(R.string.speed)
        Panel.Settings -> tr(R.string.settings)
        Panel.Swipe -> tr(R.string.swipes)
        Panel.Queue -> tr(R.string.queue)
        Panel.Glass -> tr(R.string.glass)
        Panel.Licenses -> tr(R.string.licences)
        Panel.Speakers -> tr(R.string.play_on)
        Panel.None -> ""
    }
    LiquidSheet(nav.panel != Panel.None, dismiss, title,
        when (modal) {
            Panel.Notes, Panel.Transcript, Panel.Licenses, Panel.Settings -> SheetSize.Large
            Panel.Timer, Panel.Speed, Panel.ShowSpeed, Panel.Glass, Panel.Swipe, Panel.Details, Panel.Speakers -> SheetSize.Fit
            else -> SheetSize.Medium
        }, onBack = if (nav.parent == Panel.None) null else nav::up) {
        SheetPages(modal, nav.parent != Panel.None) { current ->
            // Settings are where they were left after a look at one of their pages.
            places.SaveableStateProvider("${nav.visit} $current") { when (current) {
                Panel.Details -> episode?.let { Details(lib, nav, it) }
                Panel.Notes -> episode?.let { ep ->
                    ShowNotes(lib, ep, if (ep.audio.isBlank()) null else { time -> nav.listen(lib, ep, time) })
                }
                Panel.Chapters -> episode?.let { ep ->
                    val total = episodeDuration(lib, ep)
                    val chapters = remember(ep.id, ep.showNotes, total) { parseChapters(ep.showNotes, total) }
                    val seek: (Long) -> Unit = { time ->
                        if (lib.currentId == ep.id && lib.playing) lib.seek(time)
                        else nav.listen(lib, ep, time)
                    }
                    val time = { if (lib.currentId == ep.id) lib.position else lib.progress(ep.id) }
                    ChaptersPanel(chapters, time, seek)
                }
                Panel.Transcript -> episode?.let { ep ->
                    val seek: (Long) -> Unit = { time ->
                        if (lib.currentId == ep.id && lib.playing) lib.seek(time)
                        else lib.play(ep, time)
                    }
                    // Read by the reader itself, so the clock does not build the whole sheet anew.
                    val time = { if (lib.currentId == ep.id) lib.position else lib.progress(ep.id) }
                    if (ep.local) Transcription(Uri.parse(ep.audio), ep.id, time, seek)
                    else PublisherTranscript(lib, ep, time, seek)
                }
                Panel.Queue -> QueuePanel(lib, nav)
                Panel.Timer -> TimerPanel(lib, dismiss)
                Panel.Speed -> SpeedPanel(lib, allowShowOverride = nav.parent != Panel.Settings)
                Panel.ShowSpeed -> if (nav.speedShow.isNotBlank()) ShowSpeedPanel(lib, nav.speedShow)
                Panel.Settings -> SettingsPanel(lib, nav, dismiss)
                Panel.Glass -> GlassPanel(lib)
                Panel.Swipe -> SwipeSettings(lib)
                Panel.Speakers -> SpeakerPanel()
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
        Group("") { SwitchRow(tr(R.string.swipes), lib.swipeEnabled, lib::toggleSwipe) }
        Reveal(lib.swipeEnabled) {
            Column {
                SwipeChoices(tr(R.string.swipe_right), lib.swipeStart, lib::configureSwipeStart)
                SwipeChoices(tr(R.string.swipe_left), lib.swipeEnd, lib::configureSwipeEnd)
            }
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
                    Text(tr(action.label), Modifier.weight(1f), style = type.titleSmall)
                    Icon(Icons.Rounded.Check, null, Modifier.size(20.dp).pop(selected == action), tint = ink.primary)
                }
            }
        }
    }
}

@Composable
fun OptionRow(icon: ImageVector, text: String, color: Color = ink.onSurface, action: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().clickable(source, null, role = Role.Button, onClick = Haptics.with(action = action)).gives(source, .975f)
        .gutter().heightIn(min = 53.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        SwapIcon(icon, null, tint = color)
        SwapText(text, style = type.titleSmall, color = color)
    }
}

internal fun episodeDuration(lib: Library, ep: Episode): Long =
    if (lib.currentId == ep.id && lib.duration > 0) lib.duration else ep.duration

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
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).sheetEnd(18.dp)) {
        Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Artwork(ep.artwork(lib), ep.show, 56, 8)
            Column(Modifier.weight(1f)) {
                Text(ep.origin, style = type.titleMedium)
                Text(fields(if (ep.preview) tr(R.string.preview) else "", published(ep.date), lengthLabel(ep.duration)),
                    style = type.bodySmall, color = ink.onSurfaceVariant)
            }
            Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (saved) tr(R.string.unsave_episode) else tr(R.string.save_episode), ink.primary) { lib.save(ep) }
        }
        Text(ep.title, Modifier.gutter().padding(vertical = 16.dp), style = type.titleLarge.dividing(ep.title, 22))
        if (ep.audio.isNotBlank()) {
            SoftButton(onClick = { if (playing) lib.pause() else nav.listen(lib, ep) },
                modifier = Modifier.fillMaxWidth().gutter().heightIn(min = 50.dp)) {
                PlayPause(playing, null)
                Spacer(Modifier.width(6.dp))
                SwapText(if (playing) tr(R.string.pause_short) else if (lib.progress(ep.id) > 0) tr(R.string.resume) else tr(R.string.play))
            }
        }
        OptionRow(if (heard) Icons.Rounded.Replay10 else Icons.Rounded.CheckCircle,
            if (heard) tr(R.string.mark_unheard) else tr(R.string.mark_heard)) {
            if (heard) lib.markUnheard(ep.id) else lib.markHeard(ep.id)
        }
        val total = episodeDuration(lib, ep)
        val chapters = remember(ep.id, ep.showNotes, total) { parseChapters(ep.showNotes, total) }
        if (chapters.isNotEmpty() && ep.audio.isNotBlank()) OptionRow(Icons.Rounded.Menu, tr(R.string.chapters)) { nav.deeper(Panel.Chapters) }
        if (ep.showNotes.isNotBlank()) OptionRow(Icons.Rounded.Info, tr(R.string.show_notes)) { nav.deeper(Panel.Notes) }
        if (ep.local || ep.transcript.isNotEmpty()) OptionRow(Icons.Rounded.Subtitles,
            if (ep.local) tr(R.string.transcript_ai) else tr(R.string.transcript)) { nav.deeper(Panel.Transcript) }
        if (ep.audio.isNotEmpty()) {
            val canNext = lib.canPlayNext(ep)
            Reveal(!isCurrent && canNext) {
                OptionRow(Icons.AutoMirrored.Rounded.PlaylistPlay, tr(R.string.play_next)) { lib.playNext(ep) }
            }
            Reveal(!isCurrent) {
                OptionRow(if (queued) Icons.Rounded.PlaylistRemove else Icons.AutoMirrored.Rounded.PlaylistAdd,
                    if (queued) tr(R.string.queue_remove) else tr(R.string.queue_add)) { lib.enqueue(ep) }
            }
        }
        if (!ep.local && ep.audio.isNotEmpty()) {
            OptionRow(when {
                downloaded -> Icons.Rounded.DeleteOutline
                progress != null -> Icons.Rounded.Cancel
                else -> Icons.Rounded.Download
            }, when {
                downloaded -> tr(R.string.download_remove)
                progress != null -> tr(R.string.download_cancel)
                ep.id in lib.failedDownloads -> tr(R.string.download_retry)
                else -> tr(R.string.download)
            }) { if (downloaded) deleting = true else lib.download(ep) }
            // The figures change all the time. On a line of their own they do not move the words above.
            val last = remember { intArrayOf(WAITING) }
            if (progress != null) last[0] = progress
            Reveal(progress != null && !downloaded) {
                val shown = progress ?: last[0]
                val targetProgress = shown.coerceIn(0, 100) / 100f
                val part = animateFloatAsState(targetProgress, if (LocalReducedMotion.current) snap() else spring(1f, 120f), label = "Fortschritt")
                Row(Modifier.fillMaxWidth().padding(start = Margin + 38.dp, end = Margin, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (shown == UNKNOWN_LENGTH) LinearProgressIndicator(Modifier.weight(1f).height(4.dp))
                    else LinearProgressIndicator({ part.value }, Modifier.weight(1f).height(4.dp), gapSize = 0.dp, drawStopIndicator = {})
                    Text(downloadLabel(shown, lib.wifiOnlyDownloads), style = type.labelMedium.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant)
                }
            }
        }
        if (ep.local) {
            OptionRow(Icons.Rounded.DeleteOutline, tr(R.string.library_remove), ink.error) { deleting = true }
        } else if (ep.page.isNotEmpty()) {
            // Only the public page. A feed or audio address can carry a personal token.
            val link = publisherLink(ep.page)
            if (link != null) OptionRow(Icons.Rounded.Share, tr(R.string.share)) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, ep.title).putExtra(Intent.EXTRA_TEXT, ep.title + "\n" + link)
                context.startActivity(Intent.createChooser(send, null))
            }
            OptionRow(Icons.Rounded.Headphones, tr(R.string.faz_show_page)) { nav.openFaz(ep.page) }
        }
        val marks = remember(lib.marks, ep.id) { lib.marks.filter { it.id == ep.id } }
        Reveal(marks.isNotEmpty()) { Section(tr(R.string.marks)) }
        marks.forEach { mark -> key(mark) { Parting({ lib.removeMark(mark) }) { leave -> MarkRow(lib, nav, mark, leave) } } }
    }
    if (deleting && !ep.local) RemoveDownloadDialog(lib, ep) { deleting = false }
    if (deleting && ep.local) GlassDialog(
        onDismissRequest = { deleting = false },
        title = { Text(tr(R.string.recording_remove_title)) },
        text = { Text(tr(R.string.recording_remove_text)) },
        confirmButton = { QuietButton(onClick = {
            deleting = false
            nav.panel = Panel.None; if (isCurrent) nav.player = false; lib.forget(ep)
        }) { Text(tr(R.string.remove), color = ink.error) } },
        dismissButton = { QuietButton(onClick = { deleting = false }) { Text(tr(R.string.cancel)) } })
}
