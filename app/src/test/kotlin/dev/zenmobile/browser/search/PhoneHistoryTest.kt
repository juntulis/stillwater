package dev.zenmobile.browser.search

import dev.zenmobile.sync.SavedPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PhoneHistoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "history.json") }
    private val background = ArrayDeque<() -> Unit>()
    private var now = 1_000L

    /** As when the app is started. */
    private fun history() = PhoneHistory(file, { background += it::run }, { it() }, { now })

    private fun finish() {
        while (background.isNotEmpty()) background.removeFirst()()
    }

    @Test
    fun `what was visited is still known after a restart`() {
        val first = history()
        finish()
        assertTrue(first.visited("https://one.example/"))
        first.named("https://one.example/", "One")
        now = 2_000
        first.visited("https://one.example/")
        first.save(now = true)
        finish()

        val page = history().also { finish() }.pages.getValue("https://one.example/")
        assertEquals("One", page.title)
        assertEquals(listOf(2_000L, 1_000L), page.visits)
    }

    @Test
    fun `visits before the kept ones are read are added to them`() {
        history().run {
            finish()
            visited("https://one.example/")
            named("https://one.example/", "One")
            visited("https://two.example/")
            save(now = true)
        }
        finish()
        now = 5_000
        val again = history()
        again.visited("https://one.example/")
        // Nothing is written over what isn't read yet.
        again.save(now = true)
        finish()
        assertEquals(setOf("https://one.example/", "https://two.example/"), again.pages.keys)
        assertEquals(listOf(5_000L, 1_000L), again.pages.getValue("https://one.example/").visits)
        assertEquals("One", again.pages.getValue("https://one.example/").title)
    }

    @Test
    fun `cleared, nothing comes back`() {
        history().run {
            finish()
            visited("https://one.example/")
            save(now = true)
        }
        finish()
        val again = history()
        again.clear()
        finish()
        assertTrue(again.pages.isEmpty())
        assertTrue(history().also { finish() }.pages.isEmpty())
    }

    @Test
    fun `cleared, there is no file any more`() {
        val history = history()
        finish()
        history.visited("https://one.example/")
        history.save(now = true)
        // Left by an app stopped while it was writing.
        val half = File(folder.root, "history.json.new").apply { writeText("https://one.example/") }
        history.clear()
        history.save(now = true)
        finish()
        assertFalse(file.exists())
        assertFalse(half.exists())
        history.visited("https://two.example/")
        history.save(now = true)
        finish()
        assertEquals(setOf("https://two.example/"), history().also { finish() }.pages.keys)
    }

    @Test
    fun `a file that can't be deleted isn't forgotten`() {
        val history = history()
        finish()
        File(file, "x").apply { parentFile!!.mkdir() }.writeText("")
        history.clear()
        finish()
        assertTrue(history.isLeft)
        history.save(now = true)
        finish()
        assertTrue(history.isLeft)
        assertTrue(file.deleteRecursively())
        history.save(now = true)
        finish()
        assertFalse(history.isLeft)
        assertTrue(history().also { finish() }.pages.isEmpty())
    }

    @Test
    fun `what couldn't be written is written the next time`() {
        val history = history()
        finish()
        // Nothing can take the place of a folder with something in it.
        File(file, "x").apply { parentFile!!.mkdir() }.writeText("")
        history.visited("https://one.example/")
        history.save(now = true)
        finish()
        assertTrue(file.deleteRecursively())
        history.save(now = true)
        finish()
        assertEquals(setOf("https://one.example/"), history().also { finish() }.pages.keys)
    }

    @Test
    fun `the first format can still be read`() {
        file.writeText("""{"format":1,"unreadable":[],"items":{"https://one.example/":{"title":"One","histUri":"https://one.example/","visits":[{"date":7000000},{"date":5000000}]}}}""")
        val history = history()
        finish()
        assertEquals(SavedPage("https://one.example/", "https://one.example/", "One", listOf(7_000, 5_000)), history.pages.values.single())
        now = 9_000
        history.visited("https://one.example/")
        history.save(now = true)
        finish()
        assertEquals(listOf(9_000L, 7_000L, 5_000L), history().also { finish() }.pages.values.single().visits)
    }

    @Test
    fun `only pages of the web are remembered, and no passwords`() {
        val history = history()
        listOf("about:config", "moz-extension://x/y", "file:///sdcard/a", "https://me:secret@one.example/", "https://one.example/${"x".repeat(2_000)}").forEach { assertFalse(it, history.visited(it)) }
        assertTrue(history.visited("https://one.example/?mail=me@two.example"))
        history.named("https://three.example/", "Three")
        assertEquals(1, history.pages.size)
    }

    @Test
    fun `it isn't written all the time, and only when something changed`() {
        val history = history()
        finish()
        now += 100_000
        history.visited("https://one.example/")
        history.save(now = false)
        finish()
        assertTrue(file.delete())
        history.visited("https://two.example/")
        history.save(now = false)
        finish()
        assertFalse(file.exists())
        now += 60_000
        history.save(now = false)
        finish()
        assertTrue(file.delete())
        history.save(now = true)
        finish()
        assertFalse(file.exists())
    }

    @Test
    fun `the oldest pages are forgotten`() {
        val history = history()
        finish()
        repeat(5_300) {
            now++
            history.visited("https://site$it.example/")
        }
        assertTrue(history.pages.size in 5_000..5_200)
        assertFalse("https://site0.example/" in history.pages)
        assertTrue("https://site5299.example/" in history.pages)
    }
}
