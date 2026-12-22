package tv.own.owntv.core.live

import java.util.concurrent.ConcurrentHashMap
import tv.own.owntv.core.customize.ChannelNameCleanup
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.RenameRules
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.sports.ChannelFacets

/**
 * A channel's name as a screen shows it, and its quality badge ("8K", "4K", "FHD", "HD"; null for SD or
 * unknown). Only for showing: what is stored, searched and matched with a guide stays the provider's.
 */
data class ChannelDisplayName(val name: String, val quality: String?) {

    companion object {
        /** "8K: North 1", "FHD | North 1": a quality in front counts as a tag only before a separator. */
        private val QUALITY_PREFIX = Regex("""^(?:[48]K|UHD|FHD|QHD|HD|SD|HEVC|(?:2160|1080|720)P)\s*[:|]\s*""", RegexOption.IGNORE_CASE)
        private val PICTOGRAPHS = Regex(RenameRules.EMOJI_PATTERN + "|[\\x{200D}\\x{20E3}]")
        private val EDGES = Regex("""^[\s|:\-–—·]+|[\s|:\-–—·]+$""")
        private val SPACES = Regex("""\s+""")
        private val builtIn = ChannelNameCleanup.of(null)

        private const val CACHE_MAX = 8_192
        private val cache = ConcurrentHashMap<Pair<String, String>, ChannelDisplayName>()

        /** [name] cleaned; the quality is read from [providerName], which a sync-time cleanup may have shortened. */
        fun of(name: String, providerName: String = name): ChannelDisplayName {
            if (cache.size > CACHE_MAX) cache.clear()
            return cache.getOrPut(name to providerName) { ChannelDisplayName(clean(name), qualityOf(providerName)) }
        }

        fun qualityOf(providerName: String): String? = when (ChannelFacets.of(providerName).qualityRank) {
            5 -> "8K"
            4 -> "4K"
            3 -> "FHD"
            2 -> "HD"
            else -> null
        }

        internal fun clean(raw: String): String {
            var text = PICTOGRAPHS.replace(ProviderTags.parse(raw).name, " ").trim()
            // Prefixes can stand in either order: "8K: DE| North", "DE| 8K: North".
            while (true) {
                val shorter = ProviderTags.withoutCountryPrefix(QUALITY_PREFIX.replace(text, "")).trim()
                if (shorter == text) break
                text = shorter
            }
            text = EDGES.replace(SPACES.replace(builtIn.clean(text), " "), "")
            // A name that was nothing but decoration keeps the provider's own spelling.
            return if (text.any(Char::isLetterOrDigit)) text else raw.trim()
        }
    }
}

/** How every screen of a profile names its channels: a name the user typed exactly as typed, any other cleaned. */
class ChannelNames(private val renamed: Map<String, String> = emptyMap()) {

    fun of(channel: ChannelEntity): ChannelDisplayName =
        renamed[CustomizeKeys.channel(channel)]?.let { ChannelDisplayName(it, ChannelDisplayName.qualityOf(channel.matchName)) }
            ?: ChannelDisplayName.of(channel.name, channel.matchName)
}

/** [channel] under the name the user gave it, still knowing the provider's; itself when there is none. */
fun SectionCustomizations.renamed(channel: ChannelEntity): ChannelEntity =
    itemNames[CustomizeKeys.channel(channel)]?.let { channel.copy(name = it, providerName = channel.matchName) } ?: channel
