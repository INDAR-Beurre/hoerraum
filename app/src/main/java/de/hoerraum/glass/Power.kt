package de.hoerraum.glass

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * How much a phone can draw without falling behind. [Light] looks the same at a glance and costs a
 * fraction; with [Plain] the glass is painted.
 */
enum class Power { Plain, Light, Full }

/** A first guess from the hardware, until the app has seen itself run. [clock] is the fastest core in MHz, 0 if unknown. */
internal fun powerGuess(lowRam: Boolean, memory: Long, clock: Int, performanceClass: Int): Power = when {
    lowRam || memory < 2_500_000_000L -> Power.Plain
    performanceClass >= 31 -> Power.Full
    memory < 4_400_000_000L || clock in 1..2450 -> Power.Light
    else -> Power.Full
}

/** Frames of one visit at one level. */
internal data class Pace(val frames: Int = 0, val late: Int = 0) {
    /** Clearly too much for this phone. */
    val behind get() = frames >= 180 && late * 4 > frames
    /** So easily done that there is room for more. */
    val ahead get() = frames >= 900 && late * 33 < frames
}

/** The level after a visit, and the highest one that may still be tried: what was too much once is not tried again. */
internal fun nextPower(now: Power, most: Power, pace: Pace): Pair<Power, Power> = when {
    pace.behind && now > Power.Plain -> Power.entries[now.ordinal - 1].let { it to it }
    pace.ahead && now < most -> Power.entries[now.ordinal + 1] to most
    else -> now to most
}

/**
 * Finds the level by watching how long frames really take. A step that can be seen is only taken when
 * the app is opened the next time, never while somebody is looking.
 */
internal object Phone {
    var power by mutableStateOf(Power.Full)
        private set
    /** False: always everything, however slow. */
    var adapts by mutableStateOf(true)
        private set

    private var level = Power.Full
    private var most = Power.Full
    private var read = false

    private fun store(context: Context) = context.getSharedPreferences("phone", Context.MODE_PRIVATE)

    private fun read(context: Context) {
        if (read) return
        read = true
        val store = store(context)
        adapts = store.getBoolean("adapts", true)
        val version = de.hoerraum.BuildConfig.VERSION_CODE.toLong()
        val known = { name: String -> store.getString(name, null)?.let { saved -> Power.entries.firstOrNull { it.name == saved } } }
        // An update may have become faster, so it is judged anew.
        if (store.getLong("version", 0) != version) {
            level = guess(context)
            most = Power.Full
            store.edit().putLong("version", version).apply()
            keep(context)
        } else {
            level = known("level") ?: guess(context)
            most = known("most") ?: Power.Full
        }
    }

    private fun keep(context: Context) = store(context).edit().putString("level", level.name).putString("most", most.name).apply()

    private fun guess(context: Context): Power {
        val manager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem
        val clock = (0 until Runtime.getRuntime().availableProcessors()).maxOfOrNull { core ->
            runCatching { File("/sys/devices/system/cpu/cpu$core/cpufreq/cpuinfo_max_freq").readText().trim().toInt() / 1000 }.getOrDefault(0)
        } ?: 0
        return powerGuess(manager.isLowRamDevice, memory, clock, if (Build.VERSION.SDK_INT >= 31) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0)
    }

    /** Called whenever the app comes to the front. */
    fun settle(context: Context) {
        read(context)
        val manager = context.getSystemService(PowerManager::class.java)
        val spare = manager.isPowerSaveMode || Build.VERSION.SDK_INT >= 29 && manager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        power = if (!adapts) Power.Full else if (spare) minOf(level, Power.Light) else level
    }

    fun adapt(context: Context, on: Boolean) {
        adapts = on
        store(context).edit().putBoolean("adapts", on).apply()
        settle(context)
    }

    private val watcher by lazy { Handler(HandlerThread("Bildrate").apply { start() }.looper) }
    private var watch: Window.OnFrameMetricsAvailableListener? = null

    /** Counts frames until they say something, then stops looking. */
    fun watch(activity: Activity) {
        rest(activity)
        if (!adapts || power != level) return
        val rate = (if (Build.VERSION.SDK_INT >= 30) activity.display?.refreshRate else null)?.takeIf { it > 20f } ?: 60f
        // Before Android 12 a frame does not know its own deadline. Half a frame more is still caught up unseen.
        val usual = (1.5e9 / rate).toLong()
        val judged = level
        var pace = Pace()
        val listener = Window.OnFrameMetricsAvailableListener { _, frame, _ ->
            if (frame.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            val allowed = if (Build.VERSION.SDK_INT >= 31) maxOf(frame.getMetric(FrameMetrics.DEADLINE), usual) else usual
            pace = Pace(pace.frames + 1, pace.late + if (frame.getMetric(FrameMetrics.TOTAL_DURATION) > allowed) 1 else 0)
            if (pace.behind || pace.ahead) {
                val seen = pace
                activity.runOnUiThread { judge(activity, judged, seen) }
            }
            // One slow start should not weigh on everything after it.
            if (pace.frames >= 1800) pace = Pace()
        }
        watch = listener
        activity.window.addOnFrameMetricsAvailableListener(listener, watcher)
    }

    fun rest(activity: Activity) {
        watch?.let { try { activity.window.removeOnFrameMetricsAvailableListener(it) } catch (_: Exception) { } }
        watch = null
    }

    private fun judge(activity: Activity, judged: Power, pace: Pace) {
        if (judged != level || watch == null) return
        val (next, limit) = nextPower(level, most, pace)
        if (next == level && limit == most) { rest(activity); return }
        level = next
        most = limit
        keep(activity)
        rest(activity)
        // Nobody sees this step, so it helps at once.
        if (power == Power.Full && level == Power.Light) { power = level; watch(activity) }
    }
}
