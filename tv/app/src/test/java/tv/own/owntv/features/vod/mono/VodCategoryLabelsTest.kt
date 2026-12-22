package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Test

/** The badge after a category's name in Movies and Series. All names are invented. */
class VodCategoryLabelsTest {
    private fun labels(vararg names: String, playlists: List<String?> = names.map { null }) =
        vodCategoryLabels(names.toList(), playlists).map { it.name to it.detail }

    @Test
    fun `equal names are told apart by what was taken off them`() = assertEquals(
        listOf("Drama" to "DE", "Drama" to "FR", "Kids" to null, "Films" to "4K", "Films" to "VIP RAW"),
        labels("DE| Drama", "FR| Drama", "DE| Kids", "Films ⁴ᴷ", "Films ⱽᴵᴾ ᴿᴬᵂ"),
    )

    @Test
    fun `else by the playlist`() =
        assertEquals(listOf("Drama" to "Home", "Drama" to "Travel"), labels("Drama", "Drama", playlists = listOf("Home", "Travel")))
}
