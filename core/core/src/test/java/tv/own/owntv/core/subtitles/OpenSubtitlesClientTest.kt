package tv.own.owntv.core.subtitles

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.files.AudioDetails

class OpenSubtitlesClientTest {

    private val originalVersionName = CoreBuildInfo.versionName

    @After
    fun restoreBuildInfo() {
        CoreBuildInfo.versionName = originalVersionName
    }

    @Test(expected = OpenSubtitlesClient.MissingApiKeyException::class)
    fun buildRequest_throwsMissingApiKeyExceptionWhenBlank() {
        OpenSubtitlesClient.buildRequest(
            method = "GET",
            pathAndQuery = "/subtitles?query=Heat",
            host = OpenSubtitlesClient.DEFAULT_HOST,
            apiKey = "   ",
            token = null,
        )
    }

    @Test
    fun buildRequest_usesDirectHostAndApiKeyWithoutWorkerHeaders() {
        CoreBuildInfo.versionName = "0.1.0"
        val request = OpenSubtitlesClient.buildRequest(
            method = "POST",
            pathAndQuery = "/download",
            host = "vip-api.opensubtitles.com",
            apiKey = "  my-os-key  ",
            token = "jwt-token",
            body = JSONObject().put("file_id", 42),
        )

        assertEquals("https://vip-api.opensubtitles.com/api/v1/download", request.url.toString())
        assertEquals("my-os-key", request.header("Api-Key"))
        assertEquals("Bearer jwt-token", request.header("Authorization"))
        assertEquals("MonoTV v0.1.0", request.header("User-Agent"))
        assertEquals("application/json", request.header("Accept"))
        assertNull(request.header("X-OS-Host"))
        assertNull(request.header("x-owntv-key"))
        assertNull(request.header("x-owntv-version"))
        assertNull(request.header("x-owntv-client"))
    }

    @Test
    fun buildRequest_fallsBackToDefaultVersionWhenBlank() {
        CoreBuildInfo.versionName = ""
        val request = OpenSubtitlesClient.buildRequest(
            method = "GET",
            pathAndQuery = "/subtitles?query=Heat",
            host = OpenSubtitlesClient.DEFAULT_HOST,
            apiKey = "my-os-key",
            token = null,
        )

        assertEquals("https://api.opensubtitles.com/api/v1/subtitles?query=Heat", request.url.toString())
        assertEquals("MonoTV v0.1.0", request.header("User-Agent"))
        assertNull(request.header("Authorization"))
    }

    @Test
    fun audioDetailsUserAgent_usesMonoTvRepositoryUrl() {
        CoreBuildInfo.versionName = "0.1.0"
        assertEquals("MonoTV/0.1.0 (https://github.com/usameje/MonoTV)", AudioDetails.userAgent)
    }
}
