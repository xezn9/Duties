package com.duties.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Chat.kt — the chat of every channel lives ONLY in the Realtime Database (see database.rules.json).
 *
 *   chats/{channelId}/owner               = uid of the channel owner
 *   chats/{channelId}/members/{uid}       = true   (who may read and write the chat)
 *   chats/{channelId}/invited/{uid}       = true   (invited at creation: lets him add himself when he accepts)
 *   chats/{channelId}/admins/{uid}        = true   (supervisors: they can write, like the owner)
 *   chats/{channelId}/adminPerms/{uid}    = { ban, kick, edit }  (what each supervisor may do, set by the owner)
 *   chats/{channelId}/banned/{uid}        = true   (banned: nobody can add him to "members" until the ban is lifted)
 *   chats/{channelId}/messages/{pushId}   = { uid, name, text, createdAt }  (+ kind, w, h, thumb, chunks, size, dur for a picture / video;
 *                                           a voice message is kind = "audio" with chunks, size, dur and wave, see VoiceMessage.kt;
 *                                           + group, gi, gn when it is one of the files of an ALBUM sent together)
 *   chatMedia/{channelId}/{pushId}/{0..n} = the pieces of the picture / video file (base64), see ChatMedia.kt
 *   chats/{channelId}/requests/{uid}      = { name, username, createdAt }  (a request to join a PRIVATE channel, see JoinRequests.kt:
 *                                           only the owner and the supervisors can read it, only the owner accepts / rejects it)
 *
 * Firestore is not touched by the chat. The channel list itself still comes from Firestore (Channels.kt) and only
 * tells this file which room to open and who is inside.
 */

/** One message of a chat. */
class ChatMessage(
    val id: String,
    val uid: String,
    val name: String,
    val text: String,
    val createdAtMs: Long,
    // picture / video (see ChatMedia.kt): kind = "image" | "video", null for a normal text message
    val kind: String? = null,
    val w: Int = 0,
    val h: Int = 0,
    val thumb: String? = null,          // small preview, base64 JPEG
    val chunks: Int = 0,                // pieces of the file in chatMedia/{channel}/{message}
    val size: Long = 0,
    val durMs: Long = 0,
    // voice message (kind = "audio"): the shape of the sound, one digit 0-9 per bar (see VoiceMessage.kt)
    val wave: String? = null,
    // album: pictures / videos sent together share one [group]; [gi] = place inside it, [gn] = how many (see ChatMedia.sendAlbum)
    val group: String? = null,
    val gi: Int = 0,
    val gn: Int = 1,
    // reply: the message this one answers (id + a copy of the sender's name and a short piece of its text), null = not a reply
    val replyId: String? = null,
    val replyName: String? = null,
    val replyText: String? = null
)

/** What a reply points to. [fields] are written inside the new message (see database.rules.json: replyId / replyName / replyText). */
class ReplyRef(val id: String, val name: String, val text: String) {
    fun fields(): Map<String, String> = mapOf(
        "replyId" to id,
        "replyName" to name.take(24),
        "replyText" to text.take(120)
    )
}

/**
 * The rooms (owner + members) in the Realtime Database. Every call is "fire and forget": a failure here must never
 * break creating / joining / leaving a channel (the owner's [sync] repairs a room later).
 */
internal object ChatRooms {
    private fun room(channelId: String) = FirebaseDatabase.getInstance().getReference("chats").child(channelId)

    /** New channel: the owner, himself as a member and the invited people (they can join when they accept). */
    fun create(channelId: String, ownerUid: String, invitedUids: List<String>, isPublic: Boolean = true) {
        runCatching {
            val m = HashMap<String, Any?>()
            m["owner"] = ownerUid
            m["public"] = isPublic
            m["members/$ownerUid"] = true
            for (u in invitedUids) m["invited/$u"] = true
            room(channelId).updateChildren(m)
        }
    }

    /**
     * The channel became public / private: the room's "public" flag follows at once (the owner, or a supervisor with the
     * "edit" permission, may write it). If it fails nothing breaks: the owner's [sync] writes it later.
     */
    suspend fun setPublic(channelId: String, isPublic: Boolean) {
        runCatching {
            withTimeoutOrNull(4000) { room(channelId).child("public").setValue(isPublic).await() }
        }
    }

    /** I accepted an invitation: I add myself to the members (and my invitation is used up). */
    fun join(channelId: String, uid: String) {
        runCatching {
            val m = HashMap<String, Any?>()
            m["members/$uid"] = true
            m["invited/$uid"] = null
            room(channelId).updateChildren(m)
        }
    }

    /**
     * I joined a PUBLIC channel (Join button): I add myself to the members of its room. Unlike [join] this waits for the
     * server (max 4 s), so the chat can be opened right after it and I can already read it. If it fails or is slow,
     * nothing breaks: the owner's [sync] adds every member of the channel to the room later.
     */
    suspend fun joinPublic(channelId: String, uid: String) {
        runCatching {
            withTimeoutOrNull(4000) { room(channelId).child("members").child(uid).setValue(true).await() }
        }
    }

    /**
     * Repair for a person that is in the channel (Firestore) but not in its room yet (a public channel that was joined
     * before the room had its "public" flag, or the rules were not published yet): he tries to add himself.
     * It only works when the room allows it (public room, or an invitation); [onDone] gets the answer.
     */
    fun addSelf(channelId: String, uid: String, onDone: (Boolean) -> Unit) {
        runCatching {
            room(channelId).child("members").child(uid).setValue(true)
                .addOnSuccessListener { onDone(true) }
                .addOnFailureListener { onDone(false) }
        }.onFailure { onDone(false) }
    }

    /** I leave. If I was the owner, the room goes to [newOwner] (the same person the channel goes to). */
    fun leave(channelId: String, uid: String, newOwner: String?) {
        runCatching {
            val m = HashMap<String, Any?>()
            m["members/$uid"] = null
            if (newOwner != null) m["owner"] = newOwner
            room(channelId).updateChildren(m)
        }
    }

    /**
     * Owner: a supervisor is added to / removed from the room (only owner + supervisors may write messages).
     * A new supervisor has no permissions yet; one that is taken back loses his permissions too.
     */
    fun setAdmin(channelId: String, adminUid: String, isAdmin: Boolean) {
        runCatching {
            val m = HashMap<String, Any?>()
            m["admins/$adminUid"] = if (isAdmin) true else null
            if (!isAdmin) m["adminPerms/$adminUid"] = null
            room(channelId).updateChildren(m)
        }
    }

    /** Owner: one permission ("ban" / "kick" / "edit") of a supervisor is switched on / off in the room. */
    fun setAdminPerm(channelId: String, adminUid: String, perm: String, on: Boolean) {
        runCatching { room(channelId).child("adminPerms").child(adminUid).child(perm).setValue(if (on) true else null) }
    }

    /**
     * A member was removed from the channel, so he is out of the room too.
     * [asOwner]: the owner also clears the supervisor entries of that person; a supervisor is only allowed to remove the
     * member (the server refuses the whole write if it touches anything else).
     */
    fun kick(channelId: String, uid: String, asOwner: Boolean) {
        runCatching {
            val m = HashMap<String, Any?>()
            m["members/$uid"] = null
            if (asOwner) {
                m["admins/$uid"] = null
                m["adminPerms/$uid"] = null
            }
            room(channelId).updateChildren(m)
        }
    }

    /**
     * A member is banned: he is marked as banned (the room then refuses to add him, even if he tries it himself) and he
     * is out of the room, in one write. Waits for the server (max 5 s) and throws if the write did not reach it,
     * so the channel itself (Firestore) is only changed when the room is closed to him.
     */
    suspend fun ban(channelId: String, uid: String, asOwner: Boolean) {
        val m = HashMap<String, Any?>()
        m["banned/$uid"] = true
        m["members/$uid"] = null
        if (asOwner) {
            m["admins/$uid"] = null
            m["adminPerms/$uid"] = null
        }
        // (await() gives null on success, so "did it finish in time" is kept in a flag, not in the result)
        var done = false
        withTimeoutOrNull(5000) {
            room(channelId).updateChildren(m).await()
            done = true
        }
        if (!done) {
            // offline / slow: the write above stays queued on this phone and would reach the server later, when the channel
            // itself was NOT changed. Queue the opposite right behind it (writes keep their order), then report the failure.
            unbanQuietly(channelId, uid)
            throw IllegalStateException("the chat room did not answer")
        }
    }

    /** The ban is lifted in the room. Waits for the server (max 5 s) and throws if the write did not reach it. */
    suspend fun unban(channelId: String, uid: String) {
        var done = false
        withTimeoutOrNull(5000) {
            room(channelId).child("banned").child(uid).removeValue().await()
            done = true
        }
        if (!done) throw IllegalStateException("the chat room did not answer")
    }

    /** Same as [unban] but never throws and does not wait (used to undo a ban that could not be finished). */
    fun unbanQuietly(channelId: String, uid: String) {
        runCatching { room(channelId).child("banned").child(uid).removeValue() }
    }

    /** The channel was deleted: its whole chat goes (only the owner is allowed to do it). */
    fun delete(channelId: String) {
        // the pictures / videos first: their rule looks at the owner of the room, which is gone after the second line
        runCatching { FirebaseDatabase.getInstance().getReference("chatMedia").child(channelId).removeValue() }
        runCatching { room(channelId).removeValue() }
    }

    private val synced = HashSet<String>()

    /**
     * Owner side, runs whenever the channel list changes: makes sure every channel I own has its room and that
     * everybody who is inside the channel (Firestore "members") is also inside the room. This also repairs the
     * channels that were made before the chat existed.
     */
    fun sync(uid: String, channels: List<Channel>) {
        for (ch in channels) {
            if (!ch.isOwner) continue
            val signature = ch.id + ":" + ch.isPublic + ":" + ch.members.sorted().joinToString(",") +
                ":" + ch.admins.sorted().joinToString(",") +
                ":" + ch.adminPerms.entries.sortedBy { it.key }.joinToString(",") { it.key + "=" + it.value.sorted().joinToString("+") } +
                ":" + ch.banned.sorted().joinToString(",")
            if (!synced.add(signature)) continue
            runCatching {
                val m = HashMap<String, Any?>()
                m["owner"] = uid
                m["public"] = ch.isPublic
                m["members/$uid"] = true
                for (u in ch.members) {
                    // a banned person is never put back inside (the room would refuse the whole write)
                    if (u in ch.banned) continue
                    m["members/$u"] = true
                    // the supervisors of the room are exactly the supervisors of the channel (the owner needs no entry),
                    // and what each one may do is copied too (the room enforces "ban" and "kick")
                    if (u != uid) {
                        val isAdmin = u in ch.admins
                        m["admins/$u"] = if (isAdmin) true else null
                        val perms = ch.adminPerms[u].orEmpty()
                        m["adminPerms/$u"] = if (isAdmin && perms.isNotEmpty()) perms.associateWith { true } else null
                    }
                }
                // the banned list of the channel is copied to the room (repairs a ban that did not reach it)
                for (b in ch.banned) if (b != uid) m["banned/$b"] = true
                room(ch.id).updateChildren(m).addOnFailureListener { synced.remove(signature) }
            }.onFailure { synced.remove(signature) }
        }
    }
}

/**
 * "Delete for me": the ids of the messages this person hid on THIS phone (per account + channel).
 * The message stays in the database for everybody else.
 */
internal class LocalIdSet(private val file: String) {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    fun load(c: Context, uid: String, channelId: String): Set<String> =
        HashSet(prefs(c).getStringSet("$uid:$channelId", emptySet()) ?: emptySet())

    fun add(c: Context, uid: String, channelId: String, ids: Collection<String>): Set<String> {
        val all = HashSet(load(c, uid, channelId))
        all.addAll(ids)
        prefs(c).edit().putStringSet("$uid:$channelId", all).apply()
        return all
    }

    fun remove(c: Context, uid: String, channelId: String, ids: Collection<String>): Set<String> {
        val all = HashSet(load(c, uid, channelId))
        all.removeAll(ids.toSet())
        prefs(c).edit().putStringSet("$uid:$channelId", all).apply()
        return all
    }
}

/** "Delete for me": messages hidden on THIS phone. */
internal val ChatHidden = LocalIdSet("chat_hidden")

/** "Pin for me": messages pinned for this person only, on THIS phone (the pins of everybody are in the database: chats/{id}/pins). */
internal val ChatPinsLocal = LocalIdSet("chat_pins_local")

/** The messages of one channel: live list + sending. Call [start] when the chat opens and [stop] when it is gone. */
class ChatState(
    private val context: Context,
    private val channelId: String,
    private val uid: String,
    private val channelName: String,
    private val senderName: () -> String
) {
    /** Oldest first. */
    var messages by mutableStateOf<List<ChatMessage>>(ChatCache.peek(channelId) ?: emptyList())
        private set

    /** Messages hidden with "Delete for me" (this phone only). The screen shows [messages] without them. */
    var hidden by mutableStateOf<Set<String>>(ChatHidden.load(context, uid, channelId))
        private set

    /** Ids of the messages pinned for EVERYBODY by the owner / a supervisor (chats/{channel}/pins). */
    var pins by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Ids pinned "for me" only (this phone). */
    var localPins by mutableStateOf<Set<String>>(ChatPinsLocal.load(context, uid, channelId))
        private set

    /** True after the first answer of the server (even if it was an error). */
    var loaded by mutableStateOf(false)
        private set

    /** The server refused to show the chat (not a member yet, no internet for the first time, ...). */
    var failed by mutableStateOf(false)
        private set

    /** 0..1 while a picture / video is being sent (null = nothing is being sent). */
    var uploading by mutableStateOf<Float?>(null)
        private set

    private var query: Query? = null
    private var listener: ValueEventListener? = null
    private var healed = false
    private var pinsQuery: Query? = null
    private var pinsListener: ValueEventListener? = null

    /** Listens to the pins of the channel (called again after the person was added to the room). */
    private fun listenPins() {
        pinsQuery?.let { q -> pinsListener?.let { q.removeEventListener(it) } }
        val ref = FirebaseDatabase.getInstance().getReference("chats").child(channelId).child("pins")
        val l = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                pins = snapshot.children.mapNotNull { it.key }.toSet()
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        pinsQuery = ref
        pinsListener = l
    }

    /**
     * True while the window shows the OLDEST messages of the channel (menu > "إلى البداية") instead of the newest ones.
     * The chat keeps only one window of [PAGE] messages: the last ones, or the first ones when this is true.
     */
    var atStart by mutableStateOf(false)
        private set

    /** What [messages] holds right now: true = the first messages of the channel (the answer for [atStart] has arrived). */
    var windowIsStart by mutableStateOf(false)
        private set

    /** True when the channel has fewer than one window of messages: then the first message is already in [messages]. */
    val hasFullHistory: Boolean get() = messages.size < PAGE

    /** Shows the first messages of the channel (a one page window of the oldest ones). */
    fun showStart() {
        if (atStart) return
        atStart = true
        if (listener != null) {
            detachMessages()
            attachMessages()
        }
    }

    /** Goes back to the newest messages (the live window). */
    fun showEnd() {
        if (!atStart) return
        atStart = false
        if (listener != null) {
            detachMessages()
            attachMessages()
        }
    }

    private fun detachMessages() {
        val q = query
        val l = listener
        if (q != null && l != null) q.removeEventListener(l)
        query = null
        listener = null
    }

    private fun attachMessages() {
        val wantStart = atStart
        val ref = FirebaseDatabase.getInstance().getReference("chats").child(channelId).child("messages")
        // the messages are ordered by their key (time), so the first / last ones of the window are the oldest / newest
        val q = if (wantStart) ref.limitToFirst(PAGE) else ref.limitToLast(PAGE)
        val l = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                messages = snapshot.children.mapNotNull { toMessage(it) }
                    .sortedWith(compareBy<ChatMessage> { it.createdAtMs }.thenBy { it.id })
                windowIsStart = wantStart
                failed = false
                loaded = true
                // the phone keeps the NEWEST messages only (it is what shows first when the chat opens again)
                if (!wantStart) ChatCache.save(context, channelId, messages)
            }

            override fun onCancelled(error: DatabaseError) {
                // not in the room yet? add myself once and listen again
                if (!healed) {
                    healed = true
                    val self = this
                    ChatRooms.addSelf(channelId, uid) { ok ->
                        if (ok && listener === self) {
                            q.addValueEventListener(self)
                            listenPins()
                        }
                    }
                }
                // with saved messages on the screen the chat is still usable: no error text over them
                failed = messages.isEmpty()
                loaded = true
            }
        }
        q.addValueEventListener(l)
        query = q
        listener = l
    }

    fun start() {
        if (listener != null) return
        // the messages saved on the phone show at once; the server's answer replaces them a moment later
        if (messages.isEmpty()) {
            val app = context.applicationContext
            ChatCache.background {
                val saved = ChatCache.load(app, channelId)
                if (!loaded && messages.isEmpty() && saved.isNotEmpty()) messages = saved
            }
        }
        atStart = false
        attachMessages()
        listenPins()
    }

    fun stop() {
        val q = query
        val l = listener
        if (q != null && l != null) q.removeEventListener(l)
        query = null
        listener = null
        pinsQuery?.let { pq -> pinsListener?.let { pq.removeEventListener(it) } }
        pinsQuery = null
        pinsListener = null
    }

    /**
     * Sends [text] (it shows at once on this phone, the server confirms a moment later).
     * [onFailed] runs if the server refuses it (the message then disappears from the list).
     * Returns false when there is nothing to send. [reply] = the message this one answers.
     */
    fun send(text: String, reply: ReplyRef? = null, onFailed: () -> Unit): Boolean {
        val t = text.trim().take(MAX_TEXT)
        if (t.isEmpty()) return false
        showEnd()
        val name = senderName().trim().take(24).ifBlank { "?" }
        fun push(retry: Boolean) {
            val ref = FirebaseDatabase.getInstance().getReference("chats").child(channelId).child("messages").push()
            val fields = HashMap<String, Any>()
            fields["uid"] = uid
            fields["name"] = name
            fields["text"] = t
            fields["createdAt"] = ServerValue.TIMESTAMP
            if (reply != null) fields.putAll(reply.fields())
            ref.setValue(fields).addOnSuccessListener {
                // the server has the message: the other members get a push notification (FCM, even if their app is closed)
                ref.key?.let { com.duties.Push.notifyServer(channelId, it, channelName) }
            }.addOnFailureListener {
                if (retry) {
                    // maybe I am not in the room yet: add myself, then try once more
                    ChatRooms.addSelf(channelId, uid) { ok -> if (ok) push(false) else onFailed() }
                } else onFailed()
            }
        }
        push(true)
        return true
    }

    /** "Delete for me": these messages (an album = several) disappear from this phone only. */
    fun hideForMe(msgs: List<ChatMessage>) {
        if (msgs.isEmpty()) return
        hidden = ChatHidden.add(context, uid, channelId, msgs.map { it.id })
    }

    /**
     * "Delete for everyone": the messages (and the pieces of their pictures / videos) are removed from the database in
     * ONE write, so either everything goes or nothing does. The list on every phone updates by itself.
     * [onFailed] runs if the server refuses (the rules only let the sender, the owner, and a supervisor on a
     * supervisor's message do it); the messages then come back on this phone.
     */
    fun deleteForAll(msgs: List<ChatMessage>, alsoUnpin: Boolean, onFailed: () -> Unit) {
        if (msgs.isEmpty()) return
        val upd = HashMap<String, Any?>()
        for (m in msgs) {
            upd["chats/$channelId/messages/${m.id}"] = null
            // the pin of a deleted message goes too (only a supervisor may write pins, see the rules)
            if (alsoUnpin) upd["chats/$channelId/pins/${m.id}"] = null
            if (m.kind != null) upd["chatMedia/$channelId/${m.id}"] = null
        }
        FirebaseDatabase.getInstance().reference.updateChildren(upd)
            .addOnFailureListener { onFailed() }
    }

    /** Pin / unpin for EVERYBODY (owner and supervisors only: the rules refuse anybody else). */
    fun setPinned(id: String, on: Boolean, onFailed: () -> Unit) {
        FirebaseDatabase.getInstance().getReference("chats").child(channelId).child("pins").child(id)
            .setValue(if (on) true else null)
            .addOnFailureListener { onFailed() }
    }

    /** Pin / unpin for me only (this phone). */
    fun setPinnedForMe(id: String, on: Boolean) {
        localPins = if (on) ChatPinsLocal.add(context, uid, channelId, listOf(id))
        else ChatPinsLocal.remove(context, uid, channelId, listOf(id))
    }

    /**
     * Sends a picture or a video picked from the gallery. It keeps uploading even if the chat is closed.
     * [onFailed] runs on the main thread: tooBig = a video over the limit (ChatMedia.MAX_VIDEO), otherwise a network / server error.
     */
    fun sendMedia(uri: Uri, reply: ReplyRef? = null, onFailed: (tooBig: Boolean) -> Unit) {
        if (uploading != null) return
        showEnd()
        uploading = 0f
        val app = context.applicationContext
        val name = senderName().trim().take(24).ifBlank { "?" }
        ChatMedia.scope.launch {
            val r = ChatMedia.send(app, channelId, channelName, uid, name, uri, reply) { uploading = it }
            withContext(Dispatchers.Main) {
                uploading = null
                if (r != ChatMedia.Result.OK) onFailed(r == ChatMedia.Result.TOO_BIG)
            }
        }
    }

    /**
     * Sends several pictures / videos TOGETHER: they are uploaded one after the other, then all their messages are written
     * in ONE database write, so the other people get them at once and the chat shows them as a single album bubble.
     * One file = a normal picture / video message. [onFailed] runs on the main thread (tooBig = a video over the limit).
     */
    fun sendAlbum(uris: List<Uri>, reply: ReplyRef? = null, onFailed: (tooBig: Boolean) -> Unit) {
        if (uris.isEmpty()) return
        showEnd()
        if (uris.size == 1) {
            sendMedia(uris[0], reply, onFailed)
            return
        }
        if (uploading != null) return
        uploading = 0f
        val app = context.applicationContext
        val name = senderName().trim().take(24).ifBlank { "?" }
        val list = uris.take(ChatMedia.MAX_ALBUM)
        ChatMedia.scope.launch {
            val r = ChatMedia.sendAlbum(app, channelId, channelName, uid, name, list, reply) { uploading = it }
            withContext(Dispatchers.Main) {
                uploading = null
                if (r != ChatMedia.Result.OK) onFailed(r == ChatMedia.Result.TOO_BIG)
            }
        }
    }

    /**
     * Sends a voice message that was recorded and previewed ([file] = the .m4a, [wave] = its shape, see VoiceMessage.kt).
     * It keeps uploading even if the chat is closed. The file is deleted after a successful send; if the sending fails the
     * file stays, so the caller can give the recording back to the person ([onFailed] runs on the main thread).
     */
    fun sendVoice(file: java.io.File, durMs: Long, wave: String, reply: ReplyRef? = null, onFailed: () -> Unit) {
        if (uploading != null) {
            onFailed()
            return
        }
        showEnd()
        uploading = 0f
        val app = context.applicationContext
        val name = senderName().trim().take(24).ifBlank { "?" }
        ChatMedia.scope.launch {
            val r = ChatMedia.sendVoice(app, channelId, channelName, uid, name, file, durMs, wave, reply) { uploading = it }
            if (r == ChatMedia.Result.OK) runCatching { file.delete() }
            withContext(Dispatchers.Main) {
                uploading = null
                if (r != ChatMedia.Result.OK) onFailed()
            }
        }
    }

    private fun toMessage(s: DataSnapshot): ChatMessage? {
        val id = s.key ?: return null
        val sender = s.child("uid").value as? String ?: return null
        val text = s.child("text").value as? String ?: return null
        return ChatMessage(
            id = id,
            uid = sender,
            name = s.child("name").value as? String ?: "",
            text = text,
            createdAtMs = (s.child("createdAt").value as? Number)?.toLong() ?: System.currentTimeMillis(),
            kind = (s.child("kind").value as? String)?.takeIf { it == "image" || it == "video" || it == "audio" },
            w = (s.child("w").value as? Number)?.toInt() ?: 0,
            h = (s.child("h").value as? Number)?.toInt() ?: 0,
            thumb = s.child("thumb").value as? String,
            chunks = (s.child("chunks").value as? Number)?.toInt() ?: 0,
            size = (s.child("size").value as? Number)?.toLong() ?: 0L,
            durMs = (s.child("dur").value as? Number)?.toLong() ?: 0L,
            wave = (s.child("wave").value as? String)?.takeIf { it.isNotBlank() },
            group = (s.child("group").value as? String)?.takeIf { it.isNotBlank() },
            gi = (s.child("gi").value as? Number)?.toInt() ?: 0,
            gn = (s.child("gn").value as? Number)?.toInt() ?: 1,
            replyId = (s.child("replyId").value as? String)?.takeIf { it.isNotBlank() },
            replyName = s.child("replyName").value as? String,
            replyText = s.child("replyText").value as? String
        )
    }

    private companion object {
        const val PAGE = 200
        const val MAX_TEXT = 2000
    }
}
