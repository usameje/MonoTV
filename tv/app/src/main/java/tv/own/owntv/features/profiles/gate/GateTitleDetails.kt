package tv.own.owntv.features.profiles.gate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.home.GateTitle
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.heroLogoRequest
import tv.own.owntv.ui.components.mono.monoLogoContrastHalo
import tv.own.owntv.ui.shared.components.AgeRatingBox
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn
import tv.own.owntv.ui.theme.ownTvTween

private const val HALF_FADE_MS = 200

/** What the picture shows, in the lower end corner: the title, its genres and age, and the way to its page. */
@Composable
internal fun GateTitleDetails(
    title: GateTitle,
    buttonFocus: FocusRequester,
    backFocus: FocusRequester,
    onFocused: (Boolean) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val spacing = MonoThemeTokens.spacing
    val fadeOut = fadeOut(ownTvTween(HALF_FADE_MS))
    val half = if (animationsOn) HALF_FADE_MS else 0
    val fadeIn = fadeIn(tween(half, delayMillis = half))
    Column(modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        // The old words are gone before the new ones come.
        AnimatedContent(
            targetState = title,
            transitionSpec = { fadeIn togetherWith fadeOut using SizeTransform(clip = false) },
            contentAlignment = Alignment.BottomEnd,
        ) { shown ->
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                GateTitleName(shown)
                GateTitleFacts(shown)
            }
        }
        PillButton(
            text = stringResource(R.string.home_trending_more_details),
            onClick = onMore,
            translucent = true,
            leadingIcon = { tint -> OwnTVIcon(OwnTVIcon.INFO, tint = tint, modifier = Modifier.size(20.dp)) },
            modifier = Modifier
                .focusRequester(buttonFocus)
                .onFocusChanged { onFocused(it.isFocused) }
                .focusProperties {
                    sides(rtl, start = backFocus, end = FocusRequester.Cancel)
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                },
        )
    }
}

@Composable
private fun GateTitleName(title: GateTitle) {
    val context = LocalContext.current
    var noLogo by remember(title) { mutableStateOf(title.logoPath == null) }
    if (noLogo) {
        MonoText(
            text = title.title,
            style = MonoThemeTokens.typography.title,
            color = MonoThemeTokens.colors.onBackground,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        val request = remember(title, context) { heroLogoRequest(context, MetadataImages.logo(title.logoPath)) }
        Box(Modifier.monoLogoContrastHalo(MonoThemeTokens.colors.onBackground)) {
            AsyncImage(
                model = request,
                contentDescription = title.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomEnd,
                onError = { noLogo = true },
                modifier = Modifier.widthIn(max = 300.dp).heightIn(max = 90.dp),
            )
        }
    }
}

@Composable
private fun GateTitleFacts(title: GateTitle) {
    val genres = title.genres.take(2).joinToString(stringResource(R.string.content_epg_bits_separator))
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        if (genres.isNotEmpty()) {
            MonoText(genres, style = MonoThemeTokens.typography.body, color = MonoThemeTokens.colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        AgeRatingBox(title.ageTier, ink = MonoThemeTokens.colors.onBackground)
    }
}
