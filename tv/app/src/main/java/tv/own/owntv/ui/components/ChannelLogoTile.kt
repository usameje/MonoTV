package tv.own.owntv.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.get
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.ui.components.mono.rememberFirstScreenPicture
import tv.own.owntv.ui.shared.theme.MonoRadii
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * A channel logo on its tile.
 *
 * Provider logos are overwhelmingly transparent PNGs, so a tile with a solid fill shows that fill
 * through the artwork as a black square around it. The fill is therefore drawn only when there is no
 * logo to show — while [fallback] is on screen, or after the image fails to load.
 *
 * Transparency alone is not enough, though: most logos are drawn for a light background, so a
 * dark-ink one (A&E, ABC) then disappears into the dark UI. Each logo's own ink is measured once and
 * the few that would be unreadable get a plate behind them, in the opposite luminance to the surface
 * they sit on. A solid badge with its own light and dark parts (TF1's disc) is readable by itself and gets none. The artwork itself is never recoloured, and the tile never changes size, so a plate
 * appearing cannot shift the layout around it.
 *
 * The corners are rounded where the picture is really drawn inside the tile, whatever its proportions. Only a
 * picture that fills its rectangle is clipped; transparent artwork stays whole and its plate has the round corners.
 */
@Composable
fun ChannelLogoTile(
    logoUrl: String?,
    modifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier.fillMaxSize(),
    fill: Color = tv.own.owntv.ui.theme.StageColors.Ink.copy(alpha = 0.04f),
    contentScale: ContentScale = ContentScale.Fit,
    /** What the tile sits on, which decides whether a logo needs a plate. */
    surface: Color = tv.own.owntv.ui.theme.StageColors.GlassOff,
    /** How round the picture and its plate are. */
    corner: Dp = MonoRadii.small,
    /** A picture narrower than the tile stands at its start edge, not in its middle. */
    atStart: Boolean = false,
    fallback: @Composable () -> Unit,
) {
    // null = still loading, true = loaded, false = failed. Keyed on the URL so a recycled row
    // re-evaluates rather than inheriting the previous channel's outcome.
    var loaded by remember(logoUrl) { mutableStateOf<Boolean?>(null) }
    var ink by remember(logoUrl) { mutableIntStateOf(logoUrl?.let(logoInk::get) ?: LOGO_INK_NONE) }
    var picture by remember(logoUrl) { mutableStateOf<Size?>(null) }
    // Where a small logo in a large empty picture is: the picture is then asked for again, larger and cut.
    var art by remember(logoUrl) { mutableStateOf(logoUrl?.let(logoArt::get)) }
    var pending by remember(logoUrl) { mutableStateOf<Bitmap?>(null) }
    // The link of the picture really drawn: another source's when the first did not load (LogoFallback).
    var drawnUrl by remember(logoUrl) { mutableStateOf(logoUrl) }
    val showLogo = !logoUrl.isNullOrBlank() && loaded != false
    val gatePicture = rememberFirstScreenPicture(if (showLogo) logoUrl else null)

    // Measuring means reading every sampled pixel, so it happens off the main thread, once per logo
    // per run — the cache is consulted above before a row ever asks for it again.
    LaunchedEffect(logoUrl, pending) {
        val bitmap = pending ?: return@LaunchedEffect
        val url = drawnUrl ?: return@LaunchedEffect
        val (measured, small) = withContext(Dispatchers.Default) {
            if (bitmap.isRecycled) LOGO_INK_NONE to null else bitmap.measureInk() to bitmap.smallArt()
        }
        // One int per logo, but a catalog can hold six figures of them. Start over rather than grow
        // without limit; re-measuring a logo the user scrolls back to costs a fraction of a frame.
        if (logoInk.size > MAX_MEASURED_LOGOS) { logoInk.clear(); logoArt.clear() }
        if (small != null) logoArt[url] = small
        art = small
        logoInk[url] = measured
        ink = measured
        pending = null
    }

    val surfaceLuminance = surface.luminance()
    val needsPlate = ink != LOGO_INK_NONE && ink != LOGO_OPAQUE &&
        contrastRatio(Color(ink).luminance(), surfaceLuminance) < MIN_CONTRAST
    val drawn = picture
    val finish = when {
        drawn == null -> Modifier
        ink == LOGO_OPAQUE -> Modifier.clip(remember(drawn, contentScale, corner, atStart) { FittedPictureShape(drawn, contentScale, CornerSize(corner), atStart) })
        needsPlate -> Modifier.logoPlate(if (surfaceLuminance < 0.5f) LightPlate else DarkPlate, drawn, contentScale, corner, atStart)
        else -> Modifier
    }

    // Hardware bitmaps cannot be read back pixel by pixel. Logo tiles are tiny, so giving up the
    // hardware config costs nothing and is what makes the ink measurement possible at all.
    val platformContext = LocalPlatformContext.current
    val request = remember(logoUrl, platformContext, art) {
        ImageRequest.Builder(platformContext).data(logoUrl).allowHardware(false)
            .apply { art?.let { size(CUT_PICTURE_SIZE).transformations(LogoArtCut(it)) } }
            .build()
    }

    Box(if (showLogo) modifier else modifier.background(fill), contentAlignment = Alignment.Center) {
        if (showLogo) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = contentScale,
                alignment = if (atStart) Alignment.CenterStart else Alignment.Center,
                modifier = imageModifier.then(finish),
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            gatePicture?.done()
                            loaded = true
                            picture = Size(state.result.image.width.toFloat(), state.result.image.height.toFloat())
                            val url = state.result.request.data as? String ?: logoUrl
                            drawnUrl = url
                            val known = url?.let(logoInk::get)
                            if (known != null) { ink = known; art = url.let(logoArt::get) } else if (url != null) pending = (state.result.image as? BitmapImage)?.bitmap
                        }
                        is AsyncImagePainter.State.Error -> {
                            gatePicture?.done()
                            loaded = false
                        }
                        else -> Unit
                    }
                },
            )
        } else {
            fallback()
        }
    }
}

/** The plate behind a transparent logo: the picture's own rectangle with round corners, a little larger so they cut nothing. */
private fun Modifier.logoPlate(color: Color, picture: Size, scale: ContentScale, corner: Dp, atStart: Boolean): Modifier = drawBehind {
    val at = fittedPicture(picture, size, scale, PictureSide.of(atStart, layoutDirection))
    val radius = pictureCorner(at.size, corner.toPx())
    val plate = at.inflate(plateOverhang(radius))
    drawRoundRect(color, plate.topLeft, plate.size, CornerRadius(radius))
}

/** Mean ink colour per logo URL, measured once per app run. [LOGO_INK_NONE] means "leave it alone". */
private val logoInk = ConcurrentHashMap<String, Int>()

/** The logos that are small in their picture, by URL. */
private val logoArt = ConcurrentHashMap<String, LogoArt>()

/** How large a picture is read before it is cut to its logo, in pixels: the rest must still be sharp in its tile. */
private const val CUT_PICTURE_SIZE = 640

/** A logo with nothing to measure, or readable by itself: it is left alone. */
private const val LOGO_INK_NONE = 0

private const val OPAQUE_ALPHA = 0xFF shl 24

/** Artwork that fills its rectangle: no plate, but round corners. Never an ink, which always has full alpha. */
private const val LOGO_OPAQUE = 1

/** From this share of its rectangle on, artwork is a solid shape that brings its own background. */
private const val SOLID_SHARE = 0.7

/** A solid shape is readable by itself when at least this much of it is light and as much dark. */
private const val OWN_CONTRAST_SHARE = 0.3

// Readable (MIN_CONTRAST) on the dark page from the one luminance up, on the light page from the other down.
private const val LIGHT_FROM = 0.15f
private const val DARK_TO = 0.30f

/** Below this contrast ratio between the logo's ink and the surface behind it, the logo gets a plate. */
private const val MIN_CONTRAST = 3f

/** Upper bound on the ink cache, so a very large catalog cannot grow it without limit. */
private const val MAX_MEASURED_LOGOS = 4096

// Slightly off-white and off-black rather than pure: a pure-white plate glares on a TV in a dark room.
private val LightPlate = Color(0xFFEDF1F5)
private val DarkPlate = Color(0xFF161C24)

/**
 * The logo's mean colour, weighted by alpha so the transparent surround does not drag every logo
 * towards black. Returns [LOGO_INK_NONE] for a solid badge readable by itself and [LOGO_OPAQUE] for artwork that is essentially opaque — such a logo brings
 * its own background and is already readable on any surface.
 */
private fun Bitmap.measureInk(): Int {
    // Cap the work at a 48x48 grid however big the source is; a logo's ink does not need more.
    val stepX = max(1, width / 48)
    val stepY = max(1, height / 48)
    var samples = 0
    var opaque = 0
    var alphaSum = 0.0
    var light = 0.0
    var dark = 0.0
    var r = 0.0
    var g = 0.0
    var b = 0.0
    var y = 0
    while (y < height) {
        var x = 0
        while (x < width) {
            val pixel = this[x, y]
            val alpha = (pixel ushr 24) and 0xFF
            samples++
            if (alpha > 240) opaque++
            if (alpha > 0) {
                alphaSum += alpha.toDouble()
                r += ((pixel shr 16) and 0xFF).toDouble() * alpha
                g += ((pixel shr 8) and 0xFF).toDouble() * alpha
                b += (pixel and 0xFF).toDouble() * alpha
                val luminance = Color(pixel or OPAQUE_ALPHA).luminance()
                if (luminance >= LIGHT_FROM) light += alpha
                if (luminance <= DARK_TO) dark += alpha
            }
            x += stepX
        }
        y += stepY
    }
    if (samples == 0 || alphaSum == 0.0) return LOGO_INK_NONE
    if (opaque > samples * 0.9) return LOGO_OPAQUE
    if (opaque >= samples * SOLID_SHARE && min(light, dark) >= alphaSum * OWN_CONTRAST_SHARE) return LOGO_INK_NONE
    return android.graphics.Color.rgb(
        (r / alphaSum).toInt().coerceIn(0, 255),
        (g / alphaSum).toInt().coerceIn(0, 255),
        (b / alphaSum).toInt().coerceIn(0, 255),
    )
}

/** WCAG contrast ratio between two relative luminances, 1.0 (identical) to 21.0 (black on white). */
private fun contrastRatio(a: Float, b: Float): Float {
    val lighter = max(a, b)
    val darker = if (lighter == a) b else a
    return (lighter + 0.05f) / (darker + 0.05f)
}
