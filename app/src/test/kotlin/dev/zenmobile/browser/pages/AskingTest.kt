package dev.zenmobile.browser.pages

import dev.zenmobile.browser.pages.PermissionQuestion.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

class AskingTest {
    private var now = 0L
    private val questions = Questions()
    private val asking = Asking("a", questions) { now }
    private val answers = mutableListOf<Answer>()
    private val question: PermissionQuestion? get() = questions.first("a") as PermissionQuestion?

    private fun ask(
        want: Want,
        asker: String = HERE,
        page: String = HERE,
        cameras: List<String> = emptyList(),
    ) = asking.ask(want, page, asker, cameras) { answer, _ -> answers += answer }

    private fun answered(): List<Answer> = answers.toList().also { answers.clear() }

    @Test
    fun `whoever was refused can't go on asking, however it puts it`() {
        ask(Want.CAMERA_AND_MICROPHONE)
        question!!.refuse()
        assertEquals(listOf(Answer.NO), answered())
        ask(Want.CAMERA)
        ask(Want.MICROPHONE, "https://a.example/another?page")
        ask(Want.CAMERA_AND_MICROPHONE, "https://A.example:443/")
        // Nor by another name that belongs to it.
        ask(Want.CAMERA, "https://a.example:8443/")
        ask(Want.CAMERA, "https://1.a.example/", "https://www.a.example/")
        assertEquals(List(5) { Answer.LATER }, answered())
        assertNull(question)
        // Another site, or the same one inside another, hasn't been refused.
        ask(Want.CAMERA, page = "https://b.example/")
        assertEquals("a.example", question!!.inside)
        question!!.dismiss()
        ask(Want.CAMERA, OTHER)
        assertEquals("b.example", question!!.inside)
        assertEquals(listOf(Answer.LATER), answered())
    }

    @Test
    fun `half of it is enough to refuse the whole, but not the other half`() {
        ask(Want.CAMERA)
        question!!.dismiss()
        ask(Want.CAMERA_AND_MICROPHONE)
        assertEquals(listOf(Answer.LATER, Answer.LATER), answered())
        ask(Want.MICROPHONE)
        assertEquals(Want.MICROPHONE, question?.want)
    }

    @Test
    fun `a refusal is over in an hour, or when the user loads the page anew`() {
        ask(Want.CAMERA)
        question!!.refuse()
        now += 3_599_999
        ask(Want.CAMERA)
        assertNull(question)
        now += 1
        ask(Want.CAMERA)
        question!!.refuse()
        asking.forget()
        ask(Want.CAMERA)
        assertTrue(question != null)
    }

    @Test
    fun `the camera is asked for every time`() {
        repeat(2) {
            ask(Want.CAMERA)
            question!!.allow()
        }
        assertEquals(listOf(Answer.YES, Answer.YES), answered())
    }

    @Test
    fun `one question is on the screen, and one answer is enough for all who ask the same`() {
        repeat(3) { ask(Want.LOCATION) }
        repeat(9) { ask(Want.CAMERA, cameras = listOf("front", "back")) }
        ask(Want.CAMERA, cameras = listOf("back"))
        question!!.allow()
        assertEquals(List(3) { Answer.YES }, answered())
        question!!.allow(1)
        assertEquals(List(9) { Answer.YES }, answered())
        // There is another camera to choose from: that is another question.
        assertEquals(listOf("back"), question?.cameras)
        ask(Want.CAMERA, cameras = listOf("front"))
        question!!.refuse()
        assertEquals(listOf(Answer.NO, Answer.LATER), answered())
        assertNull(question)
    }

    @Test
    fun `a page that is gone wasn't refused anything`() {
        ask(Want.CAMERA)
        ask(Want.LOCATION)
        questions.dismissAll("a")
        assertEquals(listOf(Answer.GONE, Answer.GONE), answered())
        assertNull(question)
        ask(Want.CAMERA)
        assertEquals(Want.CAMERA, question?.want)
    }

    @Test
    fun `another site in the page is answered for itself, and for an hour`() {
        ask(Want.NETWORK, OTHER)
        assertEquals("b.example", question?.inside)
        assertFalse(question!!.isRemembered)
        question!!.allow()
        ask(Want.NETWORK, OTHER)
        assertEquals(listOf(Answer.YES, Answer.YES), answered())
        ask(Want.NETWORK)
        assertNull(question!!.inside)
        assertTrue(question!!.isRemembered)
        question!!.dismiss()
        ask(Want.NETWORK, OTHER, page = "https://c.example/")
        assertEquals("c.example", question?.site)
    }

    @Test
    fun `what has no address says so`() {
        listOf("about:srcdoc", "moz-nullprincipal:{1}", "moz-nullprincipal:{2}").forEach { ask(Want.CAMERA, it) }
        assertEquals("", question?.inside)
        question!!.refuse()
        // Each frame like that has another name, but it is no other asker.
        ask(Want.CAMERA, "moz-nullprincipal:{3}")
        assertEquals(listOf(Answer.NO, Answer.NO, Answer.NO, Answer.LATER), answered())
    }

    @Test
    fun `what Gecko remembers is about the site the user is at`() {
        val own = Asked(Want.NETWORK, "https://a.example", "https://a.example")
        val inside = own.copy(asker = "https://b.example")
        assertEquals(listOf(Answer.YES, Answer.NO, null, null), listOf(ALLOW, DENY, PROMPT, 0).map(own::settled))
        assertEquals(listOf(Answer.YES, Answer.NO, Answer.LATER), listOf(ALLOW, DENY, PROMPT).map { own.settled(it, mayAsk = false) })
        assertEquals(listOf<Answer?>(null, null, null), listOf(ALLOW, DENY, PROMPT).map(inside::settled))
        // A site lets the ones in it know where the user is only if it chose to.
        assertEquals(listOf(Answer.YES, Answer.NO, null), listOf(ALLOW, DENY, PROMPT).map(inside.copy(want = Want.LOCATION)::settled))
        assertEquals(listOf(ALLOW, DENY, ALLOW, ALLOW), Answer.entries.map { own.remembered(it, before = ALLOW) })
        assertEquals(listOf(DENY, DENY, DENY, DENY), Answer.entries.map { inside.remembered(it, before = DENY) })
        assertEquals(listOf(ALLOW, DENY, PROMPT, PROMPT), Answer.entries.map { it.value })
    }

    private companion object {
        const val HERE = "https://a.example/page"
        const val OTHER = "https://b.example"
        const val ALLOW = ContentPermission.VALUE_ALLOW
        const val DENY = ContentPermission.VALUE_DENY
        const val PROMPT = ContentPermission.VALUE_PROMPT
    }
}
