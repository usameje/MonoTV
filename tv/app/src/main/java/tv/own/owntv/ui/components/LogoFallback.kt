package tv.own.owntv.ui.components

import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response
import tv.own.owntv.core.logos.LogoLinks

/**
 * A channel logo whose link does not load is replaced by the same channel's next source, wherever it is drawn:
 * the picture's place only learns of a failure when no source has one. Links and hosts that failed rest for a
 * while, so that a list does not wait for them again. Pictures that are no channel logo pass untouched.
 */
internal object LogoFallback : Interceptor {
    private const val GONE_MS = 60 * 60_000L
    private const val TROUBLE_MS = 10 * 60_000L

    /** A host is only left alone after this many failures in a row: one lost request says little. */
    private const val HOST_FAILURES = 3
    private val hostFailures = ConcurrentHashMap<String, Int>()

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val first = chain.request.data as? String ?: return chain.proceed()
        val others = LogoLinks.after(first)
        if (others.isEmpty()) return chain.proceed()
        val all = listOf(first) + others
        val awake = all.filterNot { LogoLinks.isResting(it) || LogoLinks.isResting(hostOf(it)) }.ifEmpty { all }
        val troubled = mutableListOf<String>()
        var last: ImageResult? = null
        for (link in awake) {
            // A cancelled request throws here and says nothing about the link.
            val result = chain.withRequest(chain.request.newBuilder().data(link).build()).proceed()
            last = result
            when (result) {
                is SuccessResult -> {
                    if (result.dataSource == DataSource.NETWORK) hostFailures.remove(hostOf(link))
                    troubled.forEach(::rest)
                    return result
                }
                is ErrorResult -> if (isGone(result.throwable)) LogoLinks.rest(link, GONE_MS) else troubled += link
            }
        }
        // Nothing loaded: maybe there is no network at all, so what only had trouble is asked again next time.
        return checkNotNull(last)
    }

    /** [link] had trouble while another one loaded, so it is not the network of the house. */
    private fun rest(link: String) {
        LogoLinks.rest(link, TROUBLE_MS)
        val host = hostOf(link)
        if (hostFailures.merge(host, 1, Int::plus)!! >= HOST_FAILURES) {
            hostFailures.remove(host)
            LogoLinks.rest(host, TROUBLE_MS)
        }
    }

    /** The server answered that there is no such picture, or sent something that is none. */
    private fun isGone(error: Throwable): Boolean = when (error) {
        is HttpException -> error.response.code in 400..499 && error.response.code !in PASSING
        else -> error !is IOException
    }

    private fun hostOf(link: String): String = link.toHttpUrlOrNull()?.host.orEmpty()

    /** Timeout, too early, too many requests. */
    private val PASSING = setOf(408, 425, 429)
}

/** Links with another source behind them wait only shortly; and Imgur's "removed" picture is what it means, a missing one. */
internal object SharedLogoHttp : okhttp3.Interceptor {
    private val HOSTS = setOf("i.imgur.com", "upload.wikimedia.org", "raw.githubusercontent.com")

    override fun intercept(chain: okhttp3.Interceptor.Chain): Response {
        val url = chain.request().url
        if (url.host !in HOSTS && LogoLinks.after(url.toString()).isEmpty()) return chain.proceed(chain.request())
        val response = chain.withConnectTimeout(4, TimeUnit.SECONDS).withReadTimeout(8, TimeUnit.SECONDS).proceed(chain.request())
        return if (isRemoved(response)) response.newBuilder().code(404).message("Removed").build() else response
    }

    /** Imgur sends a deleted picture's visitors to one and the same small picture, with a good answer. */
    private fun isRemoved(response: Response): Boolean =
        response.request.url.let { it.host == "i.imgur.com" && it.encodedPath == "/removed.png" }
}
