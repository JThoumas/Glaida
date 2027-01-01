package app.glaida.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.icu.util.ULocale
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/**
 * The language of the app's texts. Android 13 and later keep the choice themselves, next to the one in Android's settings.
 * Before that it's in a small file of its own, because it's needed before the settings can be read.
 */
object AppLanguage {
    /** Follows the phone. */
    const val SYSTEM = ""

    /** Every language that has a folder with texts, with its own name. Android builds its list from the folders, but only since Android 13. */
    val all = listOf(
        "id" to "Bahasa Indonesia", "de" to "Deutsch", "en" to "English", "es" to "Español", "fr" to "Français", "it" to "Italiano",
        "pt-BR" to "Português (Brasil)", "tr" to "Türkçe", "ru" to "Русский", "ja" to "日本語", "zh-Hans" to "简体中文",
        "zh-Hant" to "繁體中文", "ko" to "한국어",
    )

    /** The phone's first language, whatever the app is set to. */
    @Volatile var phone: Locale = Locale.getDefault()
        private set

    /** The chosen language as a tag like "pt-BR", or [SYSTEM]. */
    fun chosen(ctx: Context): String =
        if (Build.VERSION.SDK_INT >= 33) ctx.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
        else saved(ctx)

    /** The one of [all] that is chosen, or [SYSTEM]. Android's settings can add a country, such as "de-AT". */
    fun current(ctx: Context): String {
        val chosen = chosen(ctx).substringBefore(',').ifEmpty { return SYSTEM }
        return all.firstOrNull { (tag) -> sameTexts(Locale.forLanguageTag(tag), Locale.forLanguageTag(chosen)) }?.first ?: SYSTEM
    }

    /** Whether [a] and [b] are written the same way: "zh-TW" and "zh-Hant" are, but "zh-CN" and "zh-TW" aren't. */
    internal fun sameTexts(a: Locale, b: Locale): Boolean = written(a) == written(b)

    // As a tag, Indonesian is always "id". Some Android versions call it "in" otherwise.
    private fun written(l: Locale) = ULocale.addLikelySubtags(ULocale.forLanguageTag(l.toLanguageTag())).let { it.language to it.script }

    /** Saves the choice. Android 13 and later then restart the screen. Before that the caller has to do it. */
    fun choose(ctx: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= 33) ctx.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        else file(ctx).edit { putString(KEY, tag) }
    }

    /** [ctx] with texts in the chosen language. */
    fun context(ctx: Context): Context {
        val tag = if (Build.VERSION.SDK_INT >= 33) SYSTEM else saved(ctx)
        if (tag == SYSTEM) return ctx
        // Only the language is set. A copy of the current configuration would also keep the night mode and the orientation as they are now.
        return ctx.createConfigurationContext(Configuration().apply { fontScale = 0f; setLocale(Locale.forLanguageTag(tag)) })
    }

    /** Call this when the app starts and when the configuration changes. */
    fun update(ctx: Context) {
        if (Build.VERSION.SDK_INT < 33) { phone = Locale.getDefault(); return }
        phone = ctx.getSystemService(LocaleManager::class.java).systemLocales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        // The phone was updated from Android 12 or older, where the app kept the choice.
        val old = saved(ctx)
        if (old != SYSTEM) {
            file(ctx).edit { remove(KEY) }
            if (chosen(ctx) == SYSTEM) choose(ctx, old)
        }
    }

    private const val KEY = "tag"
    private fun file(ctx: Context) = ctx.getSharedPreferences("language", Context.MODE_PRIVATE)
    private fun saved(ctx: Context) = file(ctx).getString(KEY, SYSTEM) ?: SYSTEM
}
