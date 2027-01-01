package app.glaida.data

import android.content.Context
import android.content.res.Resources
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.text.format.DateUtils
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import app.glaida.R
import java.io.IOException
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

/**
 * A text for the user that gets its language only when it's shown, so what a running download says follows a change of the
 * language. Two texts are equal if they say the same thing. Their values can be texts themselves.
 */
sealed interface UiText {
    /** A text without a translation: a name, a file, or what yt-dlp said. */
    data class Plain(val text: String) : UiText

    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** A text that depends on a number. The number is its first value. */
    data class Count(@PluralsRes val id: Int, val n: Int, val args: List<Any> = emptyList()) : UiText

    data class Joined(val parts: List<UiText>, val separator: String) : UiText

    /** Several [names] in one line. Chinese and Japanese have their own comma for that. */
    data class Names(val names: List<String>) : UiText

    /** A number with [digits] decimals, which some languages write with a comma. */
    data class Number(val value: Double, val digits: Int) : UiText

    /** The name of the language with this [tag], such as "de". */
    data class Language(val tag: String) : UiText

    /** How long before [now] something was, such as "5 minutes ago". From a week on it's the date. */
    data class Ago(val at: Long, val now: Long) : UiText

    fun resolve(res: Resources): String = when (this) {
        is Plain -> text
        // Without values it isn't formatted, so a % in the text is just that.
        is Res -> if (args.isEmpty()) res.getString(id) else res.getString(id, *args.resolved(res))
        is Count -> res.getQuantityString(id, n, *(listOf(n) + args).resolved(res))
        is Joined -> parts.joinToString(separator) { it.resolve(res) }
        is Names -> names.joinToString(res.getString(R.string.list_separator))
        // Not the phone's language: the app may not have it, and then the text around the number is in English.
        is Number -> String.format(res.language, "%.${digits}f", value)
        is Language -> Locale.forLanguageTag(tag).getDisplayName(res.language).ifBlank { tag }
        is Ago -> ago(res)
    }

    /** For notifications and toasts. Screens use [string]. */
    fun text(ctx: Context): String = resolve(AppLanguage.context(ctx).resources)

    companion object {
        operator fun invoke(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())

        fun count(@PluralsRes id: Int, n: Int, vararg args: Any): UiText = Count(id, n, args.toList())

        /** The [parts] that aren't null in one line, or null if there are none. */
        fun joined(vararg parts: UiText?, separator: String = " · "): UiText? = joined(parts.asList(), separator)

        fun joined(parts: List<UiText?>, separator: String = " · "): UiText? = parts.filterNotNull().let {
            if (it.size < 2) it.firstOrNull() else Joined(it, separator)
        }
    }
}

/** Every value becomes a string here. The texts use %1$s also for numbers, so a phone in Arabic doesn't put its digits into an English text. */
private fun List<Any>.resolved(res: Resources): Array<Any> =
    map { if (it is UiText) it.resolve(res) else it.toString() }.toTypedArray()

private val Resources.language: Locale get() = Locale.forLanguageTag(getString(R.string.language_tag))

/** Not Android's [DateUtils.getRelativeTimeSpanString], which only knows the language of the phone. */
private fun UiText.Ago.ago(res: Resources): String {
    // The phone's own order for a date, if its language is that of the app.
    val locale = Locale.getDefault().takeIf { AppLanguage.sameTexts(it, res.language) } ?: res.language
    val time = RelativeDateTimeFormatter.getInstance(ULocale.forLocale(locale))
    val last = RelativeDateTimeFormatter.Direction.LAST
    val passed = now - at
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return when {
        passed < DateUtils.MINUTE_IN_MILLIS -> res.getString(R.string.just_now)
        passed < DateUtils.HOUR_IN_MILLIS ->
            time.format((passed / DateUtils.MINUTE_IN_MILLIS).toDouble(), last, RelativeDateTimeFormatter.RelativeUnit.MINUTES)
        passed < DateUtils.DAY_IN_MILLIS ->
            time.format((passed / DateUtils.HOUR_IN_MILLIS).toDouble(), last, RelativeDateTimeFormatter.RelativeUnit.HOURS)
        passed < DateUtils.WEEK_IN_MILLIS -> when (val days = ChronoUnit.DAYS.between(day(at), day(now))) {
            0L, 1L -> time.format(last, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
            else -> time.format(days.toDouble(), last, RelativeDateTimeFormatter.RelativeUnit.DAYS)
        }
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(at))
    }
}

@Composable
fun UiText.string(): String = resolve(LocalResources.current)

/** Something went wrong, and [text] tells the user what. */
open class UiException(val text: UiText, cause: Throwable? = null) : IOException(text.toString(), cause) {
    constructor(@StringRes id: Int, vararg args: Any) : this(UiText.Res(id, args.toList()))
}

/** What to tell the user about this: a text of the app, or else the message as it is. */
val Throwable.uiText: UiText? get() = if (this is UiException) text else message?.takeIf { it.isNotBlank() }?.let { UiText.Plain(it) }
