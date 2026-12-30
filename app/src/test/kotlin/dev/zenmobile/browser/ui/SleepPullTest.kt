package dev.zenmobile.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepPullTest {
    @Test
    fun `tells once that it has come all the way`() {
        val pull = SleepPull()
        assertFalse(pull.by(0.6f))
        assertTrue(pull.by(0.6f))
        assertFalse(pull.by(0.6f))
        assertEquals(1f, pull.part)
    }

    @Test
    fun `a little way back is enough to change one's mind`() {
        val pull = SleepPull()
        pull.by(5f)
        pull.by(-0.1f)
        assertFalse(SleepPull.isEnough(pull.part, speed = 0f))
        assertTrue(pull.by(0.2f))
    }

    @Test
    fun `doesn't go up`() {
        val pull = SleepPull()
        assertFalse(pull.by(-2f))
        assertEquals(0f, pull.part)
        pull.by(0.5f)
        assertEquals(0.5f, pull.part)
    }

    @Test
    fun `a flick needs less of the way, but not none`() {
        assertTrue(SleepPull.isEnough(1f, speed = 0f))
        assertTrue(SleepPull.isEnough(0.5f, speed = 20f))
        assertFalse(SleepPull.isEnough(0.5f, speed = 2f))
        assertFalse(SleepPull.isEnough(0.2f, speed = 50f))
        assertFalse(SleepPull.isEnough(0.9f, speed = -20f))
    }
}
