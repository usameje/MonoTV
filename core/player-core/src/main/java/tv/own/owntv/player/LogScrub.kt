package tv.own.owntv.player

/**
 * The last look at a line before it goes into the playback log: no address and no host leaves here. An address
 * becomes a short mark that is the same for the same address, so two lines can still be told to belong together.
 */
internal object LogScrub {
    private val ADDRESS = Regex("""\b[a-zA-Z][a-zA-Z0-9+.-]*://[^\s"'<>\\]+""")
    private val ENDING = Regex("""\.[a-z0-9]{2,5}$""")

    /** Where the system's own messages name a host. */
    private val NAMED_HOST = Regex("""(?i)\b(resolve host|connect to|host=|hostname)([ :]*)["/]?[^\s",;)]+"?""")
    private val IP = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b""")

    /** Mixed into every mark, new for each start of the app: a mark cannot be looked up from a list of addresses. */
    private val salt = java.util.UUID.randomUUID().toString()

    fun clean(line: String): String {
        if ("://" !in line && !line.any { it == '.' }) return line
        return line
            .replace(ADDRESS) { mark(it.value) }
            .replace(NAMED_HOST) { "${it.groupValues[1]}${it.groupValues[2]}<host>" }
            .replace(IP, "<ip>")
    }

    private fun mark(address: String): String {
        val path = address.substringBefore('?').trimEnd(')', '.', ',')
        val ending = ENDING.find(path.substringAfterLast('/'))?.value.orEmpty()
        return "<address ${Integer.toHexString((salt + address).hashCode())}$ending>"
    }
}
