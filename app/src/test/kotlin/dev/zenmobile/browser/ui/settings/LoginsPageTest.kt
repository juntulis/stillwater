package dev.zenmobile.browser.ui.settings

import dev.zenmobile.sync.SavedLogin
import org.junit.Assert.assertEquals
import org.junit.Test

class LoginsPageTest {
    private fun login(
        origin: String,
        name: String,
    ) = SavedLogin(id = "$origin $name", origin = origin, formActionOrigin = "", httpRealm = null, username = name, password = "tikslas")

    private val all =
        listOf(
            login("https://www.zebra.example", "ona"),
            login("https://beta.example", "petras"),
            login("http://alfa.example", "ona"),
            login("https://beta.example", "rimas"),
        )

    private fun found(typed: String) = all.matching(typed).map { it.id }

    @Test
    fun `are in order of their sites and names`() {
        assertEquals(
            listOf("http://alfa.example ona", "https://beta.example petras", "https://beta.example rimas", "https://www.zebra.example ona"),
            found(""),
        )
    }

    @Test
    fun `are found by site and name, but not by password`() {
        assertEquals(listOf("https://beta.example petras"), found("PETR beta"))
        assertEquals(listOf("http://alfa.example ona", "https://www.zebra.example ona"), found("ona"))
        assertEquals(emptyList<String>(), found("tikslas"))
    }
}
