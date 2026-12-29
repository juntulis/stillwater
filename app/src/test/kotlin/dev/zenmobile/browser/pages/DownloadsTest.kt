package dev.zenmobile.browser.pages

import dev.zenmobile.browser.pages.Download.State
import dev.zenmobile.browser.ui.stateText
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class DownloadsTest {
    private fun download(
        id: String,
        state: State = State.DONE,
        got: Long = 0,
        size: Long? = null,
    ) = Download(id, "$id.pdf", "https://files.example/$id.pdf", "https://a.example", state, got, size)

    private val bytes = ByteArray(200_000) { it.toByte() }

    @Test
    fun `all of the file is copied`() {
        val to = ByteArrayOutputStream()
        val told = mutableListOf<Long>()
        assertEquals(State.DONE, copy(ByteArrayInputStream(bytes), to, 200_000, { false }) { told.add(it) })
        assertArrayEquals(bytes, to.toByteArray())
        assertEquals(0L, told.first())
        assertEquals(200_000L, told.last())
        assertEquals(State.DONE, copy(ByteArrayInputStream(bytes), to, null, { false }) { true })
        assertEquals(State.DONE, copy(ByteArrayInputStream(ByteArray(0)), to, 0, { false }) { true })
    }

    @Test
    fun `less than promised isn't the whole file`() {
        assertEquals(State.CUT, copy(ByteArrayInputStream(bytes), ByteArrayOutputStream(), 200_001, { false }) { true })
    }

    @Test
    fun `copying ends when it is cancelled`() {
        val to = ByteArrayOutputStream()
        assertEquals(State.CANCELLED, copy(ByteArrayInputStream(bytes), to, null, { false }) { it == 0L })
        assertTrue(to.size() < bytes.size)
    }

    @Test
    fun `it is told which side failed`() {
        val broken =
            object : InputStream() {
                override fun read(): Int = throw IOException("Unknown error")
            }
        val full =
            object : OutputStream() {
                override fun write(byte: Int) = throw IOException("No space")
            }
        assertEquals(State.BROKEN, copy(broken, ByteArrayOutputStream(), null, { true }) { true })
        assertEquals(State.FULL, copy(ByteArrayInputStream(bytes), full, null, { true }) { true })
        assertEquals(State.UNWRITTEN, copy(ByteArrayInputStream(bytes), full, null, { false }) { true })
    }

    @Test
    fun `the list comes back as it was saved`() {
        val list =
            listOf(
                download("a", State.GOING, 5, 10).copy(file = "content://media/external/downloads/1", isImage = true),
                Download("b", "ž \"x\".pdf", null, null, State.BROKEN, inContainer = true),
            )
        assertEquals(list, DownloadsJson.decode(DownloadsJson.encode(list)))
        assertEquals(emptyList<Download>(), DownloadsJson.decode(""))
        assertEquals(listOf(list[1]), DownloadsJson.decode(DownloadsJson.encode(list).replace("GOING", "FLYING")))
    }

    @Test
    fun `the oldest ones leave a full list, but not those still coming`() {
        val list = listOf(download("a"), download("b", State.GOING), download("c"), download("d"), download("e", State.GOING))
        assertEquals(listOf("a", "b", "e"), list.newest(3).map { it.id })
        assertEquals(listOf("b", "e"), list.newest(1).map { it.id })
        assertEquals(list, list.newest(5))
    }

    @Test
    fun `progress is known only when all sizes are`() {
        assertNull(emptyList<Download>().progress())
        assertEquals(0.25f, listOf(download("a", got = 5, size = 10), download("b", got = 0, size = 10)).progress())
        assertNull(listOf(download("a", got = 5, size = 10), download("b", got = 1)).progress())
        assertEquals(1f, listOf(download("a", got = 15, size = 10)).progress())
        assertNull(listOf(download("a", size = 0)).progress())
    }

    @Test
    fun `only what can be fetched the same way is tried again`() {
        assertTrue(download("a", State.BROKEN).canRetry)
        assertTrue(download("a", State.CANCELLED).canRetry)
        assertFalse(download("a", State.DONE).canRetry)
        assertFalse(download("a", State.GOING).canRetry)
        assertFalse(download("a", State.BROKEN).copy(inContainer = true).canRetry)
        assertFalse(download("a", State.BROKEN).copy(address = null).canRetry)
    }

    @Test
    fun `one touch lets one file come`() {
        val limit = FileLimit()
        assertEquals(FileLimit.Answer.YES, limit.next("https://a.example"))
        assertEquals(FileLimit.Answer.ASK, limit.next("https://a.example"))
        limit.touched()
        assertEquals(FileLimit.Answer.YES, limit.next("https://a.example"))
        assertEquals(FileLimit.Answer.ASK, limit.next("https://a.example"))
    }

    @Test
    fun `what was refused isn't asked again until a touch`() {
        val limit = FileLimit()
        limit.next(null)
        limit.answered(null, isAllowed = false)
        assertEquals(FileLimit.Answer.NO, limit.next(null))
        limit.touched()
        assertEquals(FileLimit.Answer.YES, limit.next(null))
        assertEquals(FileLimit.Answer.ASK, limit.next(null))
    }

    @Test
    fun `only the site that was allowed gives many files`() {
        val limit = FileLimit()
        limit.next("https://a.example")
        limit.answered("https://a.example", isAllowed = true)
        repeat(3) { assertEquals(FileLimit.Answer.YES, limit.next("https://a.example")) }
        limit.next("https://b.example")
        assertEquals(FileLimit.Answer.ASK, limit.next("https://b.example"))
        limit.answered(null, isAllowed = true)
        assertEquals(FileLimit.Answer.ASK, limit.next(null))
    }

    @Test
    fun `the list tells how it goes`() {
        fun text(
            download: Download,
            isMissing: Boolean = false,
        ) = stateText(download, isMissing) { "$it B" }
        assertEquals("Pradedama…", text(download("a", State.GOING)))
        assertEquals("5 B", text(download("a", State.GOING, 5)))
        assertEquals("5 B iš 10 B", text(download("a", State.GOING, 5, 10)))
        assertEquals("10 B", text(download("a", State.DONE, 10, 10)))
        assertEquals("Failo nebėra", text(download("a", State.DONE, 10, 10), isMissing = true))
        assertEquals("Nutrūko ryšys", text(download("a", State.BROKEN, 5, 10)))
        assertEquals("files.example", download("a").site)
        assertEquals("a.example", download("a").copy(address = null).site)
    }
}
