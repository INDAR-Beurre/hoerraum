package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.*
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.CancellationException

@Composable
fun PublisherTranscript(lib: Library, ep: Episode, position: Long, seek: (Long) -> Unit) {
    var captions by remember(ep.id) { mutableStateOf<List<Caption>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(ep.id, attempt) {
        captions = null
        captions = try { lib.captions(ep) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
    }
    val all = captions.orEmpty()
    val rows = remember(all, query) { if (query.isBlank()) all else all.filter { it.text.contains(query.trim(), true) } }
    val current = rows.binarySearchBy(position) { it.start }.let { if (it >= 0) it else (-it - 2).coerceAtLeast(0) }
    LaunchedEffect(rows) {
        if (rows.isNotEmpty()) list.scrollToItem(if (query.isBlank()) current else 0)
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Transkript", style = type.titleLarge)
                Text("Aus dem F.A.Z.-Feed", style = type.bodySmall, color = ink.onSurfaceVariant)
            }
            PlayIcon(lib, ep) { lib.toggle(ep) }
            Action(Icons.Rounded.MyLocation, "Zur aktuellen Stelle") {
                focus.clearFocus()
                query = ""
                if (rows.isNotEmpty()) scope.launch { list.animateScrollToItem(current) }
            }
        }
        when {
            captions == null -> LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(vertical = 30.dp))
            all.isEmpty() -> Note(Icons.Rounded.CloudOff, "Transkript nicht verfügbar", "Verbindung prüfen und erneut versuchen.",
                "Erneut laden") { attempt++ }
            else -> {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().gutter().padding(vertical = 10.dp), singleLine = true,
                    shape = CircleShape, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    placeholder = { Text("Im Transkript suchen") },
                    trailingIcon = { if (query.isNotBlank()) Action(Icons.Rounded.Close, "Suche leeren") { query = "" } })
                if (rows.isEmpty()) Text("Keine Treffer", Modifier.gutter())
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), state = list) {
                    items(rows) { cue ->
                        val active = position in cue.start until cue.end
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (active) ink.primaryContainer else Color.Transparent)
                            .clickable { focus.clearFocus(); seek(cue.start) }
                            .padding(horizontal = 10.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(clock(cue.start), color = ink.primary, style = type.labelLarge)
                            Text(cue.text, style = type.bodyMedium, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}
