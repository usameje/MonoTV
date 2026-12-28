package tv.own.owntv.features.settings.page

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import tv.own.owntv.R
import tv.own.owntv.core.health.ServiceState
import tv.own.owntv.ui.components.OwnTVIcon

/** The places of the Settings menu: search, then the six groups. Saved by name, so renaming one loses only the open place. */
enum class SettingsPlace(@StringRes val title: Int, @StringRes val line: Int, val icon: OwnTVIcon) {
    SEARCH(R.string.common_search, R.string.settings_search_empty_hint, OwnTVIcon.SEARCH),
    PROFILE(R.string.settings_page_profile, R.string.settings_page_profile_line, OwnTVIcon.PERSON),
    PLAYLISTS(R.string.settings_page_playlists, R.string.settings_page_playlists_line, OwnTVIcon.PLAYLIST),
    LOOK(R.string.settings_page_look, R.string.settings_page_look_line, OwnTVIcon.PALETTE),
    WATCHING(R.string.settings_page_watching, R.string.settings_page_watching_line, OwnTVIcon.PLAY_CIRCLE),
    APP(R.string.settings_page_app, R.string.settings_page_app_line, OwnTVIcon.GRID),
    FIX(R.string.settings_page_fix, R.string.settings_page_fix_line, OwnTVIcon.GEAR),
    ;

    companion object {
        val groups: List<SettingsPlace> = entries - SEARCH
    }
}

/** What More, or a link to one setting, asks Settings to open: a group, or the search. */
data class SettingsStart(val place: SettingsPlace)

/**
 * One setting. [value] is what it is set to now, under its name; [on] draws a toggle at its end instead, and
 * [onClick] switches it. [help] is the explanation beside the list, with [preview] over it. [words] are its old and
 * technical names, which only the search reads. [status] puts a service's colour before the value, which says it in words.
 */
@Immutable
internal data class SettingsRow(
    val key: String,
    val icon: OwnTVIcon,
    val title: String,
    val help: String,
    val value: String? = null,
    val on: Boolean? = null,
    val status: ServiceState? = null,
    val words: String = "",
    @StringRes val okHint: Int = if (on != null) R.string.settings_key_switch else R.string.settings_key_change,
    @StringRes val holdHint: Int? = null,
    val preview: (@Composable () -> Unit)? = null,
    val onHold: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/** A card of rows, under its small heading when it has one. */
@Immutable
internal data class SettingsCard(val title: String?, val rows: List<SettingsRow>)

/** The rows that fit [query]: every word of it is in the name, the value, the explanation or the other names. */
internal fun settingsMatching(rows: List<SettingsRow>, query: String): List<SettingsRow> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return rows
        .filter { row ->
            val text = listOfNotNull(row.title, row.value, row.words, row.help).joinToString(" ").lowercase()
            words.all { it in text }
        }
        // A setting found by its name comes before one that only mentions the words.
        .sortedBy { row -> if (words.all { it in row.title.lowercase() }) 0 else 1 }
}

/** What is open over the page: a panel of choices, a long list or a question. */
internal enum class SettingsSheet {
    HISTORY, EPG_SHIFT, THEME, ZOOM, SKIP, PREVIEW, TIMESHIFT, AUDIO_LANGUAGE, SUBTITLE_LANGUAGE, REMINDER, REMINDER_LEAD,
    LANGUAGE, INFO_LANGUAGE, STARTUP, STARTUP_CHANNEL, TABS, FRAME_RATE_WARNING, QUALITY, SURROUND, OUTPUT_DELAY,
    EXTERNAL_PLAYER, CLEAR_CHOICES, LIVE_ENGINE, FILM_ENGINE, LIVE_ENGINE_PLAYLIST, FILM_ENGINE_PLAYLIST, FFMPEG,
}

/** The settings that have a whole page of their own. */
internal enum class SettingsSub {
    PLAYLISTS, GUIDES, CATEGORIES, WEATHER, SUBTITLE_STYLE, SPORTS, OPEN_SUBTITLES, PROXY, DNS, TMDB, ERROR_LOG,
}

/** Where the user is in Settings. It outlives the player, a page of its own and a change of language. */
@Stable
internal class SettingsPageState(
    place: SettingsPlace = SettingsPlace.PROFILE,
    query: String = "",
    row: String? = null,
    sheet: SettingsSheet? = null,
    sub: SettingsSub? = null,
) {
    var place by mutableStateOf(place)
        private set
    var query by mutableStateOf(query)

    /** The row with the focus, or the one it left last. */
    var row by mutableStateOf(row)
    var sheet by mutableStateOf(sheet)
        private set
    var sub by mutableStateOf(sub)
        private set

    /** The focus is, or was last, beside the menu and not in it. */
    var inRows by mutableStateOf(false)

    /** The rows are waiting for the focus: [row] when it is there, else the first. */
    var wantsRows by mutableStateOf(false)
    val menu = FocusRequester()
    val search = FocusRequester()
    private val requesters = HashMap<String, FocusRequester>()

    fun requester(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }

    fun focus(key: String): Boolean = runCatching { requester(key).requestFocus() }.getOrDefault(false)

    /** Another group opens at its first row. */
    fun show(next: SettingsPlace) {
        if (next == place) return
        place = next
        row = null
    }

    /** [show], and the focus goes from the menu into its rows. */
    fun enter(next: SettingsPlace) {
        show(next)
        wantsRows = true
    }

    fun open(next: SettingsSheet, from: String) {
        row = from
        sheet = next
    }

    fun open(next: SettingsSub, from: String) {
        row = from
        sub = next
    }

    /** From outside the page: [sub] of [to], and Back lands on its row [from]. */
    fun jump(to: SettingsPlace, sub: SettingsSub, from: String) {
        show(to)
        sheet = null
        open(sub, from)
    }

    /** One panel follows another, for the same row. */
    fun swap(next: SettingsSheet) {
        sheet = next
    }

    /** Back on the page, on the row that opened it. */
    fun close() {
        sheet = null
        sub = null
        wantsRows = true
    }

    companion object {
        val Saver: Saver<SettingsPageState, Any> = listSaver<SettingsPageState, String?>(
            save = { listOf(it.place.name, it.query, it.row, it.sheet?.name, it.sub?.name, it.row.takeIf { _ -> it.inRows }) },
            restore = { saved ->
                SettingsPageState(
                    place = SettingsPlace.entries.firstOrNull { it.name == saved[0] } ?: SettingsPlace.PROFILE,
                    query = saved[1].orEmpty(),
                    row = saved[2],
                    sheet = SettingsSheet.entries.firstOrNull { it.name == saved[3] },
                    sub = SettingsSub.entries.firstOrNull { it.name == saved[4] },
                ).apply { inRows = saved[5] != null }
            },
        )
    }
}

@Composable
internal fun rememberSettingsPageState(start: SettingsStart?): SettingsPageState =
    rememberSaveable(saver = SettingsPageState.Saver) {
        SettingsPageState(place = start?.place ?: SettingsPlace.PROFILE).apply { wantsRows = true }
    }
