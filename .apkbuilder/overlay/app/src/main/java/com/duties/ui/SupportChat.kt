package com.duties.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.duties.R
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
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
 * "الدعم والشكاوي" (Support): a chat between the user and the APP itself. No Worker is needed.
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

    /** The Firebase AI model that writes the answers. If Firebase says it is retired, put its newer name here. */
    private const val MODEL = "gemini-2.5-flash"

    private const val FALLBACK =
        "وصلتنا رسالتك وتم تحويلها إلى المطوّر. سنراجع طلبك ونعمل على حل المشكلة بأقرب وقت."

    private const val SYSTEM = """أنت الدعم الفني لتطبيق Duties (تطبيق محادثات وقنوات لتنظيم الواجبات والمواعيد مع الأصدقاء والزملاء).
المستخدم يراسل التطبيق نفسه ليقدّم مشكلة أو شكوى أو طلباً.
- ردّ بنفس لغة المستخدم ولهجته (إن كتب بالعراقي فردّ ببساطة وبأسلوب ودّي قريب منه).
- ردّ قصير: جملتان أو ثلاث فقط.
- أخبره أن رسالته وصلت وأنها حُوّلت إلى المطوّر وأنه سيتم حل مشكلته أو مراجعة طلبه.
- لا تعِد بوقت محدد، ولا تخترع ميزات أو حلولاً لا تعرفها. إن كانت المشكلة بسيطة وواضحة يمكنك اقتراح خطوة واحدة فقط (مثل إغلاق التطبيق وفتحه من جديد).
- اطلب تفصيلاً إضافياً أو صورة للمشكلة فقط إذا كانت رسالته غير واضحة.
- لا تستخدم تنسيق Markdown."""

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val answered = HashSet<String>()

    private val model by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = MODEL,
            systemInstruction = content { text(SYSTEM) }
        )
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
    private suspend fun developerUid(): String? {
        devUidCache?.let { return it }
        val uid = runCatching {
            withTimeoutOrNull(4000) {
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

    /**
     * Makes sure my support room exists: me = owner + member, and the developer = member + supervisor (so he receives the
     * notifications and can answer). Safe to call every time. Waits 5 s at most.
     */
    suspend fun ensureRoom(uid: String): Boolean = runCatching {
        val dev = developerUid()
        val m = HashMap<String, Any?>()
        m["owner"] = uid
        m["public"] = false
        m["members/$uid"] = true
        if (dev != null && dev != uid) {
            m["members/$dev"] = true
            m["admins/$dev"] = true
        }
        withTimeoutOrNull(5000) {
            FirebaseDatabase.getInstance().getReference("chats").child(roomId(uid)).updateChildren(m).await()
            true
        } ?: false
    }.getOrDefault(false)

    /**
     * Called by the chat of MY support room every time its messages change. When the last message is mine and nobody answered it
     * yet, the app answers it (a moment later, so an album of several files gets ONE answer).
     */
    suspend fun maybeAnswer(roomId: String, uid: String, msgs: List<ChatMessage>, loaded: Boolean) {
        if (!loaded) return
        val last = msgs.lastOrNull() ?: return
        if (last.uid != uid) return                                   // the app or the developer already wrote after me
        val now = System.currentTimeMillis()
        if (last.createdAtMs > 0 && now - last.createdAtMs > 120_000) return   // old message: do not answer it now
        // not more than 8 answers in 10 minutes
        if (msgs.count { isBot(it.uid) && now - it.createdAtMs < 600_000 } >= 8) return
        delay(1500)                                                   // cancelled (and started again) if something new arrives
        synchronized(answered) { if (!answered.add(last.id)) return }
        val prompt = buildPrompt(uid, msgs)
        scope.launch {
            val reply = runCatching { model.generateContent(prompt).text }.getOrNull()?.trim()
                .takeUnless { it.isNullOrEmpty() } ?: FALLBACK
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

    private fun buildPrompt(uid: String, msgs: List<ChatMessage>): String {
        val tail = msgs.takeLast(8).joinToString("\n") { m ->
            val who = when {
                m.uid == uid -> "المستخدم"
                isBot(m.uid) -> "الدعم"
                else -> "المطوّر"
            }
            val body = when (m.kind) {
                "image" -> "[أرسل صورة] ${m.text}"
                "video" -> "[أرسل فيديو] ${m.text}"
                "audio" -> "[أرسل رسالة صوتية]"
                else -> m.text
            }
            "$who: ${body.take(600)}"
        }
        return "آخر رسائل المحادثة:\n$tail\n\nاكتب ردّ الدعم على آخر رسالة من المستخدم."
    }
}
