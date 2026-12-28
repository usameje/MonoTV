package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Where a hero's rating badge sits: on a line of its own with the other badges, above the facts (the hubs, "More"),
 * first in the facts line (Details), or first there with the age badge right beside it (Library, Search).
 */
enum class HeroRatingPlacement { OwnLine, FirstInFacts, BesideAge }

/** One item of a hero's facts line, in reading order. */
sealed interface HeroFactsItem {
    data object Rating : HeroFactsItem
    /** A fact; [flexible] is the one item that is shortened (ellipsized) when the line is too long. */
    data class Fact(val text: String, val index: Int, val flexible: Boolean) : HeroFactsItem
    /** The age badge, as its tier ([ageTierOf]). */
    data class Age(val tier: Int) : HeroFactsItem
    /** A tech badge; a [droppable] one (HDR, audio, CC) leaves a line that is too long. */
    data class Badge(val badge: TechBadge, val droppable: Boolean) : HeroFactsItem
}

/**
 * The badges' own line above the facts ([HeroRatingPlacement.OwnLine]): the rating, the tech [badges] in their own
 * order, then the age, whichever there are. HDR, audio and CC leave a line that is too long ([fitFacts]).
 */
fun heroBadgesLine(hasRating: Boolean, ageRating: String?, badges: List<TechBadge>): List<HeroFactsItem> {
    val (ages, tech) = badges.partition { it.ageTier != null }
    return buildList {
        if (hasRating) add(HeroFactsItem.Rating)
        (tech + ages).forEach { add(HeroFactsItem.Badge(it, droppable = !it.staysInFacts())) }
        ageTierOf(ageRating)?.let { add(HeroFactsItem.Age(it)) }
    }
}

/**
 * The facts line's items in order. With [HeroRatingPlacement.OwnLine] it is text only ([heroBadgesLine] has the
 * badges); the fact at [shrinkIndex] (the genres) is shortened when the line is too long, or without one the last.
 * With [HeroRatingPlacement.FirstInFacts] the rating leads the line (`rating · year · runtime · genres`) and the
 * age ends it; with [HeroRatingPlacement.BesideAge] the age follows the rating. There only the fact at
 * [shrinkIndex] shrinks, so runtime and year always show in full; with no such fact nothing shrinks. An
 * [ageRating] code without an age ([ageTierOf]) leaves no item, so no dot either.
 */
fun heroFactsLine(
    hasRating: Boolean,
    facts: List<String>,
    ageRating: String?,
    placement: HeroRatingPlacement,
    shrinkIndex: Int? = null,
): List<HeroFactsItem> {
    val shown = facts.filter { it.isNotBlank() }
    val inLine = placement != HeroRatingPlacement.OwnLine
    val age = if (inLine) ageTierOf(ageRating)?.let { HeroFactsItem.Age(it) } else null
    val flexible = shrinkIndex?.takeIf { it in shown.indices } ?: if (inLine) -1 else shown.lastIndex
    val besideAge = placement == HeroRatingPlacement.BesideAge
    return buildList {
        if (hasRating && inLine) add(HeroFactsItem.Rating)
        if (besideAge && age != null) add(age)
        shown.forEachIndexed { i, text -> add(HeroFactsItem.Fact(text, i, flexible = i == flexible)) }
        if (!besideAge && age != null) add(age)
    }
}

/** What stands between two neighbours of the facts line. */
internal enum class FactsJoint { Dot, Gap, BadgeGap }

/**
 * Badges side by side are one group, a small gap apart. A dot leads everything else, except that with
 * [HeroRatingPlacement.BesideAge] the first fact follows the leading badges after a plain gap.
 */
internal fun factsJoint(before: HeroFactsItem, item: HeroFactsItem, placement: HeroRatingPlacement): FactsJoint = when {
    before is HeroFactsItem.Fact -> FactsJoint.Dot
    item !is HeroFactsItem.Fact -> FactsJoint.BadgeGap
    placement == HeroRatingPlacement.BesideAge -> FactsJoint.Gap
    else -> FactsJoint.Dot
}

/**
 * What sits under every hero's title, in one order (like Prime Video), with the title's gap in front
 * (12dp, then 8dp and so on, from the spacing tokens). By default ([HeroRatingPlacement.OwnLine]) the badges stand
 * side by side on their own line ([heroBadgesLine]: rating, [badges], [ageRating]; left out, with no gap, when there
 * is none; all as tall as the rating), then one line of text [facts] (year, runtime or seasons, genres; only what is known) separated by dots.
 * With [HeroRatingPlacement.FirstInFacts] (the Details hero) the rating badge is the first item of that one line, and
 * with [HeroRatingPlacement.BesideAge] (Library, Search) the age badge comes right after it; these take no [badges].
 * Only the fact at [shrinkIndex] is shortened when the line is too long ([heroFactsLine]). Both lines keep their
 * height whatever they show, so heroes do not jump while loading or when a badge arrives late.
 */
@Composable
fun HeroFacts(
    rating: Double?,
    ratingSource: RatingSource,
    facts: List<String>,
    modifier: Modifier = Modifier,
    ageRating: String? = null,
    contentColor: Color? = null,
    ratingPlacement: HeroRatingPlacement = HeroRatingPlacement.OwnLine,
    shrinkIndex: Int? = null,
    badges: List<TechBadge> = emptyList(),
    /** Keeps the badges line's room without a badge, so that one arriving late moves nothing. */
    holdRatingRoom: Boolean = false,
) {
    val hasRating = validRatingOrNull(rating) != null
    val ink = contentColor ?: MonoThemeTokens.colors.onSurfaceMuted
    val spacing = MonoThemeTokens.spacing
    val above = if (ratingPlacement == HeroRatingPlacement.OwnLine) heroBadgesLine(hasRating, ageRating, badges) else emptyList()
    val line = heroFactsLine(hasRating, facts, ageRating, ratingPlacement, shrinkIndex)
    Column(modifier) {
        Spacer(Modifier.height(spacing.heroTitleToRating))
        if (above.isNotEmpty() || holdRatingRoom) {
            FactsItems(above, ratingPlacement, rating, ratingSource, ink, ratingChipHeight(), Modifier.testTag("badges_line"))
            Spacer(Modifier.height(spacing.heroRatingToFacts))
        }
        FactsItems(line, ratingPlacement, rating, ratingSource, ink, ratingLineHeight(), Modifier.testTag("facts_line"))
    }
}

/** One line of [items] with what stands between them ([factsJoint]), at least [minHeight] tall. */
@Composable
private fun FactsItems(
    items: List<HeroFactsItem>,
    placement: HeroRatingPlacement,
    rating: Double?,
    source: RatingSource,
    ink: Color,
    minHeight: Dp,
    modifier: Modifier,
) {
    val style = MonoThemeTokens.typography.meta.centeredInLine()
    val spacing = MonoThemeTokens.spacing
    HeroFactsRow(minHeight, modifier) {
        items.forEachIndexed { position, item ->
            val joint = items.getOrNull(position - 1)?.let { factsJoint(it, item, placement) }
            val slot = FactsSlot(
                item = position,
                flexible = item is HeroFactsItem.Fact && item.flexible,
                droppable = item is HeroFactsItem.Badge && item.droppable,
                gap = if (joint == null) 0.dp else if (joint == FactsJoint.BadgeGap) spacing.xs else spacing.sm,
            )
            if (joint == FactsJoint.Dot) {
                MonoText("·", Modifier.factsSlot(FactsSlot(position, gap = spacing.sm)), style = style, color = ink, maxLines = 1)
            }
            FactsItem(item, rating, source, style, ink, Modifier.factsSlot(slot))
        }
    }
}

@Composable
private fun FactsItem(item: HeroFactsItem, rating: Double?, source: RatingSource, style: TextStyle, ink: Color, modifier: Modifier) {
    when (item) {
        HeroFactsItem.Rating -> MonoRatingBadge(rating, source, modifier.testTag("facts_rating"))
        is HeroFactsItem.Fact -> MonoText(
            text = item.text.westernDigits(),
            modifier = modifier.testTag("fact_${item.index}"),
            style = style,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        is HeroFactsItem.Age -> AgeRatingBox(item.tier, ink, modifier, ratingChipHeight())
        is HeroFactsItem.Badge -> MonoTechBadge(item.badge, modifier.testTag("facts_badge_${item.badge.text}"), ratingChipHeight())
    }
}

/** A hero's text as it stands in mode A (with overview, buttons, dots) or mode B (card focus: no buttons or dots). */
@Composable
private fun HeroModePreview(modeA: Boolean, rtl: Boolean, backdrop: Color) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Column(Modifier.width(250.dp).background(backdrop).padding(12.dp)) {
            MonoText(if (rtl) "الحي القديم" else "The Old Quarter", style = type.title, color = colors.onBackground, maxLines = 1)
            HeroFacts(
                8.2, RatingSource.IMDB,
                if (rtl) listOf("٢٠٢٥", "ساعة ونصف", "دراما") else listOf("2025", "1h 52m", "Drama"),
                ageRating = "16",
            )
            Spacer(Modifier.height(MonoThemeTokens.spacing.heroFactsToOverview))
            MonoText(
                if (rtl) "حكاية حي قديم تتغير فيه الحياة في ليلة واحدة، ويظهر سر عائلة منسي منذ سنوات طويلة."
                else "A quiet street changes overnight, and a family secret surfaces after years of silence.",
                style = type.body, color = colors.onSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (modeA) {
                Spacer(Modifier.height(MonoThemeTokens.spacing.heroOverviewToButtons))
                Box(Modifier.width(160.dp).height(36.dp).background(colors.onBackground, MonoThemeTokens.shapes.medium))
                Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
                Box(Modifier.width(160.dp).height(36.dp).background(colors.onBackground.copy(alpha = 0.16f), MonoThemeTokens.shapes.medium))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.width(16.dp).height(6.dp).background(colors.accent, RoundedCornerShape(50)))
                    repeat(3) { Box(Modifier.width(6.dp).height(6.dp).background(colors.onSurfaceMuted, RoundedCornerShape(50))) }
                }
            }
        }
    }
}

@Composable
private fun HeroModesPanel(backdrop: Color) {
    Row {
        HeroModePreview(true, false, backdrop)
        HeroModePreview(true, true, backdrop)
        HeroModePreview(false, false, backdrop)
        HeroModePreview(false, true, backdrop)
    }
}

@Preview(widthDp = 1020, heightDp = 330)
@Composable
private fun HeroModesPreview() {
    MonoTheme(MonoFormFactor.TV) { HeroModesPanel(Color(0xFF14181B)) }
}
