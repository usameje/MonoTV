package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.res.stringResource
import tv.own.owntv.ui.shared.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.util.Locale

enum class RatingFilterOption(val minimumRatingX10: Int?) {
    ALL(null),
    SIX(60),
    SEVEN(70),
    SEVEN_AND_HALF(75),
    EIGHT(80),
    ;

    companion object {
        /** The option stored as [minimumRatingX10]; anything unknown is [ALL]. */
        fun fromMinimum(minimumRatingX10: Int?): RatingFilterOption =
            entries.firstOrNull { it.minimumRatingX10 == minimumRatingX10 } ?: ALL
    }
}

@Composable
fun RatingFilterRow(
    selected: RatingFilterOption,
    onSelected: (RatingFilterOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            stringResource(R.string.rating_filter_imdb),
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
        RatingFilterOption.values().forEach { option ->
            RatingFilterChoice(
                option = option,
                selected = option == selected,
                onClick = { onSelected(option) },
            )
        }
    }
}

@Composable
fun RatingFilterEmptyState(
    series: Boolean,
    focusRequester: FocusRequester,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MonoText(
            stringResource(if (series) R.string.rating_filter_no_series else R.string.rating_filter_no_movies),
            style = MonoThemeTokens.typography.body,
            color = colors.onSurfaceMuted,
            textDirection = TextDirection.Content,
        )
        RatingFilterChoice(
            option = RatingFilterOption.ALL,
            selected = false,
            onClick = onReset,
            label = stringResource(R.string.rating_filter_reset),
            modifier = Modifier.focusRequester(focusRequester),
        )
    }
}

@Composable
private fun RatingFilterChoice(
    option: RatingFilterOption,
    selected: Boolean,
    onClick: () -> Unit,
    label: String? = null,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val contentColor = when {
        focused -> colors.onFocus
        selected -> colors.onAccent
        else -> colors.onBackground
    }
    Box(
        modifier
            .background(
                when {
                    focused -> colors.focusFill
                    selected -> colors.accent
                    else -> colors.surfaceVariant
                },
                MonoThemeTokens.shapes.pill,
            )
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = label ?: ratingFilterLabel(option),
            style = MonoThemeTokens.typography.button,
            color = contentColor,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
    }
}

@Composable
private fun ratingFilterLabel(option: RatingFilterOption): String =
    option.minimumRatingX10?.let {
        stringResource(R.string.rating_filter_minimum, formatRatingThreshold(it))
    } ?: stringResource(R.string.rating_filter_all)

internal fun formatRatingThreshold(ratingX10: Int): String =
    String.format(Locale.US, "%.1f", ratingX10 / 10.0).westernDigits()
