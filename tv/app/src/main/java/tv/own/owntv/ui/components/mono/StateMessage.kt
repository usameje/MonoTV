package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Nothing to show: an icon, a title, one line of text and, with [actionLabel], a button. */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon = OwnTVIcon.INFO,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    buttonModifier: Modifier = Modifier,
    /** A longer explanation wraps to this many lines. */
    messageLines: Int = 1,
) = StateMessage(
    icon, MonoThemeTokens.colors.onSurfaceMuted, title, message, actionLabel, onAction, modifier, buttonModifier, messageLines,
)

/** Something failed. Give [retryLabel] to offer another try. */
@Composable
fun ErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    retryLabel: String? = null,
    onRetry: () -> Unit = {},
    buttonModifier: Modifier = Modifier,
) = StateMessage(
    OwnTVIcon.WARNING, MonoThemeTokens.colors.error, title, message, retryLabel, onRetry, modifier, buttonModifier,
)

private val MESSAGE_WIDTH = 520.dp

@Composable
private fun StateMessage(
    icon: OwnTVIcon,
    tint: Color,
    title: String,
    message: String,
    buttonLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier,
    buttonModifier: Modifier,
    messageLines: Int = 1,
) {
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Column(
        modifier.padding(spacing.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OwnTVIcon(icon, tint, Modifier.size(48.dp))
        Spacer(Modifier.height(spacing.md))
        MonoText(title, style = typography.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(spacing.xs))
        MonoText(
            message,
            modifier = if (messageLines > 1) Modifier.widthIn(max = MESSAGE_WIDTH) else Modifier,
            style = typography.body,
            color = MonoThemeTokens.colors.onSurfaceMuted,
            textAlign = TextAlign.Center,
            maxLines = messageLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (buttonLabel != null) {
            Spacer(Modifier.height(spacing.lg))
            PillButton(buttonLabel, onClick, buttonModifier, primary = true)
        }
    }
}
