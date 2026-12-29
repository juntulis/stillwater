package dev.zenmobile.browser.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNamesTest {
    private val known =
        mapOf(
            "pdf" to "application/pdf",
            "jpg" to "image/jpeg",
            "webp" to "image/webp",
            "txt" to "text/plain",
            "md" to "text/markdown",
            "html" to "text/html",
            "zip" to "application/zip",
            "gz" to "application/gzip",
            "apk" to "application/vnd.android.package-archive",
        )
    private val types = FileTypes({ type -> known.entries.firstOrNull { it.value == type }?.key }, known::get)

    private fun name(
        disposition: String? = null,
        url: String = "https://a.example/",
        type: String? = null,
    ) = FileNames.of(disposition, url, type, types)

    @Test
    fun `the header names the file`() {
        assertEquals("a.pdf", FileNames.told("attachment; filename=a.pdf"))
        assertEquals("a b.pdf", FileNames.told("attachment; filename=\"a b.pdf\"; size=5"))
        assertEquals("a;b=c.pdf", FileNames.told("inline;FileName = \"a;b=c.pdf\""))
        assertEquals("a \"b\" \\c.pdf", FileNames.told("attachment; filename=\"a \\\"b\\\" \\\\c.pdf\""))
        assertEquals("a.pdf", FileNames.told("filename=a.pdf"))
        assertNull(FileNames.told("attachment"))
        assertNull(FileNames.told(""))
    }

    @Test
    fun `quotes that weren't escaped stay in the name`() {
        assertEquals("a \"b\" c.pdf", FileNames.told("attachment; filename=\"a \"b\" c.pdf\""))
        assertEquals("a.pdf", FileNames.told("attachment; filename=\"a.pdf"))
    }

    @Test
    fun `the encoded name goes first when it can be read`() {
        assertEquals("žodis €.pdf", FileNames.told("attachment; filename=\"zodis.pdf\"; filename*=UTF-8'lt'%C5%BEodis%20%E2%82%AC.pdf"))
        assertEquals("£.txt", FileNames.told("attachment; filename*=iso-8859-1'en'%A3.txt"))
        assertEquals("a.pdf", FileNames.told("attachment; filename*=UTF-8''%FF%FE.pdf; filename=a.pdf"))
        assertEquals("a.pdf", FileNames.told("attachment; filename*=klingon''b.pdf; filename=a.pdf"))
        assertEquals("a.pdf", FileNames.told("attachment; filename*=b.pdf; filename=a.pdf"))
        assertEquals("100%.pdf", FileNames.told("attachment; filename*=UTF-8''100%.pdf"))
    }

    @Test
    fun `without the header the address names it`() {
        assertEquals("ąžuolas 1.pdf", name(url = "https://a.example/x/%C4%85%C5%BEuolas%201.pdf?b=c/d.zip#e/f"))
        assertEquals("dir", name(url = "https://a.example/dir/"))
        assertEquals("%FF.pdf", name(url = "https://a.example/%FF.pdf"))
        assertEquals("failas", name(url = "https://a.example"))
        assertEquals("failas.pdf", name(url = "blob:https://a.example/0a1b-2c3d", type = "application/pdf"))
        assertEquals("failas.pdf", name(url = "data:application/pdf;base64,AAAA/BBBB", type = "application/pdf"))
    }

    @Test
    fun `a name can't lead to another folder or be hidden`() {
        assertEquals("evil.txt", name("attachment; filename=\"../../data/evil.txt\""))
        assertEquals("evil.txt", name("attachment; filename=\"C:\\Users\\evil.txt\""))
        assertEquals("evil.txt", name(url = "https://a.example/..%2F..%2Fevil.txt"))
        assertEquals("nomedia", name("attachment; filename=\".nomedia\""))
        assertEquals("failas", name("attachment; filename=\"..\""))
        assertEquals("failas", name("attachment; filename=\"/\""))
        assertEquals("a.txt", name("attachment; filename=\"a.txt. . \""))
    }

    @Test
    fun `signs that lie about the name are left out`() {
        assertEquals("saskaitafdp.apk", name("attachment; filename=\"saskaita\u202Efdp.apk\""))
        assertEquals("ab.apk", name("attachment; filename=\"a\u0000\u200B\u2066b.apk\""))
        assertEquals("a.pdf .apk", name("attachment; filename=\"a.pdf \u00A0 \u2003 \t .apk\""))
        assertEquals("a_b_c_.txt", name("attachment; filename=\"a:b*c?.txt\""))
        assertEquals("x\uD83D\uDE00.txt", name("attachment; filename=\"x\uD83D\uDE00\uD83D.txt\""))
    }

    @Test
    fun `the ending goes with the type`() {
        assertEquals("a.pdf", name("attachment; filename=a", type = "Application/PDF; charset=utf-8"))
        assertEquals("get.pdf", name(url = "https://a.example/get.php?id=1", type = "application/pdf"))
        assertEquals("photo.webp", name(url = "https://a.example/photo.jpg", type = "image/webp"))
        assertEquals("report.v2.pdf", name(url = "https://a.example/report.v2", type = "application/pdf"))
        assertEquals("a.txt", name("attachment; filename=a", type = "text/plain"))
    }

    @Test
    fun `an ending that says enough stays`() {
        assertEquals("a.PDF", name("attachment; filename=a.PDF", type = "application/pdf"))
        assertEquals("read.md", name(url = "https://a.example/read.md", type = "text/plain"))
        assertEquals("a.xyz", name(url = "https://a.example/a.xyz", type = "application/octet-stream"))
        assertEquals("a.xyz", name(url = "https://a.example/a.xyz", type = "application/x-xyz"))
        assertEquals("a", name(url = "https://a.example/a", type = "application/octet-stream"))
        assertEquals("a.zip", name(url = "https://a.example/a.zip", type = "nonsense"))
        // A program doesn't become a picture because the site says so.
        assertEquals("a.apk", name(url = "https://a.example/a.apk", type = "image/jpeg"))
        assertEquals("application/vnd.android.package-archive", FileNames.type("a.APK", types))
        assertEquals(FileNames.UNKNOWN_TYPE, FileNames.type("a.xyz", types))
        assertEquals(FileNames.UNKNOWN_TYPE, FileNames.type("a", types))
    }

    @Test
    fun `a page isn't the file that was asked for`() {
        fun isPage(name: String) = FileNames.isPageInstead(name, "text/html; charset=utf-8", types)
        assertTrue(isPage("report.pdf"))
        assertFalse(isPage("report.html"))
        assertFalse(isPage("get.php"))
        assertFalse(isPage("dir"))
        assertFalse(FileNames.isPageInstead("report.pdf", "application/pdf", types))
        assertFalse(FileNames.isPageInstead("report.pdf", null, types))
    }

    @Test
    fun `a long name keeps its ending`() {
        val long = name("attachment; filename=\"${"ž".repeat(500)}.pdf\"")
        assertTrue(long.toByteArray().size <= 180)
        assertTrue(long.endsWith("ž.pdf"))
        val faces = name("attachment; filename=\"${"\uD83D\uDE00".repeat(100)}\"", type = "application/pdf")
        assertTrue(faces.toByteArray().size <= 180)
        assertTrue(faces.endsWith("\uD83D\uDE00.pdf"))
    }

    @Test
    fun `a taken name gets a number`() {
        assertEquals("a.pdf", FileNames.free("a.pdf", listOf("b.pdf", "a (1).pdf")))
        assertEquals("a (2).pdf", FileNames.free("a.pdf", listOf("A.PDF", "a (1).pdf")))
        assertEquals("a (1).tar.gz", FileNames.free("a.tar.gz", listOf("a.tar.gz")))
        assertEquals("a (1)", FileNames.free("a", listOf("a")))
    }
}
