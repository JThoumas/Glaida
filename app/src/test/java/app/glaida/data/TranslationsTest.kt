package app.glaida.data

import android.app.Application
import android.content.res.Configuration
import app.glaida.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** Lint already fails if a language lacks a text. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TranslationsTest {
    private val res = File("src/main/res")

    /** The tag of each language and its folder. English is in the folder without a language, and Indonesian has its old code there. */
    private val folders = res.listFiles { f -> File(f, "strings.xml").isFile }!!.associateBy {
        when (val name = it.name.removePrefix("values").removePrefix("-")) {
            "" -> "en"
            "in" -> "id"
            else -> name.removePrefix("b+").replace("+", "-").replace("-r", "-")
        }
    }

    /** What each text of a language says, by its name and quantity. */
    private fun texts(folder: File): Map<String, String> = buildMap {
        folder.listFiles { f -> f.name.startsWith("strings") }!!.forEach { file ->
            val all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
            val strings = all.getElementsByTagName("string")
            repeat(strings.length) { (strings.item(it) as Element).let { e -> put(e.getAttribute("name"), e.textContent) } }
            val items = all.getElementsByTagName("item")
            repeat(items.length) {
                (items.item(it) as Element).let { e -> put((e.parentNode as Element).getAttribute("name") + "/" + e.getAttribute("quantity"), e.textContent) }
            }
        }
    }

    @Test fun `the setting has every language that has texts`() {
        assertEquals(folders.keys, AppLanguage.all.map { it.first }.toSet())
    }

    @Test fun `the texts of every language are in the app`() {
        // A language that is missing in localeFilters would be in English.
        AppLanguage.all.forEach { (tag) ->
            val config = Configuration().apply { setLocale(Locale.forLanguageTag(tag)) }
            assertEquals(tag, RuntimeEnvironment.getApplication().createConfigurationContext(config).getString(R.string.language_tag))
        }
    }

    @Test fun `every translation has the same values as the English text`() {
        val value = Regex("""%\d\${'$'}s|%%|%""")
        fun values(text: String) = value.findAll(text).map { it.value }.sorted().toList()
        val english = texts(folders.getValue("en"))
        val wrong = (folders - "en").flatMap { (tag, folder) ->
            texts(folder).filter { (name, text) ->
                // English has no form for "many".
                values(text) != values(english[name] ?: english.getValue(name.substringBefore('/') + "/other"))
            }.map { (name, text) -> "$tag $name: $text" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `the screens have no texts of their own`() {
        // Examples of what can be typed, which are the same in every language.
        val examples = setOf("%(uploader)s - %(title).200B", "Music/Lo-fi", "-f bestaudio -x --audio-format flac", "-x --audio-format flac")
        val text = Regex("""\bText\(\s*(?:text = )?"((?:[^"\\]|\\.)*)"""")
        val found = File("src/main/java/app/glaida/ui").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            text.findAll(file.readText()).map { it.groupValues[1] }
                // What is put into a text can be a name.
                .filter { it !in examples && Regex("""\p{L}{2,}""").containsMatchIn(it.replace(Regex("""\$\{.*\}|\$\w+"""), "")) }
                .map { "${file.name}: $it" }
        }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
