package tv.own.owntv.features.setup

import androidx.annotation.StringRes
import androidx.compose.ui.focus.FocusRequester
import tv.own.owntv.R
import tv.own.owntv.core.stalker.StalkerClient

internal enum class SourceKind { XTREAM, M3U, STALKER, WEBDAV, SMB }

internal enum class MissingField { SERVER, USERNAME, PASSWORD, M3U_URL, PORTAL_URL, MAC, SECTIONS }

/** First required field still missing or invalid on the playlist form, in row order. */
internal fun firstMissingField(
    kind: SourceKind,
    server: String,
    username: String,
    password: String,
    m3uUrl: String,
    portalUrl: String,
    macValid: Boolean,
    hasAnySectionOn: Boolean,
    keepExistingPassword: Boolean = false,
): MissingField? = when (kind) {
    SourceKind.XTREAM -> when {
        server.isBlank() -> MissingField.SERVER
        username.isBlank() -> MissingField.USERNAME
        password.isBlank() && !keepExistingPassword -> MissingField.PASSWORD
        !hasAnySectionOn -> MissingField.SECTIONS
        else -> null
    }
    SourceKind.M3U -> if (m3uUrl.isBlank()) MissingField.M3U_URL else null
    SourceKind.STALKER -> when {
        !StalkerClient.isValidPortalUrl(portalUrl) -> MissingField.PORTAL_URL
        !macValid -> MissingField.MAC
        !hasAnySectionOn -> MissingField.SECTIONS
        else -> null
    }
    SourceKind.WEBDAV, SourceKind.SMB -> if (server.isBlank()) MissingField.SERVER else null
}

@StringRes
internal fun MissingField.labelRes(): Int = when (this) {
    MissingField.SERVER -> R.string.setup_server_url
    MissingField.USERNAME -> R.string.setup_username
    MissingField.PASSWORD -> R.string.setup_password
    MissingField.M3U_URL -> R.string.setup_playlist_url_local_file
    MissingField.PORTAL_URL -> R.string.setup_portal_url
    MissingField.MAC -> R.string.setup_mac_address
    MissingField.SECTIONS -> R.string.setup_what_to_sync
}

/** One focus target per required row so OK on Add / Save / Test connection can jump there. */
internal class SourceFormFocus {
    val server = FocusRequester()
    val username = FocusRequester()
    val password = FocusRequester()
    val m3uUrl = FocusRequester()
    val portalUrl = FocusRequester()
    val mac = FocusRequester()
    val sections = FocusRequester()

    fun forField(field: MissingField): FocusRequester = when (field) {
        MissingField.SERVER -> server
        MissingField.USERNAME -> username
        MissingField.PASSWORD -> password
        MissingField.M3U_URL -> m3uUrl
        MissingField.PORTAL_URL -> portalUrl
        MissingField.MAC -> mac
        MissingField.SECTIONS -> sections
    }
}
