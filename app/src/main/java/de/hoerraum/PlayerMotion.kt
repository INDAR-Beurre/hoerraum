package de.hoerraum

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import de.hoerraum.glass.GlassSource
import de.hoerraum.glass.LocalGlassSource
import de.hoerraum.glass.glassSource
import de.hoerraum.ui.GlassTransport
import de.hoerraum.ui.TransportHeight
import de.hoerraum.ui.GlassSlider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.GlassIconButton
import de.hoerraum.glass.LiquidSheet
import de.hoerraum.glass.SheetSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import de.hoerraum.ui.rememberAcknowledgement
import android.os.SystemClock
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import de.hoerraum.ui.SmoothShape
import de.hoerraum.ui.glassEdge

/**
 * The cover with the transport over its lower edge, the one place in the player where the glass has
 * something to bend. The cover and the page colours behind it are what the glass looks through.
 */
@Composable
internal fun CoverStage(art: String, show: String, side: Int, playing: Boolean, stage: PlayerStage, wash: CoverWash,
    transport: @Composable () -> Unit) {
    val scale = animateFloatAsState(if (playing) 1f else .93f,
        spring(dampingRatio = .79f, stiffness = 360f), label = "cover")
    val source = remember { GlassSource() }
    val ground = ink.background
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val goneBy = Modifier.followCover(stage).goneBy(stage, .95f, .66f)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxWidth().padding(bottom = TransportHeight / 2).onGloballyPositioned { place[0] = it }
            // While the player opens or folds, the travelling copy stands in for this one.
            .glassSource(source, { stage.covering }) {
                val page = stage.pageSize ?: return@glassSource drawRect(ground)
                val at = place[0]?.let(stage::onPage) ?: Offset.Zero
                translate(-at.x, -at.y) { drawWash(wash, ground, Size(page.width.toFloat(), page.height.toFloat())) }
            }.padding(horizontal = 4.dp, vertical = 12.dp), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scaleX
            }.onSizeChanged { stage.coverMeasured(it.width) }.onGloballyPositioned(stage::coverAt)) {
                androidx.compose.animation.Crossfade(art to show, label = "Cover") { (url, name) ->
                    Artwork(url, name, side, CoverRadius, Modifier.graphicsLayer {
                        shadowElevation = coverShadow(scale.value).toPx()
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(CoverRadius.dp)
                    })
                }
            }
        }
        CompositionLocalProvider(LocalGlassSource provides source) {
            Box(Modifier.align(Alignment.BottomCenter).then(goneBy)) { transport() }
        }
    }
}

@Composable
internal fun PublisherControls(lib: Library, session: PublisherSession, stage: PlayerStage, handle: Modifier, wash: CoverWash) {
    val episode = session.episode ?: return
    val saved = episode.page in lib.links
    val response = rememberAcknowledgement(saved)
    val feed = remember(episode, lib.episodes) { matchingFeedEpisode(episode, lib.episodes) }
    val transcript = remember(episode, lib.episodes) { matchingTranscript(episode, lib.episodes) }
    // What this player's own sheet looks through. It is part of the page the other sheets see.
    val own = remember { GlassSource(open = true) }
    val closing = remember { mutableStateOf(false) }
    LaunchedEffect(session.sheet != null) {
        if (session.sheet == null) kotlinx.coroutines.delay(1200)
        closing.value = session.sheet != null
    }
    Box(Modifier.fillMaxSize().then(if (session.sheet != null) Modifier.clearAndSetSemantics { } else Modifier).glassSource(own, needed = { session.sheet != null || closing.value }) { }) {
        Column(Modifier.systemBarsPadding().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            PlayerBar(handle, stage, { session.showControls = false }) {
                GlassIconButton(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    if (saved) "Von Merkliste entfernen" else "FAZ+ merken",
                    Modifier.graphicsLayer { scaleX = response.value; scaleY = scaleX },
                    size = 40.dp, width = 56.dp, selected = saved) { lib.toggleLink(episode) }
            }
            PublisherBody(lib, session, episode, stage, wash, feed, transcript != null)
        }
    }
    var last by remember { mutableStateOf(PublisherSheet.Speed) }
    session.sheet?.let { open -> SideEffect { last = open } }
    val sheet = session.sheet ?: last
    val close = { session.sheet = null }
    CompositionLocalProvider(LocalGlassSource provides own) { LiquidSheet(session.sheet != null, close, sheet.title,
        if (sheet == PublisherSheet.Speed || sheet == PublisherSheet.Timer) SheetSize.Fit else SheetSize.Large) {
        when (sheet) {
            PublisherSheet.Notes -> if (feed != null) ShowNotes(lib, feed, if (session.durationMs > 0) session::seek else null)
            PublisherSheet.Transcript -> if (transcript != null) PublisherTranscript(lib, transcript, session.positionMs, session::seek, session)
            PublisherSheet.Speed -> PublisherSpeed(session)
            PublisherSheet.Timer -> TimerChoices(session.sleepUntil, null, { session.sleepUntil += it * 60_000L }) { minutes ->
                session.sleepUntil = if (minutes == 0) 0L else SystemClock.elapsedRealtime() + minutes * 60_000L
                close()
            }
        }
    } }
}

@Composable
private fun PublisherBody(lib: Library, session: PublisherSession, episode: PublisherEpisode, stage: PlayerStage, wash: CoverWash,
    feed: Episode?, hasTranscript: Boolean) {
    PlayerLayout(Modifier, stage, { side ->
        CoverStage(episode.art, episode.show, side, session.playing, stage, wash) {
            GlassTransport(session.playing, session.preparing, session.durationMs > 0, { session.request(!session.playing) },
                { session.skip(-10_000) }, { session.skip(30_000) })
        }
    }) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            Text(episode.title, style = type.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Text(fields("FAZ+", episode.show), Modifier.padding(top = 4.dp), color = ink.primary, style = type.titleSmall)
        }
        if (session.durationMs > 0) PublisherTimeline(session)
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolRow {
                Tool({ session.sheet = PublisherSheet.Speed }, "Geschwindigkeit " + rateLabel(session.rate), active = session.rate != 1f) {
                    Text(rateLabel(session.rate), style = type.titleMedium, maxLines = 1, softWrap = false)
                }
                if (session.durationMs > 0) Tool({ session.seek(0) }, "Von vorn beginnen") { Icon(Icons.Rounded.Refresh, null) }
                TimerTool(session.sleepUntil) { session.sheet = PublisherSheet.Timer }
                if (feed != null) DownloadButton(lib, feed, publicEdition = true)
            }
            val notes = feed != null && feed.showNotes.isNotBlank()
            if (notes || hasTranscript) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (notes) PageButton("Shownotes", Icons.Rounded.Info, Modifier.weight(1f)) { session.sheet = PublisherSheet.Notes }
                if (hasTranscript) PageButton("Transkript", Icons.Rounded.Subtitles, Modifier.weight(1f)) { session.sheet = PublisherSheet.Transcript }
            }
        }
    }
}

internal enum class PublisherSheet(val title: String) { Notes("Shownotes"), Transcript("Transkript"), Speed("Geschwindigkeit"), Timer("Schlaftimer") }

/** The small controls of both players, on one quiet strip. */
@Composable
internal fun ToolRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().clip(SmoothShape(22.dp)).background(ink.onSurface.copy(alpha = .05f)).glassEdge(SmoothShape(22.dp))
        .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
private fun PublisherTimeline(session: PublisherSession) =
    SeekRow({ session.positionMs }, session.durationMs, session) { session.seek(it) }

/** The glass slider with the time gone and the time left. The handle follows the finger until it is let go. */
@Composable
internal fun SeekRow(position: () -> Long, durationMs: Long, key: Any, seek: (Long) -> Unit) {
    var drag by remember(key) { mutableStateOf<Float?>(null) }
    // Read here, so a tick of the clock redraws this row and not the whole page.
    val positionMs = position()
    val total = durationMs.coerceAtLeast(1)
    val ratio = drag ?: (positionMs.toFloat() / total).coerceIn(0f, 1f)
    val at = drag?.let { (it * total).toLong() } ?: positionMs
    val latest by rememberUpdatedState(seek)
    val length by rememberUpdatedState(total)
    Column(Modifier.fillMaxWidth()) {
        GlassSlider(ratio, { drag = it }, "Abspielposition", onFinished = {
            drag?.let { latest((it * length).toLong()) }
            drag = null
        })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val figures = type.labelMedium.copy(fontFeatureSettings = "tnum")
            Text(clock(at), style = figures, color = ink.onSurfaceVariant)
            Text("−" + clock(total - at), style = figures, color = ink.onSurfaceVariant)
        }
    }
}

/** The cover above everything else, or beside it on a phone held sideways. */
@Composable
internal fun PlayerLayout(modifier: Modifier, stage: PlayerStage, cover: @Composable (Int) -> Unit, rest: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val height = maxHeight
        if (maxWidth >= 620.dp && height < 430.dp) {
            Row(Modifier.widthIn(max = 920.dp).fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                // As wide as the transport with a key pressed, so nothing reaches over the edge.
                Box(Modifier.width(288.dp).padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
                    cover((height - TransportHeight / 2 - 44.dp).value.toInt().coerceIn(120, 300))
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = rest)
            }
        } else {
            val side = coverSide(minOf(maxWidth, 520.dp), height)
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height)
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                cover(side)
                // One group below the cover, so it can move with it. At least as tall as what the cover leaves.
                val left = height - 18.dp - side.dp - 24.dp - TransportHeight / 2
                Column(Modifier.fillMaxWidth().followCover(stage).heightIn(min = left.coerceAtLeast(0.dp)),
                    Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                    Spacer(Modifier)
                    rest()
                }
            }
        }
    }
}

internal fun coverSide(width: Dp, height: Dp) =
    minOf(width - 48.dp, height * .47f, 420.dp).value.toInt().coerceAtLeast(150)

/** Two wide glass keys and a grip between them. The whole bar pulls the player down. */
@Composable
internal fun PlayerBar(handle: Modifier, stage: PlayerStage, minimize: () -> Unit, trailing: @Composable () -> Unit) {
    Box(handle.fillMaxWidth().goneBy(stage, .9f, .78f).padding(horizontal = 16.dp, vertical = 4.dp)) {
        GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Player minimieren", size = 40.dp, width = 56.dp, onClick = minimize)
        Box(Modifier.align(Alignment.Center).size(36.dp, 4.dp)
            .background(ink.onSurface.copy(alpha = .22f), CircleShape))
        Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
    }
}
