package de.hoerraum

import de.hoerraum.ui.SwapText
import de.hoerraum.ui.Swap
import de.hoerraum.ui.Reveal
import androidx.compose.animation.core.tween
import androidx.compose.animation.SizeTransform
import de.hoerraum.ui.QuietIcon
import de.hoerraum.ui.QuietButton
import de.hoerraum.ui.GlassDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import de.hoerraum.motion.LocalReducedMotion
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun downloadLabel(progress: Int, wifiOnly: Boolean = false) = when (progress) {
    WAITING -> tr(if (wifiOnly) R.string.download_waiting_wifi else R.string.download_waiting)
    UNKNOWN_LENGTH -> tr(R.string.download_running)
    100 -> tr(R.string.download_checking)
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
        Transfer.Saved -> tr(R.string.download_saved)
        Transfer.Active -> tr(R.string.download_cancel_state, downloadLabel(progress ?: WAITING, lib.wifiOnlyDownloads))
        Transfer.Failed -> tr(R.string.download_retry)
        Transfer.Ready -> if (publicEdition) tr(R.string.download_public) else tr(R.string.download)
    }
    val glyph = if (quiet) 20.dp else 24.dp
    QuietIcon(modifier = if (quiet) Modifier.width(40.dp) else Modifier, onClick = {
        when {
            state == Transfer.Saved -> remove = true
            publicEdition && state != Transfer.Active -> confirm = true
            else -> lib.download(ep)
        }
    }) {
        Swap(state) { target ->
            when (target) {
                Transfer.Active -> Box(contentAlignment = Alignment.Center) {
                    val targetProgress = (progress ?: 0).coerceAtLeast(0) / 100f
                    val amount by animateFloatAsState(targetProgress, if (LocalReducedMotion.current) snap() else spring(), label = "Fortschritt")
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
        title = { Text(tr(R.string.download_public_title)) },
        text = { Text(tr(R.string.download_public_text)) },
        confirmButton = { QuietButton(onClick = { confirm = false; lib.downloadAll(listOf(ep)) }) { Text(tr(R.string.download)) } },
        dismissButton = { QuietButton(onClick = { confirm = false }) { Text(tr(R.string.cancel)) } })
    if (remove) RemoveDownloadDialog(lib, ep) { remove = false }
}

@Composable
internal fun RemoveDownloadDialog(lib: Library, ep: Episode, dismiss: () -> Unit) {
    GlassDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.download_remove_title)) },
        text = {
            val playing = lib.currentId == ep.id && lib.playing
            Text(tr(if (playing) R.string.download_remove_playing else R.string.download_remove_text))
        },
        confirmButton = { QuietButton(onClick = { dismiss(); lib.deleteDownload(ep) }) { Text(tr(R.string.remove), color = ink.error) } },
        dismissButton = { QuietButton(onClick = dismiss) { Text(tr(R.string.cancel)) } })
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
        if (today) Text(tr(R.string.new_episodes), Modifier.weight(1f), style = type.titleMedium,
            fontSize = 19.sp, letterSpacing = (-.4).sp)
        else Text(tr(R.string.offline_of, saved, available.size), Modifier.weight(1f), style = type.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = ink.onSurfaceVariant)
        val reduced = LocalReducedMotion.current
        AnimatedContent(if (pending.isNotEmpty()) Transfer.Ready else if (active.isNotEmpty()) Transfer.Active else Transfer.Saved,
            transitionSpec = {
                if (reduced) EnterTransition.None.togetherWith(ExitTransition.None).using(null)
                else (fadeIn(tween(170, 50)) + scaleIn(spring(.66f, 460f), .7f)).togetherWith(fadeOut(tween(100)) + scaleOut(tween(130), .8f))
                    .using(SizeTransform(clip = false) { _, _ -> spring(.9f, 500f) })
            }, contentAlignment = Alignment.CenterEnd, label = "Alle laden") { state ->
            when (state) {
                Transfer.Ready -> QuietButton(onClick = { confirm = pending }) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(tr(R.string.download_all))
                }
                Transfer.Active -> CancelBatch(lib, active)
                else -> Icon(Icons.Rounded.DownloadDone, tr(R.string.offline_all), Modifier.padding(vertical = 12.dp), ink.primary)
            }
        }
    }
    Reveal(pending.isNotEmpty() && active.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().gutter(), horizontalArrangement = Arrangement.End) { CancelBatch(lib, active) }
    }
    confirm?.let { batch ->
        GlassDialog(onDismissRequest = { confirm = null }, title = {
            Text(trCount(R.plurals.download_episodes_title, batch.size))
        }, text = {
            val prompt = when {
                today && lib.wifiOnlyDownloads -> R.string.download_today_wifi_text
                today -> R.string.download_today_text
                lib.wifiOnlyDownloads -> R.string.download_show_wifi_text
                else -> R.string.download_show_text
            }
            Text(tr(prompt))
        },
            confirmButton = { QuietButton(onClick = {
                confirm = null
                // New arrivals during confirmation were never part of the agreed batch.
                val confirmed = batch.mapTo(hashSetOf()) { it.id }
                lib.downloadAll(pending.filter { it.id in confirmed })
            }) { Text(tr(R.string.download)) } },
            dismissButton = { QuietButton(onClick = { confirm = null }) { Text(tr(R.string.cancel)) } })
    }
}

@Composable
private fun CancelBatch(lib: Library, ids: List<String>) {
    // While it fades away there is nothing left to count.
    val last = remember { intArrayOf(ids.size) }
    if (ids.isNotEmpty()) last[0] = ids.size
    QuietButton(onClick = { lib.cancelDownloads(ids) }) {
        SwapText(tr(R.string.cancel_count, last[0]), style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
    }
}
