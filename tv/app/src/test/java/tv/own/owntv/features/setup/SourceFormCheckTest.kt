package tv.own.owntv.features.setup

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceFormCheckTest {
    private fun xtream(server: String = "s", user: String = "u", pass: String = "p", sections: Boolean = true, keep: Boolean = false) =
        firstMissingField(SourceKind.XTREAM, server, user, pass, "", "", macValid = false, hasAnySectionOn = sections, keepExistingPassword = keep)

    private fun stalker(portal: String, mac: Boolean, sections: Boolean) =
        firstMissingField(SourceKind.STALKER, "", "", "", "", portal, macValid = mac, hasAnySectionOn = sections)

    @Test
    fun `an Xtream form names its missing fields in their order`() {
        assertEquals(MissingField.SERVER, xtream(server = " ", user = "", pass = ""))
        assertEquals(MissingField.USERNAME, xtream(user = "", pass = ""))
        assertEquals(MissingField.PASSWORD, xtream(pass = "", sections = false))
        assertEquals(MissingField.SECTIONS, xtream(sections = false))
        assertEquals(null, xtream())
    }

    @Test
    fun `an empty password is fine while editing, the stored one stays`() {
        assertEquals(null, xtream(pass = "", keep = true))
    }

    @Test
    fun `a Stalker form needs a portal, a valid MAC and something to sync`() {
        val portal = "http://example.com/c/"
        assertEquals(MissingField.PORTAL_URL, stalker("", mac = false, sections = false))
        assertEquals(MissingField.MAC, stalker(portal, mac = false, sections = false))
        assertEquals(MissingField.SECTIONS, stalker(portal, mac = true, sections = false))
        assertEquals(null, stalker(portal, mac = true, sections = true))
    }

    @Test
    fun `an M3U form and a server need only their address`() {
        fun check(kind: SourceKind, server: String, m3u: String) =
            firstMissingField(kind, server, "", "", m3u, "", macValid = false, hasAnySectionOn = false)
        assertEquals(MissingField.M3U_URL, check(SourceKind.M3U, "", ""))
        assertEquals(null, check(SourceKind.M3U, "", "x"))
        assertEquals(MissingField.SERVER, check(SourceKind.SMB, "", ""))
        assertEquals(null, check(SourceKind.WEBDAV, "x", ""))
    }
}
