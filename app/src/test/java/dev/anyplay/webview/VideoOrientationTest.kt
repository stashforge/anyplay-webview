package dev.anyplay.webview

import dev.anyplay.webview.player.VideoOrientation
import dev.anyplay.webview.player.VideoOrientation.Mode
import org.junit.Assert.*
import org.junit.Test
import dev.anyplay.webview.player.RotationMode

class VideoOrientationTest {
    @Test fun matchingDoesNotReleaseLaunchOrientationDuringLoad() {
        val video = VideoOrientation()
        assertNull(video.mode)
        video.detect(1920, 0, 0)
        assertNull(video.mode)
        video.detect(1920, 1080, 0)
        assertEquals(Mode.LANDSCAPE, video.mode)
    }

    @Test fun explicitModesStillApplyBeforeDimensionsArrive() {
        val video = VideoOrientation(RotationMode.LANDSCAPE)
        assertEquals(Mode.LANDSCAPE, video.mode)
        video.select(RotationMode.PORTRAIT)
        assertEquals(Mode.PORTRAIT, video.mode)
        video.select(RotationMode.FREE)
        assertEquals(Mode.SYSTEM, video.mode)
        video.reset()
        assertNull(video.mode)
        video.detect(1080, 1920, 0)
        assertEquals(Mode.PORTRAIT, video.mode)
    }

    @Test fun temporaryRotationDoesNotChangeSession() {
        val session = RotationMode.PORTRAIT
        val video = VideoOrientation(session)
        video.detect(1920,1080,0)
        assertEquals(Mode.PORTRAIT,video.mode)
        video.rotate(false)
        assertEquals(Mode.LANDSCAPE,video.mode)
        assertEquals(Mode.PORTRAIT,VideoOrientation(session).mode)
        video.select(RotationMode.FREE)
        assertEquals(Mode.SYSTEM,video.mode)
        video.select(RotationMode.MATCH)
        assertEquals(Mode.LANDSCAPE,video.mode)
    }

    @Test fun displayDimensionsAndRotation() {
        fun mode(w: Int, h: Int, angle: Int) = VideoOrientation().apply { detect(w, h, angle) }.mode
        assertEquals(Mode.LANDSCAPE, mode(1920, 1080, 0))
        assertEquals(Mode.PORTRAIT, mode(1080, 1920, 180))
        for (angle in listOf(-90, 90, 270)) {
            assertEquals(Mode.PORTRAIT, mode(640, 360, angle))
            assertEquals(Mode.LANDSCAPE, mode(360, 640, angle))
        }
        assertEquals(Mode.SYSTEM, mode(720, 720, 90))
    }

    @Test fun manualChoiceSurvivesLateMetadataAndResizing() {
        val video = VideoOrientation()
        video.detect(0, 0, 0)
        assertTrue(video.pending)
        video.rotate(true)
        video.detect(1280, 720, 0)
        assertFalse(video.automatic)
        assertEquals(Mode.PORTRAIT, video.mode)
        video.detect(720, 1280, 0)
        video.reset()
        assertEquals(Mode.LANDSCAPE, video.mode)
    }

    @Test fun nextVideoStartsInAuto() {
        val first = VideoOrientation().apply { detect(720, 1280, 0); rotate(false) }
        assertEquals(Mode.LANDSCAPE, first.mode)
        val next = VideoOrientation().apply { detect(720, 1280, 0) }
        assertTrue(next.automatic)
        assertEquals(Mode.PORTRAIT, next.mode)
    }
}
