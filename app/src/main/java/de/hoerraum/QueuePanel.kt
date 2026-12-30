package de.hoerraum

import de.hoerraum.ui.QuietButton
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import kotlinx.coroutines.isActive

/** Moves [from] to [to] without touching the rest of the order. */
internal fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (from !in indices || to !in indices || from == to) this else toMutableList().apply { add(to, removeAt(from)) }

@Composable
internal fun QueuePanel(lib: Library, nav: Pages) {
    val list = rememberLazyListState()
    // While a row is held the order lives here. The player hears about it once, on release.
    var order by remember { mutableStateOf<List<String>?>(null) }
    var held by remember { mutableStateOf<String?>(null) }
    var pull by remember { mutableFloatStateOf(0f) }
    val group = lib.byId(order ?: lib.queue)
    val latest by rememberUpdatedState(lib.byId(lib.queue).map { it.id })

    fun follow() {
        val id = held ?: return
        val rows = list.layoutInfo.visibleItemsInfo
        val own = rows.firstOrNull { it.key == id } ?: return
        val middle = own.offset + own.size / 2f + pull
        val ids = order ?: return
        // Two moves in one frame: the rows on screen do not show the first one yet.
        val shown = rows.filter { it.key in ids }
        if (shown.isEmpty() || shown.indices.any { shown[it].key != ids.getOrNull(ids.indexOf(shown[0].key) + it) }) return
        val over = rows.firstOrNull { it.key != id && it.key in ids && middle >= it.offset && middle < it.offset + it.size } ?: return
        val from = ids.indexOf(id)
        val to = ids.indexOf(over.key)
        // Swap only past the neighbour's middle, or two rows of different height trade places forever.
        if (to > from && middle < over.offset + over.size / 2f || to < from && middle > over.offset + over.size / 2f) return
        order = ids.moved(from, to)
        // The row jumps to its new slot in layout. Its pull changes by the same way, so it stays under the finger.
        pull += if (to > from) -(over.offset + over.size - own.offset - own.size).toFloat() else (own.offset - over.offset).toFloat()
        Haptics.play(Buzz.Tap)
    }
    // Held near an edge, the list moves on by itself.
    LaunchedEffect(held) {
        if (held == null) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { }
            val info = list.layoutInfo
            val own = info.visibleItemsInfo.firstOrNull { it.key == held } ?: continue
            val top = own.offset + pull
            val bottom = top + own.size
            val by = when {
                top < info.viewportStartOffset -> (top - info.viewportStartOffset) * .12f
                bottom > info.viewportEndOffset - info.afterContentPadding -> (bottom - info.viewportEndOffset + info.afterContentPadding) * .12f
                else -> 0f
            }
            if (by != 0f) { pull += list.scrollBy(by.coerceIn(-24f, 24f)); follow() }
        }
    }

    LazyColumn(Modifier.fillMaxWidth(), list, contentPadding = PaddingValues(bottom = 28.dp)) {
        lib.current?.let { ep -> item(key = "current") { EpisodeRow(lib, nav, ep) } }
        if (group.isEmpty()) item(key = "empty") {
            Note(Icons.AutoMirrored.Rounded.QueueMusic, "Keine weiteren Folgen")
        } else {
            item(key = "head") {
                Row(Modifier.fillMaxWidth().padding(start = Margin, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Als Nächstes", Modifier.weight(1f), style = type.titleMedium)
                    QuietButton(onClick = lib::clearQueue) { Text("Leeren") }
                    Action(if (lib.current == null) Icons.Rounded.PlayArrow else Icons.Rounded.SkipNext,
                        if (lib.current == null) "Warteschlange abspielen" else "Nächste Folge", ink.primary) { lib.play(group.first()) }
                }
            }
            itemsIndexed(group, key = { _, ep -> ep.id }) { index, ep ->
                val mine = held == ep.id
                Box(Modifier.zIndex(if (mine) 1f else 0f).then(if (mine) Modifier else Modifier.animateItem()).graphicsLayer {
                    if (held == ep.id) {
                        translationY = pull
                        shadowElevation = 8.dp.toPx()
                        shape = SmoothRow
                        clip = true
                    }
                }.then(if (mine) Modifier.background(ink.surfaceContainerHigh) else Modifier)
                    .semantics {
                        customActions = listOfNotNull(
                            CustomAccessibilityAction("Nach oben") { lib.moveQueue(ep.id, group[index - 1].id); true }.takeIf { index > 0 },
                            CustomAccessibilityAction("Nach unten") { lib.moveQueue(ep.id, group.getOrNull(index + 2)?.id); true }
                                .takeIf { index < group.lastIndex })
                    }) {
                    EpisodeRow(lib, nav, ep) {
                        Action(Icons.Rounded.Close, "Aus Warteschlange entfernen", ink.onSurfaceVariant) { lib.removeQueue(ep.id) }
                        Box(Modifier.size(44.dp, 48.dp).semantics { contentDescription = "Verschieben" }.pointerInput(ep.id) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                val before = lib.queue
                                order = latest
                                held = ep.id
                                pull = 0f
                                Haptics.play(Buzz.Grab)
                                try {
                                    val dropped = drag(down.id) { change ->
                                        if (lib.queue !== before) return@drag
                                        pull += change.positionChange().y
                                        change.consume()
                                        follow()
                                    }
                                    // Only a real drop counts, and only on the queue it was picked up from:
                                    // the next episode may have started in the meantime.
                                    val ids = order.orEmpty()
                                    val to = ids.indexOf(ep.id)
                                    if (dropped && to >= 0 && ids != latest && lib.queue === before)
                                        lib.moveQueue(ep.id, ids.getOrNull(to + 1))
                                } finally {
                                    Haptics.play(Buzz.Drop)
                                    held = null
                                    pull = 0f
                                    order = null
                                }
                            }
                        }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Menu, null, Modifier.size(21.dp), tint = ink.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private val SmoothRow = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
