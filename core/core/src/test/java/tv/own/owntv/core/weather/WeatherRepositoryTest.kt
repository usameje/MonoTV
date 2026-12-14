package tv.own.owntv.core.weather

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.CoreBuildInfo

class WeatherRepositoryTest {

    private val originalVersionName = CoreBuildInfo.versionName

    @After
    fun restoreBuildInfo() {
        CoreBuildInfo.versionName = originalVersionName
    }

    @Test
    fun get_withBlankLocationAndIpLookupDisabled_returnsNullWithoutNetworkCalls() = runTest {
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        val info = repo.get()

        assertNull(info)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun get_withManualCity_geocodesAndFetchesWithoutCallingIpapi() = runTest {
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        val info = repo.get(manualLocation = "London", allowIpLookup = false)

        assertNotNull(info)
        assertEquals("London", info!!.city)
        assertEquals(18.5f, info.temperatureC, 0.01f)
        assertEquals(0, info.weatherCode)
        assertTrue(info.isDay)
        assertEquals(2, requests.size)
        assertTrue(requests[0].url.startsWith("https://geocoding-api.open-meteo.com/v1/search?name=London"))
        assertTrue(requests[1].url.startsWith("https://api.open-meteo.com/v1/forecast?latitude=51.5072&longitude=-0.1276"))
        assertFalse(requests.any { it.url.contains("ipapi.co") })
    }

    @Test
    fun get_withLatLon_fetchesForecastDirectlyWithoutIpapiOrGeocoding() = runTest {
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        val info = repo.get(manualLocation = "51.5,-0.12", allowIpLookup = false)

        assertNotNull(info)
        assertEquals("51.5,-0.12", info!!.city)
        assertEquals(1, requests.size)
        assertTrue(requests[0].url.startsWith("https://api.open-meteo.com/v1/forecast?latitude=51.5&longitude=-0.12"))
    }

    @Test
    fun get_withBlankLocationAndIpLookupEnabled_callsIpapiWithMonoTvUserAgent() = runTest {
        CoreBuildInfo.versionName = "0.2.0"
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        val info = repo.get(manualLocation = "", allowIpLookup = true)

        assertNotNull(info)
        assertEquals("Berlin", info!!.city)
        assertEquals(2, requests.size)
        assertEquals("https://ipapi.co/json/", requests[0].url)
        assertEquals("MonoTV/0.2.0", requests[0].userAgent)
        assertTrue(requests[1].url.startsWith("https://api.open-meteo.com/v1/forecast?latitude=52.52&longitude=13.405"))
    }

    @Test
    fun get_withBlankVersionName_fallsBackToDefaultVersionInIpapiUserAgent() = runTest {
        CoreBuildInfo.versionName = ""
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        val info = repo.get(manualLocation = "", allowIpLookup = true)

        assertNotNull(info)
        assertEquals("https://ipapi.co/json/", requests[0].url)
        assertEquals("MonoTV/0.1.0", requests[0].userAgent)
    }

    @Test
    fun get_withManualCityAndIpLookupEnabled_prefersManualCityOverIpapi() = runTest {
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        val info = repo.get(manualLocation = "Paris", allowIpLookup = true)

        assertNotNull(info)
        assertEquals("Paris", info!!.city)
        assertFalse(requests.any { it.url.contains("ipapi.co") })
    }

    @Test
    fun get_clearingManualCityWithIpLookupDisabled_clearsCacheAndReturnsNull() = runTest {
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        assertNotNull(repo.get(manualLocation = "London", allowIpLookup = false))
        requests.clear()

        val cleared = repo.get(manualLocation = "", allowIpLookup = false)

        assertNull(cleared)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun get_disablingIpLookupWithBlankLocation_clearsCacheAndReturnsNull() = runTest {
        val requests = mutableListOf<RecordedRequest>()
        val repo = WeatherRepository.createForTest(fakeClient(requests)) { true }

        assertNotNull(repo.get(manualLocation = "", allowIpLookup = true))
        requests.clear()

        val disabled = repo.get(manualLocation = "", allowIpLookup = false)

        assertNull(disabled)
        assertTrue(requests.isEmpty())
    }

    private data class RecordedRequest(val url: String, val userAgent: String?)

    private fun fakeClient(requests: MutableList<RecordedRequest>): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                requests += RecordedRequest(url, req.header("User-Agent"))
                val body = when {
                    url == "https://ipapi.co/json/" ->
                        """{"latitude":52.52,"longitude":13.405,"city":"Berlin"}"""
                    url.startsWith("https://geocoding-api.open-meteo.com/v1/search") -> {
                        val name = req.url.queryParameter("name") ?: "London"
                        """{"results":[{"latitude":51.5072,"longitude":-0.1276,"name":"$name"}]}"""
                    }
                    url.startsWith("https://api.open-meteo.com/v1/forecast") ->
                        """{"current":{"temperature_2m":18.5,"weather_code":0,"is_day":1}}"""
                    else -> error("Unexpected URL in WeatherRepositoryTest: $url")
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
}
