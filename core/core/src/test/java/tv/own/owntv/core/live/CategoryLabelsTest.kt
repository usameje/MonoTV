package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** No two rows of a category list read the same. All names are invented. */
class CategoryLabelsTest {

    private fun provider(name: String, playlist: String? = null) = CategoryNameSource(name, typedByUser = false, playlist)
    private fun typed(name: String, playlist: String? = null) = CategoryNameSource(name, typedByUser = true, playlist)
    private fun labels(vararg names: CategoryNameSource) = CategoryLabels.of(names.toList()).map { it.name to it.detail }

    @Test
    fun differentNamesNeedNoDetail() = assertEquals(
        listOf("Sports" to null, "Kids" to null),
        labels(provider("DE| Sports", "A"), provider("DE| Kids", "A")),
    )

    @Test
    fun theCountryTellsThemApart() = assertEquals(
        listOf("Sports" to "DE", "Sports" to "UK", "Kids" to null),
        labels(provider("DE| Sports"), provider("UK| Sports"), provider("Kids")),
    )

    @Test
    fun aRemovedTagTellsThemApartAndOneMayHaveNone() = assertEquals(
        listOf("Sports" to null, "Sports" to "HD"),
        labels(provider("Sports"), provider("Sports ᴴᴰ")),
    )

    @Test
    fun countryAndTagTogether() = assertEquals(
        listOf("Sports" to "DE", "Sports" to "DE HD", "Sports" to "UK"),
        labels(provider("DE| Sports"), provider("DE| Sports ᴴᴰ"), provider("UK| Sports")),
    )

    @Test
    fun thenThePlaylist() = assertEquals(
        listOf("Sports" to "Home list", "Sports" to "Travel list"),
        labels(provider("Sports", "Home list"), provider("sports ", "Travel list")).map { (n, d) -> n.replaceFirstChar(Char::uppercase) to d },
    )

    @Test
    fun thenBoth() = assertEquals(
        listOf("DE · A", "UK · A", "DE · B"),
        labels(provider("DE| Sports", "A"), provider("UK| Sports", "A"), provider("DE| Sports", "B")).map { it.second },
    )

    @Test
    fun lastTheNumberInTheList() = assertEquals(
        listOf("Kids" to "(1)", "Films" to null, "Kids" to "(2)"),
        labels(provider("Kids", "A"), provider("Films", "A"), provider("Kids", "A")),
    )

    @Test
    fun aTypedNameIsNeverChanged() = assertEquals(
        listOf("DE| Sports ᴴᴰ" to null, "Sports" to null),
        labels(typed("DE| Sports ᴴᴰ"), provider("DE| Sports")),
    )

    @Test
    fun aTypedNameMeetingAnotherStillGetsADetail() = assertEquals(
        listOf("Sports" to null, "Sports" to "DE"),
        labels(typed("Sports"), provider("DE| Sports")),
    )
}
