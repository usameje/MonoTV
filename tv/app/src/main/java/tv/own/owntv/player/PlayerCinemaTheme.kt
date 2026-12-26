package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.MonoColors

/**
 * Dedicated neutral cinema-dark tokens for all fullscreen player chrome, popovers, side panels,
 * bottom bars, and shelves. Isolates playback UI from saturated app themes (e.g. Violet) so
 * panels never pick up a purple/translucent wash over video.
 */
internal object PlayerCinemaColors {
    val Background = Color(0xFF0D0F14)
    val Surface = Color(0xFF14171F)
    val SurfaceVariant = Color(0xFF222631)
    val CardSurface = Color(0xFF161922)

    /** Near-opaque charcoal panel/popover fill (alpha = 0.97f >= 0.96f). */
    val PanelSurface = Color(0xF70D0F14)

    /** Crisp 1dp hairline border on neutral dark panels/popovers. */
    val PanelBorder = Color(0x26FFFFFF)

    /** High-contrast focus state (>= 15:1 contrast ratio). */
    val FocusFill = Color(0xFFF5F5F7)
    val OnFocus = Color(0xFF0E1015)
    val OnFocusMuted = Color(0xCC0E1015)

    val Ink = Color(0xFFF5F5F7)
    val InkMuted = Color(0xFFA7ABB6)
    val InkSubtle = Color(0xCCFFFFFF)

    /** Directional scrim endpoints (zero live blur / RenderEffect). */
    val ScrimSoft = Color(0xB8000000)
    val ScrimMid = Color(0xCC000000)
    val ScrimDeep = Color(0xEB000000)

    /**
     * Borderless soft light-translucent resting fill matching `MonoTrailerScreen` /
     * `MonoColors.buttonFill` (`onBackground.copy(alpha = 0.20f)`).
     */
    val ButtonFill = Ink.copy(alpha = 0.20f)
    val ButtonFillExpanded = Ink.copy(alpha = 0.28f)

    /** Borderless translucent dark-glass circle behind the playing-episode thumbnail play icon. */
    val ThumbnailPlayBadgeFill = Color(0xA60D0F14)

    /** Unified slim cinema white timeline fill + whisper-subtle spinner track. */
    val VodTimelineFill = Color(0xFFF5F5F7)
    val TimelineTrack = Color(0x4DFFFFFF)
    val TimelineBuffered = Color(0x80FFFFFF)
    val SpinnerTrack = Color(0x26FFFFFF)

    /** Sole live "on-air" accent used by the pulsing live dot and active live/record indicators. */
    val LivePulseRed = Color(0xFFE50914)
    val BehindAmber = Color(0xFFE8A33D)
    val Error = Color(0xFFFF8A7A)

    val monoColors: MonoColors = MonoColors(
        background = Background,
        surface = Surface,
        surfaceVariant = SurfaceVariant,
        accent = VodTimelineFill,
        onAccent = OnFocus,
        onBackground = Ink,
        onSurfaceMuted = InkMuted,
        scrim = ScrimSoft,
        error = Error,
        focusFill = FocusFill,
        onFocus = OnFocus,
        onFocusMuted = OnFocusMuted,
        buttonFill = ButtonFill,
        keyFill = Color(0x1AFFFFFF),
        popupSurface = PanelSurface,
        popupSurfaceBare = PanelSurface,
        popupBorder = PanelBorder,
        pictureShade = Color.Black,
        progressTrack = TimelineTrack,
    )
}

/** Provides [PlayerCinemaColors.monoColors] to all player HUD surfaces and dialogs. */
@Composable
internal fun ProvidePlayerCinemaTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMonoColors provides PlayerCinemaColors.monoColors, content = content)
}
