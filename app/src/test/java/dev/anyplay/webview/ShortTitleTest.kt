package dev.anyplay.webview

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortTitleTest {
    @Test fun stripsTrailingDownloadIdOnlyForDisplay() {
        val raw = "how_to_learn_java_script_in_one_week_!!!!!!_[9308378123].mp4"
        assertEquals("How to learn java script in one week!.mp4",shortTitle(raw))
        assertEquals("How to learn java script in one week!",shortTitle(raw,false))
    }

    @Test fun keepsEpisodeYearAndResolution() {
        assertEquals("Series S02E04 [2026] [1080p].mkv",shortTitle("Series_S02E04_[2026]_[1080p].mkv"))
        assertEquals("Film [1920x1080].mp4",shortTitle("Film_[1920x1080].mp4"))
        assertEquals("Part.123",shortTitle("Part.123",false))
        assertEquals("Lesson 07",shortTitle("lesson_07"))
    }
}
