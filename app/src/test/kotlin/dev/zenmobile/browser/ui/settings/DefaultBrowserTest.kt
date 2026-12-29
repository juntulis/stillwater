package dev.zenmobile.browser.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultBrowserTest {
    @Test
    fun `asks once a week`() {
        assertFalse(isTimeToAsk(20_000f, 20_000))
        assertFalse(isTimeToAsk(20_000f, 20_006))
        assertTrue(isTimeToAsk(20_000f, 20_007))
    }

    @Test
    fun `a clock that was ahead doesn't keep it from asking`() = assertTrue(isTimeToAsk(30_000f, 20_000))
}
