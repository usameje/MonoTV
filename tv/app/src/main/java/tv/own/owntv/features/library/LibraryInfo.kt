package tv.own.owntv.features.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import tv.own.owntv.ui.components.mono.HeroBodyText
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.StillBackdropLayers
import tv.own.owntv.ui.components.mono.collapseWhitespace
import tv.own.owntv.ui.components.mono.heroBackdropScrim
import tv.own.owntv.ui.components.mono.heroTextWidth
import tv.own.owntv.ui.components.mono.rememberBackdropTransition
import tv.own.owntv.ui.shared.components.HeroFacts
import tv.own.owntv.ui.shared.components.HeroRatingPlacement
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal val HeroContent.genres: String? get() = genresIndex?.let(details::getOrNull)

private val NOTHING = HeroContent(title = "", backdrop = null)

/** The focused title's picture over the whole screen, behind the bar and the menu too, and its [LibraryInfo]. */
@Composable
internal fun LibraryBackdrop(content: HeroContent?, layout: LibraryLayout, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val transition = rememberBackdropTransition(content ?: NOTHING)
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val textWidth = min(heroTextWidth(maxWidth), maxWidth - layout.start - spacing.tvSafeHorizontal)
        StillBackdropLayers(
            picture = transition.picture,
            incoming = transition.incoming,
            pictureAlpha = { transition.pictureAlpha.value },
            stillAlpha = { 1f },
            background = colors.background,
            onLoaded = { transition.loaded = it },
        )
        Box(Modifier.fillMaxSize().heroBackdropScrim(colors.background, layout.start - spacing.tvSafeHorizontal + textWidth, layout.rowTop.dp))
        LibraryInfo(
            content = transition.words,
            overviewLines = layout.overviewLines,
            modifier = Modifier
                .padding(start = layout.start, top = layout.contentTop.dp)
                .width(textWidth)
                .graphicsLayer {
                    alpha = transition.wordsAlpha.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        )
    }
}

/**
 * The short text about a focused card: the title, one line of facts led by the rating and age badges, and
 * [overviewLines] of the description. In a narrow place the title may take more [titleLines], and the genres stand under the facts ([genresApart]).
 */
@Composable
internal fun LibraryInfo(
    content: HeroContent,
    overviewLines: Int,
    modifier: Modifier = Modifier,
    titleLines: Int = 1,
    genresApart: Boolean = false,
) {
    val spacing = MonoThemeTokens.spacing
    val genres = if (genresApart) content.genres else null
    val facts = if (genres == null) content.details else content.details - genres
    val overview = remember(content.description) { collapseWhitespace(content.description) }
    Column(modifier, horizontalAlignment = Alignment.Start) {
        MonoText(content.title, style = MonoThemeTokens.typography.title, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
        // Brings its own gap to the title.
        HeroFacts(
            rating = content.rating?.takeIf { it > 0.0 },
            ratingSource = content.ratingSource,
            facts = facts,
            ageRating = content.ageRating?.takeIf { it.isNotBlank() },
            ratingPlacement = HeroRatingPlacement.BesideAge,
            // Without genres in the line its last fact gives way, so that everything before it is whole.
            shrinkIndex = content.genresIndex?.takeIf { genres == null } ?: facts.lastIndex,
        )
        if (genres != null) {
            Spacer(Modifier.height(spacing.sm))
            MonoText(
                genres, style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (overviewLines > 0 && overview.isNotBlank()) {
            Spacer(Modifier.height(spacing.lg))
            HeroBodyText(overview, maxLines = overviewLines)
        }
    }
}
