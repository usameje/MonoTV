package tv.own.owntv.ui.shared.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import tv.own.owntv.ui.shared.R

/**
 * Supported weights in `mono_readex_pro_variable.ttf` (its axis runs 160..700).
 */
val ReadexProSupportedWeights: List<FontWeight> = listOf(
    FontWeight.Light,
    FontWeight.Normal,
    FontWeight.Medium,
    FontWeight.SemiBold,
    FontWeight.Bold,
)

@OptIn(ExperimentalTextApi::class)
private fun readexWeight(weight: FontWeight) = Font(
    resId = R.font.mono_readex_pro_variable,
    weight = weight,
    style = FontStyle.Normal,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Single bundled Readex Pro font family shared across TV and Mobile. */
val ReadexProFontFamily: FontFamily = FontFamily(
    ReadexProSupportedWeights.map(::readexWeight),
)

/** Raw type ramp for one form factor. Platform scaling (such as TV `mpx`) stays in each app. */
@Immutable
data class MonoTypography(
    val display: TextStyle,
    val title: TextStyle,
    val heading: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    /** Year, rating, duration and genre; a channel card's programme. */
    val meta: TextStyle,
    val cardTitle: TextStyle,
    val button: TextStyle,
    /** The time in the top bar. */
    val clock: TextStyle,
)

private fun style(weight: FontWeight, size: Int, line: Int) = TextStyle(
    fontFamily = ReadexProFontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

/**
 * Shared Readex Pro type scales from `docs/ui-refactor-guide.md` in raw `.sp` units.
 */
object MonoType {
    /**
     * [MonoTypography.title]'s line is as tight as the font itself. Arabic reaches below it, which
     * `MonoText` allows for by not clipping.
     */
    val Tv = MonoTypography(
        display = style(FontWeight.Bold, 40, 60),
        title = style(FontWeight.Bold, 24, 30),
        heading = style(FontWeight.SemiBold, 16, 24),
        body = style(FontWeight.Light, 14, 21),
        // Tabs, the clock and other short labels.
        label = style(FontWeight.Medium, 14, 21),
        meta = style(FontWeight.Normal, 13, 20),
        cardTitle = style(FontWeight.Medium, 13, 20),
        button = style(FontWeight.SemiBold, 14, 21),
        clock = style(FontWeight.SemiBold, 20, 28),
    )

    val Mobile = MonoTypography(
        display = style(FontWeight.Bold, 28, 42),
        title = style(FontWeight.SemiBold, 22, 34),
        heading = style(FontWeight.SemiBold, 18, 28),
        body = style(FontWeight.Normal, 16, 24),
        label = style(FontWeight.Medium, 14, 22),
        meta = style(FontWeight.Normal, 14, 22),
        cardTitle = style(FontWeight.Medium, 14, 22),
        button = style(FontWeight.SemiBold, 14, 22),
        clock = style(FontWeight.SemiBold, 20, 30),
    )
}
