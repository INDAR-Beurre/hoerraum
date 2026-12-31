package de.hoerraum

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.*
import de.hoerraum.theme.Wallpaper
import de.hoerraum.theme.accents
import de.hoerraum.theme.CoverColours
import de.hoerraum.theme.accentColor
import de.hoerraum.motion.LocalReducedMotion
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import de.hoerraum.ui.*

@Composable
internal fun SettingsPanel(lib: Library, nav: Pages, dismiss: () -> Unit) {
    PanelColumn {
        Group(tr(R.string.appearance)) {
            Card {
                Options(listOf(tr(R.string.theme_system), tr(R.string.theme_light), tr(R.string.theme_dark)), lib.night, inset = 12.dp, click = lib::appearance)
                ColourRows(lib)
            }
            Card { PlayerChoice(lib) }
            if (Haptics.available) VibrationRows(lib)
            LinkRow(tr(R.string.glass), if (LocalGlassLook.current.refracts) "Liquid Glass" else tr(R.string.glass_plain)) { nav.deeper(Panel.Glass) }
        }
        Group(tr(R.string.playback)) {
            LinkRow(tr(R.string.speed), rateLabel(lib.defaultSpeed)) { nav.deeper(Panel.Speed) }
            SwitchRow("Voice Boost", lib.voiceBoost, lib::toggleVoiceBoost)
            SwitchRow(tr(R.string.skip_silence), lib.silence, lib::toggleSilence)
            SwitchRow(tr(R.string.auto_continue), lib.autoQueue, lib::toggleAutoQueue)
        }
        Group(tr(R.string.episodes)) {
            val ask = rememberNewsRequest(lib, insist = true)
            SwitchRow(tr(R.string.news_notify), lib.news) {
                val on = !lib.news
                lib.changeNews(on)
                if (on && !lib.news) ask()
            }
            SwitchRow(tr(R.string.hide_heard), lib.hideHeard, lib::toggleHideHeard)
            SwitchRow(tr(R.string.auto_heard), lib.autoHeard, lib::toggleAutoHeard)
            SwitchRow(tr(R.string.today_downloads), lib.todayDownloads, lib::toggleTodayDownloads)
            SwitchRow(tr(R.string.wifi_only_downloads), lib.wifiOnlyDownloads, lib::toggleWifiOnlyDownloads)
            LinkRow(tr(R.string.swipes), if (lib.swipeEnabled) "${tr(lib.swipeStart.label)} · ${tr(lib.swipeEnd.label)}" else tr(R.string.off)) { nav.deeper(Panel.Swipe) }
        }
        Group("Hörraum") {
            LinkRow(if (lib.syncing) tr(R.string.refreshing) else tr(R.string.refresh), "") { lib.refresh(); dismiss() }
            LinkRow(tr(R.string.plus_open), "") { nav.openFaz(FAZ_PODCASTS) }
            // Android keeps the choice itself, so its settings and Hörraum never disagree.
            if (Build.VERSION.SDK_INT >= 33) {
                val context = LocalContext.current
                val own = Words.locale
                LinkRow(tr(R.string.app_language), own.getDisplayLanguage(own).replaceFirstChar { it.titlecase(own) }) {
                    try { context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
                    catch (_: Exception) { }
                }
            }
            val app = LocalContext.current.applicationContext
            var covers by remember { mutableStateOf(CarRoom.isOn(app)) }
            SwitchRow(tr(R.string.car_covers), covers) { covers = !covers; CarRoom.turn(app, covers) }
            LinkRow(tr(R.string.version_licences), BuildConfig.VERSION_NAME) { nav.deeper(Panel.Licenses) }
        }
    }
}

/** Both players as small pictures of themselves. */
@Composable
private fun PlayerChoice(lib: Library) {
    Text(tr(R.string.player), Modifier.padding(start = 16.dp, top = 12.dp), style = type.titleSmall)
    Row(Modifier.fillMaxWidth().padding(12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(false to tr(R.string.glass), true to tr(R.string.player_classic)).forEach { (classic, name) ->
            val chosen = lib.classicPlayer == classic
            val shape = RoundedCornerShape(12.dp)
            val ground = fading(if (chosen) ink.primaryContainer else ink.onSurface.copy(alpha = .05f), chosen)
            val line = fading(if (chosen) ink.onPrimaryContainer else ink.onSurfaceVariant, chosen)
            val key = fading(if (chosen) ink.primary else ink.onSurfaceVariant, chosen)
            val source = remember { MutableInteractionSource() }
            // The small player that is chosen swells once, as if it were picked up.
            val picked = rememberAcknowledgement(chosen)
            Column(Modifier.weight(1f).gives(source).graphicsLayer { val s = if (chosen) .7f + .3f * picked.value else 1f; scaleX = s; scaleY = s }
                .clip(shape).background(ground).glassEdge(shape)
                .selectable(chosen, source, null, role = Role.RadioButton) { Haptics.play(Buzz.On); lib.choosePlayer(classic) }
                .padding(top = 14.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(76.dp, 104.dp)) {
                    fun bar(x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f, color: Color = line, round: Float = h / 2) =
                        drawRoundRect(color, Offset(x.dp.toPx(), y.dp.toPx()), Size(w.dp.toPx(), h.dp.toPx()), CornerRadius(round.dp.toPx()), alpha = alpha)
                    if (classic) {
                        bar(12f, 0f, 52f, 48f, .3f, round = 10f)
                        bar(4f, 56f, 44f, 5f, .8f)
                        bar(4f, 70f, 68f, 3f, .3f); bar(4f, 70f, 24f, 3f, color = key)
                        bar(4f, 82f, 16f, 18f, .45f); bar(23f, 82f, 30f, 18f, color = key, round = 7f); bar(56f, 82f, 16f, 18f, .45f)
                    } else {
                        bar(6f, 0f, 64f, 60f, .3f, round = 12f)
                        bar(10f, 50f, 13f, 19f, color = ground.copy(alpha = 1f)); bar(53f, 50f, 13f, 19f, color = ground.copy(alpha = 1f))
                        bar(10f, 50f, 13f, 19f, .55f); bar(26f, 50f, 24f, 19f, color = key, round = 7f); bar(53f, 50f, 13f, 19f, .55f)
                        bar(4f, 80f, 44f, 5f, .8f)
                        bar(4f, 96f, 68f, 3f, .3f); bar(4f, 96f, 24f, 3f, color = key)
                    }
                }
                Text(name, Modifier.padding(top = 10.dp), style = type.labelLarge, color = line)
            }
        }
    }
}

/** The strength is only offered where the motor can play it. */
@Composable
private fun VibrationRows(lib: Library) {
    val on = lib.haptics > Haptics.Off
    // The last strength stays on the card while it closes.
    var strength by remember { mutableIntStateOf(lib.haptics.coerceAtLeast(1)) }
    if (on) SideEffect { strength = lib.haptics }
    Column {
        SwitchRow(tr(R.string.vibration), on) { lib.changeHaptics(if (on) Haptics.Off else 2) }
        if (Haptics.adjustable) Reveal(on) {
            Column(Modifier.padding(top = 2.dp)) { Card {
                Options(listOf(tr(R.string.vibration_soft), tr(R.string.vibration_medium), tr(R.string.vibration_strong)), (if (on) lib.haptics else strength) - 1, inset = 12.dp) { lib.changeHaptics(it + 1) }
            } }
        }
    }
}

/** Three sources of colour. The palette belongs to the last one and is only there with it. */
@Composable
private fun ColourRows(lib: Library) {
    val sources = listOfNotNull(CoverColours to tr(R.string.colours_cover), (Wallpaper to tr(R.string.colours_phone)).takeIf { Build.VERSION.SDK_INT >= 31 }, "" to tr(R.string.colours_own))
    val chosen = sources.indexOfFirst { it.first == lib.accent }.let { if (it < 0) sources.lastIndex else it }
    Text(tr(R.string.colours), Modifier.padding(start = 16.dp, top = 6.dp), style = type.titleSmall)
    Options(sources.map { it.second }, chosen, inset = 12.dp) { lib.chooseAccent(sources[it].first.ifEmpty { lib.ownAccent }) }
    Reveal(chosen == sources.lastIndex) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                accents.filter { it.first != Wallpaper }.forEach { (id, color) -> Swatch(names[id]?.let { tr(it) } ?: id, color, lib.accent == id) { lib.chooseAccent(id) } }
            }
            HueSlider(lib)
        }
    }
}

private val names = mapOf("" to R.string.violet, "blue" to R.string.blue, "teal" to R.string.teal, "green" to R.string.green,
    "amber" to R.string.yellow, "coral" to R.string.coral, "pink" to R.string.pink)

@Composable
private fun RowScope.Swatch(name: String, color: Color, on: Boolean, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    // The ring closes in on the colour that is taken, and the colour makes room for it.
    val ring = animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = .58f, stiffness = 460f), label = "Ring")
    val line = ink.onSurface
    Canvas(Modifier.weight(1f).height(48.dp).selectable(on, source, null, role = Role.RadioButton) { Haptics.play(Buzz.Tap); click() }
        .semantics { contentDescription = name }.gives(source, .88f)) {
        val at = ring.value
        drawCircle(color, (15.dp - 2.dp * at).toPx())
        if (at > .01f) drawCircle(line, (17.dp + 9.dp * (1f - at)).toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()),
            alpha = at.coerceIn(0f, 1f))
    }
}

/** Any other colour. The whole app follows the finger; the choice is kept when it lifts. */
@Composable
private fun HueSlider(lib: Library) {
    val now = accentColor(lib.accent) ?: accents.first().second
    var hue by remember { mutableFloatStateOf(hueOf(now)) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(now) { if (!held) hue = hueOf(now) }
    fun id(at: Float) = "#%06X".format(Color.hsv(at, .74f, .84f).toArgb() and 0xFFFFFF)
    fun move(x: Float, width: Int) {
        val next = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f) * 359f
        if ((next / 15f).toInt() != (hue / 15f).toInt()) Haptics.play(Buzz.Detent)
        hue = next
        lib.chooseAccent(id(next), keep = false)
    }
    val rainbow = remember { Brush.horizontalGradient(List(13) { Color.hsv((it * 30f).coerceAtMost(359f), .74f, .84f) }) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(44.dp)
        .semantics {
            contentDescription = tr(R.string.hue)
            progressBarRangeInfo = ProgressBarRangeInfo(hue, 0f..359f)
            setProgress { hue = it.coerceIn(0f, 359f); lib.chooseAccent(id(hue)); true }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                // A swipe up or down over it is the sheet being scrolled.
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                if (start == null) {
                    if (currentEvent.changes.none { it.pressed || it.isConsumed }) { move(down.position.x, size.width); lib.chooseAccent(id(hue)) }
                    return@awaitEachGesture
                }
                held = true
                Haptics.play(Buzz.Grab)
                move(start.position.x, size.width)
                horizontalDrag(start.id) { move(it.position.x, size.width); it.consume() }
                held = false
                Haptics.play(Buzz.Drop)
                lib.chooseAccent(id(hue))
            }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(26.dp).background(rainbow, CircleShape))
        val grown = animateFloatAsState(if (held) 1.2f else 1f, spring(.6f, 500f), label = "Farbton")
        Canvas(Modifier.fillMaxSize()) {
            val r = 15.dp.toPx() * grown.value
            val at = Offset((hue / 359f * size.width).coerceIn(15.dp.toPx(), size.width - 15.dp.toPx()), center.y)
            drawCircle(Color.Black.copy(alpha = .16f), r + 1.5.dp.toPx(), at + Offset(0f, 1.dp.toPx()))
            drawCircle(Color.White, r, at)
            drawCircle(Color.hsv(hue, .74f, .84f), r - 4.dp.toPx(), at)
        }
    }
}

private fun hueOf(color: Color): Float = FloatArray(3).also { android.graphics.Color.colorToHSV(color.toArgb(), it) }[0].coerceIn(0f, 359f)

/** A scrap of page under a real bar: every slider shows its effect at once. */
@Composable
internal fun GlassPanel(lib: Library) {
    val look = lib.glass
    val real = LocalGlassLook.current.refracts
    val context = LocalContext.current
    PanelColumn {
        GlassSample(Modifier.gutter().padding(top = 8.dp))
        Group("") {
            if (GlassLook.canRefract) SwitchRow("Liquid Glass", look.liquid) { lib.changeGlass(look.copy(liquid = !look.liquid)) }
            // Off, the glass stays complete on every phone, also on one that is too slow for it.
            if (GlassLook.canRefract) Reveal(look.liquid) {
                SwitchRow(tr(R.string.glass_adapt), Phone.adapts) { Phone.adapt(context, !Phone.adapts) }
            }
            Card {
                Measure(tr(R.string.glass_tint), look.tint, true, { lib.changeGlass(lib.glass.copy(tint = it), false) }) { lib.changeGlass(lib.glass) }
                Measure(tr(R.string.glass_bend), look.bend, real, { lib.changeGlass(lib.glass.copy(bend = it), false) }) { lib.changeGlass(lib.glass) }
                Measure(tr(R.string.glass_blur), look.blur, real, { lib.changeGlass(lib.glass.copy(blur = it), false) }) { lib.changeGlass(lib.glass) }
                Measure(tr(R.string.glass_fringe), look.fringe, real && LocalGlassLook.current.power == Power.Full, { lib.changeGlass(lib.glass.copy(fringe = it), false) }) { lib.changeGlass(lib.glass) }
                Measure(tr(R.string.glass_sway), look.sway, true, { lib.changeGlass(lib.glass.copy(sway = it), false) }) { lib.changeGlass(lib.glass) }
            }
        }
        // Its room is always there, or the sheet would grow under the finger on a slider.
        val changed = look != GlassLook(liquid = look.liquid)
        QuietButton(onClick = { lib.changeGlass(GlassLook(liquid = lib.glass.liquid)) }, Modifier.gutter().pop(changed),
            enabled = changed) { Text(tr(R.string.reset), color = ink.primary) }
    }
}

@Composable
private fun Measure(name: String, value: Float, enabled: Boolean, change: (Float) -> Unit, finish: () -> Unit) {
    Reveal(enabled) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 2.dp)) {
            Row { Text(name, Modifier.weight(1f), style = type.titleSmall)
                // Counts along when the slider is sent back to where it began.
                val shown by animateIntAsState((value * 100).toInt(),
                    if (LocalReducedMotion.current) snap() else spring(1f, 900f), label = name)
                Text("$shown %", style = type.labelMedium.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant) }
            GlassSlider(value, change, name, onFinished = finish)
        }
    }
}

@Composable
private fun GlassSample(modifier: Modifier) {
    val source = remember { GlassSource() }
    val ground = ink.surfaceContainerHigh
    val dots = ink.primary
    Box(modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().glassSource(source) { drawRect(ground) }) {
            val step = 20.dp.toPx()
            var y = step / 2
            while (y < size.height) {
                var x = step / 2
                while (x < size.width) { drawCircle(dots, 2.6.dp.toPx(), Offset(x, y)); x += step }
                y += step
            }
        }
        CompositionLocalProvider(LocalGlassSource provides source) {
            var playing by remember { mutableStateOf(false) }
            GlassTransport(playing, false, true, { playing = !playing }, {}, {})
        }
    }
}

@Composable
internal fun PanelColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).sheetEnd(26.dp), content = content)
}

/** Rows that belong together, as one block under a quiet name. */
@Composable
internal fun Group(name: String, content: @Composable ColumnScope.() -> Unit) {
    if (name.isEmpty()) Spacer(Modifier.height(12.dp))
    else Text(name, Modifier.gutter().padding(start = 4.dp, top = 18.dp, bottom = 8.dp), style = type.labelLarge, color = ink.onSurfaceVariant)
    Column(Modifier.fillMaxWidth().gutter().clip(RoundedCornerShape(14.dp)).glassEdge(RoundedCornerShape(14.dp)), Arrangement.spacedBy(2.dp), content = content)
}

internal val SheetRowShape = RoundedCornerShape(4.dp)

@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(SheetRowShape).background(fillOf(ink.surfaceContainerHigh)).padding(vertical = 4.dp), content = content)

@Composable
internal fun SwitchRow(text: String, checked: Boolean, change: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(SheetRowShape).background(fillOf(ink.surfaceContainerHigh))
        .toggleable(checked, role = Role.Switch) { Haptics.play(if (it) Buzz.On else Buzz.Off); change() }.padding(start = 16.dp, end = 10.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(end = 12.dp, top = 8.dp, bottom = 8.dp), style = type.titleSmall)
        // The row already says what it is and whether it is on.
        Box(Modifier.clearAndSetSemantics { }) { GlassSwitch(checked, { change() }, text) }
    }
}

@Composable
internal fun LinkRow(text: String, value: String, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().clip(SheetRowShape).background(fillOf(ink.surfaceContainerHigh))
        .clickable(source, LocalIndication.current, role = Role.Button, onClick = Haptics.with(action = click)).padding(start = 16.dp, end = 12.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SwapText(text, Modifier.weight(1f).padding(vertical = 8.dp), style = type.titleSmall, maxLines = 2)
        if (value.isNotEmpty()) SwapText(value, Modifier.widthIn(max = 170.dp), style = type.bodyMedium, color = ink.onSurfaceVariant)
        // Leans towards the page it leads to.
        val pressed by source.collectIsPressedAsState()
        val reduced = LocalReducedMotion.current
        val lean = animateFloatAsState(if (pressed && !reduced) 1f else 0f, spring(dampingRatio = .5f, stiffness = 500f), label = "Pfeil")
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp).graphicsLayer { translationX = if (reduced) 0f else 5.dp.toPx() * lean.value }, tint = ink.onSurfaceVariant)
    }
}

@Composable
private fun SpeedControls(rate: Float, top: Float, onRate: (Float) -> Unit) {
    var moving by remember(rate) { mutableStateOf<Float?>(null) }
    val shown = (moving ?: rate).coerceAtMost(top)
    val casting = top <= CAST_MAX_SPEED + 0.01f
    fun step(value: Float) = normalizeSpeed(value, casting)
    Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        SoftIconButton(MinusIcon, tr(R.string.slower), style = SoftButtonStyle.Tonal) { onRate(step(rate - .05f)) }
        Rolling(rateLabel(shown), shown, type.displaySmall)
        SoftIconButton(Icons.Rounded.Add, tr(R.string.faster), style = SoftButtonStyle.Tonal) { onRate(step(rate + .05f)) }
    }
    GlassSlider(shown, { moving = step(it) }, tr(R.string.speed), Modifier.gutter().padding(top = 6.dp), range = MIN_SPEED..top, marks = ((top - MIN_SPEED) * 10).toInt()) {
        moving?.let(onRate)
        moving = null
    }
    Row(Modifier.fillMaxWidth().gutter().padding(top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (preset in quickRates) Choice(rateLabel(preset), kotlin.math.abs(shown - preset) < .01f, Modifier.weight(1f)) { onRate(preset) }
    }
}

@Composable
internal fun SpeedPanel(lib: Library, allowShowOverride: Boolean = false) {
    PanelColumn {
        // Speakers go no faster than twice.
        val top = if (lib.casting) CAST_MAX_SPEED else MAX_SPEED
        val activeShow = if (allowShowOverride) lib.current?.takeUnless { it.local }?.show?.takeIf(::isValidShowKey) else null
        val hasOverride = activeShow != null && lib.showSpeed(activeShow) != null
        val rate = if (activeShow != null) lib.effectiveSpeedFor(activeShow) else lib.defaultSpeed
        SpeedControls(rate, top) { next ->
            if (activeShow != null && hasOverride) lib.setShowRate(activeShow, next)
            else lib.setRate(next)
        }
        Group("") {
            if (activeShow != null) {
                SwitchRow(tr(R.string.only_for_show), hasOverride) {
                    if (hasOverride) lib.setShowRate(activeShow, null)
                    else lib.setShowRate(activeShow, lib.defaultSpeed)
                }
            }
            SwitchRow("Voice Boost", lib.voiceBoost, lib::toggleVoiceBoost)
            SwitchRow(tr(R.string.skip_silence), lib.silence, lib::toggleSilence)
        }
    }
}

@Composable
internal fun ShowSpeedPanel(lib: Library, showName: String) {
    PanelColumn {
        val top = if (lib.casting) CAST_MAX_SPEED else MAX_SPEED
        val custom = lib.showSpeed(showName)
        val hasOverride = custom != null
        val rate = custom ?: lib.defaultSpeed
        Text(showName, Modifier.gutter().padding(bottom = 8.dp), style = type.bodyMedium,
            color = ink.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Options(
            listOf(tr(R.string.speed_default, rateLabel(lib.defaultSpeed)), tr(R.string.speed_custom)),
            if (hasOverride) 1 else 0,
        ) { choice ->
            if (choice == 0) lib.setShowRate(showName, null)
            else if (!hasOverride) lib.setShowRate(showName, lib.defaultSpeed)
        }
        Spacer(Modifier.height(10.dp))
        SpeedControls(rate, top) { lib.setShowRate(showName, it) }
    }
}

@Composable
internal fun TimerPanel(lib: Library, dismiss: () -> Unit) {
    val deadline by SleepTimer.deadline.collectAsState()
    TimerChoices(deadline, deadline < 0, lib.lastSleepTimer, PlaybackService::extendTimer) { minutes ->
        lib.rememberSleepTimer(minutes)
        PlaybackService.timer(minutes)
        dismiss()
    }
}

/** Isolated ticker so second-by-second countdown updates never recompose the preset grid below. */
@Composable
private fun TimerCountdown(deadline: Long) {
    val left = rememberSleepRemaining(deadline)
    // Keeps the last reading visible while Reveal collapses the header.
    val shown = remember { longArrayOf(0L) }
    if (deadline > 0) shown[0] = sleepDisplayMs(left)
    val windingDown = deadline > 0 && left in 1L..SLEEP_FADE_MS
    val color = fading(if (windingDown) ink.primary else ink.onSurface, windingDown)
    Rolling(clock(shown[0]), shown[0].toFloat(), type.displaySmall, color = color)
}

/** [atEnd] is null where an episode stops by itself. */
@Composable
internal fun TimerChoices(deadline: Long, atEnd: Boolean?, lastChoice: Int = 0, extend: (Int) -> Unit, set: (Int) -> Unit) {
    val idle = deadline == 0L
    PanelColumn {
        Reveal(deadline > 0) {
            Row(Modifier.fillMaxWidth().gutter().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TimerCountdown(deadline) }
                SoftButton(onClick = { extend(5) }, style = SoftButtonStyle.Tonal) { Text(tr(R.string.timer_plus_5)) }
            }
        }
        listOf(listOf(5, 10, 15), listOf(30, 45, 60)).forEach { row ->
            Row(Modifier.fillMaxWidth().gutter().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { minutes ->
                    Choice(tr(R.string.minutes, minutes), on = false, Modifier.weight(1f), tall = true, hinted = idle && lastChoice == minutes) { set(minutes) }
                }
            }
        }
        if (atEnd != null) Choice(tr(R.string.timer_end), atEnd, Modifier.fillMaxWidth().gutter(), tall = true, hinted = idle && lastChoice < 0) { set(-1) }
        Reveal(deadline != 0L) {
            Choice(tr(R.string.timer_off), false, Modifier.fillMaxWidth().gutter().padding(top = if (atEnd != null) 6.dp else 0.dp), tall = true) { set(0) }
        }
    }
}

@Composable
internal fun PublisherSpeed(session: PublisherSession) {
    PanelColumn {
        listOf(listOf(.75f, 1f, 1.25f), listOf(1.5f, 1.75f, 2f)).forEach { row ->
            Row(Modifier.fillMaxWidth().gutter().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { rate -> Choice(rateLabel(rate), session.rate == rate, Modifier.weight(1f), tall = true) { session.requestRate(rate) } }
            }
        }
        Reveal(!session.rateAvailable) {
            Text(tr(R.string.faz_no_speed), Modifier.gutter().padding(top = 6.dp), style = type.bodySmall)
        }
    }
}

@Composable
private fun Choice(text: String, on: Boolean, modifier: Modifier, tall: Boolean = false, hinted: Boolean = false, click: () -> Unit) {
    val tone = when {
        on -> 2
        hinted -> 1
        else -> 0
    }
    val ground = fading(when (tone) {
        2 -> ink.primary
        1 -> fillOf(ink.primaryContainer)
        else -> fillOf(ink.surfaceContainerHigh)
    }, tone)
    val words = fading(when (tone) {
        2 -> ink.onPrimary
        1 -> ink.onPrimaryContainer
        else -> ink.onSurface
    }, tone)
    val source = remember { MutableInteractionSource() }
    Box(modifier.gives(source, .94f).clip(RoundedCornerShape(12.dp)).background(ground).glassEdge(RoundedCornerShape(12.dp))
        .selectable(on, source, null, role = Role.Button, onClick = Haptics.with(action = click))
        .heightIn(min = if (tall) 56.dp else 48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(text, style = type.labelLarge.copy(fontFeatureSettings = "tnum"), color = words, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val MinusIcon by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("Minus", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(androidx.compose.ui.graphics.vector.PathData { moveTo(6f, 12f); lineTo(18f, 12f) },
            stroke = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round)
    }.build()
}
