package dev.zenmobile.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StateStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "state.json") }
    private val store by lazy { StateStore(file) }

    @Test
    fun `the last written state is read back`() {
        assertNull(store.read())
        val state = BrowserState.initial()
        assertTrue(store.write(state))
        val later = state.openTab(Tab("1", "https://1.lt"))
        assertTrue(store.write(later))
        assertEquals(later, store.read())
        assertEquals(listOf("state.json"), folder.root.list()?.toList())
    }

    @Test
    fun `an unreadable file is set aside, never overwritten`() {
        file.writeText("{broken")
        assertNull(store.read())
        store.write(BrowserState.initial())
        assertEquals("{broken", File(folder.root, "state.json.unreadable").readText())
    }

    @Test
    fun `a failed write is reported`() {
        assertFalse(StateStore(File(folder.root, "missing/state.json")).write(BrowserState.initial()))
    }
}
