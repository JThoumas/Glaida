package app.glaida.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AppLanguageTest {
    private val ctx get() = RuntimeEnvironment.getApplication()

    @Test fun `it follows the phone until a language is chosen`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.chosen(ctx))
        assertSame(ctx, AppLanguage.context(ctx))
        AppLanguage.choose(ctx, "pt-BR")
        assertEquals("pt-BR", AppLanguage.chosen(ctx))
        assertEquals("pt-BR", AppLanguage.context(ctx).resources.configuration.locales[0].toLanguageTag())
        AppLanguage.choose(ctx, AppLanguage.SYSTEM)
        assertSame(ctx, AppLanguage.context(ctx))
    }

    @Test @Config(qualifiers = "de-land-night") fun `only the language differs from the phone`() {
        val before = ctx.resources.configuration
        AppLanguage.choose(ctx, "fr")
        AppLanguage.update(ctx)
        val now = AppLanguage.context(ctx).resources.configuration
        assertEquals("fr", now.locales[0].language)
        assertEquals(listOf(before.orientation, before.uiMode, before.fontScale), listOf(now.orientation, now.uiMode, now.fontScale))
        assertEquals("de", AppLanguage.phone.language)
    }

    @Test fun `a language with a country is still one of the list`() {
        // Android's own settings can choose these.
        val tags = mapOf(
            "de-AT" to "de", "pt-BR" to "pt-BR", "en-GB,de" to "en", "id" to "id", "in" to "id", "id-ID" to "id",
            "zh-TW" to "zh-Hant", "zh-HK" to "zh-Hant", "zh-Hant-TW" to "zh-Hant", "zh-CN" to "zh-Hans", "zh-Hans-SG" to "zh-Hans",
            "zh" to "zh-Hans", "pl" to AppLanguage.SYSTEM, "" to AppLanguage.SYSTEM,
        )
        tags.forEach { (chosen, shown) ->
            AppLanguage.choose(ctx, chosen)
            assertEquals(shown, AppLanguage.current(ctx))
        }
    }
}
