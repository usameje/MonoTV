package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.ui.shared.search.SearchSectionKind

class SearchKindMappingTest {

    @Test
    fun roundTripSearchKindMappingCoversEveryKind() {
        for (kind in SearchKind.entries) {
            assertEquals(kind, kind.toSectionKind().toSearchKind())
        }
        for (section in SearchSectionKind.entries) {
            assertEquals(section, section.toSearchKind().toSectionKind())
        }
    }
}
