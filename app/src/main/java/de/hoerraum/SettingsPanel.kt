package de.hoerraum

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import de.hoerraum.ui.*

@Composable
internal fun SettingsPanel(lib: Library, nav: Pages, dismiss: () -> Unit) {
    PanelColumn {
        Group("Darstellung") {
            Card {
                Options(listOf("System", "Hell", "Dunkel"), lib.night, inset = 12.dp, click = lib::appearance)
                AccentRow(lib)
            }
            if (Haptics.available) VibrationRows(lib)
            LinkRow("Glas", if (lib.glass.refracts) "Liquid Glass" else "Schlicht") { nav.deeper(Panel.Glass) }
        }
        Group("Wiedergabe") {
            LinkRow("Geschwindigkeit", rateLabel(lib.speed)) { nav.deeper(Panel.Speed) }
            SwitchRow("Voice Boost", lib.voiceBoost, lib::toggleVoiceBoost)
            SwitchRow("Stille überspringen", lib.silence, lib::toggleSilence)
            SwitchRow("Automatisch weiterspielen", lib.autoQueue, lib::toggleAutoQueue)
        }
        Group("Folgen") {
            val ask = rememberNewsRequest(lib, insist = true)
            SwitchRow("Neue Folgen melden", lib.news) {
                val on = !lib.news
                lib.changeNews(on)
                if (on && !lib.news) ask()
            }
            SwitchRow("Gehörte auf Heute ausblenden", lib.hideHeard, lib::toggleHideHeard)
            SwitchRow("Ältere automatisch als gehört", lib.autoHeard, lib::toggleAutoHeard)
            SwitchRow("Download-Knopf auf Heute", lib.todayDownloads, lib::toggleTodayDownloads)
            LinkRow("Wischgesten", if (lib.swipeEnabled) "${lib.swipeStart.label} · ${lib.swipeEnd.label}" else "Aus") { nav.deeper(Panel.Swipe) }
        }
        Group("Hörraum") {
            LinkRow(if (lib.syncing) "Aktualisierung läuft …" else "Folgen aktualisieren", "") { lib.refresh(); dismiss() }
            LinkRow("FAZ+ öffnen", "") { nav.openFaz(FAZ_PODCASTS) }
            LinkRow("Version und Lizenzen", BuildConfig.VERSION_NAME) { nav.deeper(Panel.Licenses) }
        }
    }
}

/** The strength is only offered where the motor can play it. */
@Composable
private fun VibrationRows(lib: Library) {
    val on = lib.haptics > Haptics.Off
    SwitchRow("Vibration", on) { lib.changeHaptics(if (on) Haptics.Off else 2) }
    if (on && Haptics.adjustable) Card {
        Options(listOf("Sanft", "Mittel", "Stark"), lib.haptics - 1, inset = 12.dp) { lib.changeHaptics(it + 1) }
    }
}

@Composable
private fun AccentRow(lib: Library) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp)) {
        accents.forEach { (id, color) ->
            val on = lib.accent == id
            val name = when (id) {
                "" -> "Violett"; Wallpaper -> "Farben des Hintergrundbilds"; "blue" -> "Blau"; "teal" -> "Petrol"
                "green" -> "Grün"; "amber" -> "Gelb"; "coral" -> "Koralle"; else -> "Pink"
            }
            Box(Modifier.weight(1f).height(48.dp).selectable(on, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { Haptics.play(Buzz.Tap); lib.chooseAccent(id) }
                .semantics { contentDescription = name }.wrapContentSize().size(36.dp)
                .border(2.dp, if (on) ink.onSurface else Color.Transparent, CircleShape).padding(5.dp), contentAlignment = Alignment.Center) {
                if (id == Wallpaper) {
                    val parts = listOf(ink.primary, ink.primaryContainer, ink.tertiary)
                    Canvas(Modifier.fillMaxSize()) {
                        parts.forEachIndexed { i, part -> drawArc(part, -90f + i * 120f, 120f, true) }
                    }
                } else Box(Modifier.fillMaxSize().background(color, CircleShape))
            }
        }
    }
}

/** A scrap of page under a real bar: every slider shows its effect at once. */
@Composable
internal fun GlassPanel(lib: Library) {
    val look = lib.glass
    PanelColumn {
        GlassSample(Modifier.gutter().padding(top = 8.dp))
        Group("") {
            if (GlassLook.canRefract) SwitchRow("Liquid Glass", look.liquid) { lib.changeGlass(look.copy(liquid = !look.liquid)) }
            Card {
                Measure("Deckkraft", look.tint, true, { lib.changeGlass(lib.glass.copy(tint = it), false) }) { lib.changeGlass(lib.glass) }
                Measure("Brechung", look.bend, look.refracts, { lib.changeGlass(lib.glass.copy(bend = it), false) }) { lib.changeGlass(lib.glass) }
                Measure("Unschärfe", look.blur, look.refracts, { lib.changeGlass(lib.glass.copy(blur = it), false) }) { lib.changeGlass(lib.glass) }
                Measure("Farbsaum", look.fringe, look.refracts, { lib.changeGlass(lib.glass.copy(fringe = it), false) }) { lib.changeGlass(lib.glass) }
                Measure("Wackeln der Regler", look.sway, true, { lib.changeGlass(lib.glass.copy(sway = it), false) }) { lib.changeGlass(lib.glass) }
            }
        }
        QuietButton(onClick = { lib.changeGlass(GlassLook(liquid = lib.glass.liquid)) }, Modifier.gutter(),
            enabled = look != GlassLook(liquid = look.liquid)) { Text("Zurücksetzen") }
    }
}

@Composable
private fun Measure(name: String, value: Float, enabled: Boolean, change: (Float) -> Unit, finish: () -> Unit) {
    if (!enabled) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 2.dp)) {
        Row { Text(name, Modifier.weight(1f), style = type.titleSmall)
            Text("${(value * 100).toInt()} %", style = type.labelMedium.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant) }
        GlassSlider(value, change, name, onFinished = finish)
    }
}

@Composable
private fun GlassSample(modifier: Modifier) {
    val source = remember { GlassSource() }
    val ground = ink.surfaceContainerHigh
    val dots = ink.primary
    Box(modifier.fillMaxWidth().height(150.dp).clip(SmoothShape(24.dp)), contentAlignment = Alignment.Center) {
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
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 26.dp), content = content)
}

/** Rows that belong together, as one block under a quiet name. */
@Composable
internal fun Group(name: String, content: @Composable ColumnScope.() -> Unit) {
    if (name.isEmpty()) Spacer(Modifier.height(12.dp))
    else Text(name, Modifier.gutter().padding(start = 4.dp, top = 18.dp, bottom = 8.dp), style = type.labelLarge, color = ink.onSurfaceVariant)
    Column(Modifier.fillMaxWidth().gutter().clip(SmoothShape(22.dp)).glassEdge(SmoothShape(22.dp)), Arrangement.spacedBy(2.dp), content = content)
}

private val RowShape = SmoothShape(6.dp)

@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RowShape).background(fillOf(ink.surfaceContainerHigh)).padding(vertical = 4.dp), content = content)

@Composable
internal fun SwitchRow(text: String, checked: Boolean, change: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RowShape).background(fillOf(ink.surfaceContainerHigh))
        .toggleable(checked, role = Role.Switch) { Haptics.play(if (it) Buzz.On else Buzz.Off); change() }.padding(start = 16.dp, end = 10.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = type.titleSmall)
        // The row already says what it is and whether it is on.
        Box(Modifier.clearAndSetSemantics { }) { GlassSwitch(checked, { change() }, text) }
    }
}

@Composable
internal fun LinkRow(text: String, value: String, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RowShape).background(fillOf(ink.surfaceContainerHigh))
        .clickable(role = Role.Button, onClick = Haptics.with(action = click)).padding(start = 16.dp, end = 12.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = type.titleSmall)
        if (value.isNotEmpty()) Text(value, Modifier.widthIn(max = 170.dp), style = type.bodyMedium, color = ink.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = ink.onSurfaceVariant)
    }
}

@Composable
internal fun SpeedPanel(lib: Library) {
    PanelColumn {
        var moving by remember { mutableStateOf<Float?>(null) }
        val shown = moving ?: lib.speed
        fun step(value: Float) = (Math.round(value * 20) / 20f).coerceIn(.5f, 3f)
        Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            SoftIconButton(MinusIcon, "Langsamer", style = SoftButtonStyle.Tonal) { lib.setRate(step(lib.speed - .05f)) }
            Text(rateLabel(shown), style = type.displaySmall)
            SoftIconButton(Icons.Rounded.Add, "Schneller", style = SoftButtonStyle.Tonal) { lib.setRate(step(lib.speed + .05f)) }
        }
        GlassSlider(shown, { moving = step(it) }, "Geschwindigkeit", Modifier.gutter().padding(top = 6.dp), range = .5f..3f, marks = 25) {
            moving?.let(lib::setRate)
            moving = null
        }
        Row(Modifier.fillMaxWidth().gutter().padding(top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (rate in listOf(1f, 1.2f, 1.5f, 1.8f, 2f)) Choice(rateLabel(rate), kotlin.math.abs(shown - rate) < .01f, Modifier.weight(1f)) { lib.setRate(rate) }
        }
        Group("") {
            SwitchRow("Voice Boost", lib.voiceBoost, lib::toggleVoiceBoost)
            SwitchRow("Stille überspringen", lib.silence, lib::toggleSilence)
        }
    }
}

@Composable
internal fun TimerPanel(dismiss: () -> Unit) {
    val deadline by SleepTimer.deadline.collectAsState()
    TimerChoices(deadline, deadline < 0, PlaybackService::extendTimer) { PlaybackService.timer(it); dismiss() }
}

/** [atEnd] is null where an episode stops by itself. */
@Composable
internal fun TimerChoices(deadline: Long, atEnd: Boolean?, extend: (Int) -> Unit, set: (Int) -> Unit) {
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(deadline) {
        while (deadline > 0) { now = android.os.SystemClock.elapsedRealtime(); kotlinx.coroutines.delay(500) }
    }
    PanelColumn {
        if (deadline > 0) Row(Modifier.fillMaxWidth().gutter().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(clock(deadline - now), Modifier.weight(1f), style = type.displaySmall.copy(fontFeatureSettings = "tnum"))
            SoftButton(onClick = { extend(5) }, style = SoftButtonStyle.Tonal) { Text("+ 5 Min.") }
        }
        listOf(listOf(5, 10, 15), listOf(30, 45, 60)).forEach { row ->
            Row(Modifier.fillMaxWidth().gutter().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { minutes -> Choice("$minutes Min.", false, Modifier.weight(1f), tall = true) { set(minutes) } }
            }
        }
        Row(Modifier.fillMaxWidth().gutter(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (atEnd != null) Choice("Ende der Folge", atEnd, Modifier.weight(1f), tall = true) { set(-1) }
            if (deadline != 0L) Choice("Ausschalten", false, Modifier.weight(1f), tall = true) { set(0) }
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
        if (!session.rateAvailable) Text("Diese FAZ-Seite erlaubt keine Geschwindigkeitsänderung.",
            Modifier.gutter().padding(top = 6.dp), style = type.bodySmall)
    }
}

@Composable
private fun Choice(text: String, on: Boolean, modifier: Modifier, tall: Boolean = false, click: () -> Unit) {
    val ground by androidx.compose.animation.animateColorAsState(if (on) ink.primary else fillOf(ink.surfaceContainerHigh), label = "Auswahl")
    Box(modifier.clip(SmoothShape(16.dp)).background(ground).glassEdge(SmoothShape(16.dp)).selectable(on, role = Role.Button, onClick = Haptics.with(action = click))
        .heightIn(min = if (tall) 56.dp else 48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(text, style = type.labelLarge, color = if (on) ink.onPrimary else ink.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val MinusIcon by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("Minus", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(androidx.compose.ui.graphics.vector.PathData { moveTo(6f, 12f); lineTo(18f, 12f) },
            stroke = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round)
    }.build()
}
