package tv.own.owntv.ui.shared.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Design color roles for MonoTV's redesigned TV and Mobile UI. Every palette is dark.
 */
@Immutable
data class MonoColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val accent: Color,
    val onAccent: Color,
    val onBackground: Color,
    val onSurfaceMuted: Color,
    val scrim: Color,
    val error: Color,
    val focusFill: Color = onBackground,
    val onFocus: Color = background,
    val onFocusMuted: Color = background.copy(alpha = 0.78f),
    /** The resting fill of the hero's buttons: the text colour at 20%. */
    val buttonFill: Color = onBackground.copy(alpha = 0.20f),
    /** The resting fill of our keyboard's keys, many side by side and so softer than a button: the text colour at 10%. */
    val keyFill: Color = onBackground.copy(alpha = 0.10f),
    /** A popup over the [scrim]: the page shows through a little. */
    val popupSurface: Color = surface.copy(alpha = 0.85f),
    /** A popup or a message with no full scrim behind it, readable over a white picture. */
    val popupSurfaceBare: Color = surface.copy(alpha = 0.97f),
    val popupBorder: Color = onBackground.copy(alpha = 0.16f),
    /** Muted score colours, red to green, tuned for the dark surfaces. */
    val ratingScale: RatingScale = RatingScale.Dark,
    /** The same five bands tuned for the light [focusFill]: deeper shades. */
    val ratingScaleOnFocus: RatingScale = RatingScale.OnLightFill,
    /** Darkens a picture under what is drawn on it (a progress bar, the player's cards). */
    val pictureShade: Color = Color.Black,
    /** The unfilled part of a progress bar, on a surface and on a picture, which shows through it. */
    val progressTrack: Color = onBackground.copy(alpha = PROGRESS_TRACK_ALPHA),
    /** A badge on a picture: the plain badge's fill over this palette's page, and the picture shows through it. */
    val badgeOnPicture: Color = onBackground.copy(alpha = BADGE_FILL_ALPHA).compositeOver(background).copy(alpha = 0.70f),
    /** The plain badge's see-through fill. */
    val badgeFill: Color = onBackground.copy(alpha = BADGE_FILL_ALPHA),
    /** The card of a channel that does not play: a large area, so far lighter than a badge, with a hairline around it. */
    val failureFill: Color = onBackground.copy(alpha = 0.06f),
    val failureBorder: Color = onBackground.copy(alpha = 0.12f),
)

private const val PROGRESS_TRACK_ALPHA = 0.35f

/** The plain badge's fill: the text colour at this opacity. */
internal const val BADGE_FILL_ALPHA = 0.16f

/** The five score colours, from a poor score to an excellent one. */
@Immutable
data class RatingScale(
    val poor: Color,
    val fair: Color,
    val average: Color,
    val good: Color,
    val excellent: Color,
) {
    companion object {
        val Dark = RatingScale(Color(0xFFE5776E), Color(0xFFE8995A), Color(0xFFDCC558), Color(0xFFA3CF74), Color(0xFF55BE80))
        /** Deep shades that keep at least 4.5:1 on the light focus fill (#F2F2EE). */
        val OnLightFill = RatingScale(Color(0xFFA82E24), Color(0xFF9A5300), Color(0xFF6F5C00), Color(0xFF47731A), Color(0xFF16643A))
    }
}

/**
 * Canonical palettes for every [MonoThemeId].
 *
 * Dark `background` and `accent` match `brand/themes.json`; derived surface/muted/error/scrim
 * roles are owned here.
 */
object MonoPalettes {
    private val DarkOnBackground = Color(0xFFF2F2EE)
    private val DarkError = Color(0xFFFF8A7A)
    private val DarkScrim = Color(2, 5, 6).copy(alpha = 0.55f)

    private fun darkPalette(
        background: Color,
        surface: Color,
        surfaceVariant: Color,
        accent: Color,
        onSurfaceMuted: Color,
    ) = MonoColors(
        background = background,
        surface = surface,
        surfaceVariant = surfaceVariant,
        accent = accent,
        onAccent = background,
        onBackground = DarkOnBackground,
        onSurfaceMuted = onSurfaceMuted,
        scrim = DarkScrim,
        error = DarkError,
    )

    val MidnightDark = darkPalette(
        background = Color(0xFF0F1222),
        surface = Color(0xFF1D1F2E),
        surfaceVariant = Color(0xFF2A2D3A),
        accent = Color(0xFF8B9BFF),
        onSurfaceMuted = Color(0xFFA9AAAD),
    )

    val GraphiteDark = darkPalette(
        background = Color(0xFF17181B),
        surface = Color(0xFF242528),
        surfaceVariant = Color(0xFF313234),
        accent = Color(0xFFA3A8B3),
        onSurfaceMuted = Color(0xFFACACAA),
    )

    val VioletDark = darkPalette(
        background = Color(0xFF1A1226),
        surface = Color(0xFF271F32),
        surfaceVariant = Color(0xFF342D3E),
        accent = Color(0xFFB794F6),
        onSurfaceMuted = Color(0xFFADAAAE),
    )

    val EmeraldDark = darkPalette(
        background = Color(0xFF0D1A15),
        surface = Color(0xFF1B2722),
        surfaceVariant = Color(0xFF28342F),
        accent = Color(0xFF3DDC97),
        onSurfaceMuted = Color(0xFFA9ADA9),
    )

    val AmberDark = darkPalette(
        background = Color(0xFF1C150C),
        surface = Color(0xFF29221A),
        surfaceVariant = Color(0xFF363027),
        accent = Color(0xFFF5B23D),
        onSurfaceMuted = Color(0xFFAEABA6),
    )

    val RoseDark = darkPalette(
        background = Color(0xFF1F1017),
        surface = Color(0xFF2C1E24),
        surfaceVariant = Color(0xFF382B31),
        accent = Color(0xFFFF7AA8),
        onSurfaceMuted = Color(0xFFAEAAA9),
    )

    fun of(theme: MonoThemeId): MonoColors = when (theme) {
        MonoThemeId.MIDNIGHT -> MidnightDark
        MonoThemeId.GRAPHITE -> GraphiteDark
        MonoThemeId.VIOLET -> VioletDark
        MonoThemeId.EMERALD -> EmeraldDark
        MonoThemeId.AMBER -> AmberDark
        MonoThemeId.ROSE -> RoseDark
    }
}
