package tv.own.owntv.features.shell.mono

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.features.shell.observeMonoTheme
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

class MonoShellThemeResolutionTest {

    @Test
    fun `observeMonoTheme starts null and eagerly resolves persisted and live theme updates`() = runBlocking {
        val slugs = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val state = observeMonoTheme(slugs, scope)
            assertNull(state.value)

            slugs.emit("emerald")
            assertEquals(MonoThemeId.EMERALD, state.value)

            slugs.emit("rose")
            assertEquals(MonoThemeId.ROSE, state.value)

            slugs.emit("amber")
            assertEquals(MonoThemeId.AMBER, state.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `observeMonoTheme falls back to MIDNIGHT on blank or unknown slugs`() = runBlocking {
        val slugs = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val state = observeMonoTheme(slugs, scope)
            slugs.emit("")
            assertEquals(MonoThemeId.MIDNIGHT, state.value)

            slugs.emit("violet")
            assertEquals(MonoThemeId.VIOLET, state.value)

            slugs.emit("unknown_theme")
            assertEquals(MonoThemeId.MIDNIGHT, state.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `resolveMonoThemeColors matches dark and light palettes for every MonoThemeId`() {
        for (id in MonoThemeId.entries) {
            val dark = resolveMonoThemeColors(id, darkTheme = true)
            val light = resolveMonoThemeColors(id, darkTheme = false)
            assertEquals(MonoPalettes.dark(id), dark)
            assertEquals(MonoPalettes.light(id), light)
            assertNotEquals(dark.background, light.background)
        }
    }

    @Test
    fun `monoTvTypography applies font family to every text style`() {
        for (font in listOf(FontFamily.Serif, FontFamily.Monospace)) {
            val type = monoTvTypography(font)
            assertEquals(font, type.display.fontFamily)
            assertEquals(font, type.title.fontFamily)
            assertEquals(font, type.heading.fontFamily)
            assertEquals(font, type.body.fontFamily)
            assertEquals(font, type.label.fontFamily)
            assertEquals(font, type.meta.fontFamily)
            assertEquals(font, type.cardTitle.fontFamily)
            assertEquals(font, type.button.fontFamily)
            assertEquals(font, type.clock.fontFamily)
        }
    }

    @Test
    fun `resolveMonoShellBackground picks Mono background only for Mono UI`() {
        val monoBg = Color(0xFF0D1A15)
        val stagePage = Color(0xFF05080A)
        assertEquals(monoBg, resolveMonoShellBackground(monoUi = true, monoBg = monoBg, stagePage = stagePage))
        assertEquals(stagePage, resolveMonoShellBackground(monoUi = false, monoBg = monoBg, stagePage = stagePage))
    }
}
