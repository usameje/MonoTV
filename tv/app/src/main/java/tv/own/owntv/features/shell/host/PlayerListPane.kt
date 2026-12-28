package tv.own.owntv.features.shell.host

/** The one list at the edge of the live player: closed, the channels of a category, or the categories in its place. */
internal enum class PlayerListPane { CLOSED, CHANNELS, CATEGORIES }

/** [TOWARD] is the arrow that points at the list's edge (right in Arabic, left in English), [AWAY] the opposite one. */
internal enum class PlayerListMove { TOWARD, AWAY, BACK }

/** Each step toward the edge goes one list deeper, and the opposite arrow or Back comes back the same way. */
internal fun PlayerListPane.after(move: PlayerListMove): PlayerListPane = when (move) {
    PlayerListMove.TOWARD -> if (this == PlayerListPane.CLOSED) PlayerListPane.CHANNELS else PlayerListPane.CATEGORIES
    PlayerListMove.AWAY, PlayerListMove.BACK ->
        if (this == PlayerListPane.CATEGORIES) PlayerListPane.CHANNELS else PlayerListPane.CLOSED
}
