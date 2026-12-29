package dev.zenmobile.browser.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSizeTest {
    @Test
    fun `the window has the shape of the video`() {
        assertEquals(1920 to 1080, VideoSize(1920, 1080).shape)
        assertEquals(1080 to 1920, VideoSize(1080, 1920).shape)
    }

    @Test
    fun `no narrower or wider than Android allows`() {
        listOf(VideoSize(5000, 10), VideoSize(10, 5000), VideoSize(2391, 1000), VideoSize(1000, 2391)).forEach {
            val (width, height) = it.shape
            assertTrue("$it", width.toDouble() / height in 1 / 2.39..2.39)
        }
    }

    @Test
    fun `an unknown size is the usual one`() {
        assertEquals(16 to 9, VideoSize(0, 1080).shape)
        assertEquals(16 to 9, VideoSize(1920, -1).shape)
    }
}
