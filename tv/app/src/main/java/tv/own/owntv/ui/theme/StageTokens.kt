package tv.own.owntv.ui.theme

import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import androidx.tv.material3.LocalContentColor
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design tokens of the Stage design.
 *
 * The design is drawn at 1920×1080 and is matched at the default UI Zoom of 90%. The TV runs
 * 320 dpi with a 1920×1080 override, so density = 2.0 × zoom = 1.8 px per dp there, and one
 * design pixel is 1 / 1.8 dp. Every value is then written in design pixels: an 84 px row
 * is `84.mpx`. At other zooms Stage scales with the setting like everything else.
 */
private const val DP_PER_MPX = 1f / 1.8f

/** A design pixel as dp (see the file comment). */
val Number.mpx: Dp get() = (toFloat() * DP_PER_MPX).dp

/** A design pixel as sp, so the user's font size still scales Stage type. */
val Number.mpxSp: TextUnit get() = (toFloat() * DP_PER_MPX).sp

/**
 * Stage's neutrals for one theme (`.mine` / `.mine.light`). Accent and on-accent stay the user's
 * own, from [OwnTVTheme.colors]; in light the focus ring is the accent too (see [stageAccent]).
 */
@Immutable
data class StagePalette(
    val isLight: Boolean,
    val text: Color,
    val muted: Color,
    val dim: Color,
    /** Idle text of menu items, sheet items and category rows (`--item`). */
    val itemText: Color,
    val menuItemText: Color,
    val tagText: Color,
    /** `--ink-rgb`: the base of every flat surface, used at the alphas the dark theme uses for white. */
    val ink: Color,
    /** `--page`: the page colour, also the gap between a focused item and its accent ring in light. */
    val page: Color,
    val glassTint: Color,
    val glassOff: Color,
    val ok: Color,
    val warn: Color,
    val danger: Color,
    /** `--body`: plots, descriptions and panel text. */
    val body: Color,
    /** Title and second line of a focused FX row (on the accent sweep). */
    val fxText: Color,
    /** `.scrim`: the wash behind a sheet or popup. */
    val scrim: Color,
    /** The tint of every drop shadow on the page; light shadows are a third as strong ([shadow]). */
    val shadowTint: Color,
    val shadowScale: Float,
    /** The chosen part of a segmented control. */
    val segmentOn: Color,
    /** A switch's knob when off. */
    val knobOff: Color,
    /** Key caps in the key hints. */
    val keycap: Color,
    /** The amber "score" chip (auto-match). */
    val chipWarnText: Color,
    val chipWarnFill: Color,
    /** Set inside a popup ([StagePopupLook]): the panel, the controls and the focus are the new popups' own. */
    val popup: StagePopupColors? = null,
) {
    /** The one "idle control fill" everywhere: tools, search fields, segmented. */
    val controlFill: Color get() = ink.copy(alpha = 0.06f)

    /** A drop shadow of the dark theme's [alpha], in this palette. */
    fun shadow(alpha: Float): Color = shadowTint.copy(alpha = alpha * shadowScale)

    companion object {
        val Dark = StagePalette(
            isLight = false,
            text = Color(0xFFF1F5F3),
            muted = Color(0xFFA7B3AE),
            dim = Color(0xFF6D7A75),
            itemText = Color(0xFFD5DFDB),
            menuItemText = Color(0xFFDBE4E0),
            tagText = Color(0xFFC8D3CE),
            ink = Color.White,
            page = Color(0xFF05080A),
            glassTint = Color(0xFF121A1E),
            glassOff = Color(0xFF121A1C),
            ok = Color(0xFF7BE3A4),
            warn = Color(0xFFFFB86B),
            danger = Color(0xFFFF8A7A),
            body = Color(0xFFC9D3CF),
            fxText = Color.White,
            scrim = Color(2, 5, 6).copy(alpha = 0.55f),
            shadowTint = Color.Black,
            shadowScale = 1f,
            segmentOn = Color.White.copy(alpha = 0.13f),
            knobOff = Color(0xFFCFD8D4),
            keycap = Color.White.copy(alpha = 0.08f),
            chipWarnText = Color(0xFFFFD27A),
            chipWarnFill = Color(255, 200, 80).copy(alpha = 0.14f),
        )
        val Light = StagePalette(
            isLight = true,
            text = Color(0xFF0F1A16),
            muted = Color(0xFF4C5A54),
            dim = Color(0xFF77847F),
            itemText = Color(0xFF1C2824),
            menuItemText = Color(0xFF1C2824),
            tagText = Color(0xFF3D4B45),
            ink = Color(0xFF0C1814),
            page = Color(0xFFF4F7F5),
            glassTint = Color.White,
            glassOff = Color.White,
            ok = Color(0xFF2B8A3E),
            // The light amber (`.rv .sc`); the design names no separate warn colour.
            warn = Color(0xFF9A5A08),
            danger = Color(0xFFD23B2E),
            body = Color(0xFF2D3A35),
            fxText = Color(0xFF0F1A16),
            scrim = Color(20, 32, 28).copy(alpha = 0.30f),
            // 0 24 60 rgb(20,40,32) 16% where dark has black 45%.
            shadowTint = Color(20, 40, 32),
            shadowScale = 0.36f,
            segmentOn = Color.White,
            knobOff = Color.White,
            keycap = Color.White,
            chipWarnText = Color(0xFF9A5A08),
            chipWarnFill = Color(184, 100, 10).copy(alpha = 0.12f),
        )
    }
}

/** The new popups' look for Stage content: one colour, plain fills, no glow. */
@Immutable
data class StagePopupColors(
    val panel: Color,
    val border: Color,
    /** A button at rest. */
    val button: Color,
    /** Accents at rest; inside a focused control its ink. */
    val accent: Color,
    /** The fill of the focused control, and the ink on it. */
    val focusFill: Color,
    val onFocus: Color,
    /** What the content of the focused control reads as its palette, so that all of it turns dark on the light fill. */
    val focused: StagePalette? = null,
)

/**
 * Everything of the Stage set drawn in [content] takes the look of the new popups (`MonoSidePanel`): its colours,
 * a solid focus fill instead of the glow, one border. In one place, so that no popup draws its own.
 */
@Composable
fun StagePopupLook(content: @Composable () -> Unit) {
    val c = MonoThemeTokens.colors
    val palette = remember(c) {
        val popup = StagePopupColors(c.popupSurface, c.popupBorder, c.buttonFill, c.onBackground, c.focusFill, c.onFocus)
        val focused = StagePalette.Dark.copy(
            text = c.onFocus, muted = c.onFocusMuted, dim = c.onFocusMuted, itemText = c.onFocus, menuItemText = c.onFocus,
            tagText = c.onFocus, ink = c.onFocus, page = c.focusFill, ok = c.onFocus, warn = c.onFocus, danger = c.onFocus,
            body = c.onFocus, fxText = c.onFocus, segmentOn = c.onFocus.copy(alpha = 0.13f), knobOff = c.focusFill,
            popup = popup.copy(accent = c.onFocus),
        )
        StagePalette.Dark.copy(
            text = c.onBackground, muted = c.onSurfaceMuted, dim = c.onSurfaceMuted, itemText = c.onBackground,
            menuItemText = c.onBackground, tagText = c.onBackground, ink = c.onBackground, page = c.surface, danger = c.error,
            body = c.onBackground, fxText = c.onBackground, scrim = c.scrim, popup = popup.copy(focused = focused),
        )
    }
    CompositionLocalProvider(LocalStagePalette provides palette, LocalContentColor provides c.onBackground, content = content)
}

/** The palette of the resolved Theme, provided by [OwnTVTheme]. */
val LocalStagePalette = staticCompositionLocalOf { StagePalette.Dark }

/** Stage's neutrals, read from the current [StagePalette]. */
object StageColors {
    val Text: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.text
    val Muted: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.muted
    val Dim: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.dim
    val ItemText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.itemText
    val MenuItemText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.menuItemText
    val TagText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.tagText
    val ControlFill: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.controlFill
    val GlassOff: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.glassOff
    /** Rating chips are unchanged in light. */
    val RatingStar = Color(0xFFFFCC4D)
    /** `.ok`: "✓ Ready to watch". */
    val Ok: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.ok
    /** The amber of "⚠ Never" and the Never-backed-up card. */
    val Warn: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.warn
    /** `.danger`: Clear watch history, Clear log. */
    val Danger: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.danger
    val Body: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.body
    val FxText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.fxText
    /** Flat surfaces: the dark theme's white, at the same alphas. */
    val Ink: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.ink
    val Scrim: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.scrim
}

/*
 * The player's chrome over video. Dark: white ink on black shades, exactly as before. Light: the text
 * colour on paper-white shades, a little stronger than the black ones so dark text reads over any picture.
 * Text drawn straight on the video with no panel behind it (status, subtitles) stays white in both.
 */

/** Text and icons of the player chrome. */
val hudInk: Color
    @Composable @ReadOnlyComposable
    get() = if (LocalStagePalette.current.isLight) LocalStagePalette.current.text else Color.White

/** A player panel or scrim of the dark theme's black [alpha]. */
@Composable
@ReadOnlyComposable
fun hudShade(alpha: Float): Color =
    if (LocalStagePalette.current.isLight) Color(244, 247, 245).copy(alpha = (alpha * 1.15f).coerceAtMost(0.92f)) else Color.Black.copy(alpha = alpha)

/** The accent on player chrome: dark keeps the brightened on-video accent, light uses the accent itself. */
val hudAccent: Color
    @Composable @ReadOnlyComposable
    get() = if (LocalStagePalette.current.isLight) OwnTVTheme.colors.primary else OwnTVTheme.colors.accentOnVideo
val hudOnAccent: Color
    @Composable @ReadOnlyComposable
    get() = if (LocalStagePalette.current.isLight) OwnTVTheme.colors.onPrimary else OwnTVTheme.colors.onAccentOnVideo

/**
 * Chrome over a full-screen video that keeps one look in every palette, light ones included: a fixed
 * near-black scrim (the channel overlays' shade) and white ink on it.
 */
object VideoChrome {
    val Scrim = Color(0xFF050709)
    val Ink = Color.White
    val InkMuted = Color.White.copy(alpha = 0.72f)
}

/** A one-off dark shade kept exactly as it is, with its [light] counterpart: dark stays pixel-identical. */
@Composable
@ReadOnlyComposable
fun stageTone(dark: Color, light: Color): Color = if (LocalStagePalette.current.isLight) light else dark

/** A drop shadow of the dark theme's [alpha] in the current palette (black → a soft green-grey in light). */
@Composable
@ReadOnlyComposable
fun stageShadow(alpha: Float): Color = LocalStagePalette.current.shadow(alpha)

/** Corner radii, in design pixels (rail, video, guide cell…). */
object StageRadii {
    val Sheet = 32.mpx
    val Menu = 28.mpx
    val Button = 22.mpx
    val Row = 20.mpx
    val Pill = 17.mpx
    val Poster = 16.mpx
    val Tool = 15.mpx
    val MenuItem = 14.mpx
    val Plate = 12.mpx
    val Tag = 6.mpx
}

/** The accent triple every Stage treatment is built from. */
data class StageAccent(val accent: Color, val onAccent: Color, val focus: Color)

val stageAccent: StageAccent
    @Composable
    @ReadOnlyComposable
    // In light the pale focus colour vanishes on white, so every ring is the accent itself.
    get() = LocalStagePalette.current.popup?.let { StageAccent(it.accent, it.onFocus, it.accent) } ?: OwnTVTheme.colors.let {
        StageAccent(it.primary, it.onPrimary, if (LocalStagePalette.current.isLight) it.primary else it.focusBorder)
    }

/**
 * Stage type: a design size and weight in the user's main font (Plus Jakarta Sans by default).
 * Line height is left to the font, as the design's `line-height: normal` leaves it to the browser.
 */
@Composable
@ReadOnlyComposable
fun stageText(size: Number, weight: Int, letterSpacing: TextUnit = TextUnit.Unspecified) = TextStyle(
    fontFamily = LocalMainFontFamily.current,
    fontSize = size.mpxSp,
    fontWeight = FontWeight(weight),
    letterSpacing = letterSpacing,
)
