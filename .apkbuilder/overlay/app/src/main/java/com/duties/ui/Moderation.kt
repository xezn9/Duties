package com.duties.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.duties.Push
import com.duties.R
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Moderation.kt — reporting a channel, and the 3-day block that follows a confirmed violation.
 *
 *   reports/{channelId}/{myUid} = { reason, createdAt }      written by the person who reports (database.rules.json checks that he is an
 *                                                            ordinary member, not the owner / a supervisor, and that he reports once)
 *   chats/{channelId}/block     = { until, at, categories }  written ONLY by the Worker (push-worker/worker.js, /report) after it verified
 *                                                            the reports and the content of the channel. Nobody can write it from the app.
 *
 * While  now < block.until  the database refuses to create messages (and media pieces) in that chat — the rules do it, so a
 * modified app can not skip it. [ChannelBlockState] only listens to the block so the chat can show a note instead of the writing bar.
 */

/** Reasons shown in the report sheet. [key] is what is saved in the database (the rules accept only these). */
internal enum class ReportReason(val key: String, val label: Int, val hint: Int) {
    Violence("violence", R.string.report_violence, R.string.report_violence_hint),
    Abuse("abuse", R.string.report_abuse, R.string.report_abuse_hint),
    Sexual("sexual", R.string.report_sexual, R.string.report_sexual_hint),
    Hate("hate", R.string.report_hate, R.string.report_hate_hint),
    Child("child", R.string.report_child, R.string.report_child_hint),
    Scam("scam", R.string.report_scam, R.string.report_scam_hint),
    Spam("spam", R.string.report_spam, R.string.report_spam_hint),
    Other("other", R.string.report_other, R.string.report_other_hint)
}

internal enum class ReportUi { Idle, Sending, Done, Already, Failed }

internal object ChannelReports {
    /**
     * Saves my report, then asks the Worker to check it. The report stays in the database even if the Worker is not reachable
     * right now: the next report of anybody about the same channel makes the Worker look at all of them.
     */
    suspend fun report(channelId: String, uid: String, reason: ReportReason): ReportUi {
        return try {
            val ref = FirebaseDatabase.getInstance().getReference("reports").child(channelId).child(uid)
            val existing = withTimeoutOrNull(8000) { ref.get().await() } ?: return ReportUi.Failed
            if (existing.exists()) {
                Push.reviewServer(channelId)     // maybe the Worker never got it the first time
                return ReportUi.Already
            }
            val saved = withTimeoutOrNull(10000) {
                ref.setValue(mapOf("reason" to reason.key, "createdAt" to ServerValue.TIMESTAMP)).await()
                true
            }
            if (saved != true) return ReportUi.Failed
            Push.reviewServer(channelId)
            ReportUi.Done
        } catch (e: Exception) {
            ReportUi.Failed
        }
    }
}

/** Listens to chats/{channelId}/block and to the server clock, so the phone's own clock can not be used to cheat or to be wrong. */
internal class ChannelBlockState(private val channelId: String) {
    /** When the block ends (server time, ms). 0 = no block. */
    var until by mutableLongStateOf(0L)
        private set

    private var offset = 0L
    private val db = FirebaseDatabase.getInstance()
    private val blockRef = db.getReference("chats").child(channelId).child("block").child("until")
    private val offsetRef = db.getReference(".info/serverTimeOffset")

    private val blockListener = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            until = (snapshot.value as? Number)?.toLong() ?: 0L
        }
        override fun onCancelled(error: DatabaseError) {}
    }
    private val offsetListener = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            offset = (snapshot.value as? Number)?.toLong() ?: 0L
        }
        override fun onCancelled(error: DatabaseError) {}
    }

    fun start() {
        offsetRef.addValueEventListener(offsetListener)
        blockRef.addValueEventListener(blockListener)
    }

    fun stop() {
        offsetRef.removeEventListener(offsetListener)
        blockRef.removeEventListener(blockListener)
    }

    fun serverNow(): Long = System.currentTimeMillis() + offset

    /** Milliseconds left of the block (0 = not blocked). */
    fun remaining(): Long = (until - serverNow()).coerceAtLeast(0L)
}
