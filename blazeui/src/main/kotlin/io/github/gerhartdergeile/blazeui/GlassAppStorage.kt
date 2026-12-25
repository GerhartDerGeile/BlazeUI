package io.github.gerhartdergeile.blazeui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

internal const val APP_STORAGE_PREFS_NAME = "appstorage"

/**
 * SwiftUI `@AppStorage`: a stored value with a default, as a property delegate — reads fall
 * back to [defaultValue] while nothing is stored, writes persist (and update every reader of
 * the key, in this process through the snapshot state).
 *
 * ```
 * var waehrung by rememberBlazeAppStorage("currency", "EUR")            // in a composable
 * var dunkel by BlazeAppStorage(prefs, "dark", false)                 // in a holder class
 * ```
 *
 * Supported types: [Boolean], [Int], [Long], [Float], [Double] and [String] — as in SwiftUI, where enums are stored by
 * an app as their raw string and read back. The default defines the key's scalar type; unsupported defaults and
 * assignments of a different type are rejected, even when [T] is a wider type.
 */
@Stable
class BlazeAppStorage<T>(
    private val prefs: SharedPreferences,
    private val key: String,
    private val defaultValue: T,
) : ReadWriteProperty<Any?, T>, MutableState<T> {

    private val storageClass = requireNotNull(scalarClass(defaultValue)) {
        "BlazeAppStorage supports Boolean, Int, Long, Float, Double and String (key \"$key\")"
    }
    private val observationLock = Any()
    private var listening = true
    private var stored by mutableStateOf(defaultValue)

    private fun refresh(afterWrite: Boolean = false) {
        synchronized(observationLock) {
            if (listening || afterWrite) stored = read()
        }
    }

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
        if (changed == null || changed == key) refresh()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        try {
            refresh()
        } catch (e: RuntimeException) {
            close()
            throw e
        }
    }

    /** Stops listening to the store. [rememberBlazeAppStorage] calls this when it leaves composition. */
    fun close() {
        synchronized(observationLock) { listening = false }
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    override var value: T
        get() = stored
        set(newValue) {
            require(scalarClass(newValue) == storageClass) {
                "BlazeAppStorage values must match the default's scalar type (key \"$key\")"
            }
            write(newValue)
            refresh(afterWrite = true)
        }

    override fun component1(): T = value

    override fun component2(): (T) -> Unit = { value = it }

    override fun getValue(thisRef: Any?, property: KProperty<*>): T = stored

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        this.value = value
    }

    private fun scalarClass(value: Any?): Class<*>? {
        if (value == null) return null
        return when (value) {
            is Boolean, is Int, is Long, is Float, is Double, is String -> value.javaClass
            else -> null
        }
    }

    private fun read(): T = when (val d = defaultValue) {
        is Boolean -> prefs.getBoolean(key, d)
        is Int -> prefs.getInt(key, d)
        is Long -> prefs.getLong(key, d)
        is Float -> prefs.getFloat(key, d)
        is Double -> prefs.getString(key, null)?.toDoubleOrNull() ?: d
        is String -> prefs.getString(key, d) ?: d
        else -> d
    } as T

    private fun write(newValue: T) {
        val editor = prefs.edit()
        when (val v = newValue) {
            is Boolean -> editor.putBoolean(key, v)
            is Int -> editor.putInt(key, v)
            is Long -> editor.putLong(key, v)
            is Float -> editor.putFloat(key, v)
            is Double -> editor.putString(key, v.toString())
            is String -> editor.putString(key, v)
        }
        editor.apply()
    }
}

/**
 * SwiftUI `@AppStorage` in a composable: the stored value for [key] (or [defaultValue] while
 * nothing is stored), persisted in the app's preferences and kept in sync within the process.
 * Survives process death — the point of the wrapper. State changes outside this composition
 * (another [BlazeAppStorage] on the same key) flow in through the preference listener.
 *
 * ```
 * var waehrung by rememberBlazeAppStorage("currency", "EUR")
 * var erinnerungen by rememberBlazeAppStorage("reminders", true)
 * ```
 */
@Composable
fun <T> rememberBlazeAppStorage(key: String, defaultValue: T): MutableState<T> {
    val context = LocalContext.current
    val storage = remember(context, key) {
        BlazeAppStorage(context.getSharedPreferences(APP_STORAGE_PREFS_NAME, Context.MODE_PRIVATE), key, defaultValue)
    }
    DisposableEffect(storage) { onDispose { storage.close() } }
    return storage
}
