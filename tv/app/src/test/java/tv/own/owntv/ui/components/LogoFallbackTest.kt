package tv.own.owntv.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.network.NetworkResponse
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.logos.LogoLinks

/** A logo that does not load gives way to the channel's next source, quietly. Every test uses hosts of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LogoFallbackTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val asked = mutableListOf<String>()

    private inner class FakeChain(override val request: ImageRequest, val errors: Map<String, Throwable>) : Interceptor.Chain {
        override val size = coil3.size.Size.ORIGINAL
        override fun withRequest(request: ImageRequest) = FakeChain(request, errors)
        override fun withSize(size: coil3.size.Size) = this
        override suspend fun proceed(): ImageResult {
            val link = request.data as String
            asked += link
            val error = errors[link]
            if (error is CancellationException) throw error
            if (error != null) return ErrorResult(null, request, error)
            return SuccessResult(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImage(), request, DataSource.NETWORK)
        }
    }

    private fun load(link: String, errors: Map<String, Throwable> = emptyMap()): ImageResult = runBlocking {
        asked.clear()
        LogoFallback.intercept(FakeChain(ImageRequest.Builder(context).data(link).build(), errors))
    }

    private fun http(code: Int) = HttpException(NetworkResponse(code = code))

    @Test
    fun `a missing picture gives way to the next and is not asked again`() {
        LogoLinks.remember("http://a1/x", listOf("http://a2/x", "http://a3/x"))
        assertTrue(load("http://a1/x", mapOf("http://a1/x" to http(404))) is SuccessResult)
        assertEquals(listOf("http://a1/x", "http://a2/x"), asked)
        load("http://a1/x")
        assertEquals(listOf("http://a2/x"), asked)
    }

    @Test
    fun `when nothing loads the place learns it, and trouble is asked again`() {
        LogoLinks.remember("http://b1/x", listOf("http://b2/x"))
        val errors = mapOf("http://b1/x" to IOException(), "http://b2/x" to IOException())
        assertTrue(load("http://b1/x", errors) is ErrorResult)
        load("http://b1/x")
        assertEquals(listOf("http://b1/x"), asked)
    }

    @Test
    fun `a host rests after failing three times while others load`() {
        (1..4).forEach { LogoLinks.remember("http://c1/$it", listOf("http://c2/$it")) }
        (1..3).forEach { load("http://c1/$it", mapOf("http://c1/$it" to IOException())) }
        load("http://c1/4")
        assertEquals(listOf("http://c2/4"), asked)
    }

    @Test
    fun `a cancelled request says nothing about the link`() {
        LogoLinks.remember("http://d1/x", listOf("http://d2/x"))
        try {
            load("http://d1/x", mapOf("http://d1/x" to CancellationException()))
            fail("the cancellation must pass")
        } catch (_: CancellationException) {
        }
        load("http://d1/x")
        assertEquals(listOf("http://d1/x"), asked)
    }

    @Test
    fun `a picture without other sources passes untouched`() {
        assertTrue(load("http://e1/x", mapOf("http://e1/x" to http(404))) is ErrorResult)
        assertEquals(listOf("http://e1/x"), asked)
    }

    @Test
    fun `Imgur's removed picture is a missing one`() {
        fun code(url: String, endsAt: String): Int = OkHttpClient.Builder().addInterceptor(SharedLogoHttp).addInterceptor { chain ->
            Response.Builder().request(Request.Builder().url(endsAt).build()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("".toResponseBody()).build()
        }.build().newCall(Request.Builder().url(url).build()).execute().use { it.code }
        assertEquals(404, code("https://i.imgur.com/a.png", "https://i.imgur.com/removed.png"))
        assertEquals(200, code("https://i.imgur.com/a.png", "https://i.imgur.com/a.png"))
    }
}
