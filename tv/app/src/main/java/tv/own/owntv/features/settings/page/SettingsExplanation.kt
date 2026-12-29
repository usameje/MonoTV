package tv.own.owntv.features.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.features.settings.SettingFact
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.inPageDirection
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val FACT_LABEL_MAX_WIDTH = 136.dp

@Composable
internal fun SettingsExplanation(row: SettingsRow) = SettingsExplanation(row.icon, row.title, row.help, preview = row.preview)

/** What a setting does, at the end side of the page: a picture of it or its icon, its name and a few plain lines. It takes no focus. */
@Composable
internal fun SettingsExplanation(
    icon: OwnTVIcon,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    preview: (@Composable () -> Unit)? = null,
    facts: List<SettingFact> = emptyList(),
) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Column(modifier.fillMaxWidth()) {
        if (preview != null) {
            preview()
        } else {
            Box(Modifier.size(64.dp).background(colors.surface, MonoThemeTokens.shapes.large), contentAlignment = Alignment.Center) {
                OwnTVIcon(icon, colors.onBackground, Modifier.size(28.dp))
            }
        }
        MonoText(
            title.westernDigits().inPageDirection(), style = type.heading, color = colors.onBackground, modifier = Modifier.padding(top = spacing.lg, bottom = spacing.sm),
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        if (facts.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(bottom = if (text.isNotBlank()) spacing.lg else 0.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                facts.forEach { ExplanationFactRow(it) }
            }
        }
        if (text.isNotBlank()) {
            MonoText(text.westernDigits().inPageDirection(), style = type.body, color = colors.onSurfaceMuted, maxLines = 12, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ExplanationFactRow(fact: SettingFact) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        OwnTVIcon(fact.icon, colors.onSurfaceMuted, Modifier.padding(top = 1.dp).size(18.dp))
        // Measured before the weighted value so a long value wraps instead of pushing the label away.
        MonoText(
            fact.label,
            style = type.body,
            color = colors.onSurfaceMuted,
            modifier = Modifier.widthIn(max = FACT_LABEL_MAX_WIDTH),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MonoText(
            fact.value.westernDigits(),
            style = type.body,
            color = colors.onBackground,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}
