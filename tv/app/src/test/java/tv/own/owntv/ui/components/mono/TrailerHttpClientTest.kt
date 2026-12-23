package tv.own.owntv.ui.components.mono

import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.Authenticator
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerHttpClientTest {
    private val proxy = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> = listOf(Proxy.NO_PROXY)
        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) = Unit
    }
    private val dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = emptyList()
    }
    private val login = Authenticator { _, _ -> null }
    private val seen = mutableListOf<Request>()

    /** The app's shared client in small: the user's network settings, the player's User-Agent, no real network. */
    private val shared = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .protocols(listOf(Protocol.HTTP_1_1))
        .proxySelector(proxy)
        .proxyAuthenticator(login)
        .dns(dns)
        .addInterceptor { chain ->
            val request = chain.request()
            chain.proceed(
                if (request.header("User-Agent") == null) request.newBuilder().header("User-Agent", "player").build() else request,
            )
        }
        .addInterceptor { chain ->
            seen += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("".toResponseBody()).build()
        }
        .build()

    @Test
    fun followsTheUsersProxyAndDns() {
        val client = trailerHttpClient(shared)

        assertSame(proxy, client.proxySelector)
        assertSame(login, client.proxyAuthenticator)
        assertSame(dns, client.dns)
    }

    @Test
    fun keepsItsOwnTimeoutsAndRetries() {
        val client = trailerHttpClient(shared)

        assertEquals(8_000, client.connectTimeoutMillis)
        assertEquals(12_000, client.readTimeoutMillis)
        assertEquals(8_000, client.writeTimeoutMillis)
        assertTrue(client.retryOnConnectionFailure)
        assertTrue(Protocol.HTTP_2 in client.protocols)
    }

    @Test
    fun sendsTheBrowserUserAgentUnlessTheRequestHasOne() {
        val client = trailerHttpClient(shared)

        client.newCall(Request.Builder().url("http://trailer.test/").build()).execute().close()
        client.newCall(Request.Builder().url("http://trailer.test/").header("User-Agent", "own").build()).execute().close()

        assertTrue(seen[0].header("User-Agent").orEmpty().startsWith("Mozilla/5.0"))
        assertEquals("own", seen[1].header("User-Agent"))
    }
}
