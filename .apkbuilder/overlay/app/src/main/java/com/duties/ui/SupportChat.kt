package com.duties.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.duties.R
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "الدعم والشكاوي" (Support): a chat between the user and the APP itself. The AI runs ON THE PHONE (Firebase AI), never in the Worker;
 * the Worker only sends the push notification (and makes sure the developer is a member of the room).
 *
 * It is a normal chat room of the Realtime Database (pictures, videos and voice messages work like in every other chat), ONE room
 * per user:   chats/support_{uid}   (the user is its owner, so he can write in it). It is shown with the name and icon of the app.
 *
 *  - ANSWER: when the last message of the room is the user's and nobody answered it, his phone asks Firebase AI (Gemini, see
 *    [MODEL]) and writes the answer into the room as [BOT_UID] (the chat shows the app icon for it). See [maybeAnswer].
 *  - FORWARD: the developer (@xezn99) is added to the room as a member + supervisor ([ensureRoom]). So the push notification that
 *    the app already sends for every message reaches him (the existing push Worker pushes to the members of the room), and he can
 *    read and answer the user inside the same room (a tap on that notification opens it, see MainScreen.kt).
 */
internal object SupportChat {
    /** The "sender" of the answers. The chat shows the app icon for it. */
    const val BOT_UID = "duties_support"
    private const val PREFIX = "support_"

    /**
     * The Firebase AI models that can write the answers, tried in this order (the one that worked last time goes first).
     * A model that Google retired (like gemini-2.5-flash, shut down from 2026-10-16) makes the call fail, so the next one is
     * tried instead of always showing the same canned answer.
     */
    private val MODELS = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite")

    /** Only used when NO model answered (offline AI). It is written once, never twice in a row. */
    private const val FALLBACK =
        "وصلتنا رسالتك وتم تحويلها إلى المطوّر. سنراجع طلبك ونعمل على حل المشكلة بأقرب وقت."

    private const val TAG = "SupportChat"

    /**
     * TEMPORARY diagnostic: while true, the canned answer carries the real reason why the AI did not answer (so it can be read on the
     * phone without a computer). Set it to false once the AI works.
     */
    private const val SHOW_AI_ERROR = true

    @Volatile
    private var lastError: String? = null

    private const val SYSTEM = """أنت مساعد الدعم الفني لتطبيق Duties (تطبيق محادثات وقنوات لتنظيم الواجبات والمواعيد مع الأصدقاء والزملاء).
المستخدم يراسل التطبيق نفسه ليقدّم مشكلة أو شكوى أو اقتراحاً، وأنت تحاورهُ كمحادثة حقيقية.

طريقة العمل:
1) افهم ردّه أولاً وتفاعل مع كلامه بالذات (لا تكرر نفس الجملة في كل رد). إن كان تحية أو كلاماً عاماً فرحّب به باختصار واسأله عن مشكلته.
2) إن كانت المشكلة غير واضحة، اسأله سؤالاً واحداً محدداً يساعدك تفهمها (مثل: أين تظهر المشكلة؟ شنو اللي يصير بالضبط؟ من أي صفحة؟ هل جرّبت إغلاق التطبيق وفتحه؟). ويمكنك أن تطلب صورة أو تسجيل شاشة.
3) ناقشه واسأله بقدر ما تحتاج حتى تعرف ما هي المشكلة فعلاً. لا تتسرع بإنهاء الحوار.
4) عندما تفهم المشكلة (أو الطلب) وتكون التفاصيل كافية، لخّصها له بجملة قصيرة ثم قل له: وصلتنا رسالتك وتم تحويلها إلى المطوّر، وسنراجع طلبك ونعمل على حل المشكلة بأقرب وقت.
5) إن أضاف بعدها تفصيلاً جديداً أو مشكلة ثانية، تابع الحوار بنفس الطريقة، ولا تعيد جملة التحويل إلا عند فهم مشكلة جديدة أو معلومة جديدة مهمة.

قواعد:
- ردّ بنفس لغة المستخدم ولهجته (إن كتب بالعراقي فردّ بالعراقي ببساطة وبأسلوب ودّي).
- الردود قصيرة: جملتان إلى أربع جمل.
- لا تعِد بوقت محدد، ولا تخترع ميزات أو حلولاً لا تعرفها. يمكنك اقتراح خطوة بسيطة واحدة فقط إن كانت واضحة (مثل إغلاق التطبيق وفتحه من جديد).
- لا تستخدم تنسيق Markdown ولا قوائم."""

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val answered = HashSet<String>()

    private val models = HashMap<String, GenerativeModel>()

    @Volatile
    private var goodModel: String? = null

    private fun modelFor(name: String): GenerativeModel = synchronized(models) {
        models.getOrPut(name) {
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = name,
                generationConfig = generationConfig { temperature = 0.8f },
                systemInstruction = content { text(SYSTEM) }
            )
        }
    }

    /** Asks the models one after the other; returns the first answer, or null if none of them answered. */
    private suspend fun generate(history: List<Content>): String? {
        // In the new Firebase AI SDK the signature is generateContent(prompt: Content, vararg prompts: Content): the first Content
        // is a normal parameter, so spreading the whole array alone does not compile.
        val first = history.firstOrNull() ?: return null
        lastError = null
        val rest = history.drop(1).toTypedArray()
        val order = listOfNotNull(goodModel) + MODELS.filter { it != goodModel }
        for (name in order) {
            val text = try {
                withTimeoutOrNull(30_000) { modelFor(name).generateContent(first, *rest).text }
                    .also { if (it == null) lastError = "$name → timeout or empty answer" }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "model $name failed: ${e.message}", e)
                lastError = "$name → ${e.javaClass.simpleName}: ${e.message}".take(300)
                null
            }?.trim()
            if (!text.isNullOrEmpty()) {
                goodModel = name
                return text
            }
        }
        return null
    }

    fun roomId(uid: String) = PREFIX + uid
    fun isSupport(channelId: String) = channelId.startsWith(PREFIX)
    fun ownerOf(channelId: String) = channelId.removePrefix(PREFIX)
    fun isBot(uid: String) = uid == BOT_UID

    @Volatile
    private var iconCache: Bitmap? = null

    /** The app icon (the same picture as the About page). */
    fun icon(context: Context): Bitmap? {
        iconCache?.let { return it }
        val bmp = runCatching {
            val o = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeResource(context.resources, R.drawable.about_app_icon, o)
        }.getOrNull()
        iconCache = bmp
        return bmp
    }

    /** The "channel" that the chat screen opens for the USER: the name and the photo are the app's, the user is the owner. */
    fun channel(context: Context, uid: String): Channel = Channel(
        id = roomId(uid),
        name = context.getString(R.string.app_name),
        username = "",
        bio = "",
        photo = icon(context),
        createdAtMs = 0L,
        ownerUid = uid,
        memberCount = 1,
        isOwner = true,
        members = listOf(uid),
        isPublic = false
    )

    @Volatile
    private var devUidCache: String? = null

    /** The uid of the developer (the owner of the @username xezn99), or null if it can not be read now. */
    private suspend fun developerUid(timeoutMs: Long = 4000): String? {
        devUidCache?.let { return it }
        val uid = runCatching {
            withTimeoutOrNull(timeoutMs) {
                FirebaseFirestore.getInstance().collection("usernames").document(DEVELOPER_USERNAME).get().await().getString("uid")
            }
        }.getOrNull()
        if (!uid.isNullOrBlank()) devUidCache = uid
        return uid
    }

    /**
     * The "channel" that the chat screen opens for the DEVELOPER (from the push notification): the user's room, with the user's
     * name as the title. The developer is a supervisor there, so he can write.
     */
    suspend fun channelForDeveloper(context: Context, roomOwnerUid: String, devUid: String): Channel {
        val userName = runCatching {
            withTimeoutOrNull(4000) {
                FirebaseFirestore.getInstance().collection("users").document(roomOwnerUid).get().await().getString("name")
            }
        }.getOrNull()
        return Channel(
            id = roomId(roomOwnerUid),
            name = userName?.takeIf { it.isNotBlank() } ?: context.getString(R.string.support_button_title),
            username = "",
            bio = "",
            photo = icon(context),
            createdAtMs = 0L,
            ownerUid = roomOwnerUid,
            memberCount = 2,
            isOwner = false,
            members = listOf(roomOwnerUid, devUid),
            isPublic = false,
            admins = listOf(devUid)
        )
    }

    /** Rooms where the developer is already a member + supervisor (checked on this run). */
    private val devJoined = HashSet<String>()
    private val ensuring = HashSet<String>()

    private suspend fun writeRoom(uid: String, dev: String?): Boolean {
        val m = HashMap<String, Any?>()
        m["owner"] = uid
        m["public"] = false
        m["members/$uid"] = true
        if (dev != null && dev != uid) {
            m["members/$dev"] = true
            m["admins/$dev"] = true
        }
        return runCatching {
            withTimeoutOrNull(8000) {
                FirebaseDatabase.getInstance().getReference("chats").child(roomId(uid)).updateChildren(m).await()
                true
            } ?: false
        }.getOrElse {
            Log.e(TAG, "writeRoom failed: ${it.message}", it)
            false
        }
    }

    /**
     * Makes sure my support room exists: me = owner + member, and the developer = member + supervisor (so he receives the
     * notifications and can answer). Safe to call every time. If the developer's account can not be read right now (slow network),
     * the room is still created (the chat opens) and the developer is added by a background retry (and by the push Worker too).
     */
    suspend fun ensureRoom(uid: String): Boolean {
        val room = roomId(uid)
        val dev = developerUid(3000)
        val ok = writeRoom(uid, dev)
        if (ok && dev != null) synchronized(devJoined) { devJoined.add(room) }
        if (dev == null || !ok) retryDeveloperInBackground(uid)
        return ok
    }

    private fun retryDeveloperInBackground(uid: String) {
        val room = roomId(uid)
        synchronized(devJoined) { if (room in devJoined) return }
        synchronized(ensuring) { if (!ensuring.add(room)) return }
        scope.launch {
            try {
                repeat(6) {
                    val dev = developerUid(10_000)
                    if (dev != null) {
                        if (dev == uid || writeRoom(uid, dev)) {
                            synchronized(devJoined) { devJoined.add(room) }
                            return@launch
                        }
                    }
                    delay(5000)
                }
            } finally {
                synchronized(ensuring) { ensuring.remove(room) }
            }
        }
    }

    /**
     * Called by the chat of MY support room every time its messages change. When the last message is mine and nobody answered it
     * yet, the app answers it (a moment later, so an album of several files gets ONE answer).
     */
    suspend fun maybeAnswer(roomId: String, uid: String, msgs: List<ChatMessage>, loaded: Boolean) {
        if (!loaded) return
        val last = msgs.lastOrNull() ?: return
        if (last.uid != uid) return                                   // the app or the developer already wrote after me
        retryDeveloperInBackground(uid)                               // the developer must be inside, or he never gets my complaint
        val now = System.currentTimeMillis()
        if (last.createdAtMs > 0 && now - last.createdAtMs > 120_000) return   // old message: do not answer it now
        // not more than 12 answers in 10 minutes
        if (msgs.count { isBot(it.uid) && now - it.createdAtMs < 600_000 } >= 12) return
        delay(1500)                                                   // cancelled (and started again) if something new arrives
        synchronized(answered) { if (!answered.add(last.id)) return }
        val history = buildHistory(uid, msgs)
        scope.launch {
            var reply = generate(history)
            if (reply == null) {
                // no model answered: write the canned answer ONCE (never the same text twice in a row)
                if (msgs.lastOrNull { isBot(it.uid) }?.text?.startsWith(FALLBACK) == true) {
                    synchronized(answered) { answered.remove(last.id) }
                    return@launch
                }
                reply = if (SHOW_AI_ERROR && lastError != null) FALLBACK + "\n\n[AI error] " + lastError else FALLBACK
            }
            runCatching {
                val ref = FirebaseDatabase.getInstance().getReference("chats").child(roomId).child("messages").push()
                ref.setValue(
                    mapOf(
                        "uid" to BOT_UID,
                        "name" to "Duties",
                        "text" to reply.take(1500),
                        "createdAt" to ServerValue.TIMESTAMP
                    )
                ).await()
            }.onFailure { synchronized(answered) { answered.remove(last.id) } }   // try again at the next change
        }
    }

    /**
     * The conversation as turns: the user's messages = "user", the app's / developer's = "model". Neighbours of the same side are
     * joined, and it starts and ends with the user (what the model needs).
     */
    private fun buildHistory(uid: String, msgs: List<ChatMessage>): List<Content> {
        val turns = ArrayList<Pair<Boolean, String>>()   // (fromUser, text)
        for (m in msgs.takeLast(16)) {
            val fromUser = m.uid == uid
            val body = when (m.kind) {
                "image" -> "[أرسل صورة] ${m.text}"
                "video" -> "[أرسل فيديو] ${m.text}"
                "audio" -> "[أرسل رسالة صوتية]"
                else -> m.text
            }.take(800).ifBlank { "..." }
            val text = if (!fromUser && !isBot(m.uid)) "(المطوّر): $body" else body
            if (turns.isNotEmpty() && turns.last().first == fromUser) {
                turns[turns.size - 1] = fromUser to (turns.last().second + "\n" + text)
            } else turns.add(fromUser to text)
        }
        while (turns.isNotEmpty() && !turns.first().first) turns.removeAt(0)
        return turns.map { (fromUser, line) -> content(if (fromUser) "user" else "model") { text(line) } }
    }
}
