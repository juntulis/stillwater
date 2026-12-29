package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Passwords, bookmarks and history, as Firefox writes them. */
class SavedTest {
    private val server =
        FakeSyncServer(pageSize = 3).apply {
            engineVersion = 3
            put(ZenRecords.space("s1", "Work"))
            restart("passwords", "first")
        }
    private val watch = ZenWatch { ZenConnection.open(server.credentials, server) }

    private fun login(
        id: String,
        site: Any? = "https://$id.example",
        form: Any? = "https://$id.example",
        realm: Any? = null,
        password: Any? = "secret-$id",
    ): JSONObject =
        JSONObject().put("id", id).put("hostname", site ?: JSONObject.NULL).put("formSubmitURL", form ?: JSONObject.NULL).put("httpRealm", realm ?: JSONObject.NULL)
            .put("username", "me").put("password", password ?: JSONObject.NULL).put("usernameField", "u").put("passwordField", "p").put("timePasswordChanged", 1)

    private fun <T : Any> ask(
        kind: SavedKind<T>,
        known: Saved<T>? = null,
    ): SavedAnswer<T> {
        watch.look()
        return watch.saved(kind, known)
    }

    private fun <T : Any> news(
        kind: SavedKind<T>,
        known: Saved<T>? = null,
    ): Saved<T> = (ask(kind, known) as SavedAnswer.News).saved

    private fun requestsOf(work: () -> Unit): List<String> {
        val before = server.requests.size
        work()
        return server.requests.drop(before).map { it.url.path.removePrefix("/1.5/1") }
    }

    @Test
    fun `logins are read once, and then only what changed`() {
        ('a'..'g').forEach { server.save("passwords", login("$it")) }
        val all = news(SavedKind.LOGINS)
        assertEquals(('a'..'g').map { "$it" }.toSet(), all.items.keys)
        assertEquals(listOf("https://a.example", "https://a.example", null, "me", "secret-a"), all.items.getValue("a").run { listOf(origin, formActionOrigin, httpRealm, username, password) })
        assertEquals(listOf("/info/collections"), requestsOf { assertEquals(SavedAnswer.Same, ask(SavedKind.LOGINS, all)) })

        server.save("passwords", login("a", password = "new"))
        server.save("passwords", ZenWire.tombstone("b"))
        server.save("passwords", login("c", realm = "and a form"))
        server.save("passwords", login("h"))
        val later = news(SavedKind.LOGINS, all)
        assertTrue("newer=" in server.requests.last { it.url.path.endsWith("/passwords") }.url.query)
        assertEquals(setOf("a", "d", "e", "f", "g", "h"), later.items.keys)
        assertEquals("new", later.items.getValue("a").password)
        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun `can be asked only after a look that went well`() {
        assertFalse(watch.ready)
        watch.look()
        assertTrue(watch.ready)
        watch.forget()
        assertFalse(watch.ready)
    }

    @Test
    fun `a collection started over is read as a new one`() {
        listOf("a", "b").forEach { server.save("passwords", login(it)) }
        val all = news(SavedKind.LOGINS)
        server.restart("passwords", "second")
        server.save("passwords", login("c"))
        val again = news(SavedKind.LOGINS, all)
        assertEquals(setOf("c"), again.items.keys)
        // Even if nobody says so.
        val stale = Saved(again.items + all.items, emptySet(), 4_000_000_000.0, "second")
        assertEquals(setOf("c"), news(SavedKind.LOGINS, stale).items.keys)
    }

    @Test
    fun `what nobody syncs, or what is in a newer format, isn't asked for again and again`() {
        assertEquals(SavedAnswer.Off, ask(SavedKind.HISTORY))
        assertEquals(listOf("/info/collections"), requestsOf { assertEquals(SavedAnswer.Off, ask(SavedKind.HISTORY)) })
        server.save("passwords", login("a"))
        val all = news(SavedKind.LOGINS)
        server.restart("passwords", "second", version = 2)
        server.save("passwords", login("b"))
        assertEquals(SavedAnswer.Newer, ask(SavedKind.LOGINS, all))
        server.restart("passwords", null)
        assertEquals(SavedAnswer.Off, ask(SavedKind.LOGINS, all))
        server.restart("passwords", "third")
        server.save("passwords", login("c"))
        assertEquals(setOf("c"), news(SavedKind.LOGINS, all).items.keys)
    }

    @Test
    fun `an account that syncs passwords, but has none yet`() {
        val none = news(SavedKind.LOGINS)
        assertTrue(none.items.isEmpty())
        assertEquals(SavedAnswer.Same, ask(SavedKind.LOGINS, none))
        server.save("passwords", login("a"))
        assertEquals(setOf("a"), news(SavedKind.LOGINS, none).items.keys)
    }

    @Test
    fun `what can't be read is remembered until it can`() {
        server.save("passwords", login("a"))
        server.save("passwords", login("b"), readable = false)
        val all = news(SavedKind.LOGINS)
        assertEquals(setOf("a") to setOf("b"), all.items.keys to all.unreadable)
        server.save("passwords", login("b"))
        val later = news(SavedKind.LOGINS, all)
        assertEquals(setOf("a", "b") to emptySet<String>(), later.items.keys to later.unreadable)
    }

    @Test
    fun `workspaces aren't read again when only something saved changed`() {
        watch.look()
        server.save("passwords", login("a"))
        assertNull(watch.look())
        assertEquals(setOf("a"), (watch.saved(SavedKind.LOGINS, null) as SavedAnswer.News).saved.items.keys)
        watch.forget()
        assertThrows(IllegalStateException::class.java) { watch.saved(SavedKind.LOGINS, null) }
    }

    @Test
    fun `only logins of sites count, as Firefox would take them`() {
        val good =
            listOf(
                login("port", "https://a.example:8443", "HTTPS://A.example:443/login?x=1"),
                login("any", "http://b.example", ""),
                login("realm", "https://c.example", null, "Router"),
                login("name", "https://žodis.example", ""),
                login("six", "http://[::1]:8080", ""),
                login("script", form = "javascript:"),
            )
        val bad =
            listOf(
                login("both", realm = "x"),
                login("neither", form = null),
                login("empty", password = ""),
                login("number", password = 5),
                login("app", "android://key@app.example/", ""),
                login("own", "chrome://FirefoxAccounts", null, "Firefox Accounts credentials"),
                login("nowhere", null, ""),
                login("user", "https://bank.example@evil.example", ""),
                login("userport", "https://bank.example:443@evil.example", ""),
                login("code", form = "javascript:send()"),
            )
        (good + bad).forEach { server.save("passwords", it) }
        val items = news(SavedKind.LOGINS).items
        assertEquals(good.map { it.getString("id") }.toSet(), items.keys)
        assertEquals("https://a.example:8443" to "https://a.example", items.getValue("port").run { origin to formActionOrigin })
        assertEquals("", items.getValue("any").formActionOrigin)
        assertEquals("Router" to null, items.getValue("realm").run { httpRealm to formActionOrigin })
        assertEquals("javascript:", items.getValue("script").formActionOrigin)

        fun at(domain: String) = items.values.at(domain).map { it.id }
        assertEquals(listOf("name") to listOf("name"), at("xn--odis-kbb.example") to at("žodis.example"))
        assertEquals(listOf("six") to listOf("six"), at("[::1]") to at("::1"))
    }

    @Test
    fun `a login is only for its site and what is under it`() {
        server.save("passwords", login("a", "https://login.bank.example", ""))
        val login = news(SavedKind.LOGINS).items.getValue("a")

        fun isAt(domain: String) = listOf(login).at(domain).isNotEmpty()
        assertTrue(listOf("bank.example", "login.bank.example", "BANK.example").all(::isAt))
        assertFalse(listOf("ank.example", "other.example", "www.login.bank.example", "", ".").any(::isAt))
        assertFalse("secret" in login.toString())
    }

    private fun page(
        id: String,
        url: String,
        vararg fields: Pair<String, Any>,
    ) = JSONObject().put("id", id).put("title", "Title $id").put("bmkUri", url).put("histUri", url).apply { fields.forEach { (name, value) -> put(name, value) } }

    private fun visits(vararg times: Long) = "visits" to JSONArray(times.map { JSONObject().put("date", it * 1000).put("type", 1) })

    @Test
    fun `bookmarks and history are pages to go to`() {
        server.restart("bookmarks", "b", version = 2)
        server.restart("history", "h")
        server.save("bookmarks", page("b1", "https://one.example/", "type" to "bookmark", "tags" to JSONArray(listOf("x"))))
        server.save("bookmarks", page("f1", "https://no.example/", "type" to "folder"))
        server.save("bookmarks", page("b2", "javascript:alert(1)", "type" to "bookmark"))
        assertEquals(listOf(SavedPage("b1", "https://one.example/", "Title b1")), news(SavedKind.BOOKMARKS).items.values.toList())
        server.save("history", page("h1", "https://two.example/", visits(5_000, 9_000, 7_000)))
        server.save("history", page("h2", "about:config", visits(5_000)))
        server.save("history", page("h3", "https://three.example/", visits()))
        assertEquals(listOf(SavedPage("h1", "https://two.example/", "Title h1", listOf(9_000, 7_000, 5_000))), news(SavedKind.HISTORY).items.values.toList())
    }

    @Test
    fun `of a long history only the newest is read`() {
        val server = FakeSyncServer(pageSize = 2500).apply { restart("history", "h") }
        repeat(6_000) { server.save("history", page("h$it", "https://h.example/$it", visits(it + 1L))) }
        server.engineVersion = 3
        val watch = ZenWatch { ZenConnection.open(server.credentials, server) }
        watch.look()
        val all = (watch.saved(SavedKind.HISTORY, null) as SavedAnswer.News).saved
        assertEquals(2, server.requests.count { it.url.path.endsWith("/history") })
        assertEquals((1_000..5_999).map { "h$it" }.toSet(), all.items.keys)
        server.save("history", page("new", "https://h.example/new", visits(10_000)))
        watch.look()
        val later = (watch.saved(SavedKind.HISTORY, all) as SavedAnswer.News).saved
        assertEquals(all.items.keys - "h1000" + "new", later.items.keys)
    }

    @Test
    fun `history kept with only the last visits is read anew, and the rest stays`() {
        server.restart("history", "h")
        server.save("history", page("h1", "https://two.example/", visits(9_000, 5_000)))
        val old = news(SavedKind.HISTORY).toJson(SavedKind.HISTORY).put("format", 1)
        assertNull(Saved.of(old, SavedKind.HISTORY))
        server.save("passwords", login("a"))
        assertEquals(setOf("a"), Saved.of(news(SavedKind.LOGINS).toJson(SavedKind.LOGINS).put("format", 1), SavedKind.LOGINS)!!.items.keys)
    }

    @Test
    fun `what was read can be kept on the phone`() {
        listOf(login("a"), login("any", form = ""), login("realm", form = null, realm = "Router")).forEach { server.save("passwords", it) }
        server.save("passwords", login("x"), readable = false)
        val all = news(SavedKind.LOGINS)
        val kept = Saved.of(JSONObject(all.toJson(SavedKind.LOGINS).toString()), SavedKind.LOGINS)!!

        fun told(saved: Saved<SavedLogin>) = saved.items.mapValues { (_, it) -> listOf(it.id, it.origin, it.formActionOrigin, it.httpRealm, it.username, it.password) }
        assertEquals(told(all), told(kept))
        assertEquals(all.unreadable, kept.unreadable)
        assertEquals(SavedAnswer.Same, ask(SavedKind.LOGINS, kept))
        server.save("passwords", login("b"))
        assertEquals(setOf("a", "any", "realm", "b"), news(SavedKind.LOGINS, kept).items.keys)
        assertNull(Saved.of(JSONObject(), SavedKind.LOGINS))

        server.restart("history", "h")
        server.save("history", page("h1", "https://two.example/", visits(9_000, 5_000)))
        val history = news(SavedKind.HISTORY)
        assertEquals(history.items, Saved.of(JSONObject(history.toJson(SavedKind.HISTORY).toString()), SavedKind.HISTORY)!!.items)
        server.restart("bookmarks", "b", version = 2)
        server.save("bookmarks", page("b1", "https://one.example/", "type" to "bookmark"))
        val bookmarks = news(SavedKind.BOOKMARKS)
        assertEquals(bookmarks.items, Saved.of(JSONObject(bookmarks.toJson(SavedKind.BOOKMARKS).toString()), SavedKind.BOOKMARKS)!!.items)
    }
}
