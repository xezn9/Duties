package com.duties.ui

import androidx.annotation.DrawableRes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duties.R

/**
 * iOS 27 icons (SF Symbols look: round caps, semibold strokes, filled shapes with soft corners).
 *
 * In the iOS 27 app style ([AppStyle.ios27]) every icon of the app that has an iOS version is swapped here, in one
 * place: [GlyphIcon] and the few places that load a drawable by hand call [iosIcon]. The liquid style keeps the
 * original icons.
 *
 * The X ([R.drawable.ic_close]) of a button that closes a page / panel becomes the iOS "back" chevron. A small X that
 * REMOVES something (a chip, a clear button: smaller than 20dp) stays an X.
 */
private val IOS_ICONS: Map<Int, Int> = mapOf(
    R.drawable.ic_tab_home to R.drawable.ios_tab_home,
    R.drawable.ic_tab_create to R.drawable.ios_tab_create,
    R.drawable.ic_tab_account to R.drawable.ios_tab_account,
    R.drawable.ic_back to R.drawable.ios_back,
    R.drawable.ic_chevron_left to R.drawable.ios_chevron_left,
    R.drawable.ic_send to R.drawable.ios_send,
    R.drawable.ic_attach to R.drawable.ios_attach,
    R.drawable.ic_mic to R.drawable.ios_mic,
    R.drawable.ic_settings to R.drawable.ios_settings,
    R.drawable.ic_lock to R.drawable.ios_lock,
    R.drawable.ic_search to R.drawable.ios_search,
    R.drawable.ic_reply to R.drawable.ios_reply,
    R.drawable.ic_play to R.drawable.ios_play,
    R.drawable.ic_pause to R.drawable.ios_pause,
    R.drawable.ic_stop to R.drawable.ios_stop,
    R.drawable.ic_delete to R.drawable.ios_delete,
    R.drawable.ic_delete_all to R.drawable.ios_delete_all,
    R.drawable.ic_pin to R.drawable.ios_pin,
    R.drawable.ic_download to R.drawable.ios_download,
    R.drawable.ic_check to R.drawable.ios_check,
    R.drawable.ic_notifications to R.drawable.ios_notifications,
    R.drawable.ic_mute to R.drawable.ios_mute,
    R.drawable.ic_battery to R.drawable.ios_battery,
    R.drawable.ic_link to R.drawable.ios_link,
    R.drawable.ic_people to R.drawable.ios_people,
    R.drawable.ic_archive to R.drawable.ios_archive,
    R.drawable.ic_logout to R.drawable.ios_logout
)

/** The drawable to draw for [id]: its iOS 27 version in the iOS style, otherwise [id] itself. Reads [AppStyle.ios27]. */
@DrawableRes
fun iosIcon(@DrawableRes id: Int, size: Dp = 24.dp): Int {
    if (!AppStyle.ios27) return id
    if (id == R.drawable.ic_close) return if (size >= 20.dp) R.drawable.ios_back else id
    return IOS_ICONS[id] ?: id
}
