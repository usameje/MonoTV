package tv.own.owntv.core.metadata

import org.json.JSONObject

/**
 * Age ratings are per country: the user's own region first (the device's), then the US scheme, which is
 * the one most titles carry, and the British one last.
 */
private val FALLBACK_COUNTRIES = listOf("US", "GB")

internal fun certificationCountries(region: String?): List<String> =
    (listOfNotNull(region?.trim()?.uppercase()?.takeIf { it.length == 2 }) + FALLBACK_COUNTRIES).distinct()

/** From `append_to_response=release_dates`: a country lists one entry per release type. */
internal fun parseMovieCertification(details: JSONObject, region: String? = null): String? =
    certificationOf(details.optJSONObject("release_dates"), region) { country ->
        val releases = country.optJSONArray("release_dates") ?: return@certificationOf null
        (0 until releases.length())
            .mapNotNull { releases.optJSONObject(it)?.optString("certification")?.trim() }
            .firstOrNull { it.isNotEmpty() }
    }

/** From `append_to_response=content_ratings`. */
internal fun parseTvCertification(details: JSONObject, region: String? = null): String? =
    certificationOf(details.optJSONObject("content_ratings"), region) { it.optString("rating").trim().ifEmpty { null } }

private fun certificationOf(block: JSONObject?, region: String?, read: (JSONObject) -> String?): String? {
    val results = block?.optJSONArray("results") ?: return null
    val byCountry = (0 until results.length())
        .mapNotNull { results.optJSONObject(it) }
        .associateBy { it.optString("iso_3166_1") }
    return certificationCountries(region).firstNotNullOfOrNull { code -> byCountry[code]?.let(read) }
}
