package de.hoerraum

import androidx.annotation.StringRes
import de.hoerraum.glass.SheetPages
import de.hoerraum.ui.SwapText
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import de.hoerraum.glass.GlassSource
import de.hoerraum.glass.LocalGlassSource
import de.hoerraum.glass.glassSource
import de.hoerraum.ui.LocalLowPlayer
import de.hoerraum.ui.Transport
import de.hoerraum.ui.TransportHeight
import de.hoerraum.ui.GlassSlider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import de.hoerraum.motion.LocalReducedMotion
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.hoerraum.glass.LiquidSheet
import de.hoerraum.glass.SheetSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import android.os.SystemClock
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * The cover with the transport over its lower edge, the one place in the player where the glass has
 * something to bend. The cover and the page colours behind it are what the glass looks through.
 * The classic player has no [transport] here but its keys under the bar.
 */
@Composable
internal fun CoverStage(art: String, show: String, side: Int, stage: PlayerStage, wash: CoverWash,
    transport: (@Composable () -> Unit)?) {
    // The cover moves with the opening player, and the glass has to look where it is now.
    val source = remember(stage) { GlassSource(moves = { stage.progress }) }
    val ground = ink.background
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val goneBy = Modifier.followCover(stage).goneBy(stage, .95f, .66f)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxWidth().padding(bottom = if (transport == null) 0.dp else TransportHeight / 2).onGloballyPositioned { place[0] = it }
            // While the player opens or folds, the travelling copy stands in for this one.
            .glassSource(source, { stage.covering }) {
                val page = stage.pageSize ?: return@glassSource drawRect(ground)
                val at = place[0]?.let(stage::onPage) ?: Offset.Zero
                translate(-at.x, -at.y) { drawWash(wash, ground, Size(page.width.toFloat(), page.height.toFloat())) }
            }.padding(horizontal = 4.dp, vertical = 12.dp), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.onSizeChanged { stage.coverMeasured(it.width) }.onGloballyPositioned(stage::coverAt)) {
                androidx.compose.animation.Crossfade(art to show,
                    animationSpec = if (LocalReducedMotion.current) snap() else tween(), label = "Cover") { (url, name) ->
                    Artwork(url, name, side, CoverRadius, Modifier.graphicsLayer {
                        shadowElevation = CoverShadow.toPx()
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(CoverRadius.dp)
                    })
                }
            }
        }
        if (transport != null) CompositionLocalProvider(LocalGlassSource provides source) {
            Box(Modifier.align(Alignment.BottomCenter).then(goneBy)) { transport() }
        }
    }
}

@Composable
internal fun PublisherControls(lib: Library, session: PublisherSession, stage: PlayerStage, handle: Modifier, wash: CoverWash) {
    val episode = session.episode ?: return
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
            PlayerBar(handle, stage, { session.showControls = false })
            PublisherBody(lib, session, episode, stage, wash, feed, transcript != null)
        }
    }
    var last by remember { mutableStateOf(PublisherSheet.Speed) }
    session.sheet?.let { open -> SideEffect { last = open } }
    val sheet = session.sheet ?: last
    val close = { session.sheet = null }
    CompositionLocalProvider(LocalGlassSource provides own) { LiquidSheet(session.sheet != null, close, tr(sheet.title),
        if (sheet == PublisherSheet.Speed || sheet == PublisherSheet.Timer) SheetSize.Fit else SheetSize.Large) {
        SheetPages(sheet, false) { page -> when (page) {
            PublisherSheet.Notes -> if (feed != null) ShowNotes(lib, feed, if (session.durationMs > 0) session::seek else null)
            PublisherSheet.Transcript -> if (transcript != null) PublisherTranscript(lib, transcript, { session.positionMs }, session::seek, session)
            PublisherSheet.Speed -> PublisherSpeed(session)
            PublisherSheet.Timer -> TimerChoices(session.sleepUntil, null, lib.lastSleepTimer.takeIf { it > 0 } ?: 0, {
                session.pausedByTimer = false
                session.sleepUntil += it * 60_000L
            }) { minutes ->
                lib.rememberSleepTimer(minutes)
                val resume = minutes > 0 && session.pausedByTimer
                session.pausedByTimer = false
                session.sleepUntil = if (minutes == 0) 0L else SystemClock.elapsedRealtime() + minutes * 60_000L
                if (resume && !session.playing) session.request(true)
                close()
            }
        } }
    } }
}

@Composable
private fun PublisherBody(lib: Library, session: PublisherSession, episode: PublisherEpisode, stage: PlayerStage, wash: CoverWash,
    feed: Episode?, hasTranscript: Boolean) {
    val keys: @Composable () -> Unit = {
        Transport(lib.classicPlayer, session.playing, session.preparing, session.durationMs > 0, { session.request(!session.playing) },
            { session.skip(-10_000) }, { session.skip(30_000) })
    }
    PlayerLayout(Modifier, stage, lib.classicPlayer, { side ->
        CoverStage(episode.art, episode.show, side, stage, wash, keys.takeIf { !lib.classicPlayer })
    }, {
        Tool({ session.sheet = PublisherSheet.Speed }, tr(R.string.speed_is, rateLabel(session.rate)), active = session.rate != 1f) {
            SwapText(rateLabel(session.rate), style = type.titleMedium.copy(fontFeatureSettings = "tnum"))
        }
        TimerTool(session.sleepUntil) { session.sheet = PublisherSheet.Timer }
        if (session.durationMs > 0) Tool({ session.seek(0) }, tr(R.string.from_start)) { Icon(Icons.Rounded.Refresh, null) }
        if (feed != null && feed.showNotes.isNotBlank()) Tool({ session.sheet = PublisherSheet.Notes }, tr(R.string.show_notes)) { Icon(Icons.Rounded.Info, null) }
        if (hasTranscript) Tool({ session.sheet = PublisherSheet.Transcript }, tr(R.string.transcript)) { Icon(Icons.Rounded.Subtitles, null) }
    }) {
        val saved = episode.page in lib.links
        Text(episode.title, Modifier.fillMaxWidth().padding(top = 8.dp), style = if (lib.classicPlayer) BoldTitle else type.titleLarge, maxLines = if (LocalLowPlayer.current) 1 else 4, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(fields("FAZ+", episode.show), Modifier.weight(1f), color = ink.primary, style = type.titleSmall)
            Row(Modifier.offset(x = 14.dp)) {
                if (feed != null) DownloadButton(lib, feed, publicEdition = true)
                Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    if (saved) tr(R.string.unsave_episode) else tr(R.string.plus_save),
                    if (saved) ink.primary else ink.onSurfaceVariant) { lib.toggleLink(episode) }
            }
        }
        if (session.durationMs > 0) PublisherTimeline(session, feed)
        if (lib.classicPlayer) keys()
    }
}

internal enum class PublisherSheet(@param:StringRes val title: Int) { Notes(R.string.show_notes), Transcript(R.string.transcript), Speed(R.string.speed), Timer(R.string.sleep_timer) }

/** The classic player speaks up: a heavier, tighter title. */
internal val BoldTitle @Composable get() = type.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
    fontSize = if (LocalLowPlayer.current) 22.sp else 25.sp, lineHeight = 30.sp, letterSpacing = (-.6).sp)

/** The small controls of both players: one line straight on the page, its outer symbols in line with the bar. */
@Composable
internal fun ToolRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.layout { measurable, constraints ->
        val over = 11.dp.roundToPx()
        val row = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * over, maxWidth = constraints.maxWidth + 2 * over))
        layout(constraints.maxWidth, row.height) { row.place(-over, 0) }
    }.padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically, content)

@Composable
private fun PublisherTimeline(session: PublisherSession, feed: Episode?) {
    val chapters = remember(feed?.id, feed?.showNotes, session.durationMs) {
        if (feed == null) emptyList() else parseChapters(feed.showNotes, session.durationMs)
    }
    SeekRow(
        position = { session.positionMs },
        durationMs = session.durationMs,
        key = session,
        chapters = chapters,
        onChapters = if (chapters.isNotEmpty()) ({ session.sheet = PublisherSheet.Notes }) else null,
        seek = { session.seek(it) },
    )
}

/** Normalized 0..1 positions for chapter starts and user time marks along an episode timeline. */
internal fun timelineTicks(chapters: List<Chapter>, markTimes: List<Long>, durationMs: Long): List<Float> {
    if (durationMs <= 0L) return emptyList()
    val total = durationMs.toFloat()
    val times = LinkedHashSet<Long>(chapters.size + markTimes.size)
    for (c in chapters) if (c.startMs in 1L until durationMs) times += c.startMs
    for (m in markTimes) if (m in 1L until durationMs) times += m
    return times.map { (it / total).coerceIn(0f, 1f) }
}

/** The glass slider with the time gone and the time left. The handle follows the finger until it is let go. */
@Composable
internal fun SeekRow(
    position: () -> Long,
    durationMs: Long,
    key: Any,
    chapters: List<Chapter> = emptyList(),
    markTimes: List<Long> = emptyList(),
    onChapters: (() -> Unit)? = null,
    seek: (Long) -> Unit,
) {
    var drag by remember(key) { mutableStateOf<Float?>(null) }
    // Read here, so a tick of the clock redraws this row and not the whole page.
    val positionMs = position()
    val total = durationMs.coerceAtLeast(1)
    val ratio = drag ?: (positionMs.toFloat() / total).coerceIn(0f, 1f)
    val at = drag?.let { (it * total).toLong() } ?: positionMs
    val latest by rememberUpdatedState(seek)
    val length by rememberUpdatedState(total)
    val ticks = remember(chapters, markTimes, total) { timelineTicks(chapters, markTimes, total) }
    val activeChapter = if (chapters.isNotEmpty()) currentChapter(chapters, at) else null
    Column(Modifier.fillMaxWidth()) {
        GlassSlider(ratio, { drag = it }, tr(R.string.position), tickMarks = ticks, onFinished = {
            drag?.let { latest((it * length).toLong()) }
            drag = null
        })
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val figures = type.labelMedium.copy(fontFeatureSettings = "tnum")
            Text(clock(at), style = figures, color = ink.onSurfaceVariant)
            if (activeChapter != null) {
                Text(
                    activeChapter.title,
                    Modifier.weight(1f).padding(horizontal = 12.dp).then(
                        if (onChapters != null) Modifier.clickable(
                            remember { MutableInteractionSource() }, null,
                            onClickLabel = tr(R.string.chapters), role = Role.Button
                        ) { Haptics.play(Buzz.Tap); onChapters() }
                        else Modifier
                    ),
                    style = type.labelMedium,
                    color = ink.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            Text("−" + clock(total - at), style = figures, color = ink.onSurfaceVariant)
        }
    }
}

/** The cover above everything else, or beside it on a phone held sideways. */
@Composable
internal fun PlayerLayout(modifier: Modifier, stage: PlayerStage, classic: Boolean, cover: @Composable (Int) -> Unit,
    tools: @Composable RowScope.() -> Unit, rest: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val height = maxHeight
        // How far the transport reaches below the cover.
        val under = if (classic) 0.dp else TransportHeight / 2
        if (maxWidth >= 620.dp && height < 430.dp) {
            Row(Modifier.widthIn(max = 920.dp).fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                // As wide as the transport with a key pressed, so nothing reaches over the edge.
                Box(Modifier.width(288.dp).padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
                    cover((height - under - 44.dp).value.toInt().coerceIn(120, 300))
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CompositionLocalProvider(LocalLowPlayer provides true) { rest() }
                    ToolRow(tools)
                }
            }
        } else {
            // What stands below keeps its room. The cover is as large as that leaves it, so nothing slides off the screen.
            var words by remember { mutableIntStateOf(0) }
            var line by remember { mutableIntStateOf(0) }
            val room = height - 18.dp - 24.dp - under - 12.dp - with(LocalDensity.current) { (words + line).toDp() }
            val side = minOf(coverSide(minOf(maxWidth, 520.dp), height), room.value.toInt()).coerceAtLeast(150)
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height)
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                // What is left over goes above the cover, over the title and over the tools, not into one hole.
                val spare = (room - side.dp).coerceIn(0.dp, 160.dp)
                Box(Modifier.padding(top = spare * .25f)) { cover(side) }
                // One group below the cover, so it can move with it. At least as tall as what the cover leaves.
                val left = height - 18.dp - side.dp - 24.dp - under - spare * .25f
                Column(Modifier.fillMaxWidth().followCover(stage).heightIn(min = left.coerceAtLeast(0.dp)),
                    Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                    Spacer(Modifier)
                    Column(Modifier.fillMaxWidth().onSizeChanged { words = it.height },
                        horizontalAlignment = Alignment.CenterHorizontally, content = rest)
                    Box(Modifier.onSizeChanged { line = it.height }) { ToolRow(tools) }
                }
            }
        }
    }
}

internal fun coverSide(width: Dp, height: Dp) =
    minOf(width - 48.dp, height * .54f, 420.dp).value.toInt().coerceAtLeast(150)

/** One grip in the middle. The whole bar pulls the player down, and a tap on the grip folds it away. */
@Composable
internal fun PlayerBar(handle: Modifier, stage: PlayerStage, minimize: () -> Unit, beside: (@Composable () -> Unit)? = null) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    // Bends downwards while it is touched or pulled, pointing where the player goes.
    val bend = animateFloatAsState(if (pressed && !reduced) 1f else 0f, if (reduced) snap() else spring(.5f, 420f), label = "grip")
    val color = ink.onSurface.copy(alpha = .38f)
    Box(handle.fillMaxWidth().goneBy(stage, .9f, .78f), contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.clickable(source, null, onClickLabel = tr(R.string.close), role = Role.Button) { Haptics.play(Buzz.Tap); minimize() }
            .semantics { contentDescription = tr(R.string.player_minimise) }.size(120.dp, 44.dp)) {
            val wide = 21.dp.toPx()
            val deep = (3.5.dp.toPx() + 6.dp.toPx() * bend.value.coerceAtLeast(0f) +
                26.dp.toPx() * (1f - stage.progress).coerceIn(0f, .2f))
            val top = center.y - deep / 2f
            drawPath(Path().apply {
                moveTo(center.x - wide, top); lineTo(center.x, top + deep); lineTo(center.x + wide, top)
            }, color, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Never reaches under the grip, however long a name gets.
        if (beside != null) Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f).widthIn(min = 60.dp))
            Spacer(Modifier.width(72.dp))
            Box(Modifier.weight(1f).padding(end = 12.dp), contentAlignment = Alignment.CenterEnd) { beside() }
        }
    }
}
