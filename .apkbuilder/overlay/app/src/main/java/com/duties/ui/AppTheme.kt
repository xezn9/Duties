package com.duties.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * "App mode": dark or light, chosen in Settings > App theme.
 *
 * Until the person picks one, the app follows the theme of the phone ([FOLLOW_PHONE]). After that the choice
 * wins ([DARK] / [LIGHT]) and is saved on the phone. [mode] is a Compose state, so the whole app changes live.
 */
object AppTheme {
    const val FOLLOW_PHONE = 0
    const val DARK = 1
    const val LIGHT = 2

    var mode by mutableIntStateOf(FOLLOW_PHONE)
        private set

    /** The theme the app really uses, given the theme of the phone. */
    fun resolve(phoneDark: Boolean): Boolean = when (mode) {
        DARK -> true
        LIGHT -> false
        else -> phoneDark
    }

    private const val PREFS = "duties_state"
    private const val KEY = "app_theme_mode"
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val v = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, FOLLOW_PHONE)
        mode = if (v == DARK || v == LIGHT) v else FOLLOW_PHONE
    }

    fun set(context: Context, dark: Boolean) {
        mode = if (dark) DARK else LIGHT
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY, mode)
            .apply()
    }
}
