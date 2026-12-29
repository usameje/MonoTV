package tv.own.owntv.features.profiles.gate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.shared.profile.ProfileFace
import tv.own.owntv.ui.shared.profile.ProfileFaceIds
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private class FacePlace(val face: Int, val size: Dp, val x: Dp, val y: Dp)

/** From the edges to the middle, so the largest lies on top. */
private val FACES = listOf(
    FacePlace(face = 3, size = 56.dp, x = 0.dp, y = 88.dp),
    FacePlace(face = 8, size = 72.dp, x = 304.dp, y = 72.dp),
    FacePlace(face = 5, size = 80.dp, x = 44.dp, y = 28.dp),
    FacePlace(face = 12, size = 64.dp, x = 256.dp, y = 8.dp),
    FacePlace(face = 16, size = 96.dp, x = 208.dp, y = 56.dp),
    FacePlace(face = 0, size = 120.dp, x = 108.dp, y = 24.dp),
)

/** Behind the start screen while "New" has the focus: a calm ground, some of the app's faces, and what a profile is for. */
@Composable
internal fun GateNewIntro(modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val glow = colors.accent.copy(alpha = 0.10f).compositeOver(colors.surface)
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.background, glow, colors.background)))) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.55f).padding(end = spacing.tvSafeHorizontal),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.width(376.dp).height(152.dp)) {
                FACES.forEach { place ->
                    ProfileFace(
                        avatarId = ProfileFaceIds.FIRST + place.face,
                        accent = colors.accent,
                        modifier = Modifier.offset(place.x, place.y).size(place.size).clip(CircleShape).border(3.dp, colors.background, CircleShape),
                    )
                }
            }
            Spacer(Modifier.height(spacing.xl))
            MonoText(stringResource(R.string.profiles_gate_new_title), style = MonoThemeTokens.typography.title, color = colors.onBackground, textAlign = TextAlign.Center, maxLines = 2)
            Spacer(Modifier.height(spacing.sm))
            MonoText(
                stringResource(R.string.profiles_gate_subtitle), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted,
                textAlign = TextAlign.Center, maxLines = 3, modifier = Modifier.widthIn(max = 440.dp),
            )
        }
    }
}
