package tv.own.owntv.core.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import tv.own.owntv.ui.theme.animationsOn

/**
 * Gives [content] the selected language: texts, resources and the reading direction, all in place. The activity is
 * never recreated for a language, so the page, its state and the focus stay as they are.
 *
 *   - `stringResource` and its relatives read `LocalResources`, and painters read `LocalContext` as well, so all four
 *     locals are provided together.
 *   - A dialog is a window of its own and starts from the activity's resources again; `MainActivity.getResources`
 *     answers in the same language through [ActivityLanguage].
 *   - The focus system takes its direction from the host view, so the view tree gets the direction too.
 *   - The shapes of Chinese and Japanese signs follow the process's locale list, which `LocaleStore.set` updates.
 *
 * With animations on, the old picture stays on top until the new one is drawn and then fades, so no empty or
 * half-changed frame is seen.
 */
@Composable
fun LocalizedContent(
    localeStore: LocaleStore,
    content: @Composable () -> Unit,
) {
    val hostContext = LocalContext.current
    val tag by localeStore.currentTag.collectAsStateWithLifecycle()
    var shownTag by remember { mutableStateOf(tag) }
    val old = rememberOldPicture()
    val soft = animationsOn
    LaunchedEffect(tag) {
        if (tag == shownTag) return@LaunchedEffect old.drop()
        if (soft) old.take()
        shownTag = tag
        old.fade()
    }

    // AppLocale.wrap() is correct for attachBaseContext, but its ContextImpl result is not a safe
    // Compose LocalContext: it loses the Activity wrapper. Keep the Activity as the base while
    // delegating resources/assets to the localized configuration context.
    // Keyed on the whole host configuration, not only the tag: the manifest's configChanges keep the
    // Activity alive across uiMode/density/screen changes, and wrap() copies the configuration at
    // call time — so without this key the screens would keep the old dark/light mode and density.
    val hostConfig = LocalConfiguration.current
    val wrapped = remember(hostContext, shownTag, hostConfig) { AppLocale.wrapForCompose(hostContext, shownTag) }
    val resources: Resources = wrapped.resources
    val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val window = LocalView.current.rootView
    DisposableEffect(window, rtl) {
        window.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        onDispose { }
    }
    CompositionLocalProvider(
        LocalConfiguration provides resources.configuration,
        LocalContext provides wrapped,
        LocalResources provides resources,
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
        Box(Modifier.fillMaxSize().then(old.modifier)) { content() }
    }
}

/** The page as it looked before the language changed, drawn over it until the new page is ready. */
private class OldPicture(private val layer: GraphicsLayer) {
    private var taking by mutableStateOf(false)
    private var picture by mutableStateOf<ImageBitmap?>(null)
    private val alpha = Animatable(1f)

    val modifier = Modifier.drawWithContent {
        if (taking) {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        } else {
            drawContent()
        }
        picture?.let { drawImage(it, alpha = alpha.value) }
    }

    /** Takes the picture; without one (no memory, no hardware) the language simply changes at once. */
    suspend fun take() {
        taking = true
        try {
            repeat(2) { withFrameNanos { } }
            val taken = layer.toImageBitmap()
            alpha.snapTo(1f)
            picture = taken
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            picture = null
        } finally {
            taking = false
        }
    }

    suspend fun fade() {
        if (picture == null) return
        // The first frame composes and draws the new page, the second only comes once that is done.
        repeat(2) { withFrameNanos { } }
        alpha.animateTo(0f, tween(FADE_MS))
        drop()
    }

    fun drop() {
        picture = null
    }
}

@Composable
private fun rememberOldPicture(): OldPicture {
    val layer = rememberGraphicsLayer()
    return remember(layer) { OldPicture(layer) }
}

private const val FADE_MS = 220

/**
 * The activity's resources in the language chosen now. The activity's own were made in the language it started with,
 * and every dialog, picture-in-picture button and system window starts from them.
 */
internal class ActivityLanguage(private val base: Context, private val localeStore: LocaleStore) {
    private val startTag = localeStore.currentTag.value
    private var tag: String? = null
    private var config: Configuration? = null
    private var localized: Resources? = null

    fun resources(own: Resources): Resources {
        val now = localeStore.currentTag.value
        if (now == startTag) return own
        localized?.takeIf { now == tag && own.configuration == config }?.let { return it }
        return AppLocale.wrap(base, now).resources.also {
            tag = now
            config = Configuration(own.configuration)
            localized = it
        }
    }
}
