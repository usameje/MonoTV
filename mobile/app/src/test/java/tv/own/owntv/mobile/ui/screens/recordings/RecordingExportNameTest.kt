package tv.own.owntv.mobile.ui.screens.recordings

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingExportNameTest {
    @Test fun remoteRecordingUsesSafeNameAndOriginalContainer() {
        assertEquals("4K  Sport.ts", recordingExportName("4K: Sport", "server.ts"))
        assertEquals("News.mp4", recordingExportName("News", "muxed.mp4"))
        assertEquals("untitled.ts", recordingExportName("?", "sample.ts"))
    }
}
