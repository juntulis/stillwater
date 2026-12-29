package dev.zenmobile.browser.ui

import dev.zenmobile.browser.sync.SavedData
import dev.zenmobile.browser.sync.SendingPlan
import dev.zenmobile.browser.sync.SyncProblem
import dev.zenmobile.browser.sync.SyncReport
import dev.zenmobile.sync.ZenSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class SyncTextsTest {
    private val zone = ZoneId.of("Europe/Vilnius")
    private val at = Instant.parse("2026-12-26T18:15:00Z").toEpochMilli()
    private val full = SyncReport(at, ZenSummary(spaces = 3, normalTabs = 25, pinnedTabs = 8, essentials = 4, folders = 1), openTabs = true, version = 3)

    @Test
    fun `counts in Lithuanian`() {
        fun tabs(count: Int) = counted(count, "tab", "tabs", "skirtukas", "skirtukai", "skirtukų")
        assertEquals(
            listOf("0 skirtukų", "1 skirtukas", "2 skirtukai", "9 skirtukai", "10 skirtukų", "11 skirtukų", "19 skirtukų", "20 skirtukų", "21 skirtukas", "25 skirtukai"),
            listOf(0, 1, 2, 9, 10, 11, 19, 20, 21, 25).map(::tabs),
        )
        assertEquals(listOf("101 skirtukas", "111 skirtukų", "112 skirtukų", "122 skirtukai"), listOf(101, 111, 112, 122).map(::tabs))
    }

    @Test
    fun `says when and what was seen`() {
        assertEquals("Atnaujinta 20:15 · 3 erdvės, 25 skirtukai, 8 prisegti, 4 Essentials", reportText(full, at + 60_000, zone))
        assertEquals("Atnaujinta 2026-12-26 20:15 · 3 erdvės, 25 skirtukai, 8 prisegti, 4 Essentials", reportText(full, at + 24 * 3_600_000, zone))
    }

    @Test
    fun `says in one line how things are`() {
        fun status(
            report: SyncReport? = full,
            problem: SyncProblem? = null,
            running: Boolean = false,
        ) = statusText(report, problem, running, at, zone)
        assertEquals(reportText(full, at, zone), status())
        assertEquals("Dar neatnaujinta.", status(report = null))
        assertEquals("Atnaujinama…", status(problem = SyncProblem.NETWORK, running = true))
        assertTrue(status(problem = SyncProblem.NETWORK).startsWith("Nepavyko"))
    }

    @Test
    fun `says when the computer sent something`() {
        assertEquals(null, sentText(full, at, zone, sending = false))
        val report = full.copy(sent = at - 600_000)
        assertEquals("Kompiuteris paskutinį kartą pakeitimų atsiuntė 20:05.", sentText(report, at, zone, sending = false))
        assertEquals("Paskutinis pakeitimas paskyroje – 20:05.", sentText(report, at, zone, sending = true))
    }

    @Test
    fun `says how things are with what the computer saved`() {
        fun text(
            state: SavedData.State,
            unreadable: Int = 0,
        ) = savedText(state, "3 žymės", unreadable, "Bookmarks")
        assertEquals("Telefone: 3 žymės.", text(SavedData.State.HERE))
        assertEquals("Telefone: 3 žymės. Neperskaityta: 2.", text(SavedData.State.HERE, 2))
        assertTrue("„Bookmarks“" in text(SavedData.State.OFF))
        assertEquals(SavedData.State.entries.size, SavedData.State.entries.map { text(it) }.toSet().size)
    }

    @Test
    fun `says what sending does to the computer`() {
        assertEquals(1, planText(SendingPlan(emptyList(), emptyList(), emptyList())).size)
        val plan = SendingPlan(closed = listOf("A", "B"), opened = List(21) { "T$it" }, changed = listOf("x".repeat(60)), split = listOf("A | C"), parted = listOf("D | E"))
        assertEquals(
            listOf(
                "Kompiuteryje užsidarys 2 skirtukai: A, B.",
                "Atsiras 21 skirtukas: T0, T1, T2, T3, T4, T5, T6, T7 ir kt.",
                "Pasikeis 1 skirtukas: ${"x".repeat(40)}….",
                "Split View bus rodomi greta: A | C.",
                "Iš Split View išsiskirs, bet liks atidaryti: D | E.",
            ),
            planText(plan),
        )
    }

    @Test
    fun `leaves out what there is none of`() {
        assertEquals("1 erdvė, 11 prisegtų", summaryText(ZenSummary(spaces = 1, normalTabs = 0, pinnedTabs = 11, essentials = 0, folders = 0)))
        assertEquals("0 erdvių", summaryText(ZenSummary(0, 0, 0, 0, 0)))
    }

    @Test
    fun `explains only what is missing`() {
        assertEquals(emptyList<String>(), reportHints(full))
        // The computer doesn't sync its settings, but its tabs are here.
        assertEquals(emptyList<String>(), reportHints(full.copy(openTabs = false, version = null)))
        val pinnedOnly = reportHints(full.copy(openTabs = false, summary = full.summary.copy(normalTabs = 0))).single()
        assertTrue(pinnedOnly, "zen.spaces-sync.normal-tabs" in pinnedOnly && "„Settings“" in pinnedOnly)
        assertEquals(emptyList<String>(), reportHints(full.copy(devices = 2)))
        val alone = reportHints(full.copy(devices = 1)).single()
        assertTrue(alone, "Sync Now" in alone)
        val unread = reportHints(full.copy(summary = full.summary.copy(unreadable = 2))).single()
        assertTrue(unread, "įrašų: 2" in unread)
        val newer = reportHints(full.copy(version = 4)).single()
        assertTrue(newer, "(4)" in newer)
    }

    @Test
    fun `says what to do about every problem`() {
        SyncProblem.entries.forEach { problem ->
            listOf(true, false).forEach { signedIn -> assertTrue(problem.name, problemText(problem, signedIn).length > 20) }
        }
        listOf(SyncProblem.NOTHING_THERE, SyncProblem.KEYS_MISSING).forEach {
            assertTrue(it.name, "services.sync.engine.spaces" in problemText(it, signedIn = true))
        }
        assertTrue("slaptažodį" in problemText(SyncProblem.NO_PASSWORD, signedIn = false))
    }
}
