package tv.own.owntv.core.health

/** A service the app depends on. The order is the one they are shown in. */
enum class ServiceKind { INTERNET, PLAYLIST, GUIDE, FILM_INFO, TRAILERS, SUBTITLES, SKIPS, STORAGE }

enum class ServiceState { WORKS, PROBLEM, NOT_SET_UP }

/** What the user can do about a finding inside the app. */
enum class ServiceFix { PLAYLISTS, REFRESH_GUIDE, GUIDES, TMDB_KEY, SUBTITLE_ACCOUNT, DOWNLOADS }

/**
 * What a check found. [fix] is null when nothing in the app helps, because the fault is with the provider, the
 * service or the network: the user is told so and gets no button that does nothing.
 */
enum class ServiceFinding(val state: ServiceState, val fix: ServiceFix? = null) {
    WORKS(ServiceState.WORKS),
    OFFLINE(ServiceState.PROBLEM),
    NO_PLAYLIST(ServiceState.NOT_SET_UP, ServiceFix.PLAYLISTS),
    PLAYLIST_ENDED(ServiceState.PROBLEM),
    PLAYLIST_REFUSED(ServiceState.PROBLEM, ServiceFix.PLAYLISTS),
    PLAYLIST_SILENT(ServiceState.PROBLEM),
    NO_GUIDE(ServiceState.NOT_SET_UP, ServiceFix.GUIDES),
    GUIDE_FAILED(ServiceState.PROBLEM, ServiceFix.REFRESH_GUIDE),
    GUIDE_OLD(ServiceState.PROBLEM, ServiceFix.REFRESH_GUIDE),
    NO_FILM_INFO(ServiceState.NOT_SET_UP, ServiceFix.TMDB_KEY),
    TMDB_KEY_REFUSED(ServiceState.PROBLEM, ServiceFix.TMDB_KEY),
    NO_SUBTITLE_ACCOUNT(ServiceState.NOT_SET_UP, ServiceFix.SUBTITLE_ACCOUNT),
    SIGNED_OUT(ServiceState.PROBLEM, ServiceFix.SUBTITLE_ACCOUNT),
    SERVICE_SILENT(ServiceState.PROBLEM),
    STORAGE_LOW(ServiceState.PROBLEM, ServiceFix.DOWNLOADS),
}

/** One line of the service check. */
data class ServiceReport(
    val kind: ServiceKind,
    val finding: ServiceFinding,
    /** The playlist's id, so that two playlists stay two lines; 0 for everything else. */
    val sourceId: Long = 0,
    /** The playlist's own name, as the user gave it. */
    val name: String? = null,
    /** The guide feeds that need an update. */
    val guides: List<Long> = emptyList(),
    /** Whole days since the guide was last updated; null when it never was. */
    val days: Int? = null,
    val freeBytes: Long = 0,
) {
    val state: ServiceState get() = finding.state
    val key: String get() = "service_${kind.name.lowercase()}_$sourceId"
}

/** Problems first, then what is not set up, then what works; inside a state the services' own order. */
fun List<ServiceReport>.inOrder(): List<ServiceReport> = sortedWith(
    compareBy({ it.state.rank }, { it.kind.ordinal }, { it.sourceId }),
)

private val ServiceState.rank: Int
    get() = when (this) {
        ServiceState.PROBLEM -> 0
        ServiceState.NOT_SET_UP -> 1
        ServiceState.WORKS -> 2
    }
