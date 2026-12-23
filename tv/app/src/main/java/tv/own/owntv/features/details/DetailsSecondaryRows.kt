package tv.own.owntv.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.shared.details.actorInitials
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Focusable horizontal cast row using shared [ContentRow] and [FocusableCard]. */
@Composable
internal fun DetailsCastRow(cast: List<CastMember>, modifier: Modifier = Modifier) {
    val distinctCast = remember(cast) { cast.distinctBy { it.name to it.profilePath } }
    if (distinctCast.isEmpty()) return
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val typography = MonoThemeTokens.typography
    ContentRow(
        title = stringResource(R.string.content_media_cast),
        items = distinctCast,
        key = { member -> "${member.name}_${member.profilePath.orEmpty()}" },
        modifier = modifier,
    ) { member ->
        val photoUrl = MetadataImages.profile(member.profilePath)
        var photoFailed by remember(photoUrl) { mutableStateOf(false) }
        FocusableCard(
            onClick = {},
            width = 112.dp,
            artworkHeight = 112.dp,
            caption = { focused ->
                Spacer(Modifier.height(spacing.sm))
                MonoText(
                    text = member.name,
                    style = typography.cardTitle,
                    color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    textDirection = TextDirection.Content,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            Box(Modifier.fillMaxSize().clip(shapes.medium).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                if (photoUrl != null && !photoFailed) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onError = { photoFailed = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    MonoText(
                        text = actorInitials(member.name),
                        style = typography.heading,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
