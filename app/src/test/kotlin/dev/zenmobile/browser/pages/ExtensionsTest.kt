package dev.zenmobile.browser.pages

import dev.zenmobile.browser.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.WebExtension.DisabledFlags
import org.mozilla.geckoview.WebExtension.InstallException.ErrorCodes

class ExtensionsTest {
    @Test
    fun `one the user has turned off can be turned on`() {
        assertNull(Extension.lock(0))
        assertNull(Extension.lock(DisabledFlags.USER))
        assertNull(Extension.lock(DisabledFlags.USER or DisabledFlags.SOFT_BLOCKLIST))
    }

    @Test
    fun `the worst reason is told`() {
        assertEquals(Extension.Lock.BLOCKED, Extension.lock(DisabledFlags.USER or DisabledFlags.BLOCKLIST or DisabledFlags.SIGNATURE))
        assertEquals(Extension.Lock.UNSIGNED, Extension.lock(DisabledFlags.SIGNATURE or DisabledFlags.APP_VERSION))
        assertEquals(Extension.Lock.UNFIT, Extension.lock(DisabledFlags.APP_VERSION))
        assertEquals(Extension.Lock.APP, Extension.lock(DisabledFlags.APP))
    }

    @Test
    fun `nothing is said when the user gives up installing`() {
        assertNull(Extensions.installProblem(ErrorCodes.ERROR_USER_CANCELED))
        assertEquals(R.string.pages_extension_no_network, Extensions.installProblem(ErrorCodes.ERROR_NETWORK_FAILURE))
        assertEquals(R.string.pages_extension_blocked, Extensions.installProblem(ErrorCodes.ERROR_SOFT_BLOCKED))
    }

    @Test
    fun `the number on a button isn't told twice`() {
        assertEquals("uBlock Origin", Extensions.buttonTitle("uBlock Origin (3)", "3"))
        assertEquals("Mail (3)", Extensions.buttonTitle("Mail (3)", null))
        assertEquals("Mail (3)", Extensions.buttonTitle("Mail (3)", "4"))
        assertNull(Extensions.buttonTitle(" ", ""))
        assertNull(Extensions.buttonTitle(null, "3"))
    }

    @Test
    fun `an error Gecko may get later is told too`() = assertEquals(R.string.pages_extension_failed, Extensions.installProblem(-999))

    @Test
    fun `wants are empty only without all three kinds`() {
        assertTrue(Wants().isEmpty)
        assertFalse(Wants(data = listOf("none")).isEmpty)
    }
}
