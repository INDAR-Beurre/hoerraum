package de.hoerraum.ai

import de.hoerraum.tr
import de.hoerraum.R
import de.hoerraum.glass.sheetEnd
import de.hoerraum.ui.SwapText
import de.hoerraum.ui.SoftButton
import de.hoerraum.ui.Rolling
import de.hoerraum.ui.Reveal
import de.hoerraum.glass.LiquidSearchField
import de.hoerraum.readTo
import de.hoerraum.CueRow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.ui.QuietIcon
import de.hoerraum.ui.QuietButton
import de.hoerraum.ui.GlassDialog
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sheet body for an explicitly imported local recording. No URL or microphone input. */
@Composable
fun Transcription(audio: Uri, id: String, positionMs: () -> Long, seek: (Long) -> Unit) {
    key(id) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val state by SpeechJob.state.collectAsState()
        val active = state?.takeIf { it.id == id }
        val busy = active != null && !active.error
        var installed by remember { mutableStateOf(false) }
        var entries by remember { mutableStateOf<List<Cue>?>(null) }
        var confirmDelete by remember { mutableStateOf(false) }
        LaunchedEffect(busy) {
            if (!busy) {
                installed = withContext(Dispatchers.IO) { GermanModel.installed(context.noBackupFilesDir) }
                entries = readTranscript(context, id)
            }
        }
        val cues = entries.orEmpty()
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).sheetEnd(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(R.string.transcript_ai), style = MaterialTheme.typography.titleLarge)
                    Text(
                        tr(R.string.speech_on_device),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (cues.isNotEmpty()) {
                    Export(cues)
                    QuietIcon(onClick = { confirmDelete = true }) {
                        Icon(Icons.Rounded.DeleteOutline, tr(R.string.transcript_delete))
                    }
                }
            }
            val stage = when {
                busy -> Stage.Busy
                entries == null -> Stage.Reading
                cues.isNotEmpty() -> Stage.Text
                state?.error == false -> Stage.Elsewhere
                else -> Stage.Offer
            }
            // What was being said last is still there while it fades.
            val job = remember { arrayOf<Pair<String, Int?>>("" to null) }
            if (busy) job[0] = active.message to active.percent
            val reduced = LocalReducedMotion.current
            AnimatedContent(stage, Modifier.fillMaxWidth(), transitionSpec = {
                if (reduced) EnterTransition.None.togetherWith(ExitTransition.None).using(null)
                else (fadeIn(tween(220, 60)) + slideInVertically(spring(1f, 380f)) { it / 20 }).togetherWith(fadeOut(tween(110)))
                    .using(SizeTransform(clip = false) { _, _ -> spring(1f, 420f) })
            }, label = "KI-Transkript") { now ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (now) {
                        Stage.Busy -> {
                            val (message, percent) = job[0]
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SwapText(message, Modifier.weight(1f), maxLines = 2)
                                if (percent != null) Rolling("$percent %", percent.toFloat(), MaterialTheme.typography.titleSmall)
                            }
                            val done = animateFloatAsState((percent ?: 0) / 100f, if (reduced) snap() else spring(1f, 90f), label = "Fortschritt")
                            if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else LinearProgressIndicator(progress = { done.value }, modifier = Modifier.fillMaxWidth())
                            Text(
                                tr(R.string.speech_leave_open),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            QuietButton(onClick = { SpeechJob.cancel(id) }) { Text(tr(R.string.cancel)) }
                        }
                        Stage.Reading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        Stage.Text -> TranscriptList(cues, positionMs, seek)
                        Stage.Elsewhere -> Text(tr(R.string.speech_busy))
                        Stage.Offer -> {
                            if (active?.error == true) Text(active.message, color = MaterialTheme.colorScheme.error)
                            if (!installed) Text(tr(R.string.speech_model_note))
                            Text(
                                tr(R.string.speech_privacy),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SoftButton(onClick = { SpeechJob.start(context, audio, id) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.GraphicEq, null, Modifier.size(20.dp))
                                Text(
                                    if (installed) tr(R.string.speech_create) else tr(R.string.speech_load_create),
                                    Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (confirmDelete) GlassDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr(R.string.transcript_delete_title)) },
            text = { Text(tr(R.string.transcript_delete_text)) },
            confirmButton = {
                QuietButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        runCatching { deleteTranscript(context, id) }
                            .onSuccess { entries = emptyList() }
                            .onFailure { Toast.makeText(context, tr(R.string.delete_failed), Toast.LENGTH_SHORT).show() }
                    }
                }) { Text(tr(R.string.delete)) }
            },
            dismissButton = { QuietButton(onClick = { confirmDelete = false }) { Text(tr(R.string.cancel)) } },
        )
    }
}

private enum class Stage { Busy, Reading, Text, Elsewhere, Offer }

@Composable
private fun TranscriptList(cues: List<Cue>, position: () -> Long, seek: (Long) -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val now by rememberUpdatedState(position)
    fun place() = cues.binarySearchBy(now()) { it.startMs }.let { if (it >= 0) it else (-it - 2).coerceAtLeast(0) }
    val results = remember(cues, query) {
        cues.withIndex().filter { query.isBlank() || it.value.text.contains(query.trim(), ignoreCase = true) }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = place())
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        LiquidSearchField(query, { query = it }, Modifier.weight(1f), tr(R.string.search_text))
        QuietIcon(onClick = {
            query = ""
            focus.clearFocus()
            scope.launch { withFrameNanos { }; list.readTo(place(), reduced) }
        }) { Icon(Icons.Rounded.MyLocation, tr(R.string.to_position)) }
    }
    Reveal(results.isEmpty()) { Text(tr(R.string.no_matches)) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp), state = list) {
        items(results, key = { it.index }) { (_, cue) ->
            val active by remember(cue) { derivedStateOf { now() in cue.startMs..cue.endMs } }
            val itemMotion = if (reduced) Modifier else Modifier.animateItem(fadeInSpec = tween(140), placementSpec = null,
                fadeOutSpec = tween(100))
            CueRow(timestamp(cue.startMs), cue.text, active, itemMotion) { focus.clearFocus(); seek(cue.startMs) }
        }
    }
}

@Composable
private fun Export(cues: List<Cue>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val destination = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/vtt"),
    ) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = requireNotNull(context.contentResolver.openOutputStream(uri))
                    stream.bufferedWriter().use { writer ->
                        writer.appendLine("WEBVTT").appendLine()
                        cues.forEach {
                            writer.appendLine("${timestamp(it.startMs, true)} --> ${timestamp(it.endMs, true)}")
                                .appendLine(it.text).appendLine()
                        }
                    }
                }.isSuccess
            }
            Toast.makeText(
                context,
                if (saved) tr(R.string.transcript_saved) else tr(R.string.save_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    QuietIcon(onClick = { destination.launch("hoerraum.vtt") }) {
        Icon(Icons.Rounded.Download, tr(R.string.transcript_export))
    }
}

internal fun timestamp(ms: Long, vtt: Boolean = false): String {
    val safe = ms.coerceAtLeast(0L)
    val hours = safe / 3_600_000L
    val minutes = ((safe / 60_000L) % 60L).toInt()
    val seconds = ((safe / 1_000L) % 60L).toInt()
    val millis = (safe % 1_000L).toInt()
    if (!vtt && hours == 0L) {
        return String(charArrayOf(
            ('0'.code + minutes / 10).toChar(),
            ('0'.code + minutes % 10).toChar(),
            ':',
            ('0'.code + seconds / 10).toChar(),
            ('0'.code + seconds % 10).toChar(),
        ))
    }
    if (vtt && hours < 100L) {
        val h = hours.toInt()
        return String(charArrayOf(
            ('0'.code + h / 10).toChar(),
            ('0'.code + h % 10).toChar(),
            ':',
            ('0'.code + minutes / 10).toChar(),
            ('0'.code + minutes % 10).toChar(),
            ':',
            ('0'.code + seconds / 10).toChar(),
            ('0'.code + seconds % 10).toChar(),
            '.',
            ('0'.code + millis / 100).toChar(),
            ('0'.code + (millis / 10) % 10).toChar(),
            ('0'.code + millis % 10).toChar(),
        ))
    }
    val sb = StringBuilder(if (vtt) 13 else 9)
    if (hours < 10L) sb.append('0')
    sb.append(hours).append(':')
        .append(('0'.code + minutes / 10).toChar())
        .append(('0'.code + minutes % 10).toChar())
        .append(':')
        .append(('0'.code + seconds / 10).toChar())
        .append(('0'.code + seconds % 10).toChar())
    if (vtt) {
        sb.append('.')
            .append(('0'.code + millis / 100).toChar())
            .append(('0'.code + (millis / 10) % 10).toChar())
            .append(('0'.code + millis % 10).toChar())
    }
    return sb.toString()
}
