package com.duties.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Archive and mute of the channels (the two buttons of the long press menu on Home).
 *
 * Both are saved on this phone, per account (SharedPreferences "duties_state"):
 *  - archived: the channel leaves the main list and waits in the "archived" section at the top of Home
 *              (tap the section to open / close it). Archiving again from there brings it back.
 *  - muted   : no push notification for the channel (see Push.show) and its unread badge turns grey.
 *              Messages still arrive and are still counted.
 *
 * [archived] and [muted] are Compose state: read them inside a composable and it redraws when they change.
 */
internal object ChannelPrefs {
    var archived by mutableStateOf<Set<String>>(emptySet())
        private set
    var muted by mutableStateOf<Set<String>>(emptySet())
        private set

    private var uid = ""

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("duties_state", Context.MODE_PRIVATE)

    private fun keyArchived(uid: String) = "archived_channels_$uid"
    private fun keyMuted(uid: String) = "muted_channels_$uid"

    /** Loads the saved lists of [myUid] (call it when the main screen starts). */
    fun load(context: Context, myUid: String) {
        uid = myUid
        val p = prefs(context)
        archived = p.getStringSet(keyArchived(myUid), emptySet())?.toSet() ?: emptySet()
        muted = p.getStringSet(keyMuted(myUid), emptySet())?.toSet() ?: emptySet()
    }

    fun isArchived(channelId: String) = channelId in archived
    fun isMuted(channelId: String) = channelId in muted

    /** Archives / un-archives the channel. Returns true when it is archived now. */
    fun toggleArchived(context: Context, channelId: String): Boolean {
        val now = channelId !in archived
        archived = if (now) archived + channelId else archived - channelId
        prefs(context).edit().putStringSet(keyArchived(uid), HashSet(archived)).apply()
        return now
    }

    /** Mutes / un-mutes the channel. Returns true when it is muted now. */
    fun toggleMuted(context: Context, channelId: String): Boolean {
        val now = channelId !in muted
        muted = if (now) muted + channelId else muted - channelId
        prefs(context).edit().putStringSet(keyMuted(uid), HashSet(muted)).apply()
        return now
    }

    /**
     * Is the channel muted for [myUid]? Reads the saved list directly, so it also works when a push arrives while the
     * app is closed (the screen never started and [load] has not run).
     */
    fun isMutedFor(context: Context, myUid: String, channelId: String): Boolean =
        prefs(context).getStringSet(keyMuted(myUid), emptySet())?.contains(channelId) == true
}
