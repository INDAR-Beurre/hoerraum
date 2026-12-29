package de.hoerraum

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

internal fun downloadLabel(progress: Int) = when (progress) {
    WAITING -> "Wartet auf Download"
    UNKNOWN_LENGTH -> "Wird geladen"
    100 -> "Wird geprüft"
    else -> "$progress %"
}

private enum class Transfer { Ready, Active, Saved, Failed }

@Composable
internal fun DownloadButton(lib: Library, ep: Episode, publicEdition: Boolean = false) {
    if (!ep.downloadable) return
    val progress = lib.downloadProgress[ep.id]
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
    IconButton(onClick = {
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
                Transfer.Saved -> Icon(Icons.Rounded.DownloadDone, label, tint = ink.primary)
                Transfer.Failed -> Icon(Icons.Rounded.Refresh, label, tint = ink.error)
                Transfer.Ready -> Icon(Icons.Rounded.Download, label, tint = ink.onSurfaceVariant)
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Öffentliche Fassung laden?") },
        text = { Text("Die RSS-Folge kann von der FAZ+-Fassung abweichen.") },
        confirmButton = { TextButton(onClick = { confirm = false; lib.downloadAll(listOf(ep)) }) { Text("Laden") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } })
    if (remove) RemoveDownloadDialog(lib, ep) { remove = false }
}

@Composable
internal fun RemoveDownloadDialog(lib: Library, ep: Episode, dismiss: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text("Download entfernen?") },
        text = { Text("Danach brauchst du zum Hören wieder eine Internetverbindung.") },
        confirmButton = { TextButton(onClick = { dismiss(); lib.deleteDownload(ep) }) { Text("Entfernen", color = ink.error) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Abbrechen") } })
}

@Composable
internal fun ShowDownloads(lib: Library, episodes: List<Episode>) {
    val available = remember(episodes) { episodes.filter { it.downloadable } }
    if (available.isEmpty()) return
    val pending = pendingEpisodes(available, lib.offline, lib.downloadProgress.keys)
    val active = available.filter { it.id in lib.downloadProgress }
    val saved = available.count { it.id in lib.offline }
    var confirm by remember { mutableStateOf<List<Episode>?>(null) }
    Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically) {
        Text("$saved von ${available.size} offline", Modifier.weight(1f), style = type.bodySmall,
            color = ink.onSurfaceVariant)
        if (active.isNotEmpty()) TextButton(onClick = { lib.cancelDownloads(active.map { it.id }) }) {
            Text("Abbrechen (${active.size})")
        } else if (pending.isNotEmpty()) TextButton(onClick = { confirm = pending }) {
            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text("Alle herunterladen")
        } else Icon(Icons.Rounded.DownloadDone, "Alle offline", Modifier.padding(vertical = 12.dp), ink.primary)
    }
    confirm?.let { batch ->
        AlertDialog(onDismissRequest = { confirm = null }, title = {
            Text(if (batch.size == 1) "Eine Folge laden?" else "${batch.size} Folgen laden?")
        }, text = { Text("Hörraum lädt die hier gelisteten RSS-Folgen auch über mobile Daten. Das kann viel Speicher belegen.") },
            confirmButton = { TextButton(onClick = { confirm = null; lib.downloadAll(batch) }) { Text("Herunterladen") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Abbrechen") } })
    }
}
