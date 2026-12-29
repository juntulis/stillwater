package dev.zenmobile.browser.pages

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.util.Base64

class IconMessageTest {
    private val address = "https://a.example/icon.svg"

    private fun png(
        width: Int = 96,
        height: Int = 96,
        size: Int = 100,
    ): ByteArray =
        ByteBuffer
            .allocate(size)
            .putLong(-0x76afb1b8f2f5e5f6L)
            .putInt(13)
            .put("IHDR".toByteArray())
            .putInt(width)
            .putInt(height)
            .array()

    private fun parse(
        png: Any?,
        url: Any = address,
    ) = IconMessage.parse(JSONObject().put("url", url).put("png", png))

    private fun text(png: ByteArray) = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)

    @Test
    fun `an address alone asks whether the icon is known`() {
        val message = IconMessage.parse(JSONObject().put("url", address))!!
        assertEquals(address, message.key)
        assertNull(message.png)
    }

    @Test
    fun `a small picture is taken`() {
        assertArrayEquals(png(), parse(text(png()))!!.png)
        assertArrayEquals(png(16, 1), parse(text(png(16, 1)))!!.png)
        assertArrayEquals(png(size = 64 * 1024), parse(text(png(size = 64 * 1024)))!!.png)
    }

    @Test
    fun `anything but a small PNG is refused`() {
        listOf(
            text(png(97, 96)),
            text(png(96, 0)),
            text(png(-1, 96)),
            text(png(size = 65 * 1024)),
            text(png().also { it[0] = 0 }),
            text(png().also { it[12] = 0 }),
            text(png().copyOf(20)),
            "data:image/png;base64,***",
            "data:image/svg+xml;base64,AAAA",
            "",
            5,
        ).forEach { assertNull("$it".take(60), parse(it)) }
    }

    @Test
    fun `only addresses an icon can have are taken`() {
        listOf("file:///x.png", "javascript:x", "moz-extension://x/y.png", "x.png", "", "https://a.example/" + "x".repeat(256 * 1024), 5).forEach {
            assertNull("$it".take(60), parse(text(png()), it))
        }
        assertNull(IconMessage.parse(JSONObject()))
    }

    @Test
    fun `endless addresses get short stable names`() {
        val data = "data:image/png;base64," + "A".repeat(10_000)
        assertEquals(IconMessage.key(data), IconMessage.key(data))
        assertNotEquals(IconMessage.key(data), IconMessage.key(data + "A"))
        assertTrue(IconMessage.key(data).length < 100)
        assertTrue(IconMessage.key("https://a.example/" + "x".repeat(3000)).length < 100)
        // A name already made stays as it is, so that it can be looked up.
        assertEquals(IconMessage.key(data), IconMessage.key(IconMessage.key(data)))
    }
}
