package dev.zenmobile.browser.settings

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Settings that belong together. Each is kept on disk and is observable by Compose. Main thread only. */
abstract class SettingsGroup(private val store: SharedPreferences) {
    /** Called after something here was changed. */
    var onChange: () -> Unit = {}

    protected fun flag(
        key: String,
        default: Boolean,
    ): Setting<Boolean> = Setting(store.getBoolean(key, default)) { putBoolean(key, it) }

    protected fun number(
        key: String,
        default: Float,
    ): Setting<Float> = Setting(store.getFloat(key, default)) { putFloat(key, it) }

    protected fun text(
        key: String,
        default: String,
    ): Setting<String> = Setting(store.getString(key, null) ?: default) { putString(key, it) }

    /** One of an enum's values, kept by its name. One that this version doesn't have counts as the default. */
    protected fun <T : Enum<T>> choice(
        key: String,
        default: T,
    ): Setting<T> {
        val saved = store.getString(key, null)
        return Setting(default.declaringJavaClass.enumConstants?.firstOrNull { it.name == saved } ?: default) { putString(key, it.name) }
    }

    protected inner class Setting<T>(
        start: T,
        private val save: SharedPreferences.Editor.(T) -> Unit,
    ) : ReadWriteProperty<Any?, T> {
        private var current by mutableStateOf(start)

        override fun getValue(
            thisRef: Any?,
            property: KProperty<*>,
        ): T = current

        override fun setValue(
            thisRef: Any?,
            property: KProperty<*>,
            value: T,
        ) {
            if (value == current) return
            current = value
            store.edit { save(value) }
            onChange()
        }
    }
}
