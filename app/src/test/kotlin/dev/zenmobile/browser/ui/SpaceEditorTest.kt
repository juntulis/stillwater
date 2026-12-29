package dev.zenmobile.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SpaceEditorTest {
    @Test
    fun `keeps only the last emoji`() {
        assertEquals("🚀", lastEmoji("🏠🚀"))
        assertEquals("❤️", lastEmoji("❤️"))
        assertEquals("👩‍💻", lastEmoji("👩‍💻"))
        assertEquals("", lastEmoji("a"))
        assertEquals("", lastEmoji("🏠1"))
        assertEquals("", lastEmoji(""))
    }
}
