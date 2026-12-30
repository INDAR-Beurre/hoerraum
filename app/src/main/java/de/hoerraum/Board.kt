package de.hoerraum

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.*
import de.hoerraum.ui.*
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val shelves = listOf("Gemerkt", "Downloads", "Verlauf", "Zeitmarken", "Abos", "Eigene Audios")

/** How far a tile is stirred: up while a finger is on it, and once by itself when the page comes into view. */
@Composable
private fun rememberStir(source: MutableInteractionSource, delay: Int): () -> Float {
    val pressed by source.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = .42f, stiffness = 420f), label = "tile press")
    val hello = remember { Animatable(0f) }
    val inView = LocalPageActive.current
    LaunchedEffect(inView) {
        snapshotFlow { inView() }.collect { seen ->
            if (!seen) return@collect
            kotlinx.coroutines.delay(60L + delay)
            hello.animateTo(0f, spring(dampingRatio = .32f, stiffness = 260f), initialVelocity = 7f)
        }
    }
    return { press.value + hello.value }
}

/** One part of the Mediathek: a picture of what is in it, over its name and one line of facts. */
@Composable
private fun Tile(title: String, detail: String, modifier: Modifier, order: Int, onClick: () -> Unit,
    wide: Boolean = false, artHeight: Dp = 96.dp, art: @Composable BoxScope.(() -> Float) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val stir = rememberStir(source, order * 45)
    val shape = SmoothShape(28.dp)
    val body = modifier.graphicsLayer { val s = 1f - .022f * stir().coerceIn(-1f, 1f); scaleX = s; scaleY = s }
        .clip(shape).background(ink.primaryContainer).glassEdge(shape)
        .clickable(source, null, role = Role.Button, onClick = Haptics.with(action = onClick))
    val words: @Composable (Modifier) -> Unit = { place ->
        Column(place, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = type.titleMedium, color = ink.onPrimaryContainer, maxLines = if (wide) 2 else 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = type.bodySmall, color = ink.onPrimaryContainer.copy(alpha = .78f), maxLines = 2,
                overflow = TextOverflow.Ellipsis)
        }
    }
    if (wide) Row(body.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = artHeight)) {
        words(Modifier.weight(1f).align(Alignment.Bottom).padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 16.dp))
        Box(Modifier.weight(1.45f).fillMaxHeight().clearAndSetSemantics { }) { art(stir) }
    } else Column(body) {
        Box(Modifier.fillMaxWidth().height(artHeight).clearAndSetSemantics { }) { art(stir) }
        words(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 16.dp))
    }
}

private fun count(number: Int, one: String, many: String) = if (number == 1) "Eine $one" else "$number $many"

internal fun sizeLabel(bytes: Long): String = when {
    bytes < 1_000_000L -> "< 1 MB"
    bytes < 1_000_000_000L -> "${(bytes + 500_000L) / 1_000_000L} MB"
    else -> String.format(Locale.GERMAN, "%.1f GB", bytes / 1e9)
}

@Composable
fun LibraryPage(lib: Library, nav: Pages, pad: PaddingValues) {
    val selectFile = rememberFileImport(lib, nav)
    val addFeed = rememberFeedImport(lib, nav)
    val gap = 12.dp
    GlassChrome(listOf(ToolbarAction(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings })) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { TitleRow("Mediathek", nav) }
            item(key = "abos") { Shows(lib, nav, Modifier.gutter().padding(bottom = gap)) }
            item(key = "saved") {
                Row(Modifier.gutter().padding(bottom = gap).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Saved(lib, nav, Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                        Offline(lib, nav, Modifier.fillMaxWidth())
                        Next(lib, nav, Modifier.fillMaxWidth())
                    }
                }
            }
            item(key = "week") { Week(lib, nav, Modifier.gutter().padding(bottom = gap)) }
            item(key = "marks") {
                Row(Modifier.gutter().padding(bottom = gap).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    ShadeTheme(Shade.Honey) {
                        Tile("Zeitmarken", if (lib.marks.isEmpty()) "Noch keine" else count(lib.marks.size, "Stelle", "Stellen"),
                            Modifier.weight(1f).fillMaxHeight(), 4, { nav.shelf = 3 }, artHeight = 84.dp) { FlagArt(lib.marks.isNotEmpty(), it) }
                    }
                    val own = lib.episodes.count { it.local }
                    ShadeTheme(Shade.Clay) {
                        Tile("Eigene Audios", if (own == 0) "Noch keine" else count(own, "Aufnahme", "Aufnahmen"),
                            Modifier.weight(1f).fillMaxHeight(), 5, { nav.shelf = 5 }, artHeight = 84.dp) { TapeArt(it) }
                    }
                }
            }
            item(key = "add") {
                FlowRow(Modifier.gutter().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AddButton("RSS-Feed", addFeed)
                    AddButton("Audiodatei", selectFile)
                }
            }
        }
    }
}

@Composable
internal fun AddButton(label: String, click: () -> Unit) = SoftButton(click, style = SoftButtonStyle.Neutral) {
    Icon(Icons.Rounded.Add, null, Modifier.size(19.dp), tint = ink.primary)
    Spacer(Modifier.width(6.dp))
    Text(label)
}

@Composable
private fun Shows(lib: Library, nav: Pages, modifier: Modifier) {
    val followed = remember(lib.shows, lib.following) { lib.shows.filter { it.name in lib.following } }
    // Without a subscription the covers waiting to be picked are shown instead.
    val covers = followed.ifEmpty { lib.shows }.take(5)
    CoverTheme(followed.firstOrNull()?.art.orEmpty(), followed.firstOrNull()?.name.orEmpty()) {
        Tile(if (followed.isEmpty()) "Sendungen entdecken" else "Abos",
            if (followed.isEmpty()) "Noch keine Abos" else count(followed.size, "Sendung", "Sendungen"),
            modifier, 0, { if (followed.isEmpty()) nav.show = "*" else nav.shelf = 4 }, wide = true, artHeight = 148.dp) { FanArt(covers, it) }
    }
}

/** Covers held like a hand of cards. A finger on the tile spreads them. */
@Composable
private fun BoxScope.FanArt(shows: List<Show>, stir: () -> Float) {
    val middle = (shows.size - 1) / 2f
    shows.forEachIndexed { index, show ->
        Box(Modifier.align(Alignment.Center).offset(y = 14.dp).size(92.dp).graphicsLayer {
            val at = index - middle
            val open = 1f + .22f * stir()
            transformOrigin = TransformOrigin(.5f, 1.5f)
            rotationZ = at * 9.5f * open
            translationX = at * 17.dp.toPx() * open
            shadowElevation = 5.dp.toPx()
            shape = SmoothShape(17.dp)
        }) { Artwork(show.art, show.name, 92, 17) }
    }
}

@Composable
private fun Saved(lib: Library, nav: Pages, modifier: Modifier) {
    val number = lib.saved.size + lib.links.size
    val episode = lib.find(lib.saved.firstOrNull())
    val link = lib.links.firstOrNull()?.takeIf { episode == null }?.let(lib::linkEpisode)
    val art = episode?.artwork(lib) ?: link?.art.orEmpty()
    val show = episode?.show ?: link?.show.orEmpty()
    CoverTheme(art, show) {
        Tile("Gemerkt", if (number == 0) "Für später" else count(number, "Folge", "Folgen"), modifier, 1, { nav.shelf = 0 },
            artHeight = 168.dp) { stir ->
            if (number > 0) Box(Modifier.align(Alignment.Center).offset(y = 8.dp).graphicsLayer { rotationZ = -5f - 3f * stir() }) {
                Artwork(art, show, 108, 20)
            }
            RibbonArt(number == 0, stir)
        }
    }
}

/** A reading ribbon that hangs into the tile, and further while it is touched. */
@Composable
private fun BoxScope.RibbonArt(alone: Boolean, stir: () -> Float) {
    val color = ink.primary
    val width = if (alone) 52.dp else 30.dp
    Canvas(Modifier.align(if (alone) Alignment.TopCenter else Alignment.TopEnd).padding(end = if (alone) 0.dp else 20.dp)
        .size(width, if (alone) 150.dp else 92.dp)) {
        val length = size.height * (.8f + .16f * stir())
        val notch = size.width * .42f
        drawPath(Path().apply {
            moveTo(0f, -size.height)
            lineTo(size.width, -size.height)
            lineTo(size.width, length)
            lineTo(size.width / 2f, length - notch)
            lineTo(0f, length)
            close()
        }, color)
    }
}

@Composable
private fun Offline(lib: Library, nav: Pages, modifier: Modifier) {
    val bytes by produceState(0L, lib.offline) { value = lib.offlineBytes() }
    val active = lib.downloadProgress.isNotEmpty()
    val number = lib.offline.size
    ShadeTheme(Shade.Lagoon) {
        Tile("Downloads", when {
            active -> count(lib.downloadProgress.size, "Folge lädt", "Folgen laden")
            number == 0 -> "Ohne Netz hören"
            else -> "$number · " + sizeLabel(bytes)
        }, modifier, 2, { nav.shelf = 1 }, artHeight = 62.dp) { stir ->
            TankArt({
                val now = lib.downloadProgress.values
                if (now.isNotEmpty()) now.sumOf { it.coerceIn(0, 100) } / (100f * now.size) else if (number > 0) .62f else .16f
            }, stir)
        }
    }
}

/** What is stored, as water. It stands low while there is nothing and rises with a running download. */
@Composable
internal fun BoxScope.TankArt(level: () -> Float, stir: () -> Float) {
    val back = ink.primary.copy(alpha = .28f)
    val front = ink.primary
    val target by remember { derivedStateOf { level() } }
    val height = animateFloatAsState(target, spring(dampingRatio = .7f, stiffness = 90f), label = "Füllstand")
    val path = remember { Path() }
    Canvas(Modifier.matchParentSize().padding(start = 18.dp, end = 18.dp, top = 16.dp).clip(SmoothShape(15.dp))
        .background(ink.primary.copy(alpha = .13f))) {
        val swell = 3.dp.toPx() + 5.dp.toPx() * stir().coerceIn(-1.4f, 1.4f)
        wave(path, height.value, swell, 1.1f, back)
        wave(path, height.value - .09f, -swell, 0f, front)
    }
}

private fun DrawScope.wave(path: Path, level: Float, swell: Float, shift: Float, color: Color) {
    val y = size.height * (1f - level.coerceIn(0f, 1f))
    path.rewind()
    path.moveTo(0f, size.height)
    for (step in 0..24) {
        val x = size.width * step / 24f
        path.lineTo(x, y + swell * sin(step / 24f * 2f * PI.toFloat() * 1.4f + shift))
    }
    path.lineTo(size.width, size.height)
    path.close()
    drawPath(path, color)
}

@Composable
private fun Next(lib: Library, nav: Pages, modifier: Modifier) {
    val queued = lib.byId(lib.queue)
    val time = queued.sumOf { it.duration }
    Tile("Warteschlange", if (queued.isEmpty()) "Nichts geplant" else lengthLabel(time).ifEmpty { count(queued.size, "Folge", "Folgen") }, modifier, 3, { nav.panel = Panel.Queue }, artHeight = 62.dp) { stir ->
        Row(Modifier.align(Alignment.BottomStart).padding(start = 18.dp)) {
            if (queued.isEmpty()) repeat(3) { index ->
                val line = ink.primary.copy(alpha = .5f - .13f * index)
                Canvas(Modifier.size(44.dp).graphicsLayer { translationX = -index * 14.dp.toPx() * (1f - .5f * stir()) }) {
                    drawRoundRect(line, cornerRadius = CornerRadius(13.dp.toPx()), style = Stroke(1.8.dp.toPx()),
                        topLeft = Offset(1.dp.toPx(), 1.dp.toPx()), size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()))
                }
            } else queued.take(3).forEachIndexed { index, ep ->
                Box(Modifier.graphicsLayer { translationX = -index * 14.dp.toPx() * (1f - .5f * stir()) }) {
                    Artwork(ep.artwork(lib), ep.show, 44, 13)
                }
            }
        }
    }
}

@Composable
private fun Week(lib: Library, nav: Pages, modifier: Modifier) {
    val days = rememberWeek()
    val total = days.sum()
    Tile("Verlauf", when {
        total >= 60_000 -> lengthLabel(total) + "\nin 7 Tagen"
        lib.history.isNotEmpty() -> count(lib.history.size, "Folge", "Folgen")
        else -> "Noch nichts gehört"
    }, modifier, 3, { nav.shelf = 2 }, wide = true, artHeight = 118.dp) { stir ->
        WeekBars(days, Modifier.matchParentSize().padding(end = 18.dp, top = 16.dp, bottom = 12.dp), stir)
    }
}

@Composable
internal fun rememberWeek(): List<Long> {
    val context = androidx.compose.ui.platform.LocalContext.current
    ListeningWeek.load(context)
    val today = LocalDate.now().toEpochDay()
    return remember(ListeningWeek.days, today) { ListeningWeek.days.lastWeek(today) }
}

/** The bars of the Hörraum sign, one for each of the last seven days. */
@Composable
internal fun WeekBars(days: List<Long>, modifier: Modifier, stir: () -> Float = { 0f }) {
    val today = LocalDate.now()
    // An hour fills most of the height, so a short day does not look like a long one just because it was the longest.
    val most = maxOf(days.maxOrNull() ?: 0L, 3_600_000L).toFloat()
    val strong = ink.primary
    val soft = ink.primary.copy(alpha = .42f)
    Row(modifier) {
        days.forEachIndexed { index, ms ->
            val last = index == days.lastIndex
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.weight(1f).fillMaxWidth()) {
                    val width = minOf(12.dp.toPx(), size.width * .6f)
                    val sway = 1f + .24f * stir() * cos(index * 1.7f)
                    val height = (width + (size.height - width) * (ms / most) * sway).coerceIn(width, size.height)
                    drawLine(if (last) strong else soft, Offset(center.x, center.y - (height - width) / 2f),
                        Offset(center.x, center.y + (height - width) / 2f + .01f), width, StrokeCap.Round)
                }
                Text(today.minusDays(6L - index).dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.GERMAN).take(2),
                    Modifier.padding(top = 4.dp), style = type.labelSmall, textAlign = TextAlign.Center, maxLines = 1,
                    color = ink.onPrimaryContainer.copy(alpha = if (last) 1f else .7f))
            }
        }
    }
}

/** A stretch of sound with flags stuck into it. */
@Composable
internal fun BoxScope.FlagArt(set: Boolean, stir: () -> Float) {
    val bar = ink.primary.copy(alpha = .38f)
    val flag = ink.primary
    val heights = remember { floatArrayOf(.3f, .5f, .85f, .55f, .35f, .7f, 1f, .6f, .4f, .75f, .5f, .3f) }
    Canvas(Modifier.matchParentSize().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp)) {
        val unit = size.width / heights.size
        val floor = size.height
        heights.forEachIndexed { index, h ->
            val x = (index + .5f) * unit
            val top = floor - floor * .42f * h
            drawLine(bar, Offset(x, top + unit * .3f), Offset(x, floor - unit * .3f), unit * .56f, StrokeCap.Round)
        }
        for ((index, at) in (if (set) listOf(2, 6, 9) else listOf(6)).withIndex()) {
            val x = (at + .5f) * unit
            val top = floor * (.04f + .12f * (index % 2))
            rotate((if (index % 2 == 0) 9f else -9f) * stir(), Offset(x, floor)) {
                drawLine(flag, Offset(x, top), Offset(x, floor - unit * .3f), 2.4.dp.toPx(), StrokeCap.Round)
                val w = 17.dp.toPx(); val h = 12.dp.toPx()
                drawPath(Path().apply {
                    moveTo(x, top); lineTo(x + w, top + h * .1f); lineTo(x + w * .72f, top + h * .55f); lineTo(x + w, top + h); lineTo(x, top + h * 1.1f); close()
                }, flag)
            }
        }
    }
}

/** A cassette. The reels turn while it is touched. */
@Composable
internal fun BoxScope.TapeArt(stir: () -> Float) {
    val body = ink.primary
    val label = ink.primaryContainer
    Canvas(Modifier.align(Alignment.BottomCenter).size(104.dp, 66.dp)) {
        val w = size.width; val h = size.height
        drawRoundRect(body, cornerRadius = CornerRadius(12.dp.toPx()))
        drawRoundRect(label, Offset(w * .09f, h * .13f), Size(w * .82f, h * .52f), CornerRadius(7.dp.toPx()))
        drawRoundRect(body, Offset(w * .2f, h * .24f), Size(w * .6f, h * .3f), CornerRadius(h * .15f))
        for (x in listOf(.335f, .665f)) {
            val middle = Offset(w * x, h * .39f)
            drawCircle(label, h * .095f, middle)
            rotate(150f * stir(), middle) {
                for (turn in 0..2) rotate(60f * turn, middle) {
                    drawLine(body, middle - Offset(h * .095f, 0f), middle + Offset(h * .095f, 0f), 1.6.dp.toPx())
                }
            }
        }
        drawPath(Path().apply {
            moveTo(w * .27f, h); lineTo(w * .32f, h * .78f); lineTo(w * .68f, h * .78f); lineTo(w * .73f, h); close()
        }, label.copy(alpha = .55f))
    }
}

/** A part of the Mediathek with nothing in it yet: its picture, large, and what will be here. */
@Composable
internal fun EmptyShelf(mode: Int, title: String, detail: String, action: String? = null, click: () -> Unit = {}) {
    val source = remember { MutableInteractionSource() }
    val stir = rememberStir(source, 120)
    ShadeTheme(when (mode) { 1 -> Shade.Lagoon; 3 -> Shade.Honey; 5 -> Shade.Clay; else -> null }) {
        Column(Modifier.fillMaxWidth().gutter().padding(top = 28.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val shape = SmoothShape(40.dp)
            Box(Modifier.size(168.dp).graphicsLayer { val s = 1f - .03f * stir().coerceIn(-1f, 1f); scaleX = s; scaleY = s }
                .clip(shape).background(ink.primaryContainer).glassEdge(shape)
                .clickable(source, null) { Haptics.play(Buzz.Tap) }.clearAndSetSemantics { }) {
                when (mode) {
                    0 -> RibbonArt(true, stir)
                    1 -> TankArt({ .3f }, stir)
                    2 -> WeekBars(listOf(16, 34, 60, 28, 46, 20, 38).map { it * 60_000L }, Modifier.matchParentSize().padding(20.dp), stir)
                    3 -> Box(Modifier.align(Alignment.Center).fillMaxWidth().height(116.dp)) { FlagArt(true, stir) }
                    else -> Box(Modifier.align(Alignment.Center).size(104.dp, 66.dp)) { TapeArt(stir) }
                }
            }
            Text(title, Modifier.padding(top = 22.dp), style = type.titleLarge, textAlign = TextAlign.Center)
            Text(detail, Modifier.padding(top = 4.dp).widthIn(max = 280.dp), style = type.bodyMedium, color = ink.onSurfaceVariant,
                textAlign = TextAlign.Center)
            if (action != null) SoftButton(click, Modifier.padding(top = 16.dp)) { Text(action) }
        }
    }
}
