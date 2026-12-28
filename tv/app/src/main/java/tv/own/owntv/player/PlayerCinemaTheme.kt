package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Semantic status accents shared across the player HUD (kept distinct from theme accent). */
internal object PlayerHudAccents {
    /** Sole live "on-air" accent used by the pulsing live dot and active live/record indicators. */
    val LivePulseRed = Color(0xFFE50914)

    /** Catch-up / timeshift behind-live semantic tint. */
    val BehindAmber = Color(0xFFE8A33D)
}

private val LightThemeFallbackBackdrop = Color(0xFF0F1218)
private val LightThemeFallbackSurface = Color(0xFF1A1E28)
private val LightThemeFallbackSurfaceVariant = Color(0xFF282D3B)
private val LightThemeFallbackInk = Color(0xFFF2F2EE)
private val LightThemeFallbackInkMuted = Color(0xFFA9AAAD)

private const val LIGHT_THEME_LUMINANCE_THRESHOLD = 0.45f
private const val HUD_CONTROL_SURFACE_LIFT = 0.16f
private const val HUD_CONTROL_SURFACE_ACTIVE_LIFT = 0.24f
private const val HUD_CONTROL_SURFACE_ALPHA = 0.78f
private const val HUD_CONTROL_SURFACE_ACTIVE_ALPHA = 0.84f
private const val PANEL_SURFACE_ALPHA = 0.78f
private const val CARD_SURFACE_ALPHA = 0.74f
private const val CARD_SURFACE_ACTIVE_ALPHA = 0.80f
private const val PANEL_BORDER_ALPHA = 0.35f
private const val TOP_SCRIM_START_ALPHA = 0.72f
private const val TOP_SCRIM_MID_ALPHA = 0.38f
private const val TOP_SCRIM_TAIL_ALPHA = 0.12f
private const val BOTTOM_SCRIM_TEXT_ALPHA = 0.84f
private const val BOTTOM_SCRIM_END_ALPHA = 0.92f
private const val SUBTITLE_STYLE_SCRIM_ALPHA = 0.22f

/**
 * Active user-selected Mono theme tokens adapted for video-overlaid player HUD chrome:
 * translucent surfaces (`~0.74f–0.80f`), soft theme-tinted scrims, subtle borders, and
 * guaranteed legibility over video across every Mono theme (including a hypothetical light theme).
 */
@Immutable
internal data class PlayerHudPalette(
    val scrimBase: Color,
    /** Shared borderless unfocused surface calibrated for legibility over subtle HUD scrims. */
    val hudControlSurface: Color,
    /** Slightly stronger borderless surface for active/expanded unfocused pills and tabs. */
    val hudControlSurfaceActive: Color,
    val panelSurface: Color,
    val cardSurface: Color,
    val cardSurfaceActive: Color,
    val panelBorder: Color,
    val focusFill: Color,
    val onFocus: Color,
    val onFocusMuted: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkSubtle: Color,
    val buttonFill: Color,
    val buttonFillExpanded: Color,
    val thumbnailPlayBadgeFill: Color,
    val accent: Color,
    val progressTrack: Color,
    val spinnerTrack: Color,
    val topScrimStart: Color,
    val topScrimMid: Color,
    val topScrimTail: Color,
    val bottomScrimText: Color,
    val bottomScrimEnd: Color,
)

/** Derives a video-legible [PlayerHudPalette] directly from the active [MonoColors]. */
internal fun playerHudPalette(colors: MonoColors): PlayerHudPalette {
    val isDark = colors.background.luminance() < LIGHT_THEME_LUMINANCE_THRESHOLD
    val scrimBase = if (isDark) colors.background else LightThemeFallbackBackdrop
    val surfaceBase = if (isDark) colors.surface else LightThemeFallbackSurface
    val surfaceVariantBase = if (isDark) colors.surfaceVariant else LightThemeFallbackSurfaceVariant
    val ink = if (isDark) colors.onBackground else LightThemeFallbackInk
    val inkMuted = if (isDark) colors.onSurfaceMuted else LightThemeFallbackInkMuted
    val focusFill = if (isDark) colors.focusFill else LightThemeFallbackInk
    val onFocus = if (isDark) colors.onFocus else LightThemeFallbackBackdrop
    val onFocusMuted = if (isDark) colors.onFocusMuted else LightThemeFallbackBackdrop.copy(alpha = 0.78f)
    val buttonFill = if (isDark) colors.buttonFill else LightThemeFallbackInk.copy(alpha = 0.20f)
    val progressTrack = if (isDark) colors.progressTrack else LightThemeFallbackInk.copy(alpha = 0.35f)
    val hudControlBase = lerp(surfaceVariantBase, ink, HUD_CONTROL_SURFACE_LIFT)
    val hudControlActiveBase = lerp(surfaceVariantBase, ink, HUD_CONTROL_SURFACE_ACTIVE_LIFT)

    return PlayerHudPalette(
        scrimBase = scrimBase,
        hudControlSurface = hudControlBase.copy(alpha = HUD_CONTROL_SURFACE_ALPHA),
        hudControlSurfaceActive = hudControlActiveBase.copy(alpha = HUD_CONTROL_SURFACE_ACTIVE_ALPHA),
        panelSurface = surfaceBase.copy(alpha = PANEL_SURFACE_ALPHA),
        cardSurface = surfaceBase.copy(alpha = CARD_SURFACE_ALPHA),
        cardSurfaceActive = surfaceVariantBase.copy(alpha = CARD_SURFACE_ACTIVE_ALPHA),
        panelBorder = inkMuted.copy(alpha = PANEL_BORDER_ALPHA),
        focusFill = focusFill,
        onFocus = onFocus,
        onFocusMuted = onFocusMuted,
        ink = ink,
        inkMuted = inkMuted,
        inkSubtle = ink.copy(alpha = 0.82f),
        buttonFill = buttonFill,
        buttonFillExpanded = ink.copy(alpha = 0.28f),
        thumbnailPlayBadgeFill = scrimBase.copy(alpha = 0.68f),
        accent = colors.accent,
        progressTrack = progressTrack,
        spinnerTrack = ink.copy(alpha = 0.20f),
        topScrimStart = scrimBase.copy(alpha = TOP_SCRIM_START_ALPHA),
        topScrimMid = scrimBase.copy(alpha = TOP_SCRIM_MID_ALPHA),
        topScrimTail = scrimBase.copy(alpha = TOP_SCRIM_TAIL_ALPHA),
        bottomScrimText = scrimBase.copy(alpha = BOTTOM_SCRIM_TEXT_ALPHA),
        bottomScrimEnd = scrimBase.copy(alpha = BOTTOM_SCRIM_END_ALPHA),
    )
}

/** Read-only accessor for the active theme's [PlayerHudPalette]. */
internal object PlayerHudTheme {
    val palette: PlayerHudPalette
        @Composable @ReadOnlyComposable get() = playerHudPalette(MonoThemeTokens.colors)
}

internal fun topHudScrimBrush(palette: PlayerHudPalette): Brush = Brush.verticalGradient(
    0.00f to palette.topScrimStart,
    0.38f to palette.topScrimMid,
    0.72f to palette.topScrimTail,
    1.00f to Color.Transparent,
)

/**
 * Draws one dp-measured bottom scrim from [solidFrom] down past the bottom (plus [bleedBottom]),
 * fading in [fade] dp above it and bleeding [bleedX] dp sideways, without taking layout room.
 * [strength] is read at draw time.
 */
internal fun Modifier.playerBottomScrim(
    palette: PlayerHudPalette,
    solidFrom: Dp,
    fade: Dp,
    bleedX: Dp = 0.dp,
    bleedBottom: Dp = 0.dp,
    strength: () -> Float = { 1f },
): Modifier = drawBehind {
    val startY = (solidFrom - fade).toPx()
    val endY = size.height + bleedBottom.toPx()
    val totalHeight = endY - startY
    val p = (fade.toPx() / totalHeight).coerceAtMost(1f)
    val colorStops = arrayOf(
        0f to palette.scrimBase.copy(alpha = 0f),
        0.25f * p to palette.scrimBase.copy(alpha = 0.12f),
        0.5f * p to palette.scrimBase.copy(alpha = 0.40f),
        0.75f * p to palette.scrimBase.copy(alpha = 0.70f),
        p to palette.bottomScrimText,
        1f to palette.bottomScrimEnd,
    )
    drawRect(
        brush = Brush.verticalGradient(*colorStops, startY = startY, endY = endY),
        topLeft = Offset(-bleedX.toPx(), startY),
        size = Size(size.width + 2f * bleedX.toPx(), totalHeight),
        alpha = strength(),
    )
}

/**
 * Adapts [LocalMonoColors] for video-overlaid player HUD surfaces, popovers, and side panels while
 * preserving the user's active Mono theme (`background`, `surface`, `accent`, `focusFill`, etc.).
 */
internal fun playerOverlayMonoColors(colors: MonoColors): MonoColors {
    val palette = playerHudPalette(colors)
    val isDark = colors.background.luminance() < LIGHT_THEME_LUMINANCE_THRESHOLD
    return if (isDark) {
        colors.copy(
            scrim = palette.scrimBase.copy(alpha = 0.52f),
            popupSurface = palette.panelSurface,
            popupSurfaceBare = palette.panelSurface,
            popupBorder = palette.panelBorder,
        )
    } else {
        colors.copy(
            background = LightThemeFallbackBackdrop,
            surface = LightThemeFallbackSurface,
            surfaceVariant = LightThemeFallbackSurfaceVariant,
            onBackground = palette.ink,
            onSurfaceMuted = palette.inkMuted,
            scrim = palette.scrimBase.copy(alpha = 0.52f),
            focusFill = palette.focusFill,
            onFocus = palette.onFocus,
            onFocusMuted = palette.onFocusMuted,
            buttonFill = palette.buttonFill,
            popupSurface = palette.panelSurface,
            popupSurfaceBare = palette.panelSurface,
            popupBorder = palette.panelBorder,
            progressTrack = palette.progressTrack,
        )
    }
}

/** Provides theme-preserving translucent [MonoColors] to all player HUD surfaces and dialogs. */
@Composable
internal fun ProvidePlayerCinemaTheme(content: @Composable () -> Unit) {
    val adapted = playerOverlayMonoColors(MonoThemeTokens.colors)
    CompositionLocalProvider(
        LocalMonoColors provides adapted,
        content = content,
    )
}

/** Time runs from left to right in every language: only the timeline and the transport buttons use this. */
@Composable
internal fun PlayerLtr(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

/**
 * [MonoColors] for `Subtitle style`: the same dark panel surface as the other player panels, with a light
 * scrim so the subtitle being styled stays visible on the video behind it.
 */
internal fun subtitleStyleOverlayMonoColors(colors: MonoColors): MonoColors {
    val base = playerOverlayMonoColors(colors)
    val palette = playerHudPalette(colors)
    return base.copy(
        scrim = palette.scrimBase.copy(alpha = SUBTITLE_STYLE_SCRIM_ALPHA),
        popupBorder = Color.Transparent,
        onFocus = palette.onFocus,
        onFocusMuted = palette.onFocus,
    )
}
