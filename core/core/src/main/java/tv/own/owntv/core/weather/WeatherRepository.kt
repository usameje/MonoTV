package tv.own.owntv.core.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.network.ConnectivityObserver
import java.util.concurrent.TimeUnit

/**
 * Fetches current weather via Open-Meteo (free, no API key) for a manual city / "lat,lon"
 * location or, only when opted in, after resolving the device's approximate location via
 * ipapi.co. Results are cached in-memory for 30 minutes so we don't hammer the free APIs on
 * every recomposition.
 */
class WeatherRepository private constructor(
    private val http: OkHttpClient,
    private val isOnlineNow: () -> Boolean,
) {
    constructor(
        http: OkHttpClient,
        connectivity: ConnectivityObserver,
    ) : this(http = http, isOnlineNow = connectivity::isOnlineNow)

    private var cached: WeatherInfo? = null
    private var cacheTime: Long = 0L
    // The location and IP-lookup flag the cache was built with. Changing either invalidates the
    // cached entry even inside the 30-min window, otherwise the chip would keep showing stale data.
    private var cachedLocation: String = ""
    private var cachedAllowIpLookup: Boolean = false

    companion object {
        private const val CACHE_MS = 30 * 60 * 1000L // 30 min

        internal fun createForTest(
            http: OkHttpClient,
            isOnlineNow: () -> Boolean = { true },
        ): WeatherRepository = WeatherRepository(http, isOnlineNow)
    }

    /**
     * Returns cached weather if fresh, otherwise fetches. null = offline / unavailable / unconfigured.
     *
     * @param manualLocation a city name or "lat,lon" pair. When blank, [allowIpLookup] must be
     *   true to fall back to ipapi.co; otherwise returns null with no network calls.
     * @param allowIpLookup opt-in flag allowing IP geolocation via ipapi.co when [manualLocation]
     *   is blank (default false).
     */
    suspend fun get(manualLocation: String = "", allowIpLookup: Boolean = false): WeatherInfo? {
        val trimmed = manualLocation.trim()
        if (trimmed.isEmpty() && !allowIpLookup) {
            cached = null
            cacheTime = 0L
            cachedLocation = ""
            cachedAllowIpLookup = false
            return null
        }
        val now = System.currentTimeMillis()
        val sameKey = cachedLocation == trimmed && cachedAllowIpLookup == allowIpLookup
        if (cached != null && (now - cacheTime) < CACHE_MS && sameKey) return cached
        if (!isOnlineNow()) return if (sameKey) cached else null // return stale if offline for same key
        return withContext(Dispatchers.IO) {
            runCatching { fetchFresh(trimmed, allowIpLookup) }
                .onSuccess {
                    cached = it
                    cacheTime = now
                    cachedLocation = trimmed
                    cachedAllowIpLookup = allowIpLookup
                }
                .getOrNull() ?: if (sameKey) cached else null
        }
    }

    private fun fetchFresh(manualLocation: String, allowIpLookup: Boolean): WeatherInfo {
        val (lat, lon, city) = resolveLocation(manualLocation, allowIpLookup)

        // Fetch current weather from Open-Meteo
        val weatherUrl = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code,is_day" +
            "&timezone=auto"
        val weatherReq = Request.Builder().url(weatherUrl).build()
        val weatherJson = http.newCall(weatherReq).execute().use { it.body.string() }
        val w = JSONObject(weatherJson).getJSONObject("current")
        val temp = w.getDouble("temperature_2m").toFloat()
        val code = w.getInt("weather_code")
        val isDay = w.optInt("is_day", 1) == 1

        return WeatherInfo(temperatureC = temp, city = city, weatherCode = code, isDay = isDay)
    }

    /**
     * Manual location wins; optionally falls back to IP geolocation via ipapi.co when
     * [allowIpLookup] is true. Returns (lat, lon, cityName).
     * - blank + allowIpLookup=true → ipapi.co IP geolocation (opt-in)
     * - blank + allowIpLookup=false → fails fast without network calls
     * - "lat,lon" → parsed directly
     * - anything else → geocoded via Open-Meteo's free geocoding API (one extra HTTP call)
     */
    private fun resolveLocation(manual: String, allowIpLookup: Boolean): Triple<Double, Double, String> {
        val m = manual.trim()
        if (m.isEmpty()) {
            if (!allowIpLookup) error("ip lookup disabled")
            val locReq = Request.Builder()
                .url("https://ipapi.co/json/")
                .header("User-Agent", "MonoTV/${CoreBuildInfo.versionName.ifBlank { "0.1.0" }}")
                .build()
            val locJson = http.newCall(locReq).execute().use { it.body.string() }
            val loc = JSONObject(locJson)
            return Triple(
                loc.getDouble("latitude"),
                loc.getDouble("longitude"),
                loc.optString("city", loc.optString("region", "")),
            )
        }
        // "lat,lon" — parse directly.
        val parts = m.split(",").mapNotNull { it.trim().toDoubleOrNull() }
        if (parts.size == 2) return Triple(parts[0], parts[1], m)
        // Else geocode a city name via Open-Meteo's free geocoding API.
        val name = java.net.URLEncoder.encode(m, "UTF-8")
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$name&count=1&language=en&format=json"
        val req = Request.Builder().url(url).build()
        val json = http.newCall(req).execute().use { it.body.string() }
        val hit = JSONObject(json).optJSONArray("results")?.optJSONObject(0) ?: return error("geo no match")
        return Triple(hit.getDouble("latitude"), hit.getDouble("longitude"), hit.optString("name", m))
    }

    private fun error(msg: String): Nothing = throw IllegalStateException("Weather fetch failed: $msg")
}
