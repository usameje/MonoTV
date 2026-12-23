package tv.own.owntv.core.categorylock

/**
 * The digits typed so far on a PIN pad. A PIN has [MIN] to [MAX] digits, so only the user knows when a
 * shorter one is complete: it is handed over with OK, and only the last possible digit does it by itself.
 * Checking after [MIN] digits would use up attempts. [toString] never tells the digits, so no log can.
 */
class PinEntry private constructor(private val digits: String) {
    constructor() : this("")

    val length: Int get() = digits.length
    val canSubmit: Boolean get() = length >= MIN

    /** With [digit] added; unchanged when full or when it is no digit. */
    fun plus(digit: Char): PinEntry = if (length < MAX && digit in '0'..'9') PinEntry(digits + digit) else this

    fun withoutLast(): PinEntry = if (length == 0) this else PinEntry(digits.dropLast(1))

    /** The PIN to check, or null while it is too short. */
    fun pin(): String? = digits.takeIf { canSubmit }

    val isFull: Boolean get() = length == MAX

    override fun toString(): String = "PinEntry($length)"

    companion object {
        const val MIN = 4
        const val MAX = 6
    }
}
