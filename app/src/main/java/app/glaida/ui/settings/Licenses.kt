package app.glaida.ui.settings

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.glaida.R
import app.glaida.ui.common.GroupCard
import app.glaida.ui.common.PageScaffold
import app.glaida.ui.common.RowScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where app/build.gradle.kts puts LICENSE, NOTICES and the files from the licenses folder. */
private const val DIR = "legal"

@Composable
private fun titleOf(file: String) = when (file) {
    "LICENSE" -> "GNU General Public License"
    "NOTICES" -> stringResource(R.string.third_party_notices)
    else -> file
}

@Composable
internal fun LicensesPage(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val texts = remember { ctx.assets.list(DIR).orEmpty().filter { it.endsWith(".txt") }.sortedBy { it.lowercase() } }
    GroupCard {
        RowScaffold(titleOf("LICENSE"), stringResource(R.string.version_number, 3), onClick = { onOpen("LICENSE") })
        RowScaffold(titleOf("NOTICES"), onClick = { onOpen("NOTICES") })
    }
    GroupCard(stringResource(R.string.license_texts)) {
        texts.forEach { RowScaffold(it, onClick = { onOpen(it) }) }
    }
}

@Composable
fun LicenseTextScreen(file: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val paragraphs by produceState(emptyList<String>(), file) {
        value = withContext(Dispatchers.IO) { reflow(ctx.assets.open("$DIR/$file").bufferedReader().use { it.readText() }) }
    }
    PageScaffold(titleOf(file), onBack) {
        paragraphs.forEach { SelectionContainer { Text(it, style = MaterialTheme.typography.bodyMedium) } }
    }
}

/**
 * Splits a text that is wrapped at about 80 columns into paragraphs that fit any screen. A line continues the one
 * above it when that one is long and this one starts with a letter; lists, headings and addresses keep their lines.
 */
internal fun reflow(text: String): List<String> = text.replace("\r", "").replace('\u000c', '\n').split(Regex("\n[ \t]*\n")).mapNotNull { block ->
    val out = StringBuilder()
    var previous = ""
    block.lines().filter { it.isNotBlank() }.forEach { line ->
        val words = line.trim()
        val continues = previous.length >= 55 && previous.any(Char::isLetter) && words[0].isLetter() && !words.startsWith("Copyright")
        if (continues) out.append(' ').append(words)
        else {
            if (out.isNotEmpty()) out.append('\n')
            // A deep indent is a centered title.
            out.append(if (line.length - line.trimStart().length > 8) words else line.trimEnd())
        }
        previous = line.trimEnd()
    }
    out.toString().ifEmpty { null }
}
