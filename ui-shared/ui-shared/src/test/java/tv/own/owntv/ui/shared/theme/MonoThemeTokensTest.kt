package tv.own.owntv.ui.shared.theme

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class MonoThemeTokensTest {

    @Test
    fun darkBackgroundAndAccentMatchBrandThemesJson() {
        val themesFile = listOf(
            File("../../brand/themes.json"),
            File("../brand/themes.json"),
            File("brand/themes.json"),
        ).firstOrNull { it.isFile }
            ?: error("Could not locate brand/themes.json from ${File(".").absolutePath}")

        val array = JSONArray(themesFile.readText())
        assertEquals(MonoThemeId.entries.size, array.length())

        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val slug = item.getString("slug")
            val themeId = MonoThemeId.entries.firstOrNull { it.slug == slug }
                ?: error("Unknown theme slug in brand/themes.json: $slug")
            val palette = MonoPalettes.of(themeId)
            assertEquals("Dark background mismatch for $slug", parseHex(item.getString("background")), palette.background)
            assertEquals("Dark accent mismatch for $slug", parseHex(item.getString("accent")), palette.accent)
        }
    }

    @Test
    fun allSixPalettesMeetWcagContrast() {
        for (themeId in MonoThemeId.entries) {
            val label = themeId.name
            val p = MonoPalettes.of(themeId)

            val surfaces = listOf(
                "background" to p.background,
                "surface" to p.surface,
                "surfaceVariant" to p.surfaceVariant,
            )
            val foregrounds = listOf(
                "onBackground" to p.onBackground,
                "onSurfaceMuted" to p.onSurfaceMuted,
                "accent" to p.accent,
                "error" to p.error,
            )

            for ((fgName, fg) in foregrounds) {
                for ((bgName, bg) in surfaces) {
                    val ratio = contrastRatio(fg, bg)
                    assertTrue(
                        "$label: $fgName on $bgName contrast %.2f < 4.5".format(ratio),
                        ratio >= 4.5,
                    )
                }
            }

            // A focused text control: the background colour on a fill of the text colour.
            val focusRatio = contrastRatio(p.background, p.onBackground)
            assertTrue(
                "$label: background on onBackground contrast %.2f < 4.5".format(focusRatio),
                focusRatio >= 4.5,
            )

            val onAccentRatio = contrastRatio(p.onAccent, p.accent)
            assertTrue(
                "$label: onAccent on accent contrast %.2f < 4.5".format(onAccentRatio),
                onAccentRatio >= 4.5,
            )

            val onFocusRatio = contrastRatio(p.onFocus, p.focusFill)
            assertTrue(
                "$label: onFocus on focusFill contrast %.2f < 7.0".format(onFocusRatio),
                onFocusRatio >= 7.0,
            )

            val mutedOverFocus = compositeOver(p.onFocusMuted, p.focusFill)
            val onFocusMutedRatio = contrastRatio(mutedOverFocus, p.focusFill)
            assertTrue(
                "$label: onFocusMuted on focusFill contrast %.2f < 7.0".format(onFocusMutedRatio),
                onFocusMutedRatio >= 7.0,
            )

            // A resting hero button: the text colour on its translucent fill over the page colour
            // (the hero's scrim is the page colour where the buttons sit).
            val restingFill = compositeOver(p.buttonFill, p.background)
            val restingRatio = contrastRatio(p.onBackground, restingFill)
            assertTrue(
                "$label: onBackground on buttonFill contrast %.2f < 7.0".format(restingRatio),
                restingRatio >= 7.0,
            )

            // The lit row of an open list: apart from the page and from the focused row, and its count, on the badge's own fill, reads.
            assertTrue("$label: lit row on the page", contrastRatio(restingFill, p.background) >= 1.5)
            assertTrue("$label: focused row beside the lit one", contrastRatio(p.focusFill, restingFill) >= 4.5)
            val countFill = compositeOver(p.onBackground.copy(alpha = 0.14f), restingFill)
            assertTrue("$label: count on the lit row", contrastRatio(p.onBackground, countFill) >= 4.5)

            // A key of our keyboard at rest: soft (10%), but its shape still shows on the window and on the page, and its
            // letter reads on it. The letter, not the shape, carries the key, so the shape needs less than a button.
            for (under in listOf(p.surface, p.background)) {
                val key = compositeOver(p.keyFill, under)
                val edge = contrastRatio(key, under)
                assertTrue("$label: key on its window contrast %.2f < 1.25".format(edge), edge >= 1.25)
                val letter = contrastRatio(p.onBackground, key)
                assertTrue("$label: letter on a key contrast %.2f < 7.0".format(letter), letter >= 7.0)
            }

            // Score rings keep their band colour on the focus fill: every shade clears 4.5:1 on it.
            val onFocusBands = p.ratingScaleOnFocus.let { listOf(it.poor, it.fair, it.average, it.good, it.excellent) }
            onFocusBands.forEachIndexed { i, band ->
                val ratio = contrastRatio(band, p.focusFill)
                assertTrue("$label: rating band $i on focusFill contrast %.2f < 4.5".format(ratio), ratio >= 4.5)
            }

            assertTrue("$label: popupSurface alpha %.2f < 0.85".format(p.popupSurface.alpha), p.popupSurface.alpha >= 0.85f)
            // The worst that can be behind a popup is a white picture.
            val dimmed = compositeOver(p.scrim, Color.White)
            for ((name, popup) in listOf(
                "over the scrim" to compositeOver(p.popupSurface, dimmed),
                "without a scrim" to compositeOver(p.popupSurfaceBare, Color.White),
            )) {
                val text = contrastRatio(p.onBackground, popup)
                assertTrue("$label: text on a popup $name %.2f < 7.0".format(text), text >= 7.0)
                for ((ink, color) in listOf("muted" to p.onSurfaceMuted, "accent" to p.accent, "error" to p.error)) {
                    val ratio = contrastRatio(color, popup)
                    assertTrue("$label: $ink on a popup $name %.2f < 4.5".format(ratio), ratio >= 4.5)
                }
                val lit = contrastRatio(p.onBackground, compositeOver(p.buttonFill, popup))
                assertTrue("$label: the chosen row of a popup $name %.2f < 4.5".format(lit), lit >= 4.5)
            }
            assertTrue(
                "$label: popupBorder alpha must be > 0",
                p.popupBorder.alpha > 0f,
            )
        }
    }

    @Test
    fun typographyAndWeightsFollowGuide() {
        assertEquals(listOf(300, 400, 500, 600, 700), ReadexProSupportedWeights.map { it.weight })

        assertEquals(40f, MonoType.Tv.display.fontSize.value)
        assertEquals(24f, MonoType.Tv.title.fontSize.value)
        assertEquals(16f, MonoType.Tv.heading.fontSize.value)
        assertEquals(14f, MonoType.Tv.body.fontSize.value)
        assertEquals(14f, MonoType.Tv.label.fontSize.value)

        assertEquals(13f, MonoType.Tv.meta.fontSize.value)
        assertEquals(13f, MonoType.Tv.cardTitle.fontSize.value)
        assertEquals(14f, MonoType.Tv.button.fontSize.value)

        assertEquals(28f, MonoType.Mobile.display.fontSize.value)
        assertEquals(22f, MonoType.Mobile.title.fontSize.value)
        assertEquals(18f, MonoType.Mobile.heading.fontSize.value)
        assertEquals(16f, MonoType.Mobile.body.fontSize.value)
        assertEquals(14f, MonoType.Mobile.label.fontSize.value)
    }

    @Test
    fun everyTypographySlotClearsReadexProArabicBounds() {
        val slots = listOf(
            "Tv.display" to MonoType.Tv.display,
            "Tv.meta" to MonoType.Tv.meta,
            "Tv.cardTitle" to MonoType.Tv.cardTitle,
            "Tv.button" to MonoType.Tv.button,
            "Tv.heading" to MonoType.Tv.heading,
            "Tv.body" to MonoType.Tv.body,
            "Tv.label" to MonoType.Tv.label,
            "Mobile.display" to MonoType.Mobile.display,
            "Mobile.title" to MonoType.Mobile.title,
            "Mobile.heading" to MonoType.Mobile.heading,
            "Mobile.body" to MonoType.Mobile.body,
            "Mobile.label" to MonoType.Mobile.label,
        )
        for ((name, style) in slots) {
            val ratio = style.lineHeight.value / style.fontSize.value
            assertTrue(
                "$name lineHeight/fontSize ratio %.4f < 1.473".format(ratio),
                ratio >= 1.473f,
            )
        }
    }

    private fun parseHex(hex: String): Color {
        val raw = hex.trim().removePrefix("#")
        return Color(0xFF000000L or raw.toLong(16))
    }

    private fun relativeLuminance(c: Color): Double {
        fun linearize(channel: Float): Double {
            val v = channel.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(c.red) +
            0.7152 * linearize(c.green) +
            0.0722 * linearize(c.blue)
    }

    private fun compositeOver(fg: Color, bg: Color): Color {
        val a = fg.alpha
        val inv = 1f - a
        return Color(
            red = fg.red * a + bg.red * inv,
            green = fg.green * a + bg.green * inv,
            blue = fg.blue * a + bg.blue * inv,
            alpha = 1f,
        )
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val hi = max(la, lb)
        val lo = min(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }
}
