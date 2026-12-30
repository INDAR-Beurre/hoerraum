package de.hoerraum.ai

import de.hoerraum.ui.QuietIcon
import de.hoerraum.ui.QuietButton
import de.hoerraum.ui.GlassDialog
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sheet body for an explicitly imported local recording. No URL or microphone input. */
@Composable
fun Transcription(audio: Uri, id: String, positionMs: Long, seek: (Long) -> Unit) {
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
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("KI-Transkript", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Deutsch · Vosk auf diesem Gerät",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (cues.isNotEmpty()) {
                    Export(cues)
                    QuietIcon(onClick = { confirmDelete = true }) {
                        Icon(Icons.Rounded.DeleteOutline, "Transkript löschen")
                    }
                }
            }
            when {
                busy -> {
                    val percent = active.percent
                    Text(active.message + if (percent == null) "" else " · $percent %")
                    if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Du kannst diese Ansicht schließen. Lass die App bis zum Abschluss geöffnet.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    QuietButton(onClick = { SpeechJob.cancel(id) }) { Text("Abbrechen") }
                }
                entries == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                cues.isNotEmpty() -> TranscriptList(cues, positionMs, seek)
                state?.error == false -> Text("Eine andere Aufnahme wird gerade transkribiert.")
                else -> {
                    if (active?.error == true) Text(active.message, color = MaterialTheme.colorScheme.error)
                    if (!installed) Text("Das deutsche Sprachmodell wird einmalig von Alpha Cephei geladen (47 MB).")
                    Text(
                        "Deine Aufnahme bleibt auf diesem Gerät. Nutze nur Audio, das du transkribieren darfst. Die Erkennung kann Fehler machen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { SpeechJob.start(context, audio, id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null, Modifier.size(20.dp))
                        Text(
                            if (installed) "Transkript erstellen" else "Modell laden und transkribieren",
                            Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
        if (confirmDelete) GlassDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Transkript löschen?") },
            text = { Text("Die Audiodatei bleibt erhalten.") },
            confirmButton = {
                QuietButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        runCatching { deleteTranscript(context, id) }
                            .onSuccess { entries = emptyList() }
                            .onFailure { Toast.makeText(context, "Löschen fehlgeschlagen", Toast.LENGTH_SHORT).show() }
                    }
                }) { Text("Löschen") }
            },
            dismissButton = { QuietButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun TranscriptList(cues: List<Cue>, position: Long, seek: (Long) -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val current = cues.binarySearchBy(position) { it.startMs }.let {
        if (it >= 0) it else (-it - 2).coerceAtLeast(0)
    }
    val results = remember(cues, query) {
        if (query.isBlank()) cues else cues.filter { it.text.contains(query.trim(), ignoreCase = true) }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current)
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Im Text suchen") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) QuietIcon(onClick = { query = "" }) {
                    Icon(Icons.Rounded.Close, "Suche löschen")
                }
            },
            singleLine = true,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(24.dp),
        )
        QuietIcon(onClick = {
            query = ""
            focus.clearFocus()
            scope.launch { list.scrollToItem(current) }
        }) { Icon(Icons.Rounded.MyLocation, "Zur aktuellen Stelle") }
    }
    if (results.isEmpty()) Text("Keine Treffer.")
    else LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = 400.dp),
        state = list,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(results) { _, cue ->
            val highlighted = cue == cues[current] && position in cue.startMs..cue.endMs
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                modifier = Modifier.fillMaxWidth().clickable {
                    Haptics.play(Buzz.Tap)
                    focus.clearFocus()
                    seek(cue.startMs)
                },
            ) {
                Row(
                    Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        timestamp(cue.startMs),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(cue.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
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
                if (saved) "Transkript gespeichert" else "Speichern fehlgeschlagen",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    QuietIcon(onClick = { destination.launch("hoerraum.vtt") }) {
        Icon(Icons.Rounded.Download, "Als WebVTT speichern")
    }
}

internal fun timestamp(ms: Long, vtt: Boolean = false): String {
    val hours = ms / 3_600_000
    val clock = String.format(Locale.ROOT, "%02d:%02d", ms / 60_000 % 60, ms / 1_000 % 60)
    val prefix = if (vtt || hours > 0) String.format(Locale.ROOT, "%02d:", hours) else ""
    val fraction = if (vtt) String.format(Locale.ROOT, ".%03d", ms % 1_000) else ""
    return prefix + clock + fraction
}
