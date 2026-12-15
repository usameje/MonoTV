package tv.own.owntv.ui.shared.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.RenderVectorGroup
import androidx.compose.ui.graphics.vector.VectorConfig
import androidx.compose.ui.graphics.vector.VectorProperty
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.R
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val PATH_LETTERS = "letters"
private const val PATH_PLAY = "play"
private const val LOGO_ASPECT = 373.71f / 65.43f

private fun fillConfig(color: Color): VectorConfig = object : VectorConfig {
    override fun <T> getOrDefault(property: VectorProperty<T>, defaultValue: T): T {
        @Suppress("UNCHECKED_CAST")
        return if (property is VectorProperty.Fill) SolidColor(color) as T else defaultValue
    }
}

/**
 * The `mono▸tv` wordmark: letters in [letters], the play triangle in [play]. It is a logo, so it is
 * never mirrored in right-to-left layouts.
 */
@Composable
fun MonoLogo(
    width: Dp,
    modifier: Modifier = Modifier,
    letters: Color = MonoThemeTokens.colors.onBackground,
    play: Color = MonoThemeTokens.colors.accent,
) {
    val vector = ImageVector.vectorResource(R.drawable.monotv_wordmark)
    val configs = remember(letters, play) {
        mapOf(
            PATH_LETTERS to fillConfig(letters),
            PATH_PLAY to fillConfig(play),
        )
    }
    val painter = rememberVectorPainter(
        defaultWidth = vector.defaultWidth,
        defaultHeight = vector.defaultHeight,
        viewportWidth = vector.viewportWidth,
        viewportHeight = vector.viewportHeight,
        name = vector.name,
        tintColor = vector.tintColor,
        tintBlendMode = vector.tintBlendMode,
        autoMirror = false,
    ) { _, _ ->
        RenderVectorGroup(group = vector.root, configs = configs)
    }
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = modifier.size(width, width / LOGO_ASPECT),
    )
}

@Preview
@Composable
private fun MonoLogoPreview() {
    MonoTheme(MonoFormFactor.TV) {
        MonoLogo(width = 200.dp)
    }
}
