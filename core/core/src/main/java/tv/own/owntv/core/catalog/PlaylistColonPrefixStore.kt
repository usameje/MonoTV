package tv.own.owntv.core.catalog

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

private val Context.playlistColonPrefixStore: DataStore<Preferences> by
    preferencesDataStore(name = "owntv_playlist_colon_prefixes")

/**
 * Per-playlist detected colon prefixes (`NF`, `AMZ`, etc.).
 *
 * Distinguishes `null` ("not scanned yet") from `emptySet()` ("scanned, no recurring prefixes found")
 * so callers can avoid premature negative TMDB caches during a version upgrade before rebuild completes.
 */
interface ColonPrefixStore {
    suspend fun getOrNull(sourceId: Long): Set<String>?
    suspend fun get(sourceId: Long): Set<String> = getOrNull(sourceId).orEmpty()
    suspend fun set(sourceId: Long, prefixes: Set<String>)
    suspend fun clear(sourceId: Long)
}

/**
 * DataStore-backed [ColonPrefixStore] (JSON map `sourceId -> [tags]`) with an in-memory cache so
 * repeated reads during sync and metadata resolution avoid DataStore I/O. No Room schema change.
 */
class PlaylistColonPrefixStore(private val context: Context) : ColonPrefixStore {

    private val mapKey = stringPreferencesKey("prefixes")
    private val lock = Mutex()

    @Volatile
    private var cache: Map<Long, Set<String>>? = null

    override suspend fun getOrNull(sourceId: Long): Set<String>? = snapshot()[sourceId]

    override suspend fun set(sourceId: Long, prefixes: Set<String>) {
        val current = snapshot()
        if (current.containsKey(sourceId) && current[sourceId] == prefixes) return
        lock.withLock {
            val map = HashMap(loadLocked())
            val normalized = prefixes.toSet()
            if (map.containsKey(sourceId) && map[sourceId] == normalized) return
            map[sourceId] = normalized
            context.playlistColonPrefixStore.edit { it[mapKey] = serializeJson(map) }
            cache = map
        }
    }

    override suspend fun clear(sourceId: Long) {
        val current = snapshot()
        if (!current.containsKey(sourceId)) return
        lock.withLock {
            val map = HashMap(loadLocked())
            if (map.remove(sourceId) == null) return
            context.playlistColonPrefixStore.edit { prefs ->
                if (map.isEmpty()) prefs.remove(mapKey) else prefs[mapKey] = serializeJson(map)
            }
            cache = map
        }
    }

    private suspend fun snapshot(): Map<Long, Set<String>> {
        cache?.let { return it }
        return lock.withLock { loadLocked() }
    }

    private suspend fun loadLocked(): Map<Long, Set<String>> {
        cache?.let { return it }
        val raw = context.playlistColonPrefixStore.data.first()[mapKey]
        return parseJson(raw).also { cache = it }
    }

    companion object {
        internal fun parseJson(raw: String?): Map<Long, Set<String>> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(raw)
                val out = HashMap<Long, Set<String>>()
                root.keys().forEach { key ->
                    val sourceId = key.toLongOrNull() ?: return@forEach
                    val arr = root.optJSONArray(key) ?: return@forEach
                    val set = HashSet<String>(arr.length())
                    for (i in 0 until arr.length()) {
                        val tag = arr.optString(i)
                        if (tag.isNotBlank()) set.add(tag)
                    }
                    out[sourceId] = set
                }
                out
            }.getOrDefault(emptyMap())
        }

        internal fun serializeJson(map: Map<Long, Set<String>>): String = JSONObject().apply {
            map.forEach { (sourceId, tags) ->
                val arr = JSONArray()
                tags.sorted().forEach { arr.put(it) }
                put(sourceId.toString(), arr)
            }
        }.toString()
    }
}
