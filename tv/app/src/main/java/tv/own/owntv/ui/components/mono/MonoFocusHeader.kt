package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.shared.components.HeroFacts
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * The focused title's heading: logo or title in its fixed slot, then [HeroFacts] (rating badge; genres,
 * runtime, year; the age box when [ageRatingInFacts]), then the [HeroContent.badges] line when there is
 * one. The hub's hero (card focus) and the Details rows' header both draw this, so they always agree.
 */
@Composable
internal fun HeroTitleAndFacts(content: HeroContent, titleSlot: Dp, logoMaxWidth: Dp, ageRatingInFacts: Boolean) {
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
        ageRating = content.ageRating?.takeIf { it.isNotBlank() && ageRatingInFacts },
    )
    if (content.badges.isNotEmpty()) {
        Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            content.badges.forEach { MonoTechBadge(it.text, tone = it.tone) }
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
        HeroTitleAndFacts(content, titleSlot, logoMaxWidth, ageRatingInFacts = true)
        if (overviewLines > 0 && synopsis.isNotBlank()) {
            Spacer(Modifier.height(spacing.heroFactsToOverview))
            MonoText(
                synopsis,
                modifier = Modifier.fillMaxWidth(),
                style = MonoThemeTokens.typography.body,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                maxLines = overviewLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The tallest [MonoFocusHeader] can be: title slot, rating, facts, badges and [overviewLines] lines. */
@Composable
internal fun focusHeaderHeight(titleSlot: Dp, overviewLines: Int): Dp {
    val spacing = MonoThemeTokens.spacing
    val line = ratingLineHeight()
    val body = with(LocalDensity.current) { MonoThemeTokens.typography.body.lineHeight.toDp() }
    return titleSlot + spacing.heroTitleToRating + line + spacing.heroRatingToFacts + line +
        spacing.sm + line + spacing.heroFactsToOverview + body * overviewLines
}
