package tv.own.owntv.ui.shared.details

/**
 * A low-quality cinema recording, read from the provider's raw title. Shown as a warning badge, never
 * hidden: the owner should know before pressing Play. The labels are technical tokens, the same in
 * every language.
 */
enum class ReleaseRip(val label: String) {
    /** A camera in the cinema: CAM, HDCAM, CAMRip. */
    CAM("CAM"),

    /** Telesync (cinema camera with direct audio): TS, HDTS, TELESYNC. */
    TS("TS"),

    /** Telecine (copied from the film reel): TC, HDTC, TELECINE. */
    TC("TC"),

    /** A screener copy: SCR, DVDSCR, SCREENER. */
    SCR("SCR"),
}

/**
 * Finds a [ReleaseRip] tag in a raw provider title.
 *
 * The long forms (`HDCAM`, `CAMRip`, `HDTS`, `TELESYNC`, `HDTC`, `TELECINE`, `DVDSCR`, `SCREENER`) count in
 * any case, as whole words. The short forms (`CAM`, `TS`, `TC`, `SCR`) are also ordinary words ("Cam",
 * "Ts"), so they count only written in capitals, never as the title's first word, and, in a title that is
 * all capitals, only where a tag sits: in brackets, after a dash or bar, or as the last word.
 */
object ReleaseRipDetector {
    private const val B = """(?<![\p{L}\p{N}])"""
    private const val E = """(?![\p{L}\p{N}])"""

    private val LONG = listOf(
        ReleaseRip.CAM to Regex("""(?i)$B(?:HD[ ._-]?CAM|CAM[ ._-]?RIP)$E"""),
        ReleaseRip.TS to Regex("""(?i)$B(?:HD[ ._-]?TS|TELE[ ._-]?SYNC)$E"""),
        ReleaseRip.TC to Regex("""(?i)$B(?:HD[ ._-]?TC|TELE[ ._-]?CINE)$E"""),
        ReleaseRip.SCR to Regex("""(?i)$B(?:(?:DVD|BD|WEB)[ ._-]?SCR|SCREENER)$E"""),
    )
    private val SHORT = Regex("""$B(CAM|TS|TC|SCR)$E""")
    private val WORD = Regex("""[\p{L}\p{N}]+""")

    fun detect(rawTitle: String?): ReleaseRip? {
        if (rawTitle.isNullOrBlank()) return null
        LONG.firstOrNull { (_, rx) -> rx.containsMatchIn(rawTitle) }?.let { return it.first }
        val firstWord = WORD.find(rawTitle) ?: return null
        val allCaps = rawTitle.none { it.isLowerCase() }
        val lastWord = WORD.findAll(rawTitle).last()
        for (m in SHORT.findAll(rawTitle)) {
            if (m.range.first == firstWord.range.first) continue
            if (allCaps && !isTagPosition(rawTitle, m.range, m.range == lastWord.range)) continue
            return ReleaseRip.valueOf(m.value)
        }
        return null
    }

    private fun isTagPosition(title: String, range: IntRange, isLast: Boolean): Boolean {
        if (isLast) return true
        val before = title.substring(0, range.first).trimEnd().lastOrNull()
        val after = title.substring(range.last + 1).trimStart().firstOrNull()
        return before in OPENERS || after in CLOSERS
    }

    private val OPENERS = setOf('(', '[', '{', '-', '–', '—', '|')
    private val CLOSERS = setOf(')', ']', '}')
}
