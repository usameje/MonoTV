package tv.own.owntv.core.logos

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveNames

/**
 * The logos the app itself finds for channels: iptv-org's before the provider's, picons' after it. Nothing is
 * stored with the channel, so a playlist sync changes nothing here. An app that never calls [start] keeps the
 * provider's logos.
 */
object ChannelLogos {
    /** What was found for a channel; the two stand on either side of the provider's own. */
    internal data class Found(val iptvOrg: String?, val picon: String?)
    private data class Asked(val name: String, val epgId: String?, val categoryId: Long?)

    /** The index with the countries of the live categories, and what was already looked up with them. */
    internal class Lookup(val index: LogoIndex, private val countries: Map<Long, List<String>>) {
        private val known = HalvedMap<Any, Found>(8_192)

        fun of(channel: ChannelEntity): Found {
            val asked = Asked(channel.providerName ?: channel.name, channel.epgChannelId, channel.categoryId)
            return known[asked] ?: find(asked).also { known[asked] = it }
        }

        private fun find(asked: Asked): Found {
            val name = LiveNames.read(asked.name)
            val codes = name.countries.ifEmpty { asked.categoryId?.let(countries::get).orEmpty() }
            val from = LogoCountries.of(codes, asked.epgId)
            return Found(index.iptvOrg(name, from, asked.epgId), index.picon(name, from))
        }
    }

    internal var lookup by mutableStateOf<Lookup?>(null)

    fun start(scope: CoroutineScope, openIndex: () -> InputStream, openRemoved: () -> InputStream, categories: () -> Flow<List<CategoryEntity>>) {
        scope.launch(Dispatchers.IO) {
            val index = runCatching {
                val removed = openRemoved().bufferedReader().useLines { lines ->
                    lines.map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
                }
                LogoIndex.read(openIndex(), removed)
            }.onFailure { Log.w(TAG, "Logo index not read", it) }.getOrNull() ?: return@launch
            // Switched on once, with the countries of the categories, so that no logo changes under the user's eyes.
            categories()
                .map { all -> all.associate { it.id to LiveNames.read(it.name).countries }.filterValues { it.isNotEmpty() } }
                .catch { Log.w(TAG, "Live categories not read", it); emit(emptyMap()) }
                .distinctUntilChanged()
                .collect { lookup = Lookup(index, it) }
        }
    }

    /** Every logo link for [channel], best first. [chosen] is the one of a guide the user switched on: it leads. */
    internal fun candidates(channel: ChannelEntity, chosen: String?): List<String> {
        val found = lookup?.of(channel) ?: return listOfNotNull(chosen ?: channel.logoUrl)
        return listOfNotNull(chosen, found.iptvOrg, channel.logoUrl, found.picon).filter { it.isNotBlank() }.distinct()
    }

    private const val TAG = "ChannelLogos"
}
