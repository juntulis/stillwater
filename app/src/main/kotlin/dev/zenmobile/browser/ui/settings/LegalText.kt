package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A heading, a paragraph or an entry of a list. */
internal data class LegalBlock(
    val text: String,
    val heading: Boolean = false,
)

/** What is in a file of `legal/`, without its title. Its lines are as long as the screen allows, not as in the file. */
internal fun legalBlocks(file: String): List<LegalBlock> =
    file
        .replace("\r\n", "\n")
        .replace("\n- ", "\n\n- ")
        .split(BLANK_LINES)
        .map { paragraph -> paragraph.lines().joinToString(" ") { it.trim() }.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("# ") }
        .map {
            when {
                it.startsWith("## ") -> LegalBlock(it.removePrefix("## "), heading = true)
                it.startsWith("- ") -> LegalBlock("• ${it.removePrefix("- ")}")
                else -> LegalBlock(it)
            }
        }

private val BLANK_LINES = Regex("""\n\s*\n""")

/** One of the files the repository has in `legal/`. */
@Composable
internal fun LegalText(name: String) {
    val context = LocalContext.current
    val blocks = remember(name) { legalBlocks(context.assets.open(name).bufferedReader().use { it.readText() }) }
    SelectionContainer {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            blocks.forEach {
                if (it.heading) {
                    Text(it.text, Modifier.padding(top = 10.dp).semantics { heading() }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Text(it.text, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}
