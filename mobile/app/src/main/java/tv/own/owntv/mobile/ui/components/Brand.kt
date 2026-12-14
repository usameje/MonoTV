package tv.own.owntv.mobile.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.RenderVectorGroup
import androidx.compose.ui.graphics.vector.VectorConfig
import androidx.compose.ui.graphics.vector.VectorProperty
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.mobile.R

private const val PATH_LETTERS = "letters"
private const val PATH_PLAY = "play"
private val MidnightBackground = Color(0xFF0F1222)
private val MidnightAccent = Color(0xFF8B9BFF)
private val WordmarkLight = Color(0xFFF2F2EE)
private val WordmarkDark = Color(0xFF17181B)
private const val WORDMARK_ASPECT = 373.71f / 65.43f

private fun fillConfig(color: Color): VectorConfig = object : VectorConfig {
    override fun <T> getOrDefault(property: VectorProperty<T>, defaultValue: T): T {
        @Suppress("UNCHECKED_CAST")
        return if (property is VectorProperty.Fill) SolidColor(color) as T else defaultValue
    }
}

/**
 * The in-app `m▸` mark on Midnight `#0F1222`. With Settings › Accent-colored logo on (the default)
 * the play triangle takes the active theme accent; [followAccent] false draws the fixed Midnight accent.
 */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier, followAccent: Boolean = true) {
    val settings: tv.own.owntv.core.settings.SettingsRepository = org.koin.compose.koinInject()
    val on by settings.brandAccentTriangle.collectAsStateWithLifecycle(initialValue = true)
    val accent = if (followAccent && on) tv.own.owntv.mobile.ui.stage.stageAccent.accent else MidnightAccent
    val vector = ImageVector.vectorResource(R.drawable.monotv_mark_foreground)
    val configs = remember(accent) { mapOf(PATH_PLAY to fillConfig(accent)) }
    val painter = rememberVectorPainter(
        defaultWidth = vector.defaultWidth,
        defaultHeight = vector.defaultHeight,
        viewportWidth = vector.viewportWidth,
        viewportHeight = vector.viewportHeight,
        name = vector.name,
        tintColor = vector.tintColor,
        tintBlendMode = vector.tintBlendMode,
        autoMirror = vector.autoMirror,
    ) { _, _ ->
        RenderVectorGroup(group = vector.root, configs = configs)
    }
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.22f))
            .background(MidnightBackground),
    ) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun Wordmark(width: Dp, modifier: Modifier = Modifier) {
    val settings: tv.own.owntv.core.settings.SettingsRepository = org.koin.compose.koinInject()
    val on by settings.brandAccentTriangle.collectAsStateWithLifecycle(initialValue = true)
    val palette = tv.own.owntv.mobile.ui.stage.LocalStagePalette.current
    val letters = if (palette.isLight) WordmarkDark else WordmarkLight
    val play = if (on) tv.own.owntv.mobile.ui.stage.stageAccent.accent else MidnightAccent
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
        autoMirror = vector.autoMirror,
    ) { _, _ ->
        RenderVectorGroup(group = vector.root, configs = configs)
    }
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = modifier.size(width, width / WORDMARK_ASPECT),
    )
}
