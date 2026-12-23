package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import tv.own.owntv.features.vod.mono.MonoBrowseSettings
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The sizes of the guide. None changes with focus. */
internal object LiveGuideMetrics {
    val ListWidth = 280.dp
    val ListGap = 16.dp

    /** The channels are as wide as the categories beside them. */
    val ChannelWidth = ListWidth

    /** The corners of a channel's logo, which is tiny here. */
    val LogoCorner = 4.dp
    val CellGap = 4.dp
    val RowGap = 4.dp
    val CardWidth = 148.dp
    val CardHeight = 84.dp

    /** The room a focused card grows into. */
    val CardGrowth = 6.dp
    private val RowLeast = 44.dp

    /** Two lines of a cell; taller only with a larger font. */
    @Composable
    fun rowHeight(): Dp = with(LocalDensity.current) { STRIP_LINE.toDp() * 2 + 10.dp }.coerceAtLeast(RowLeast)

    @Composable
    fun rulerHeight(): Dp = with(LocalDensity.current) { STRIP_LINE.toDp() + 4.dp }

    /** The row "Without a guide" with its title. */
    @Composable
    fun noGuideHeight(): Dp {
        val title = with(LocalDensity.current) { MonoThemeTokens.typography.meta.lineHeight.toDp() }
        return title + MonoThemeTokens.spacing.xs + CardHeight + CardGrowth * 2
    }

    /** Where the category list's middle is, as a share of the page's width from the start side; [pane] is the width inside the safe edges. */
    fun categoryShare(pane: Dp): Float = share(ListWidth / 2, pane)

    /** The same for a place [along] the timetable, itself a share of the timetable's width. */
    fun timetableShare(along: Float, pane: Dp): Float {
        val from = ListWidth + ListGap
        return share(from + (pane - from) * along, pane)
    }

    /** The same for a place [along] the strips. */
    fun stripShare(along: Float, pane: Dp): Float {
        val from = ListWidth + ListGap + ChannelWidth + CellGap
        return share(from + (pane - from) * along, pane)
    }

    private fun share(at: Dp, pane: Dp): Float = MonoSpacing().tvSafeHorizontal.let { edge -> (edge + at) / (pane + edge * 2) }
}

/** How far CH+ and CH- go, as the user set it. */
internal class MonoChPaging(val enabled: Boolean, val upSkip: Int, val downSkip: Int)

/** CH+ and CH- as the user set them. The settings screen's view model has them too, but it is far too heavy to build for that. */
@Composable
internal fun rememberChPaging(): MonoChPaging {
    val settings = koinInject<MonoBrowseSettings>()
    val enabled by settings.chNavEnabled.collectAsStateWithLifecycle()
    val up by settings.chNavUpSkip.collectAsStateWithLifecycle()
    val down by settings.chNavDownSkip.collectAsStateWithLifecycle()
    return remember(enabled, up, down) { MonoChPaging(enabled, up, down) }
}
