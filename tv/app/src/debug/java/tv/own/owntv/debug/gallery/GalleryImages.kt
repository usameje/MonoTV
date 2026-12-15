package tv.own.owntv.debug.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import java.io.File

internal const val IMAGE_COUNT = 12

/** Placeholder pictures drawn on the device, so the gallery ships and downloads no artwork. */
internal class GalleryImages(
    val posters: List<File>,
    val stills: List<File>,
    val logos: List<File>,
    /** The first is almost white, the hardest case for text laid over a picture. */
    val backdrops: List<File>,
    val whiteLogo: File,
    val darkLogo: File,
)

/** Larger than the cards, so the image loader has to size them down as it does real artwork. */
internal fun generateGalleryImages(context: Context): GalleryImages {
    val dir = File(context.cacheDir, "gallery").apply { mkdirs() }
    fun files(name: String, draw: (Int) -> Bitmap) = List(IMAGE_COUNT) { index ->
        File(dir, "$name$index.png").also { file ->
            if (!file.exists()) {
                val bitmap = draw(index)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
    }
    fun ink(name: String, color: Int) = File(dir, "$name.png").also { file ->
        val bitmap = wordLogo(color)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    return GalleryImages(
        posters = files("poster") { scene(400, 600, it) },
        stills = files("still") { scene(640, 360, it + 5) },
        logos = files("logo", ::logo),
        backdrops = List(3) { index ->
            File(dir, "backdrop$index.png").also { file ->
                if (!file.exists()) {
                    // Wider than the screen, so the loader has to size it down.
                    val bitmap = if (index == 0) brightScene(2560, 1440) else scene(2560, 1440, index + 1)
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
        },
        whiteLogo = ink("white", Color.WHITE),
        darkLogo = ink("dark", Color.BLACK),
    )
}

private fun hue(index: Int, lightness: Float) =
    Color.HSVToColor(floatArrayOf(index * 67f % 360f, 0.55f, lightness))

private fun scene(width: Int, height: Int, index: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, width * 0.6f, height.toFloat(), hue(index, 0.75f), hue(index + 2, 0.2f), Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    paint.shader = null
    paint.color = Color.argb(70, 255, 255, 255)
    canvas.drawCircle(width * (0.25f + index % 3 * 0.25f), height * 0.35f, height * 0.18f, paint)
    paint.color = Color.argb(110, 0, 0, 0)
    canvas.drawRect(0f, height * 0.72f, width.toFloat(), height.toFloat(), paint)
    return bitmap
}

/** A snow field at noon: near white everywhere, with just enough shape to see the fades. */
private fun brightScene(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.rgb(250, 250, 250))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = Color.WHITE
    canvas.drawCircle(width * 0.3f, height * 0.4f, height * 0.25f, paint)
    paint.color = Color.rgb(225, 235, 245)
    canvas.drawCircle(width * 0.75f, height * 0.55f, height * 0.3f, paint)
    return bitmap
}

/** A transparent station mark, like most providers' logos. */
private fun logo(index: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = hue(index, 0.9f)
    canvas.drawRoundRect(70f, 25f, 250f, 135f, 30f, 30f, paint)
    paint.color = Color.WHITE
    paint.textSize = 72f
    paint.textAlign = Paint.Align.CENTER
    paint.isFakeBoldText = true
    canvas.drawText("TV${index + 1}", 160f, 105f, paint)
    return bitmap
}

/** Lettering alone in one ink, the kind that disappears into a surface of its own brightness. */
private fun wordLogo(color: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = color
    paint.textSize = 96f
    paint.isFakeBoldText = true
    paint.textAlign = Paint.Align.CENTER
    Canvas(bitmap).drawText("NEWS", 160f, 112f, paint)
    return bitmap
}
