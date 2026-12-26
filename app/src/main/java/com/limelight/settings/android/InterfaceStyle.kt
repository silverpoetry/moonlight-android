package com.limelight.settings.android

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Local presentation preferences. Switching renderers preserves the Miuix options. */
data class InterfaceStyle(
    val miuix: Boolean = true,
    val floating: Boolean = true,
    val blur: Boolean = true,
)

class InterfaceStyleStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "moonlight.interface", Context.MODE_PRIVATE,
    )

    private fun read() = InterfaceStyle(
        miuix = preferences.getBoolean("miuix", true),
        floating = preferences.getBoolean("floating", true),
        blur = preferences.getBoolean("blur", true),
    )

    var current by mutableStateOf(read())
        private set

    fun update(value: InterfaceStyle) {
        if (value == current) return
        current = value
        preferences.edit {
            putBoolean("miuix", value.miuix)
            putBoolean("floating", value.floating)
            putBoolean("blur", value.blur)
        }
    }

    @Composable
    fun Observe() {
        DisposableEffect(this) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                current = read()
            }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            current = read()
            onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }
    }
}
