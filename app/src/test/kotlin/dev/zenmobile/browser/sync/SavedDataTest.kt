package dev.zenmobile.browser.sync

import dev.zenmobile.browser.settings.FakePreferences
import dev.zenmobile.browser.sync.SavedData.State
import dev.zenmobile.sync.Saved
import dev.zenmobile.sync.SavedAnswer
import dev.zenmobile.sync.SavedKind
import dev.zenmobile.sync.SavedLogin
import dev.zenmobile.sync.SavedPage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SavedDataTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class Server : SavedSource {
        override var ready = true
        var asked = 0
        var answer: (Saved<SavedLogin>?) -> SavedAnswer<SavedLogin> = { SavedAnswer.Off }

        @Suppress("UNCHECKED_CAST")
        override fun <T : Any> saved(
            kind: SavedKind<T>,
            known: Saved<T>?,
        ): SavedAnswer<T> {
            asked++
            return answer(known as Saved<SavedLogin>?) as SavedAnswer<T>
        }
    }

    private val store = FakePreferences()
    private val server = Server()
    private val secret = SecretFileTest.MemoryKey()
    private val background = ArrayDeque<() -> Unit>()
    private val foreground = ArrayDeque<() -> Unit>()
    private val log = mutableListOf<String>()
    private var now = 1_000L
    private val file by lazy { File(folder.root, "logins") }

    /** As when the app is started. */
    private fun data() =
        SavedData("logins", SavedKind.LOGINS, SecretFile(file, secret), store, server, { background += it::run }, { foreground += it }, { log += it }, { now })

    private fun finish() {
        while (background.isNotEmpty() || foreground.isNotEmpty()) (background.removeFirstOrNull() ?: foreground.removeFirst())()
    }

    private fun news(vararg ids: String) =
        SavedAnswer.News(
            Saved.of(
                JSONObject().put("format", 1).put("unreadable", JSONArray()).put(
                    "items",
                    JSONObject(ids.associateWith { JSONObject().put("hostname", "https://$it.example").put("formSubmitURL", "").put("username", "me").put("password", "secret-$it") }),
                ),
                SavedKind.LOGINS,
            )!!,
        )

    private fun SavedData<SavedLogin>.ids() = saved?.items?.keys

    @Test
    fun `it comes by itself until the user says no, and that is remembered`() {
        val data = data()
        server.answer = { news("a") }
        data.follow(again = false)
        finish()
        assertEquals(setOf("a"), data.ids())

        data.want(false)
        finish()
        val again = data()
        again.follow(again = true)
        finish()
        assertFalse(again.wanted)
        assertNull(again.saved)
        assertFalse(file.exists())
        assertEquals(1, server.asked)
    }

    @Test
    fun `after signing out nothing is left, and the next account starts anew`() {
        val data = data()
        server.answer = { news("a") }
        data.follow(again = false)
        finish()
        assertTrue(file.exists())
        data.reset()
        assertNull(data.saved)
        finish()
        assertFalse(file.exists())
        assertNull(secret.key)

        // What the user turned off counts for that account only.
        data.want(false)
        assertFalse(data().wanted)
        data.reset()
        finish()
        assertTrue(data.wanted)
        assertTrue(data().wanted)
    }

    @Test
    fun `what was left by an app stopped while signing out never shows up`() {
        val first = data()
        server.answer = { news("a") }
        first.follow(again = false)
        finish()

        val data = data()
        data.reset()
        finish()
        assertNull(data.saved)
        assertFalse(file.exists())
    }

    @Test
    fun `what the user wants is read, kept encrypted and follows the computer`() {
        val data = data()
        server.answer = { news("a", "b") }
        data.follow(again = false)
        finish()
        assertEquals(State.HERE, data.state)
        assertEquals(setOf("a", "b"), data.ids())
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("secret"))

        val again = data()
        finish()
        assertTrue(again.wanted)
        assertEquals(State.HERE, again.state)
        assertEquals("secret-a", again.saved?.items?.get("a")?.password)
        server.answer = { known -> if (known?.items?.keys == setOf("a", "b")) SavedAnswer.Same else SavedAnswer.Off }
        again.follow(again = false)
        finish()
        assertEquals(State.HERE, again.state)
        server.answer = { news("c") }
        again.follow(again = false)
        finish()
        assertEquals(setOf("c"), again.ids())
    }

    @Test
    fun `what the user doesn't want any more is gone from the phone`() {
        val data = data()
        server.answer = { news("a") }
        data.follow(again = false)
        finish()
        data.want(false)
        assertNull(data.saved)
        finish()
        assertFalse(file.exists())
        assertNull(secret.key)
        data.follow(again = true)
        finish()
        assertEquals(1, server.asked)
    }

    @Test
    fun `a file left by an app stopped too early is deleted`() {
        data().want(false)
        finish()
        listOf(file, File(folder.root, "logins.new")).forEach {
            it.writeText("x")
            data()
            finish()
            assertFalse(it.exists())
        }
    }

    @Test
    fun `who offers it is told when it is gone`() {
        val data = data()
        var gone = 0
        data.onForgotten = { gone++ }
        data.want(false)
        assertEquals(1, gone)
        data.forget()
        assertEquals(2, gone)
    }

    @Test
    fun `a keystore that stays broken doesn't keep the computer's logins away`() {
        val first = data()
        server.answer = { news("a") }
        first.follow(again = false)
        finish()
        secret.broken = true
        val data = data()
        finish()
        data.follow(again = true)
        finish()
        assertEquals(State.FAILED, data.state)
        assertEquals(1, server.asked)
        data.follow(again = true)
        finish()
        assertEquals(State.HERE, data.state)
        assertEquals(setOf("a"), data.ids())
    }

    @Test
    fun `a late answer doesn't bring back what was given up`() {
        val data = data()
        finish()
        data.want(true)
        finish()
        server.answer = {
            // The user turns it off while the server is being asked.
            data.want(false)
            news("a")
        }
        data.follow(again = false)
        finish()
        assertNull(data.saved)
        assertEquals(State.WAITING, data.state)
        assertFalse(file.exists())
    }

    @Test
    fun `another account's things are forgotten, but not that they are wanted`() {
        val data = data()
        server.answer = { news("a") }
        data.follow(again = false)
        finish()
        data.forget()
        finish()
        assertTrue(data.wanted)
        assertFalse(file.exists())
        server.answer = { known ->
            assertNull(known)
            news("b")
        }
        data.follow(again = false)
        finish()
        assertEquals(setOf("b"), data.ids())
    }

    @Test
    fun `after a failure it waits, unless the user asks`() {
        val data = data()
        server.answer = { news("a") }
        data.follow(again = false)
        finish()
        server.answer = { throw IOException("https://secret.example") }
        data.follow(again = false)
        finish()
        assertEquals(State.FAILED, data.state)
        assertEquals(setOf("a"), data.ids())
        assertEquals(listOf("logins: IOException"), log)

        server.answer = { SavedAnswer.Same }
        data.follow(again = false)
        finish()
        assertEquals(2, server.asked)
        data.follow(again = true)
        finish()
        assertEquals(State.HERE, data.state)

        server.answer = { throw IOException() }
        data.follow(again = false)
        finish()
        server.answer = { SavedAnswer.Same }
        now += 5 * 60_000
        data.follow(again = false)
        finish()
        assertEquals(State.HERE, data.state)
    }

    @Test
    fun `the server isn't asked while it can't be`() {
        val data = data()
        server.ready = false
        data.follow(again = true)
        finish()
        assertEquals(0, server.asked)
        assertEquals(State.WAITING, data.state)
    }

    @Test
    fun `who needs it waits until the phone's own copy is read, and not longer`() {
        val first = data()
        server.answer = { news("a") }
        first.follow(again = false)
        finish()

        val data = data()
        val seen = mutableListOf<Set<String>?>()
        data.whenReady { seen += it?.items?.keys }
        assertEquals(emptyList<Set<String>?>(), seen)
        finish()
        assertEquals(listOf<Set<String>?>(setOf("a")), seen)
        data.whenReady { seen += it?.items?.keys }
        assertEquals(2, seen.size)
        // Without a copy too.
        data.want(false)
        data.whenReady { seen += it?.items?.keys }
        assertEquals(null, seen.last())
        assertEquals(3, seen.size)
    }

    @Test
    fun `history kept by an older version comes from the server anew, and nothing looks wrong`() {
        SecretFile(file, secret).write("""{"format":1,"modified":5,"unreadable":[],"items":{"h":{"title":"Old","histUri":"https://old.example/","visits":[{"date":5000000}]}}}""".toByteArray())
        val asked = mutableListOf<Saved<*>?>()
        val source =
            object : SavedSource {
                override val ready = true

                @Suppress("UNCHECKED_CAST")
                override fun <T : Any> saved(
                    kind: SavedKind<T>,
                    known: Saved<T>?,
                ): SavedAnswer<T> {
                    asked += known
                    return SavedAnswer.News(Saved(mapOf("h" to SavedPage("h", "https://old.example/", "Old", listOf(5_000, 4_000))), emptySet(), null, null)) as SavedAnswer<T>
                }
            }
        val data = SavedData("history", SavedKind.HISTORY, SecretFile(file, secret), store, source, { background += it::run }, { foreground += it }, { log += it }, { now })
        finish()
        data.follow(again = false)
        val seen = mutableSetOf(data.state)
        while (background.isNotEmpty() || foreground.isNotEmpty()) {
            (foreground.removeFirstOrNull() ?: background.removeFirst())()
            seen += data.state
        }
        assertEquals(listOf<Saved<*>?>(null), asked)
        assertEquals(setOf(State.WAITING, State.HERE), seen - State.READING)
        assertEquals(listOf(5_000L, 4_000L), data.saved?.items?.get("h")?.visits)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `a copy that can't be read is read from the server again`() {
        val first = data()
        server.answer = { news("a") }
        first.follow(again = false)
        finish()
        secret.key = null
        val data = data()
        finish()
        assertNull(data.saved)
        data.follow(again = false)
        finish()
        assertEquals(setOf("a"), data.ids())
    }
}
