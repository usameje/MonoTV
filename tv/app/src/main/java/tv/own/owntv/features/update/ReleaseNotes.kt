package tv.own.owntv.features.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal enum class NoteKind { HEADING, BULLET, TEXT }

internal data class NoteLine(val kind: NoteKind, val text: String)

/**
 * The lines of a release's notes (its CHANGELOG section): `##` and `###` headings, `-` and `*` bullets, everything
 * else as it is, without the bold marks and the empty lines. Not a Markdown parser.
 */
internal fun noteLines(notes: String): List<NoteLine> = notes.lines().map { it.trim().replace("**", "") }.filter { it.isNotEmpty() }.map { line ->
    when {
        line.startsWith("#") -> NoteLine(NoteKind.HEADING, line.trimStart('#').trim())
        line.startsWith("- ") || line.startsWith("* ") -> NoteLine(NoteKind.BULLET, line.drop(2).trim())
        else -> NoteLine(NoteKind.TEXT, line)
    }
}

@Composable
internal fun ReleaseNotes(notes: String, modifier: Modifier = Modifier) {
    val lines = remember(notes) { noteLines(notes) }
    val style = MonoThemeTokens.typography.body
    val colors = MonoThemeTokens.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
        lines.forEach { line ->
            when (line.kind) {
                NoteKind.HEADING -> MonoText(line.text, style = style.copy(fontWeight = FontWeight.SemiBold), color = colors.onBackground)
                NoteKind.TEXT -> MonoText(line.text, style = style, color = colors.onSurfaceMuted)
                NoteKind.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MonoText("•", style = style, color = colors.onSurfaceMuted)
                    MonoText(line.text, Modifier.weight(1f), style = style, color = colors.onSurfaceMuted)
                }
            }
        }
    }
}
