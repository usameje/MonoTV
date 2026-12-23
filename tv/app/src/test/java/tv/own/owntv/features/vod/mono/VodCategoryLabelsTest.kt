package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.live.CategoryNameSource

/** The badge after a category's name in Movies and Series. All names are invented. */
class VodCategoryLabelsTest {
    private fun labels(vararg names: String, playlists: List<String?> = names.map { null }) =
        vodCategoryLabels(names.zip(playlists) { name, playlist -> CategoryNameSource(name, false, playlist) }).map { it.name to it.detail }

    @Test
    fun `equal names are told apart by what was taken off them`() = assertEquals(
        listOf("Drama" to "DE", "Drama" to "FR", "Kids" to "DE", "Films" to "4K", "Films" to "VIP RAW"),
        labels("DE| Drama", "FR| Drama", "DE| Kids", "Films ⁴ᴷ", "Films ⱽᴵᴾ ᴿᴬᵂ"),
    )

    @Test
    fun `a single name shows what stood in front of it, and nothing from its end`() = assertEquals(
        listOf("Films" to "VIP", "Drama" to "DE 4K", "Kids" to null),
        labels("ⱽᴵᴾ Films", "DE| ⁴ᴷ Drama", "Kids ᴴᴰ"),
    )

    @Test
    fun `a name the user typed stays as typed`() = assertEquals(
        listOf("DE| My films" to null, "Films" to "DE"),
        vodCategoryLabels(listOf(CategoryNameSource("DE| My films", true, null), CategoryNameSource("DE| Films", false, null))).map { it.name to it.detail },
    )

    @Test
    fun `a look-alike of the bar ends the country as the bar does`() = assertEquals(
        listOf("Drama" to "DE", "Drama" to "FR", "Kids" to "UK"),
        labels("DE│ Drama", "FR ｜ Drama", "UK¦Kids"),
    )

    @Test
    fun `else by the playlist`() =
        assertEquals(listOf("Drama" to "Home", "Drama" to "Travel"), labels("Drama", "Drama", playlists = listOf("Home", "Travel")))
}
