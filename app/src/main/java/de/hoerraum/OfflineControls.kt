package de.hoerraum

import de.hoerraum.ui.QuietIcon
import de.hoerraum.ui.QuietButton
import de.hoerraum.ui.GlassDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun downloadLabel(progress: Int) = when (progress) {
    WAITING -> "Wartet auf Download"
    UNKNOWN_LENGTH -> "Wird geladen"
    100 -> "Wird geprüft"
    else -> "$progress %"
}

private enum class Transfer { Ready, Active, Saved, Failed }

@Composable
internal fun DownloadButton(lib: Library, ep: Episode, publicEdition: Boolean = false, quiet: Boolean = false) {
    if (!ep.downloadable) return
    val progress by remember(lib, ep.id) { derivedStateOf { lib.downloadProgress[ep.id] } }
    val state = when {
        ep.id in lib.offline -> Transfer.Saved
        progress != null -> Transfer.Active
        ep.id in lib.failedDownloads -> Transfer.Failed
        else -> Transfer.Ready
    }
    var remove by remember(ep.id) { mutableStateOf(false) }
    var confirm by remember(ep.id) { mutableStateOf(false) }
    val label = when (state) {
        Transfer.Saved -> "Offline verfügbar, Download entfernen"
        Transfer.Active -> "Download abbrechen · " + downloadLabel(progress ?: WAITING)
        Transfer.Failed -> "Download erneut versuchen"
        Transfer.Ready -> if (publicEdition) "Öffentliche Fassung herunterladen" else "Herunterladen"
    }
    val glyph = if (quiet) 20.dp else 24.dp
    QuietIcon(modifier = if (quiet) Modifier.width(40.dp) else Modifier, onClick = {
        when {
            state == Transfer.Saved -> remove = true
            publicEdition && state != Transfer.Active -> confirm = true
            else -> lib.download(ep)
        }
    }) {
        AnimatedContent(state, transitionSpec = {
            (fadeIn() + scaleIn(spring(.64f, 480f), .56f)) togetherWith (fadeOut() + scaleOut(targetScale = .72f))
        }, label = "Download") { target ->
            when (target) {
                Transfer.Active -> Box(contentAlignment = Alignment.Center) {
                    val amount by animateFloatAsState((progress ?: 0).coerceAtLeast(0) / 100f, label = "Fortschritt")
                    if (progress == UNKNOWN_LENGTH) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp)
                    else CircularProgressIndicator(progress = { amount }, modifier = Modifier.size(26.dp),
                        trackColor = ink.surfaceVariant, strokeWidth = 2.dp)
                    Icon(Icons.Rounded.Close, label, Modifier.size(16.dp), ink.primary)
                }
                Transfer.Saved -> Icon(Icons.Rounded.DownloadDone, label, Modifier.size(glyph), tint = ink.primary)
                Transfer.Failed -> Icon(Icons.Rounded.Refresh, label, Modifier.size(glyph), tint = ink.error)
                Transfer.Ready -> Icon(Icons.Rounded.Download, label, Modifier.size(glyph), tint = ink.onSurfaceVariant)
            }
        }
    }
    if (confirm) GlassDialog(onDismissRequest = { confirm = false },
        title = { Text("Öffentliche Fassung laden?") },
        text = { Text("Die RSS-Folge kann von der FAZ+-Fassung abweichen.") },
        confirmButton = { QuietButton(onClick = { confirm = false; lib.downloadAll(listOf(ep)) }) { Text("Laden") } },
        dismissButton = { QuietButton(onClick = { confirm = false }) { Text("Abbrechen") } })
    if (remove) RemoveDownloadDialog(lib, ep) { remove = false }
}

@Composable
internal fun RemoveDownloadDialog(lib: Library, ep: Episode, dismiss: () -> Unit) {
    GlassDialog(onDismissRequest = dismiss, title = { Text("Download entfernen?") },
        text = {
            val pause = if (lib.currentId == ep.id && lib.playing) "Die Wiedergabe pausiert. " else ""
            Text(pause + "Audio und gespeicherte Untertitel werden gelöscht. Dein Hörstand bleibt erhalten.")
        },
        confirmButton = { QuietButton(onClick = { dismiss(); lib.deleteDownload(ep) }) { Text("Entfernen", color = ink.error) } },
        dismissButton = { QuietButton(onClick = dismiss) { Text("Abbrechen") } })
}

@Composable
internal fun ShowDownloads(lib: Library, episodes: List<Episode>, today: Boolean = false) {
    val available = remember(episodes) { episodes.filter { it.downloadable }.distinctBy { it.id } }
    if (available.isEmpty()) return
    // Equal sets are one value, so progress inside a download does not reach this row.
    val activeIds by remember(lib) { derivedStateOf { lib.downloadProgress.keys.toSet() } }
    val pending = remember(available, lib.offline, activeIds) { pendingEpisodes(available, lib.offline, activeIds) }
    val active = remember(available, activeIds, lib.offline) { available.map { it.id }.filter { it in activeIds && it !in lib.offline } }
    val saved = available.size - pending.size - active.size
    var confirm by remember { mutableStateOf<List<Episode>?>(null) }
    val padding = if (today) Modifier.padding(start = Margin, end = 8.dp, top = 10.dp) else Modifier.gutter()
    Row(Modifier.fillMaxWidth().then(padding).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        if (today) Text("Neue Folgen", Modifier.weight(1f), style = type.titleMedium,
            fontSize = 19.sp, letterSpacing = (-.4).sp)
        else Text("$saved von ${available.size} offline", Modifier.weight(1f), style = type.bodySmall,
            color = ink.onSurfaceVariant)
        if (pending.isNotEmpty()) QuietButton(onClick = { confirm = pending }) {
            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text("Alle herunterladen")
        } else if (active.isNotEmpty()) CancelBatch(lib, active)
        else Icon(Icons.Rounded.DownloadDone, "Alle offline", Modifier.padding(vertical = 12.dp), ink.primary)
    }
    if (pending.isNotEmpty() && active.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().gutter(), horizontalArrangement = Arrangement.End) { CancelBatch(lib, active) }
    }
    confirm?.let { batch ->
        val scope = if (today) "die angezeigten Folgen auf „Heute“" else "die hier gelisteten RSS-Folgen"
        GlassDialog(onDismissRequest = { confirm = null }, title = {
            Text(if (batch.size == 1) "Eine Folge laden?" else "${batch.size} Folgen laden?")
        }, text = { Text("Hörraum lädt $scope auch über mobile Daten. Das kann viel Speicher belegen.") },
            confirmButton = { QuietButton(onClick = {
                confirm = null
                // New arrivals during confirmation were never part of the agreed batch.
                val confirmed = batch.mapTo(hashSetOf()) { it.id }
                lib.downloadAll(pending.filter { it.id in confirmed })
            }) { Text("Herunterladen") } },
            dismissButton = { QuietButton(onClick = { confirm = null }) { Text("Abbrechen") } })
    }
}

@Composable
private fun CancelBatch(lib: Library, ids: List<String>) {
    QuietButton(onClick = { lib.cancelDownloads(ids) }) { Text("Abbrechen (${ids.size})") }
}
