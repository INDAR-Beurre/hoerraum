package de.hoerraum

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate

/** How long something played on each day, by the number of the day. Older days are dropped. */
internal fun Map<Long, Long>.listened(day: Long, ms: Long, keep: Int = 60): Map<Long, Long> =
    (this + (day to (this[day] ?: 0L) + ms.coerceAtLeast(0L))).filterKeys { it > day - keep && it <= day }

/** The last seven days, today at the end. */
internal fun Map<Long, Long>.lastWeek(day: Long): List<Long> = (6 downTo 0).map { this[day - it] ?: 0L }

internal fun encodeDays(days: Map<Long, Long>) = days.entries.joinToString(";") { "${it.key}:${it.value}" }

internal fun decodeDays(text: String?): Map<Long, Long> = text.orEmpty().split(';').mapNotNull { part ->
    val day = part.substringBefore(':').toLongOrNull()
    val ms = part.substringAfter(':', "").toLongOrNull()
    if (day == null || ms == null || ms < 0) null else day to ms
}.toMap()

/** Counted on the device and never sent anywhere. Real time, so 2x speed counts what the ears spent on it. */
internal object ListeningWeek {
    private const val KEY = "listened"
    private var loaded = false
    var days by mutableStateOf<Map<Long, Long>>(emptyMap())
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("listening", Context.MODE_PRIVATE)

    /** Both the player's service and the page in front run on the main thread. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        days = decodeDays(prefs(context).getString(KEY, null))
    }

    fun add(context: Context, ms: Long) {
        // A longer gap than between two checks means the device slept, and nobody listened.
        if (ms !in 1L..30_000L) return
        load(context)
        days = days.listened(LocalDate.now().toEpochDay(), ms)
        prefs(context).edit().putString(KEY, encodeDays(days)).apply()
    }
}
