package dev.zenmobile.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MozillaAccountTest {
    private val home = "https://accounts.firefox.com/oauth/success/3c49430b43dfba77"

    @Test
    fun `the answer is recognised and read`() {
        assertEquals("c0de" to "st-a_te", signInAnswer("$home?code=c0de&state=st-a_te")!!.codeAndState())
        assertEquals("a b" to "s=1", signInAnswer("$home?x=1&state=s%3D1&code=a%20b#top")!!.codeAndState())
    }

    @Test
    fun `other addresses aren't the answer`() {
        listOf(
            "http://accounts.firefox.com/oauth/success/3c49430b43dfba77?code=c&state=s",
            "https://accounts.firefox.com.evil.example/oauth/success/3c49430b43dfba77?code=c&state=s",
            "https://accounts.firefox.com@evil.example/oauth/success/3c49430b43dfba77?code=c&state=s",
            "https://user@accounts.firefox.com/oauth/success/3c49430b43dfba77?code=c&state=s",
            "https://accounts.firefox.com:8443/oauth/success/3c49430b43dfba77?code=c&state=s",
            "https://evil.example/?next=$home",
            "https://evil.example/oauth/success/3c49430b43dfba77?code=c&state=s",
            "${home}0?code=c&state=s",
            "$home/x?code=c&state=s",
            "https://accounts.firefox.com/oauth/success/other?code=c&state=s",
            "https://accounts.firefox.com/",
            "about:blank",
            "ne adresas",
            "",
        ).forEach { assertNull(it, signInAnswer(it)) }
    }

    @Test
    fun `an answer without one code and one state is recognised but useless`() {
        listOf("", "?", "?code=c", "?state=s", "?code=&state=s", "?code=a&code=b&state=s", "?error=access_denied&state=s").forEach {
            val answer = signInAnswer(home + it)
            assertNotNull(it, answer)
            assertNull(it, answer!!.codeAndState())
        }
    }
}
