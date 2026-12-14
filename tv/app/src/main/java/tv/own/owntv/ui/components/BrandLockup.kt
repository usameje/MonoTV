package tv.own.owntv.ui.components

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
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.theme.stageAccent

private const val PATH_LETTERS = "letters"
private const val PATH_PLAY = "play"
private val MidnightBackground = Color(0xFF0F1222)
private val MidnightAccent = Color(0xFF8B9BFF)
val WordmarkCream = Color(0xFFF2F2EE)
private val WordmarkDark = Color(0xFF17181B)
private const val WORDMARK_ASPECT = 373.71f / 65.43f

private fun fillConfig(color: Color): VectorConfig = object : VectorConfig {
    override fun <T> getOrDefault(property: VectorProperty<T>, defaultValue: T): T {
        @Suppress("UNCHECKED_CAST")
        return if (property is VectorProperty.Fill) SolidColor(color) as T else defaultValue
    }
}

/** Settings › Accent-colored logo: the play triangle of every in-app logo in the accent (default on). */
@Composable
private fun accentTriangle(): Color? {
    val settings: SettingsRepository = koinInject()
    val on by settings.brandAccentTriangle.collectAsStateWithLifecycle(initialValue = true)
    return if (on) stageAccent.accent else null
}

/**
 * The in-app `m▸` mark on Midnight `#0F1222`. With Accent-colored logo on, the play triangle takes
 * the active theme accent; [followAccent] false draws the fixed Midnight accent (`#8B9BFF`).
 */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier, followAccent: Boolean = true) {
    val accent = accentTriangle().takeIf { followAccent } ?: MidnightAccent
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

/**
 * The `mono▸tv` wordmark vector: letters in [own] (`#F2F2EE` on dark, `#17181B` on light) and
 * play triangle in [tv] (active theme accent).
 */
@Composable
fun Wordmark(width: Dp, modifier: Modifier = Modifier, tv: Color = stageAccent.accent, own: Color = WordmarkCream) {
    val play = accentTriangle()?.let { tv } ?: MidnightAccent
    val vector = ImageVector.vectorResource(R.drawable.monotv_wordmark)
    val configs = remember(own, play) {
        mapOf(
            PATH_LETTERS to fillConfig(own),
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

/**
 * The brand lockup (empty states): renders the `mono▸tv` wordmark only.
 */
@Composable
fun BrandLockup(
    modifier: Modifier = Modifier,
    markSize: Int = 36,
    stacked: Boolean = false,
) {
    val letters = if (tv.own.owntv.ui.theme.LocalStagePalette.current.isLight) WordmarkDark else WordmarkCream
    Wordmark(width = (markSize * 2.75f).dp, modifier = modifier, own = letters)
}
