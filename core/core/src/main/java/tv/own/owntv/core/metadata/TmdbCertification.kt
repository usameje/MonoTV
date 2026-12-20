package tv.own.owntv.core.metadata

import org.json.JSONObject

/**
 * Age ratings are per country. The US scheme is the one most titles carry, so it is used first and
 * the British one stands in for it.
 */
private val CERTIFICATION_COUNTRIES = listOf("US", "GB")

/** From `append_to_response=release_dates`: a country lists one entry per release type. */
internal fun parseMovieCertification(details: JSONObject): String? =
    certificationOf(details.optJSONObject("release_dates")) { country ->
        val releases = country.optJSONArray("release_dates") ?: return@certificationOf null
        (0 until releases.length())
            .mapNotNull { releases.optJSONObject(it)?.optString("certification")?.trim() }
            .firstOrNull { it.isNotEmpty() }
    }

/** From `append_to_response=content_ratings`. */
internal fun parseTvCertification(details: JSONObject): String? =
    certificationOf(details.optJSONObject("content_ratings")) { it.optString("rating").trim().ifEmpty { null } }

private fun certificationOf(block: JSONObject?, read: (JSONObject) -> String?): String? {
    val results = block?.optJSONArray("results") ?: return null
    val byCountry = (0 until results.length())
        .mapNotNull { results.optJSONObject(it) }
        .associateBy { it.optString("iso_3166_1") }
    return CERTIFICATION_COUNTRIES.firstNotNullOfOrNull { code -> byCountry[code]?.let(read) }
}
