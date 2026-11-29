package com.duties.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/**
 * "App style": the whole look of the app, chosen in Settings > App theme > App style.
 *
 *  - [ios27] = false : the original look. Dotted background, liquid glass on every card and button.
 *  - [ios27] = true  : the DEFAULT of the app (until the person picks Liquid Glass). The iOS 27 look (like the Notes app of the screenshots): a flat black background (light grey in
 *    the light theme), round dark buttons with a thin ring, flat grouped cards, grey pill buttons in the dialogs.
 *
 * The bottom tab bar is NOT part of the style: it keeps its liquid glass in both styles.
 *
 * It is a Compose state, so every place that reads it (the background, [liquidCard], LiquidButton, GlassSurface, the
 * dialog...) changes live when the person taps another style. It is saved on the phone and restored when the app starts.
 * The colors below are the ones of the iOS 27 style; each one has a dark and a light version.
 */
object AppStyle {
    var ios27 by mutableStateOf(true)

    /** The theme of the phone (dark / light). DutiesApp keeps it up to date, so components without a `dark` parameter can ask. */
    var systemDark by mutableStateOf(true)

    // ---- colors of the iOS 27 style ---------------------------------------------------------------------------

    /** Page background: pure black / iOS grouped grey. */
    fun bg(dark: Boolean = systemDark): Color = if (dark) Color(0xFF000000) else Color(0xFFF2F2F7)

    /** Cards and rows (the grouped cards of the settings). */
    fun card(dark: Boolean = systemDark): Color = if (dark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)

    /** The thin edge of a card. */
    fun cardRing(dark: Boolean = systemDark): Color =
        if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f)

    /** Round / pill buttons (back, close, search...). */
    fun button(dark: Boolean = systemDark): Color = if (dark) Color(0xFF242426) else Color(0xFFFFFFFF)

    /** The thin lit ring around a button: bright at the top, faint at the bottom. */
    fun buttonRing(dark: Boolean = systemDark): Brush =
        if (dark) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.05f)))
        else Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.04f)))

    /** The panel of the dialogs. */
    fun dialog(dark: Boolean = systemDark): Color = if (dark) Color(0xFF1F1F21) else Color(0xFFF7F7FA)

    /** The big grey pill buttons inside a dialog. */
    fun dialogButton(dark: Boolean = systemDark): Color = if (dark) Color(0xFF3A3A3C) else Color(0xFFE5E5EA)

    /** The thin line between two rows of a group. */
    fun separator(dark: Boolean = systemDark): Color =
        if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)

    /** Grey text (subtitles, footers, values). */
    fun secondaryText(dark: Boolean = systemDark): Color = if (dark) Color(0xFF8E8E93) else Color(0xFF6C6C70)

    /** Red of the destructive buttons. */
    fun destructive(dark: Boolean = systemDark): Color = if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30)

    /** true for a colored fill (orange / blue button...), false for white / black / grey. */
    fun isColorful(c: Color): Boolean {
        val spread = max(c.red, max(c.green, c.blue)) - min(c.red, min(c.green, c.blue))
        return spread > 0.12f
    }

    /**
     * The fill of a button / glass chip in the iOS 27 style, from the color the glass version was given:
     * a colored one stays colored (made solid), a white / grey one becomes the neutral dark (light) button.
     */
    fun fillFor(c: Color, dark: Boolean = systemDark): Color =
        if (isColorful(c)) c.copy(alpha = max(c.alpha, 0.94f)) else button(dark)

    // ---- saved on the phone ---------------------------------------------------------------------------------

    private const val PREFS = "duties_state"
    private const val KEY = "app_style_ios27"
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        ios27 = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY, ios27)
            .apply()
    }
}

/** A flat iOS 27 surface: [fill] with a thin [ring] along its edge. */
internal fun Modifier.iosSurface(shape: Shape, fill: Color, ring: Brush): Modifier =
    this.background(fill, shape).border(0.8.dp, ring, shape)

/** The ink of the icons / text on a [WhiteLiquidButton]: dark on the white glass, white on the dark iOS 27 button. */
val LiquidInk: Color get() = if (AppStyle.ios27 && AppStyle.systemDark) Color.White else WhiteButtonInk
