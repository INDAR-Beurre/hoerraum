package de.hoerraum.ui

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import java.util.concurrent.Executors

/** What a touch should feel like. [millis] is how long it keeps lighter ones from cutting it short. */
enum class Buzz(internal val millis: Long, internal val light: Boolean = false) {
    /** One step along something: a slider's marks, the next tab under the finger. */
    Detent(18, light = true),
    /** The finger goes down on a large key, or a sheet passes a height it can rest at. */
    Press(25, light = true),
    Tap(35), Play(110), Pause(60), On(90), Off(70),
    /** Something is picked up, put down, or cannot go further. */
    Grab(70), Drop(45), Edge(60)
}

/** One primitive of a composed effect: its kind, its strength and the pause before it. */
internal class Beat(val primitive: Int, val scale: Float, val delay: Int = 0)

@SuppressLint("InlinedApi")
internal fun notesFor(buzz: Buzz, deep: Boolean): List<Beat> {
    val low = if (deep) Composition.PRIMITIVE_LOW_TICK else Composition.PRIMITIVE_TICK
    val thud = if (deep) Composition.PRIMITIVE_THUD else Composition.PRIMITIVE_CLICK
    return when (buzz) {
        Buzz.Detent -> listOf(Beat(Composition.PRIMITIVE_TICK, .54f))
        Buzz.Press -> listOf(Beat(low, .54f))
        Buzz.Tap -> listOf(Beat(Composition.PRIMITIVE_CLICK, .55f))
        Buzz.Play -> listOf(Beat(Composition.PRIMITIVE_CLICK, .95f), Beat(thud, .4f, 40))
        Buzz.Pause -> listOf(Beat(Composition.PRIMITIVE_CLICK, .8f))
        Buzz.On -> listOf(Beat(Composition.PRIMITIVE_TICK, .6f), Beat(Composition.PRIMITIVE_CLICK, .9f, 50))
        Buzz.Off -> listOf(Beat(Composition.PRIMITIVE_CLICK, .8f), Beat(low, .54f, 45))
        Buzz.Grab -> listOf(Beat(Composition.PRIMITIVE_CLICK, .8f), Beat(low, .7f, 25))
        Buzz.Drop -> listOf(Beat(Composition.PRIMITIVE_CLICK, .7f))
        Buzz.Edge -> listOf(Beat(thud, .6f))
    }
}

/**
 * Every vibration in the app. Good motors play short composed effects at the chosen strength, others
 * the phone's own click and tick. The system's setting for touch vibration still has the last word.
 */
object Haptics {
    const val Off = 0
    const val Strongest = 3
    /** A coarse motor needs this long to come to rest, or a row of marks is only a rattle. */
    private const val Rest = 55L
    private val strengths = floatArrayOf(0f, .45f, .75f, 1f)

    @Volatile private var level = 2
    private var motor: Vibrator? = null
    private var app: Context? = null
    @Volatile private var composes = false
    private var deep = false
    private var until = 0L

    /** Off the main thread: asking the system to vibrate can take longer than a frame. */
    private val queue = Executors.newSingleThreadExecutor { Thread(it, "haptics").apply { isDaemon = true } }

    /** The strength only changes something on a motor that can play composed effects. */
    var adjustable by mutableStateOf(false)
        private set

    /** A phone without a motor has nothing to set. */
    var available by mutableStateOf(true)
        private set

    fun start(context: Context, chosen: Int) {
        level = chosen.coerceIn(Off, Strongest)
        if (app != null) return
        val own = context.applicationContext
        app = own
        queue.execute {
            val found = if (Build.VERSION.SDK_INT >= 31) own.getSystemService(VibratorManager::class.java)?.defaultVibrator
                else own.getSystemService(Vibrator::class.java)
            motor = found?.takeIf { it.hasVibrator() }
            available = motor != null
            if (Build.VERSION.SDK_INT >= 30) {
                composes = motor?.areAllPrimitivesSupported(Composition.PRIMITIVE_CLICK, Composition.PRIMITIVE_TICK) == true
                adjustable = composes
            }
            if (Build.VERSION.SDK_INT >= 31) deep =
                motor?.areAllPrimitivesSupported(Composition.PRIMITIVE_LOW_TICK, Composition.PRIMITIVE_THUD) == true
        }
    }

    fun choose(value: Int) { level = value.coerceIn(Off, Strongest) }

    fun play(buzz: Buzz) {
        val strength = strengths[level]
        if (strength == 0f) return
        val now = SystemClock.uptimeMillis()
        // A new effect ends the one before it. A mark on the way must not swallow the click it follows.
        if (now < until && buzz.light) return
        until = now + if (composes) buzz.millis else maxOf(buzz.millis, Rest)
        queue.execute {
            val motor = motor ?: return@execute
            try {
                val effect = when {
                    Build.VERSION.SDK_INT >= 30 && composes -> composed(buzz, strength)
                    Build.VERSION.SDK_INT >= 29 -> VibrationEffect.createPredefined(when (buzz) {
                        Buzz.Detent, Buzz.Press, Buzz.Tap, Buzz.Drop -> VibrationEffect.EFFECT_TICK
                        Buzz.Grab -> VibrationEffect.EFFECT_HEAVY_CLICK
                        else -> VibrationEffect.EFFECT_CLICK
                    })
                    else -> VibrationEffect.createOneShot(if (buzz == Buzz.Grab) 22 else if (buzz.light) 8 else 12,
                        VibrationEffect.DEFAULT_AMPLITUDE)
                }
                send(motor, effect)
            } catch (_: RuntimeException) {
                // Some makers' motors refuse effects they claim to know. Touch feedback is never worth a crash.
            }
        }
    }

    @RequiresApi(30)
    private fun composed(buzz: Buzz, strength: Float): VibrationEffect {
        val effect = VibrationEffect.startComposition()
        for (note in notesFor(buzz, deep)) effect.addPrimitive(note.primitive, (note.scale * strength).coerceIn(.05f, 1f), note.delay)
        return effect.compose()
    }

    private fun send(motor: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= 33) {
            motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            return
        }
        // Before Android 13 the system leaves its own switch for touch vibration to the app.
        @Suppress("DEPRECATION")
        if (Settings.System.getInt(app?.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
        @Suppress("DEPRECATION")
        motor.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
    }

    /** For what Compose does by itself, such as the long press on a row or a handle in selected text. */
    val feedback = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = play(when (hapticFeedbackType) {
            HapticFeedbackType.LongPress -> Buzz.Grab
            HapticFeedbackType.TextHandleMove, HapticFeedbackType.SegmentTick, HapticFeedbackType.SegmentFrequentTick -> Buzz.Detent
            else -> Buzz.Tap
        })
    }

    /** [action] with a vibration first. */
    fun with(buzz: Buzz = Buzz.Tap, action: () -> Unit): () -> Unit = { play(buzz); action() }
}
