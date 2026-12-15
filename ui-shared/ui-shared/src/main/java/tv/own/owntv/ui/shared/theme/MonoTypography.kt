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
 * Supported weights in `mono_readex_pro_variable.ttf` (400..700; the variable font stops at 700).
 */
val ReadexProSupportedWeights: List<FontWeight> = listOf(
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
)

/**
 * Shared Readex Pro type scales from `docs/ui-refactor-guide.md` in raw `.sp` units.
 */
object MonoType {
    val Tv = MonoTypography(
        display = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
            lineHeight = 60.sp,
        ),
        title = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp,
            lineHeight = 42.sp,
        ),
        heading = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 34.sp,
        ),
        body = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 18.sp,
            lineHeight = 28.sp,
        ),
        label = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 24.sp,
        ),
    )

    val Mobile = MonoTypography(
        display = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 42.sp,
        ),
        title = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 34.sp,
        ),
        heading = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 28.sp,
        ),
        body = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
        ),
        label = TextStyle(
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 22.sp,
        ),
    )
}
