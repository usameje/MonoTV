package tv.own.owntv.core.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CardPictureTest {

    @Test
    fun tmdbBackdropWinsOverProviderBackdropAndPoster() {
        assertEquals(
            CardPicture.Wide("https://tmdb/b.jpg"),
            chooseCardPicture("https://tmdb/b.jpg", "https://prov/b.jpg", "https://prov/p.jpg"),
        )
    }

    @Test
    fun providerBackdropWinsWhenTmdbBackdropMissingOrBlank() {
        assertEquals(
            CardPicture.Wide("https://prov/b.jpg"),
            chooseCardPicture("  ", "https://prov/b.jpg", "https://prov/p.jpg"),
        )
        assertEquals(
            CardPicture.Wide("https://prov/b.jpg"),
            chooseCardPicture(null, "https://prov/b.jpg", "https://prov/p.jpg"),
        )
    }

    @Test
    fun posterWinsWhenBothBackdropsMissing() {
        assertEquals(
            CardPicture.Poster("https://prov/p.jpg"),
            chooseCardPicture(null, "", "https://prov/p.jpg"),
        )
    }

    @Test
    fun titleOnlyWhenNoArtworkExists() {
        assertEquals(CardPicture.TitleOnly, chooseCardPicture(null, " ", ""))
    }
}
