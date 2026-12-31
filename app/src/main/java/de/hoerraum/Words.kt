package de.hoerraum

import android.content.Context
import android.text.format.DateFormat
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where the texts come from. Tests without Android read the same files themselves. */
interface WordSource {
    fun text(@StringRes id: Int, vararg values: Any): String
    fun count(@PluralsRes id: Int, number: Int): String
    /** The usual order of day, month and year. */
    fun pattern(locale: Locale, withYear: Boolean): String
}

/**
 * Every text of the app, in the language of the phone or the one chosen for Hörraum in Android's settings.
 * English stands in for languages without a translation.
 */
object Words {
    lateinit var source: WordSource

    fun from(app: Context) {
        source = object : WordSource {
            override fun text(id: Int, vararg values: Any) =
                if (values.isEmpty()) app.getString(id) else app.getString(id, *values)
            override fun count(id: Int, number: Int) = app.resources.getQuantityString(id, number, number)
            override fun pattern(locale: Locale, withYear: Boolean): String =
                DateFormat.getBestDateTimePattern(locale, if (withYear) "yMMMd" else "MMMd")
        }
    }

    /** Dates and decimals in the language of the texts, with the habits of the listener's own country where they share it. */
    val locale: Locale get() {
        val language = tr(R.string.language)
        return Locale.getDefault().takeIf { it.language == language } ?: Locale.forLanguageTag(language)
    }

    private class LocaleCache(
        val locale: Locale,
        val comma: Char,
        val short: DateTimeFormatter,
        val long: DateTimeFormatter,
    )
    @Volatile private var cached: LocaleCache? = null

    private fun cache(): LocaleCache {
        val now = locale
        return cached?.takeIf { it.locale == now } ?: LocaleCache(
            now,
            DecimalFormatSymbols.getInstance(now).decimalSeparator,
            DateTimeFormatter.ofPattern(source.pattern(now, false), now),
            DateTimeFormatter.ofPattern(source.pattern(now, true), now),
        ).also { cached = it }
    }

    val comma: Char get() = cache().comma

    fun date(day: LocalDate, withYear: Boolean): String =
        day.format(if (withYear) cache().long else cache().short)
}

fun tr(@StringRes id: Int, vararg values: Any): String = Words.source.text(id, *values)
fun trCount(@PluralsRes id: Int, number: Int): String = Words.source.count(id, number)
