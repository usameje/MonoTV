package tv.own.owntv.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.core.logos.LogoIndex
import tv.own.owntv.core.logos.LogoKeys
import tv.own.owntv.core.logos.LogoPlaces

/** The logo index in the app is readable, and the script that wrote it folds names as the app does. */
class LogoAssetTest {
    @Test
    fun `well-known channels are found`() {
        val index = File("src/main/assets/channel_logos.bin").inputStream().use { LogoIndex.read(it, emptySet()) }
        val places = LogoPlaces(index)
        listOf("DE| RTL HD", "UK| BBC One FHD", "AR| Al Jazeera", "AR| MBC 1", "DE| ARD HD", "FR| TF1 +1", "UK| ITV 1 +1", "FR| EURONEWS", "beIN 2 (EVENT ONLY)", "TR| GOLD: beIN SPORTS 3", "TR| GOLD: beIN SPORTS MAX 2", "TR| GOLD: beIN SPORTS HABER", "US| CBS", "US| CBS HARTFORD (WFSB)", "US| NBC New York", "US| C-SPAN", "FR| France 3", "FR| France 3 Alpes", "EGYPT CBC DRAMA", "TR- KANAL 7", "BR| TLC").forEach {
            val name = LiveNames.read(it)
            assertNotNull(it, index.iptvOrg(name, places.of(name, null, null), null))
        }
        assertTrue(index.picon(LiveNames.read("ZDF"), setOf("de")).orEmpty().contains("/build-source/logos/zdf."))
    }

    @Test
    fun `the script and the app fold names alike`() {
        val lines = File("src/test/resources/logo_key_samples.tsv").readLines()
        assertTrue(lines.size > 400)
        lines.forEach { assertEquals(it.substringBefore('\t'), it.substringAfter('\t'), LogoKeys.fold(it.substringBefore('\t'))) }
    }
}
