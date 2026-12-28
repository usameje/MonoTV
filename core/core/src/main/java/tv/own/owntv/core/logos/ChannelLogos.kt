package tv.own.owntv.core.logos

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.LogoName
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveNames

/**
 * The logos the app itself finds for channels: iptv-org's before the provider's, picons' after it
 * (before it where the provider gave many channels one general picture). Nothing is
 * stored with the channel, so a playlist sync changes nothing here. An app that never calls [start] keeps the
 * provider's logos.
 */
object ChannelLogos {
    /** What was found for a channel; the two stand on either side of the provider's own. */
    internal data class Found(val iptvOrg: String?, val picon: String?, val piconIsSure: Boolean)
    private data class Asked(val name: String, val epgId: String?, val categoryId: Long?)

    /** The index with the names of the live categories, and what was already looked up with them. */
    internal class Lookup(private val index: LogoIndex, categoryNames: Map<Long, String>) {
        private val places = LogoPlaces(index)
        private val categories = categoryNames.mapValues { places.ofCategory(LiveNames.read(it.value)) }
        private val known = HalvedMap<Any, Found>(8_192)

        fun of(channel: ChannelEntity): Found {
            val asked = Asked(channel.providerName ?: channel.name, channel.epgChannelId, channel.categoryId)
            return known[asked] ?: find(asked).also { known[asked] = it }
        }

        private fun find(asked: Asked): Found {
            val name = LiveNames.read(asked.name)
            val from = places.of(name, asked.categoryId?.let(categories::get), asked.epgId)
            return Found(index.iptvOrg(name, from, asked.epgId), index.picon(name, from.flatMapTo(mutableSetOf()) { it.countries }), index.knowsPicon(name))
        }
    }

    internal var lookup by mutableStateOf<Lookup?>(null)

    /** The provider's pictures that say nothing about a channel, because many different channels have the same one. */
    internal var shared by mutableStateOf<Set<String>>(emptySet())

    /** [sharedNames]: the pictures at least so many channels have, with those channels' names. */
    fun start(
        scope: CoroutineScope,
        openIndex: () -> InputStream,
        openRemoved: () -> InputStream,
        categories: () -> Flow<List<CategoryEntity>>,
        sharedNames: suspend (Int) -> List<LogoName>,
    ) {
        scope.launch(Dispatchers.IO) {
            val index = runCatching {
                val removed = openRemoved().bufferedReader().useLines { lines ->
                    lines.map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
                }
                LogoIndex.read(openIndex(), removed)
            }.onFailure { Log.w(TAG, "Logo index not read", it) }.getOrNull() ?: return@launch
            // Switched on once, with the names of the categories, so that no logo changes under the user's eyes.
            categories()
                .map { all -> all.associate { it.id to it.name } }
                .catch { Log.w(TAG, "Live categories not read", it); emit(emptyMap()) }
                .distinctUntilChanged()
                .collect {
                    lookup = Lookup(index, it)
                    runCatching { sharedOf(sharedNames(MANY)) }.onSuccess { found -> shared = found }.onFailure { e ->
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Shared logos not read", e)
                    }
                }
        }
    }

    /** One channel's qualities ("North HD", "GOLD: North 4K") are one name. */
    internal fun sharedOf(names: List<LogoName>): Set<String> =
        names.groupBy({ it.logo }, { LiveNames.read(it.name).name.let { name -> LogoKeys.fold(LogoKeys.withoutLabel(name) ?: name) } })
            .filterValues { it.toSet().size >= MANY }.keys.toSet()

    /** Every logo link for [channel], best first. [chosen] is the one of a guide the user switched on: it leads. */
    internal fun candidates(channel: ChannelEntity, chosen: String?): List<String> {
        val found = lookup?.of(channel) ?: return listOfNotNull(chosen ?: channel.logoUrl)
        val own = if (found.piconIsSure && channel.logoUrl in shared) listOf(found.picon, channel.logoUrl) else listOf(channel.logoUrl, found.picon)
        return (listOf(chosen, found.iptvOrg) + own).filterNotNull().filter { it.isNotBlank() }.distinct()
    }

    private const val TAG = "ChannelLogos"
    private const val MANY = 5
}
