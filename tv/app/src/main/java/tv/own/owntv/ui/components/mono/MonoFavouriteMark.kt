package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.LocalOnFocusFill
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The one mark of a favourite, for channels and categories alike: a filled white heart, dark on the light fill of a focused row. */
@Composable
internal fun MonoFavouriteMark(modifier: Modifier = Modifier, onFocusFill: Boolean = LocalOnFocusFill.current) {
    OwnTVIcon(OwnTVIcon.FAVORITE, if (onFocusFill) MonoThemeTokens.colors.onFocus else Color.White, modifier.size(14.dp), filled = true)
}
