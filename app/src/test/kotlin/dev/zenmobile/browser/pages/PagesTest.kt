package dev.zenmobile.browser.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.mozilla.geckoview.WebResponse

class PagesTest {
    private fun silent(vararg ids: String) = ids.map { it to false }

    @Test
    fun `the pages shown longest ago are unloaded first`() {
        assertEquals(listOf("a", "b"), leastNeeded(silent("a", "b", "c", "d"), keep = setOf("d"), max = 2))
        assertEquals(emptyList<String>(), leastNeeded(silent("a", "b"), keep = setOf("b"), max = 2))
    }

    @Test
    fun `the pages in use stay even when there are too many`() {
        assertEquals(listOf("b"), leastNeeded(silent("a", "b", "c"), keep = setOf("a", "c"), max = 1))
        assertEquals(listOf("a"), leastNeeded(silent("a", "b"), keep = setOf("b", null), max = 0))
    }

    @Test
    fun `a page that plays goes last`() {
        val pages = listOf("music" to true, "a" to false, "b" to false)
        assertEquals(listOf("a"), leastNeeded(pages, keep = setOf("b"), max = 2))
        assertEquals(listOf("a", "music"), leastNeeded(pages, keep = setOf("b"), max = 1))
    }

    @Test
    fun `questions wait for their own tab and are answered once`() {
        val questions = Questions()
        var opened = 0
        val app = AppQuestion("a", "a.example", "tel:112", questions) { opened++ }
        val link = LinkQuestion("b", null, "https://b.example/", null, true, true, questions) { _, _ -> opened++ }
        questions.add(app)
        questions.add(link)
        assertSame(app, questions.first("a"))
        assertSame(link, questions.first("b"))
        assertNull(questions.first(null))

        app.open()
        app.open()
        assertEquals(1, opened)
        assertNull(questions.first("a"))

        questions.dismissAll("b")
        link.open("https://b.example/")
        assertEquals(1, opened)
        assertNull(questions.first("b"))
    }

    @Test
    fun `files that wait for an answer all get the same one, once`() {
        val questions = Questions()
        val answers = mutableListOf<Pair<Int, Boolean?>>()

        fun ask(files: Int) =
            FilesQuestion("a", "a.example", questions) { all, isAllowed -> answers += all.size to isAllowed }.also { question ->
                repeat(files) { question.add(WebResponse.Builder("https://a.example/$it").build()) }
                questions.add(question)
            }
        ask(2).run {
            allow()
            dismiss()
        }
        ask(1).dismiss()
        // The next file starts like a page. Only when a page really comes, nobody waits any more, but nobody has refused either.
        val last = ask(1000)
        questions.dismissBeforeLoad("a")
        assertSame(last, questions.first("a"))
        questions.dismissAll("a")
        assertEquals(listOf(2 to true, 1 to false, 50 to null), answers)
        assertNull(questions.first("a"))
    }

    @Test
    fun `what a page asks ends when something else starts to come`() {
        val questions = Questions()
        questions.add(AppQuestion("a", "a.example", "tel:112", questions) {})
        val other = AppQuestion("b", "b.example", "tel:112", questions) {}
        questions.add(other)
        questions.dismissBeforeLoad("a")
        assertNull(questions.first("a"))
        assertSame(other, questions.first("b"))
    }

    @Test
    fun `a tab id makes a safe file name`() {
        assertEquals(64, hashed("{../../x}").length)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hashed("abc"))
    }
}
