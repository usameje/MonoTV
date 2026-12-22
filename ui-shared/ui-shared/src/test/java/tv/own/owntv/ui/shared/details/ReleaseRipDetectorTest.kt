package tv.own.owntv.ui.shared.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseRipDetectorTest {
    private fun rip(title: String?) = ReleaseRipDetector.detect(title)

    @Test fun longFormsInAnyCase() {
        assertEquals(ReleaseRip.CAM, rip("Dune Part Two 2024 HDCAM"))
        assertEquals(ReleaseRip.CAM, rip("Dune Part Two (2024) hdcam x264"))
        assertEquals(ReleaseRip.CAM, rip("Wicked 2024 CAMRip"))
        assertEquals(ReleaseRip.CAM, rip("Wicked 2024 CAM-RIP"))
        assertEquals(ReleaseRip.CAM, rip("Wicked HD-CAM"))
        assertEquals(ReleaseRip.TS, rip("Gladiator II 2024 HDTS"))
        assertEquals(ReleaseRip.TS, rip("Gladiator II 2024 telesync"))
        assertEquals(ReleaseRip.TC, rip("Moana 2 HDTC"))
        assertEquals(ReleaseRip.TC, rip("Moana 2 TELECINE"))
        assertEquals(ReleaseRip.SCR, rip("Old Film DVDSCR"))
        assertEquals(ReleaseRip.SCR, rip("Old Film Screener"))
    }

    @Test fun shortFormsAsTags() {
        assertEquals(ReleaseRip.CAM, rip("Tum Mere Ho - CAM"))
        assertEquals(ReleaseRip.CAM, rip("Avatar CAM 2022"))
        assertEquals(ReleaseRip.TS, rip("Venom The Last Dance [TS]"))
        assertEquals(ReleaseRip.TS, rip("Venom The Last Dance (2024) TS"))
        assertEquals(ReleaseRip.TC, rip("Some Movie | TC"))
        assertEquals(ReleaseRip.SCR, rip("Some Movie SCR 2019"))
    }

    @Test fun allCapsTitlesNeedATagPosition() {
        assertEquals(ReleaseRip.CAM, rip("THE MOVIE NAME CAM"))
        assertEquals(ReleaseRip.TS, rip("THE MOVIE NAME (TS) 2024"))
        assertEquals(ReleaseRip.TS, rip("AR: THE MOVIE - TS"))
        assertNull(rip("THE CAM GIRL 2021"))
        assertNull(rip("NCIS TS SPECIAL EDITION"))
    }

    @Test fun ordinaryWordsAreNotTags() {
        assertNull(rip("Cam 2018"))
        assertNull(rip("Cam Girl"))
        assertNull(rip("CAM 2018"))
        assertNull(rip("TS Eliot Story"))
        assertNull(rip("Camera Obscura"))
        assertNull(rip("Scream 2022"))
        assertNull(rip("Tsotsi"))
        assertNull(rip("Arcam Holiday"))
        assertNull(rip("Pets 2"))
        assertNull(rip("Spider-Man 4K HDR"))
        assertNull(rip(""))
        assertNull(rip(null))
    }

    @Test fun arabicTitlesWithTags() {
        assertEquals(ReleaseRip.CAM, rip("فيلم الحب HDCAM"))
        assertEquals(ReleaseRip.TS, rip("فيلم الحب - TS"))
        assertNull(rip("فيلم الحب 2024"))
    }
}
