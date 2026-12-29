package dev.zenmobile.browser.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LegalTextTest {
    private fun read(name: String) = legalBlocks(File("../legal/$name").readText())

    @Test
    fun `lines are joined, headings and entries stand alone`() {
        val blocks = legalBlocks("# Title\n\nFirst line\n   second line\n\n## Part\n\nBefore:\n- one\n- two\n  goes on\n")
        assertEquals(
            listOf(LegalBlock("First line second line"), LegalBlock("Part", heading = true), LegalBlock("Before:"), LegalBlock("• one"), LegalBlock("• two goes on")),
            blocks,
        )
    }

    @Test
    fun `the notices that have to come with the app are there`() {
        val licenses = read("licenses.md").map { it.text }
        assertEquals(2, licenses.count { it.startsWith("Permission is hereby granted, free of charge") })
        listOf("Copyright (c) 2026 Kjell Behrends", "Copyright (c) 2015-present Ionic (http://ionic.io/)").forEach { assertTrue(it, it in licenses) }
        assertTrue(licenses.any { it.startsWith("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION") })
        assertTrue(licenses.any { "not officially associated with Mozilla or its products" in it })
    }

    @Test
    fun `every file has parts`() {
        listOf("licenses.md", "privacy.md", "privacy.lt.md").forEach { name -> assertTrue(name, read(name).count { it.heading } >= 4) }
    }
}
