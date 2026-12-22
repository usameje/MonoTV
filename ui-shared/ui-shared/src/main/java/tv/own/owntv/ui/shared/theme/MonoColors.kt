package tv.own.owntv.ui.shared.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Design color roles for MonoTV's redesigned TV and Mobile UI.
 */
@Immutable
data class MonoColors(
    val isDark: Boolean,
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
    /** The resting fill of the hero's buttons: the text colour at 20%, so white-ish on dark and dark on light. */
    val buttonFill: Color = onBackground.copy(alpha = 0.20f),
    val popupSurface: Color = surface.copy(alpha = 0.97f),
    val popupBorder: Color = onBackground.copy(alpha = 0.16f),
    /** Muted score colours, red to green, tuned for this palette's dark or light surfaces. */
    val ratingScale: RatingScale = if (isDark) RatingScale.Dark else RatingScale.Light,
    /** The same five bands tuned for [focusFill]: deeper shades on a dark theme's light fill, paler ones on a light theme's dark fill. */
    val ratingScaleOnFocus: RatingScale = if (isDark) RatingScale.OnLightFill else RatingScale.Dark,
    /** Darkens a picture under what is drawn on it (a progress bar, the player's cards), the same in dark and light. */
    val pictureShade: Color = Color.Black,
    /** What is drawn on a picture or a video, the same in dark and light. */
    val onPicture: Color = Color(0xFFF2F2EE),
    /**
     * The accent on a dark gradient or scrim: the same theme's dark accent. A light palette's own accent is there
     * about as bright as a bar's empty part.
     */
    val accentOnDark: Color = accent,
    /** The unfilled part of a progress bar on a surface, or on a picture washed with the page colour. */
    val progressTrack: Color = onBackground.copy(alpha = PROGRESS_TRACK_ALPHA),
    /** The unfilled part of a progress bar on a dark gradient or scrim over a picture or a video. */
    val progressTrackOnPicture: Color = onPicture.copy(alpha = PROGRESS_TRACK_ALPHA),
    /** A badge on a picture: the plain badge's fill over this palette's page, and the picture shows through it. */
    val badgeOnPicture: Color = onBackground.copy(alpha = BADGE_FILL_ALPHA).compositeOver(background).copy(alpha = 0.70f),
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
        val Light = RatingScale(Color(0xFFB3382E), Color(0xFFB4640F), Color(0xFF8A7300), Color(0xFF55851C), Color(0xFF1C7440))
    }
}

/**
 * Canonical dark and light palettes for every [MonoThemeId].
 *
 * Dark `background` and `accent` match `brand/themes.json`; derived dark surface/muted/error/scrim
 * roles and all light palettes are owned here.
 */
object MonoPalettes {
    private val DarkOnBackground = Color(0xFFF2F2EE)
    private val DarkError = Color(0xFFFF8A7A)
    private val DarkScrim = Color(2, 5, 6).copy(alpha = 0.55f)

    private val LightOnBackground = Color(0xFF17181B)
    private val LightSurface = Color(0xFFFFFFFF)
    private val LightError = Color(0xFFB3261E)
    private val LightScrim = Color(20, 32, 28).copy(alpha = 0.30f)
    private val LightOnAccent = Color(0xFFFFFFFF)

    private fun darkPalette(
        background: Color,
        surface: Color,
        surfaceVariant: Color,
        accent: Color,
        onSurfaceMuted: Color,
    ) = MonoColors(
        isDark = true,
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

    private fun lightPalette(
        background: Color,
        surfaceVariant: Color,
        accent: Color,
        accentOnDark: Color,
        onSurfaceMuted: Color,
    ) = MonoColors(
        isDark = false,
        background = background,
        surface = LightSurface,
        surfaceVariant = surfaceVariant,
        accent = accent,
        accentOnDark = accentOnDark,
        onAccent = LightOnAccent,
        onBackground = LightOnBackground,
        onSurfaceMuted = onSurfaceMuted,
        scrim = LightScrim,
        error = LightError,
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

    val MidnightLight = lightPalette(
        background = Color(0xFFF8F9FF),
        surfaceVariant = Color(0xFFECEFFF),
        accent = Color(0xFF4259EA),
        accentOnDark = MidnightDark.accent,
        onSurfaceMuted = Color(0xFF5A5C5F),
    )

    val GraphiteLight = lightPalette(
        background = Color(0xFFF9FAFA),
        surfaceVariant = Color(0xFFF0F1F3),
        accent = Color(0xFF656B76),
        accentOnDark = GraphiteDark.accent,
        onSurfaceMuted = Color(0xFF5B5C5E),
    )

    val VioletLight = lightPalette(
        background = Color(0xFFFBF9FE),
        surfaceVariant = Color(0xFFF3EEFE),
        accent = Color(0xFF7E4ADC),
        accentOnDark = VioletDark.accent,
        onSurfaceMuted = Color(0xFF5B5C5F),
    )

    val EmeraldLight = lightPalette(
        background = Color(0xFFF3FDF9),
        surfaceVariant = Color(0xFFE0F9EE),
        accent = Color(0xFF237954),
        accentOnDark = EmeraldDark.accent,
        onSurfaceMuted = Color(0xFF595D5E),
    )

    val AmberLight = lightPalette(
        background = Color(0xFFFEFAF3),
        surfaceVariant = Color(0xFFFDF3E0),
        accent = Color(0xFF8F6317),
        accentOnDark = AmberDark.accent,
        onSurfaceMuted = Color(0xFF5C5C5C),
    )

    val RoseLight = lightPalette(
        background = Color(0xFFFFF7FA),
        surfaceVariant = Color(0xFFFFEAF1),
        accent = Color(0xFFCE1756),
        accentOnDark = RoseDark.accent,
        onSurfaceMuted = Color(0xFF5D5B5E),
    )

    fun dark(theme: MonoThemeId): MonoColors = when (theme) {
        MonoThemeId.MIDNIGHT -> MidnightDark
        MonoThemeId.GRAPHITE -> GraphiteDark
        MonoThemeId.VIOLET -> VioletDark
        MonoThemeId.EMERALD -> EmeraldDark
        MonoThemeId.AMBER -> AmberDark
        MonoThemeId.ROSE -> RoseDark
    }

    fun light(theme: MonoThemeId): MonoColors = when (theme) {
        MonoThemeId.MIDNIGHT -> MidnightLight
        MonoThemeId.GRAPHITE -> GraphiteLight
        MonoThemeId.VIOLET -> VioletLight
        MonoThemeId.EMERALD -> EmeraldLight
        MonoThemeId.AMBER -> AmberLight
        MonoThemeId.ROSE -> RoseLight
    }

    fun of(theme: MonoThemeId, darkTheme: Boolean): MonoColors =
        if (darkTheme) dark(theme) else light(theme)
}
