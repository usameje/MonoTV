package tv.own.owntv.ui.shared.details

import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.components.TechBadgeTone
import tv.own.owntv.ui.shared.components.ageBadge
import tv.own.owntv.ui.shared.components.ageTierLabel
import tv.own.owntv.ui.shared.components.ageTierOf

/**
 * What a movie or series page knows about one title, from the provider and from TMDB, before the merge.
 * Plain values only, so both apps fill it from their own entities. Blank text counts as unknown.
 */
data class DetailsFactsInput(
    /** The provider's untouched title: where the CAM / TS tags are read. */
    val rawName: String,
    /** True when the profile's metadata mode lets TMDB's text win over the provider's. */
    val tmdbWins: Boolean,
    /** The user's metadata language; a text written in it wins over the mode's order ([pickOverview]). */
    val language: String = "",
    val providerPlot: String? = null,
    val tmdbPlot: String? = null,
    val providerRuntimeSecs: Int? = null,
    val tmdbRuntimeMin: Int? = null,
    /** TMDB's own age rating code ("PG-13", "16"); shown as an age only ([ageTierOf]). */
    val certification: String? = null,
    /** The resolution ladder core parsed from the title: 5 = 8K, 4 = 4K, 3 = 1080p, 2 = 720p, 1 = SD. */
    val qualityRank: Int = 0,
    /** Core's "•"-joined HDR and audio markers ("Dolby Vision • 5.1 Audio"). */
    val advertisedCapabilities: String? = null,
    /** `ORIGINAL`, `DUBBED`, `SUBTITLED` or null, from the title's tags. */
    val audioKind: String? = null,
    /** The language the provider's tags name (ISO code), for a dubbed title its audio. */
    val providerLanguage: String? = null,
    /** TMDB's original language (ISO 639-1). */
    val originalLanguage: String? = null,
    /** The subtitle language the provider's tags name. */
    val subtitleLang: String? = null,
    /** Languages of subtitles already downloaded for this title. */
    val downloadedSubtitleLangs: List<String> = emptyList(),
    /** TMDB's cast names, billing order. */
    val cast: List<String> = emptyList(),
    val providerOriginalTitle: String? = null,
    /** The title the page shows; an original title equal to it is not repeated. */
    val displayTitle: String? = null,
    /** The provider's release date, `yyyy-MM-dd`. */
    val releaseDate: String? = null,
    /** The playlist's name and the provider category, for the "Provider" section. */
    val sourceName: String? = null,
    val categoryName: String? = null,
)

/** The audio of a title as far as the tags tell: [dubbed] into [language], or in its original [language]. */
data class DetailsAudio(val language: String?, val dubbed: Boolean)

/** One section of the "More" overlay. Only sections with data are ever made. */
sealed interface DetailsSection {
    data class Audio(val audio: DetailsAudio) : DetailsSection
    data class Subtitles(val languages: List<String>) : DetailsSection
    data class Starring(val names: List<String>) : DetailsSection
    data class SupportingCast(val names: List<String>) : DetailsSection
    data class OriginalTitle(val title: String) : DetailsSection
    /** `yyyy-MM-dd`; the screen formats it. */
    data class ReleaseDate(val isoDate: String) : DetailsSection
    data class Provider(val parts: List<String>) : DetailsSection
}

/** The merged facts a details page shows. */
data class DetailsFacts(
    val overview: String?,
    val runtimeSecs: Int?,
    /** The age as the badge reads it ("+12"), or null when the code gives none. */
    val ageRating: String?,
    val rip: ReleaseRip?,
    /** In order: age rating, CAM / TS warning, quality, HDR, audio, subtitles. */
    val badges: List<TechBadge>,
    /** The hero's "Cast:" line. */
    val castLine: List<String>,
    val sections: List<DetailsSection>,
)

/** How many names the hero's cast line and the "Starring" section take. */
const val DETAILS_STARRING_COUNT = 4

/** The cast list past "Starring" stops here. */
const val DETAILS_SUPPORTING_MAX = 16

/** Subtitles badge text: a technical token, the same in every language. */
const val SUBTITLES_BADGE = "CC"

private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")

/** The one place a details page merges provider and TMDB facts (`docs/design/prime-ux-spec.md`, Details). */
object DetailsFactsResolver {
    fun resolve(input: DetailsFactsInput): DetailsFacts {
        val tmdbPlot = input.tmdbPlot.clean()
        val providerPlot = input.providerPlot.clean()
        val rip = ReleaseRipDetector.detect(input.rawName)
        val age = ageTierOf(input.certification)
        val cast = input.cast.mapNotNull { it.clean() }.distinct()
        val subtitles = subtitleLanguages(input)
        return DetailsFacts(
            overview = pickOverview(providerPlot, tmdbPlot, input.language, input.tmdbWins),
            runtimeSecs = input.providerRuntimeSecs?.takeIf { it > 0 }
                ?: input.tmdbRuntimeMin?.takeIf { it > 0 }?.let { it * 60 },
            ageRating = age?.let(::ageTierLabel),
            rip = rip,
            badges = badges(input, age, rip, subtitles.isNotEmpty()),
            castLine = cast.take(DETAILS_STARRING_COUNT),
            sections = sections(input, cast, subtitles),
        )
    }

    /** "8K" and "4K" as they are, 1080p as "FHD", 720p as "HD", SD never; none at all on a cinema recording. */
    fun qualityBadge(qualityRank: Int, rip: ReleaseRip?): String? = when {
        rip != null -> null
        qualityRank >= 5 -> "8K"
        qualityRank == 4 -> "4K"
        qualityRank == 3 -> "FHD"
        qualityRank == 2 -> "HD"
        else -> null
    }

    /** Core's capability names as badge text: "5.1 Audio" reads "5.1", "Dolby Atmos" reads "Atmos". */
    fun capabilityBadges(advertised: String?): List<String> =
        advertised.orEmpty().split("•").mapNotNull { raw ->
            when (val c = raw.trim()) {
                "" -> null
                "Dolby Atmos" -> "Atmos"
                else -> c.removeSuffix(" Audio")
            }
        }.distinct()

    private fun badges(input: DetailsFactsInput, age: Int?, rip: ReleaseRip?, hasSubtitles: Boolean): List<TechBadge> = buildList {
        age?.let { add(ageBadge(it)) }
        rip?.let { add(TechBadge(it.label, TechBadgeTone.Warning)) }
        qualityBadge(input.qualityRank, rip)?.let { add(TechBadge(it)) }
        capabilityBadges(input.advertisedCapabilities).forEach { add(TechBadge(it)) }
        if (hasSubtitles) add(TechBadge(SUBTITLES_BADGE))
    }

    private fun subtitleLanguages(input: DetailsFactsInput): List<String> =
        (listOfNotNull(input.subtitleLang.clean()) + input.downloadedSubtitleLangs.mapNotNull { it.clean() })
            .distinctBy { it.lowercase() }

    private fun audio(input: DetailsFactsInput): DetailsAudio? = when (input.audioKind?.uppercase()) {
        "DUBBED" -> DetailsAudio(input.providerLanguage.clean(), dubbed = true)
        "ORIGINAL", "SUBTITLED" -> input.originalLanguage.clean()?.let { DetailsAudio(it, dubbed = false) }
        else -> null
    }

    private fun sections(input: DetailsFactsInput, cast: List<String>, subtitles: List<String>): List<DetailsSection> = buildList {
        audio(input)?.let { add(DetailsSection.Audio(it)) }
        if (subtitles.isNotEmpty()) add(DetailsSection.Subtitles(subtitles))
        if (cast.isNotEmpty()) add(DetailsSection.Starring(cast.take(DETAILS_STARRING_COUNT)))
        cast.drop(DETAILS_STARRING_COUNT).take(DETAILS_SUPPORTING_MAX).takeIf { it.isNotEmpty() }
            ?.let { add(DetailsSection.SupportingCast(it)) }
        input.providerOriginalTitle.clean()
            ?.takeUnless { it.equals(input.displayTitle?.trim(), ignoreCase = true) }
            ?.let { add(DetailsSection.OriginalTitle(it)) }
        input.releaseDate.clean()?.takeIf { ISO_DATE.matches(it) }?.let { add(DetailsSection.ReleaseDate(it)) }
        listOfNotNull(input.sourceName.clean(), input.categoryName.clean()).distinct().takeIf { it.isNotEmpty() }
            ?.let { add(DetailsSection.Provider(it)) }
    }

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
}
