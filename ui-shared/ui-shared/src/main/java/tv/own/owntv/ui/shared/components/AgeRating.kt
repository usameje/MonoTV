package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import java.util.Locale
import tv.own.owntv.ui.shared.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The country codes with a fixed age, written without spaces and hyphens. */
private val AGE_OF_CODE: Map<String, Int> = mapOf(
    "G" to 0, "TVY" to 0, "TVG" to 0, "U" to 0,
    "PG" to 6, "TVPG" to 6, "TVY7" to 6, "TVY7FV" to 6,
    "PG13" to 12, "12A" to 12,
    "TV14" to 16, "R" to 16, "16A" to 16, "MA15+" to 16, "MA15" to 16, "M" to 16,
    "TVMA" to 18, "NC17" to 18, "R18" to 18, "R18+" to 18, "X" to 18,
)

/** A plain age: "16", "16+", "+16", "FSK 16", "ab 16". */
private val PLAIN_AGE = Regex("""(?:FSK)?(?:AB)?\+?([0-9]+)\+?""")

private val IGNORED = Regex("""[\s\u00A0\u2010-\u2015-]""")

/**
 * The age a title suits, from TMDB's own code ("PG-13", "TV-MA", "FSK 12"): 0, 6, 12, 16 or 18. A plain age
 * between two tiers goes up to the next one. Null, and so no badge, for "NR", "Unrated", blank and any code
 * not listed here: never a guess. Its own [ageTierLabel] reads back as the same tier.
 */
fun ageTierOf(certification: String?): Int? {
    val code = certification.orEmpty().westernDigits().replace(IGNORED, "").uppercase(Locale.ROOT)
    AGE_OF_CODE[code]?.let { return it }
    val digits = PLAIN_AGE.matchEntire(code)?.groupValues?.get(1) ?: return null
    val age = digits.toIntOrNull() ?: Int.MAX_VALUE
    return when {
        age <= 0 -> 0
        age <= 6 -> 6
        age <= 12 -> 12
        age <= 16 -> 16
        else -> 18
    }
}

/** What the badge reads: "+12". */
fun ageTierLabel(tier: Int): String = "+$tier"

/** The age badge ("+12", see [ageTierOf]): the app's one badge, [MonoTechBadge], read out as "Suitable from age 12". */
@Composable
fun AgeRatingBox(
    tier: Int,
    ink: Color = MonoThemeTokens.colors.onSurfaceMuted,
    modifier: Modifier = Modifier,
    height: Dp = ratingLineHeight(),
) {
    val spoken = stringResource(R.string.age_rating_suitable_from, tier.toString())
    Box(modifier.semantics { contentDescription = spoken }) {
        MonoTechBadge(
            ageTierLabel(tier),
            Modifier.testTag("age_box"),
            ink = ink,
            // Read out once, as the sentence: the "+12" itself stays silent.
            textModifier = Modifier.testTag("age_text").clearAndSetSemantics {},
            height = height,
        )
    }
}
