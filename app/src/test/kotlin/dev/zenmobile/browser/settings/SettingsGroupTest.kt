package dev.zenmobile.browser.settings

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsGroupTest {
    private enum class Color { RED, GREEN }

    private class Group(store: SharedPreferences) : SettingsGroup(store) {
        var on by flag("on", true)
        var size by number("size", 1f)
        var name by text("name", "Zen")
        var color by choice("color", Color.RED)
    }

    private val store = FakePreferences()

    @Test
    fun `what isn't set is as in Zen`() {
        val settings = Settings(store)
        assertTrue(settings.sidebarDocked && settings.sidebarOverPage && settings.newTabButton && settings.newTabButtonOnTop && settings.lastUsedAfterClosing && settings.closeOnBack)
        assertFalse(settings.sidebarOnRight || settings.toolbarOnTop || settings.toolbarHidden || settings.showNewTabs || settings.askBeforeClosing || settings.pinnedStartAtHome)
        assertEquals(EngineSettings.SiteColors.SYSTEM, settings.engine.siteColors)
        assertEquals(Settings.Layout.SINGLE, settings.layout)
        assertEquals(Settings.Compact.OFF, settings.compact)
        assertEquals(emptyMap<String, Any?>(), store.all)
    }

    @Test
    fun `every kind is kept`() {
        Group(store).run {
            on = false
            size = 1.5f
            name = ""
            color = Color.GREEN
        }
        assertEquals(mapOf("on" to false, "size" to 1.5f, "name" to "", "color" to "GREEN"), store.all)
        val again = Group(store)
        assertFalse(again.on)
        assertEquals(1.5f, again.size)
        assertEquals("", again.name)
        assertEquals(Color.GREEN, again.color)
    }

    @Test
    fun `a choice this version doesn't have is the default`() {
        store.edit().putString("color", "BLUE").apply()
        assertEquals(Color.RED, Group(store).color)
    }

    @Test
    fun `compact mode is what is out of sight`() {
        store.edit().putBoolean("sidebarDocked", false).apply()
        val settings = Settings(store)
        assertEquals(Settings.Compact.SIDEBAR, settings.compact)
        settings.layout = Settings.Layout.COLLAPSED
        Settings.Compact.entries.forEach { compact ->
            settings.compact = compact
            assertEquals(compact, settings.compact)
            assertEquals(compact, Settings(store).compact)
        }
        assertFalse(settings.sidebarDocked)
        assertTrue(settings.toolbarHidden)
    }

    @Test
    fun `a toolbar hidden in one layout waits for it while there is none`() {
        val settings = Settings(store)
        settings.layout = Settings.Layout.MULTIPLE
        settings.compact = Settings.Compact.TOOLBAR
        settings.layout = Settings.Layout.SINGLE
        assertEquals(Settings.Compact.OFF, settings.compact)
        settings.compact = Settings.Compact.SIDEBAR
        settings.layout = Settings.Layout.MULTIPLE
        assertEquals(Settings.Compact.BOTH, settings.compact)
    }

    @Test
    fun `tells only about real changes`() {
        val group = Group(store)
        var told = 0
        group.onChange = { told++ }
        group.on = true
        group.color = Color.RED
        assertEquals(0, told)
        assertEquals(0, store.saves)
        group.on = false
        group.color = Color.GREEN
        assertEquals(2, told)
        assertEquals(2, store.saves)
    }
}

/** Keeps everything in memory. */
class FakePreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()
    var saves = 0
        private set

    override fun getAll(): Map<String, *> = values.toMap()

    override fun getString(
        key: String,
        default: String?,
    ): String? = values.getOrDefault(key, default) as String?

    override fun getStringSet(
        key: String,
        default: Set<String>?,
    ): Set<String>? = error("Not used")

    override fun getInt(
        key: String,
        default: Int,
    ): Int = values.getOrDefault(key, default) as Int

    override fun getLong(
        key: String,
        default: Long,
    ): Long = values.getOrDefault(key, default) as Long

    override fun getFloat(
        key: String,
        default: Float,
    ): Float = values.getOrDefault(key, default) as Float

    override fun getBoolean(
        key: String,
        default: Boolean,
    ): Boolean = values.getOrDefault(key, default) as Boolean

    override fun contains(key: String): Boolean = key in values

    override fun edit(): SharedPreferences.Editor = Changes()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = error("Not used")

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = error("Not used")

    private inner class Changes : SharedPreferences.Editor {
        private val changes = mutableListOf<() -> Unit>()

        private fun put(
            key: String,
            value: Any?,
        ) = apply { changes += { values[key] = value } }

        override fun putString(
            key: String,
            value: String?,
        ) = put(key, value)

        override fun putStringSet(
            key: String,
            value: Set<String>?,
        ) = put(key, value)

        override fun putInt(
            key: String,
            value: Int,
        ) = put(key, value)

        override fun putLong(
            key: String,
            value: Long,
        ) = put(key, value)

        override fun putFloat(
            key: String,
            value: Float,
        ) = put(key, value)

        override fun putBoolean(
            key: String,
            value: Boolean,
        ) = put(key, value)

        override fun remove(key: String) = apply { changes += { values.remove(key) } }

        override fun clear() = apply { changes.add(0) { values.clear() } }

        override fun commit(): Boolean {
            changes.forEach { it() }
            saves++
            return true
        }

        override fun apply() {
            commit()
        }
    }
}
