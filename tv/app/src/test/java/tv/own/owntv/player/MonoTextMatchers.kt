package tv.own.owntv.player

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider

/** The bidi isolate marks MonoText puts around a text. */
private val IsolateMarks = Regex("[\u2066-\u2069]")

/** Finds what MonoText shows by the words alone, without its direction marks. */
internal fun hasMonoText(text: String, substring: Boolean = false, ignoreCase: Boolean = false) = SemanticsMatcher("MonoText '$text'") { node ->
    val words = text.replace(IsolateMarks, "")
    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
        val shown = it.text.replace(IsolateMarks, "")
        if (substring) shown.contains(words, ignoreCase) else shown.equals(words, ignoreCase)
    }
}

internal fun SemanticsNodeInteractionsProvider.onNodeWithMonoText(
    text: String,
    substring: Boolean = false,
    ignoreCase: Boolean = false,
    useUnmergedTree: Boolean = false,
): SemanticsNodeInteraction = onNode(hasMonoText(text, substring, ignoreCase), useUnmergedTree)

internal fun SemanticsNodeInteractionsProvider.onAllNodesWithMonoText(
    text: String,
    substring: Boolean = false,
    ignoreCase: Boolean = false,
    useUnmergedTree: Boolean = false,
): SemanticsNodeInteractionCollection = onAllNodes(hasMonoText(text, substring, ignoreCase), useUnmergedTree)
