package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.components.HeroFacts
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * The focused title's heading: logo or title in its fixed slot, then [HeroFacts] (rating badge; genres,
 * runtime, year). In [cardFocus] (the hub's and the grid's hero over a focused card, the Details rows'
 * header) the age box and the [HeroContent.badges] end that same line, so the overview under it always has
 * the same room; a hero with buttons draws the badges on their own line and the age box elsewhere.
 */
@Composable
internal fun HeroTitleAndFacts(content: HeroContent, titleSlot: Dp, logoMaxWidth: Dp, cardFocus: Boolean) {
    var logoFailed by remember(content.logo) { mutableStateOf(false) }
    HeroHeading(
        title = content.title,
        logo = content.logo.takeUnless { logoFailed },
        titleLines = 1,
        slot = titleSlot,
        logoMaxWidth = logoMaxWidth,
        onLogoError = { logoFailed = true },
    )
    HeroFacts(
        rating = positiveRatingOrNull(content.rating),
        ratingSource = content.ratingSource,
        facts = content.details + listOfNotNull(content.year),
        ageRating = content.ageRating?.takeIf { it.isNotBlank() && cardFocus },
        shrinkIndex = content.genresIndex,
        badges = if (cardFocus) content.badges else emptyList(),
        holdRatingRoom = cardFocus && content.holdRoom,
    )
    if (!cardFocus && content.badges.isNotEmpty()) {
        Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            content.badges.forEach { MonoTechBadge(it) }
        }
    }
}

/**
 * The focus header with no backdrop of its own, for a page that already draws one (the Details rows):
 * [HeroTitleAndFacts] with the age box, then up to [overviewLines] of the overview, in the hub hero's
 * styles. Its height is [focusHeaderHeight] whatever it shows, so the rows under it never move.
 */
@Composable
internal fun MonoFocusHeader(content: HeroContent, titleSlot: Dp, logoMaxWidth: Dp, overviewLines: Int, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    val synopsis = remember(content.description) { collapseWhitespace(content.description) }
    Column(modifier, horizontalAlignment = Alignment.Start) {
        HeroTitleAndFacts(content, titleSlot, logoMaxWidth, cardFocus = true)
        if (overviewLines > 0 && synopsis.isNotBlank()) {
            Spacer(Modifier.height(spacing.heroFactsToOverview))
            HeroBodyText(synopsis, maxLines = overviewLines)
        }
    }
}

/** The tallest [MonoFocusHeader] can be: title slot, rating badge, facts line and [overviewLines] lines. */
@Composable
internal fun focusHeaderHeight(titleSlot: Dp, overviewLines: Int): Dp =
    // Two dp for what rounding to pixels adds.
    (heroTextHeight(rememberHeroLines(), titleSlot.value, overviewLines) + 2f).dp
