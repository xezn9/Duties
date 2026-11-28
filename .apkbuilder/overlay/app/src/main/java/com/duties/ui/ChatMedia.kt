package com.duties.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import com.duties.R
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

/*
 * ChatMedia.kt — pictures and videos in the chat (sent from the clip button inside the writing bar).
 *
 * The project has no Firebase Storage, so the files go into the Realtime Database, the same way the GIF banners do:
 *
 *   chats/{cid}/messages/{mid} = { uid, name, text, createdAt,                 <- the normal message (text = "📷 صورة" / "🎬 فيديو",
 *                                  kind, w, h, thumb, chunks, size, dur }         so push notifications show it too)
 *   chatMedia/{cid}/{mid}/{0..n} = base64 text of each piece of the file (512 KB of text each)
 *
 * The message carries only a tiny preview (thumb, ~10 KB) so the list stays light. The full file is downloaded when the
 * person taps it, and is kept in the cache folder of the phone.
 */

internal object ChatMedia {
    /** 384 KB of file = exactly 512 KB of base64 (a multiple of 3 bytes, so every piece can be decoded alone). */
    const val CHUNK_RAW = 393216
    const val MAX_VIDEO = 8 * 1024 * 1024
    /** A voice message of 5 minutes is about 1.2 MB (AAC, 32 kbps); this is only a safety limit. */
    const val MAX_VOICE = 3 * 1024 * 1024
    private const val MAX_IMAGE_SIDE = 1280
    private const val THUMB_SIDE = 240

    enum class Result { OK, TOO_BIG, FAILED }

    /** Lives longer than the chat screen: an upload keeps going if the person leaves the chat. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun db() = FirebaseDatabase.getInstance()

    // ------------------------------------------------------------------ sending

    /** One picture / video that went up: the fields of its message (the caller adds uid, name, text, time and writes it). */
    private class Uploaded(
        val result: Result,
        val fields: HashMap<String, Any?>? = null,
        val video: Boolean = false
    )

    /** Most files in one album (the same limit as the in-app picker). */
    const val MAX_ALBUM = 10

    suspend fun send(
        ctx: Context,
        channelId: String,
        channelName: String,
        uid: String,
        senderName: String,
        uri: Uri,
        reply: ReplyRef? = null,
        onProgress: (Float) -> Unit
    ): Result = try {
        sendInner(ctx, channelId, channelName, uid, senderName, uri, reply, onProgress)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        Result.FAILED
    }

    private suspend fun sendInner(
        ctx: Context,
        channelId: String,
        channelName: String,
        uid: String,
        senderName: String,
        uri: Uri,
        reply: ReplyRef?,
        onProgress: (Float) -> Unit
    ): Result {
        val msgRef = db().getReference("chats").child(channelId).child("messages").push()
        val mid = msgRef.key ?: return Result.FAILED
        val up = uploadFile(ctx, channelId, mid, uri, onProgress)
        if (up.result != Result.OK) return up.result
        val map = up.fields ?: return Result.FAILED
        map["uid"] = uid
        map["name"] = senderName
        map["text"] = ctx.getString(if (up.video) R.string.chat_media_video else R.string.chat_media_image)
        map["createdAt"] = ServerValue.TIMESTAMP
        if (reply != null) for ((k, v) in reply.fields()) map[k] = v
        val ok = withTimeoutOrNull(30_000) {
            msgRef.setValue(map).await()
            true
        } ?: false
        if (!ok) return Result.FAILED
        onProgress(1f)
        com.duties.Push.notifyServer(channelId, mid, channelName)
        return Result.OK
    }

    /**
     * Several pictures / videos as ONE album. Every file goes up first (its pieces in chatMedia), then the messages of all
     * of them are written in a single multi-path write: they reach everybody at the same moment, and they share a "group"
     * so the chat draws them as one bubble. Nothing is written if one of the files fails.
     */
    suspend fun sendAlbum(
        ctx: Context,
        channelId: String,
        channelName: String,
        uid: String,
        senderName: String,
        uris: List<Uri>,
        reply: ReplyRef? = null,
        onProgress: (Float) -> Unit
    ): Result = try {
        sendAlbumInner(ctx, channelId, channelName, uid, senderName, uris, reply, onProgress)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        Result.FAILED
    }

    private suspend fun sendAlbumInner(
        ctx: Context,
        channelId: String,
        channelName: String,
        uid: String,
        senderName: String,
        uris: List<Uri>,
        reply: ReplyRef?,
        onProgress: (Float) -> Unit
    ): Result {
        val msgs = db().getReference("chats").child(channelId).child("messages")
        val n = uris.size
        if (n < 2) return Result.FAILED
        val group = msgs.push().key ?: return Result.FAILED
        // the ids are made now, in order: the push ids grow, so the album keeps its order in the list
        val mids = ArrayList<String>()
        for (i in 0 until n) mids.add(msgs.push().key ?: return Result.FAILED)
        val label = ctx.getString(R.string.chat_media_album, n)
        val update = HashMap<String, Any?>()
        for (i in 0 until n) {
            val up = uploadFile(ctx, channelId, mids[i], uris[i]) { p -> onProgress(0.97f * (i + p) / n) }
            if (up.result != Result.OK) return up.result
            val f = up.fields ?: return Result.FAILED
            f["uid"] = uid
            f["name"] = senderName
            f["text"] = label
            f["createdAt"] = ServerValue.TIMESTAMP
            f["group"] = group
            f["gi"] = i
            f["gn"] = n
            // the reply is written on the first file of the album (the bubble shows it from there)
            if (i == 0 && reply != null) for ((k, v) in reply.fields()) f[k] = v
            update[mids[i]] = f
        }
        val ok = withTimeoutOrNull(40_000) {
            msgs.updateChildren(update).await()
            true
        } ?: false
        if (!ok) return Result.FAILED
        onProgress(1f)
        // one push notification for the whole album (its text is "N files")
        com.duties.Push.notifyServer(channelId, mids[0], channelName)
        return Result.OK
    }

    /**
     * A voice message: the recorded .m4a goes up in pieces under chatMedia/{channelId}/{mid} (like a video), then the message
     * is written with kind = "audio", the length (dur) and the shape of the sound (wave, one digit per bar).
     */
    suspend fun sendVoice(
        ctx: Context,
        channelId: String,
        channelName: String,
        uid: String,
        senderName: String,
        file: File,
        durMs: Long,
        wave: String,
        reply: ReplyRef? = null,
        onProgress: (Float) -> Unit
    ): Result = try {
        sendVoiceInner(ctx, channelId, channelName, uid, senderName, file, durMs, wave, reply, onProgress)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        Result.FAILED
    }

    private suspend fun sendVoiceInner(
        ctx: Context,
        channelId: String,
        channelName: String,
        uid: String,
        senderName: String,
        file: File,
        durMs: Long,
        wave: String,
        reply: ReplyRef?,
        onProgress: (Float) -> Unit
    ): Result {
        val total = file.length()
        if (total <= 0L) return Result.FAILED
        if (total > MAX_VOICE) return Result.TOO_BIG
        val msgRef = db().getReference("chats").child(channelId).child("messages").push()
        val mid = msgRef.key ?: return Result.FAILED
        val mediaRef = db().getReference("chatMedia").child(channelId).child(mid)
        val chunks = ((total + CHUNK_RAW - 1) / CHUNK_RAW).toInt()
        onProgress(0.03f)
        file.inputStream().use { ins ->
            val buf = ByteArray(CHUNK_RAW)
            for (i in 0 until chunks) {
                var n = 0
                while (n < CHUNK_RAW) {
                    val r = ins.read(buf, n, CHUNK_RAW - n)
                    if (r < 0) break
                    n += r
                }
                if (n == 0) return Result.FAILED
                val s = Base64.encodeToString(buf, 0, n, Base64.NO_WRAP)
                val ok = withTimeoutOrNull(60_000) {
                    mediaRef.child(i.toString()).setValue(s).await()
                    true
                } ?: false
                if (!ok) return Result.FAILED
                onProgress(0.05f + 0.9f * (i + 1f) / chunks)
            }
        }
        // my own copy: it plays at once and is never downloaded again
        runCatching { file.copyTo(mediaFile(ctx, mid, "m4a"), overwrite = true) }
        val map = hashMapOf<String, Any?>(
            "kind" to "audio",
            "chunks" to chunks,
            "size" to total,
            "dur" to durMs,
            "wave" to wave.take(64),
            "uid" to uid,
            "name" to senderName,
            "text" to ctx.getString(R.string.chat_media_voice),
            "createdAt" to ServerValue.TIMESTAMP
        )
        if (reply != null) for ((k, v) in reply.fields()) map[k] = v
        val ok = withTimeoutOrNull(30_000) {
            msgRef.setValue(map).await()
            true
        } ?: false
        if (!ok) return Result.FAILED
        onProgress(1f)
        com.duties.Push.notifyServer(channelId, mid, channelName)
        return Result.OK
    }

    /** Uploads the file of [uri] (pieces under chatMedia/{channelId}/{mid}) and returns the fields of its message. */
    private suspend fun uploadFile(
        ctx: Context,
        channelId: String,
        mid: String,
        uri: Uri,
        onProgress: (Float) -> Unit
    ): Uploaded {
        val cr = ctx.contentResolver
        val video = cr.getType(uri).orEmpty().startsWith("video")
        val mediaRef = db().getReference("chatMedia").child(channelId).child(mid)

        var w = 0
        var h = 0
        var durMs = 0L
        var thumb = ""
        var chunks = 0
        var total = 0L

        suspend fun putChunk(i: Int, raw: ByteArray, off: Int, len: Int): Boolean {
            val s = Base64.encodeToString(raw, off, len, Base64.NO_WRAP)
            return withTimeoutOrNull(60_000) {
                mediaRef.child(i.toString()).setValue(s).await()
                true
            } ?: false
        }

        onProgress(0.02f)
        if (!video) {
            val bmp = decodeScaled(ctx, uri, MAX_IMAGE_SIDE) ?: return Uploaded(Result.FAILED)
            w = bmp.width
            h = bmp.height
            var q = 82
            var bytes = jpeg(bmp, q)
            while (bytes.size > 3_000_000 && q > 40) {
                q -= 12
                bytes = jpeg(bmp, q)
            }
            thumb = thumbOf(bmp)
            total = bytes.size.toLong()
            runCatching { mediaFile(ctx, mid, "jpg").writeBytes(bytes) }       // my own copy: never downloaded again
            chunks = (bytes.size + CHUNK_RAW - 1) / CHUNK_RAW
            for (i in 0 until chunks) {
                val off = i * CHUNK_RAW
                if (!putChunk(i, bytes, off, min(CHUNK_RAW, bytes.size - off))) return Uploaded(Result.FAILED)
                onProgress(0.05f + 0.9f * (i + 1f) / chunks)
            }
        } else {
            val declared = runCatching { cr.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
            if (declared > MAX_VIDEO) return Uploaded(Result.TOO_BIG)
            // the preview picture, the size and the length of the video
            runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(ctx, uri)
                    durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val frame = r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (frame != null) {
                        w = frame.width
                        h = frame.height
                        thumb = thumbOf(frame)
                    }
                } finally {
                    runCatching { r.release() }
                }
            }
            val input = cr.openInputStream(uri) ?: return Uploaded(Result.FAILED)
            // my own copy is written while the video goes up, and it is thrown away if the sending fails
            val mine = mediaFile(ctx, mid, "mp4")
            val mineTmp = File(mine.parentFile, mine.name + ".tmp")
            var mineOut: java.io.OutputStream? = runCatching { mineTmp.outputStream() }.getOrNull()
            var finished = false
            var failure: Result? = null
            try {
                input.use { ins ->
                    val buf = ByteArray(CHUNK_RAW)
                    var i = 0
                    while (true) {
                        var n = 0
                        while (n < CHUNK_RAW) {
                            val r = ins.read(buf, n, CHUNK_RAW - n)
                            if (r < 0) break
                            n += r
                        }
                        if (n == 0) break
                        total += n
                        if (total > MAX_VIDEO) {
                            failure = Result.TOO_BIG
                            break
                        }
                        if (!putChunk(i, buf, 0, n)) {
                            failure = Result.FAILED
                            break
                        }
                        mineOut?.let { o -> runCatching { o.write(buf, 0, n) }.onFailure { mineOut = null } }
                        i++
                        onProgress(if (declared > 0) min(0.95f, 0.05f + 0.9f * total / declared) else min(0.95f, 0.05f + 0.1f * i))
                        if (n < CHUNK_RAW) break
                    }
                    chunks = i
                }
                finished = failure == null
            } finally {
                runCatching { mineOut?.close() }
                if (finished && mineOut != null) {
                    if (!mineTmp.renameTo(mine)) { mine.delete(); mineTmp.renameTo(mine) }
                } else mineTmp.delete()
            }
            failure?.let { return Uploaded(it) }
        }
        if (chunks <= 0) return Uploaded(Result.FAILED)

        val map = hashMapOf<String, Any?>(
            "kind" to if (video) "video" else "image",
            "chunks" to chunks,
            "size" to total,
            "w" to w,
            "h" to h
        )
        if (thumb.isNotEmpty()) map["thumb"] = thumb
        if (durMs > 0) map["dur"] = durMs
        return Uploaded(Result.OK, map, video)
    }

    // ------------------------------------------------------------------ pictures

    /** Decodes [uri] to at most [maxSide] px on the long side, turned the right way up (EXIF), on a white ground if it has transparency. */
    private fun decodeScaled(ctx: Context, uri: Uri, maxSide: Int): Bitmap? {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val deg = runCatching { cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } }.getOrNull() ?: 0
        val scale = min(1f, maxSide.toFloat() / max(raw.width, raw.height))
        var out = raw
        if (deg != 0 || scale < 1f) {
            val m = Matrix()
            if (deg != 0) m.postRotate(deg.toFloat())
            if (scale < 1f) m.postScale(scale, scale)
            out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        }
        if (out.hasAlpha()) {
            val flat = Bitmap.createBitmap(out.width, out.height, Bitmap.Config.ARGB_8888)
            val c = AndroidCanvas(flat)
            c.drawColor(AndroidColor.WHITE)
            c.drawBitmap(out, 0f, 0f, null)
            out = flat
        }
        return out
    }

    private fun jpeg(b: Bitmap, quality: Int): ByteArray {
        val o = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, quality, o)
        return o.toByteArray()
    }

    /** About 240 px JPEG as base64 text (roughly 8-15 KB). */
    private fun thumbOf(src: Bitmap): String {
        val s = min(1f, THUMB_SIDE.toFloat() / max(src.width, src.height))
        val t = if (s < 1f) Bitmap.createScaledBitmap(src, max(1, (src.width * s).toInt()), max(1, (src.height * s).toInt()), true) else src
        return Base64.encodeToString(jpeg(t, 70), Base64.NO_WRAP)
    }

    // ------------------------------------------------------------------ receiving

    /**
     * Where the picture / video of a message is kept ON THE PHONE. It is the app's own folder (not the cache), so Android
     * never clears it by itself: a file is downloaded once, and every later open is instant and works without internet.
     * The files that this person sent himself are saved here too while they are uploaded (nothing to download for them).
     */
    private fun mediaFile(ctx: Context, id: String, ext: String): File {
        val dir = File(ctx.filesDir, "chat_media").apply { mkdirs() }
        return File(dir, id.filter { it.isLetterOrDigit() || it == '_' || it == '-' } + "." + ext)
    }

    /** The saved file of [m] if it is already on this phone (no network). */
    fun localFile(ctx: Context, m: ChatMessage): File? =
        mediaFile(ctx, m.id, extOf(m.kind)).takeIf { it.exists() && it.length() > 0 }

    /** The extension of the saved file: video = mp4, voice message = m4a, picture = jpg. */
    private fun extOf(kind: String?): String = when (kind) {
        "video" -> "mp4"
        "audio" -> "m4a"
        else -> "jpg"
    }

    /** Saves a video that is in the app's folder into the phone's gallery (Movies/Duties). */
    suspend fun saveVideoToGallery(ctx: Context, file: File, name: String): Boolean = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = ctx.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Duties")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                if (uri == null) false else {
                    val written = try {
                        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
                    } catch (_: Exception) {
                        false
                    }
                    if (written) {
                        resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                    } else resolver.delete(uri, null, null)
                    written
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Duties")
                dir.mkdirs()
                val dest = File(dir, "$name.mp4")
                file.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), arrayOf("video/mp4"), null)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /** Downloads the pieces of the file of [m] into the cache folder (or returns the copy that is already there). Null = failed. */
    suspend fun fetchFile(ctx: Context, channelId: String, m: ChatMessage, onProgress: (Float) -> Unit = {}): File? =
        withContext(Dispatchers.IO) {
            localFile(ctx, m)?.let { return@withContext it }
            val f = mediaFile(ctx, m.id, extOf(m.kind))
            if (m.chunks <= 0) return@withContext null
            val tmp = File(f.parentFile, f.name + ".tmp")
            var ok = false
            try {
                val ref = db().getReference("chatMedia").child(channelId).child(m.id)
                tmp.outputStream().use { out ->
                    for (i in 0 until m.chunks) {
                        val s = withTimeoutOrNull(60_000) {
                            ref.child(i.toString()).get().await().getValue(String::class.java)
                        } ?: return@use
                        out.write(Base64.decode(s, Base64.NO_WRAP))
                        onProgress((i + 1f) / m.chunks)
                        if (i == m.chunks - 1) ok = true
                    }
                }
                if (ok) {
                    if (!tmp.renameTo(f)) {
                        f.delete()
                        ok = tmp.renameTo(f)
                    }
                }
            } catch (e: CancellationException) {
                tmp.delete()
                throw e
            } catch (_: Exception) {
                ok = false
            }
            if (!ok) tmp.delete()
            if (ok) f else null
        }

    suspend fun loadImage(ctx: Context, channelId: String, m: ChatMessage): Bitmap? {
        val f = fetchFile(ctx, channelId, m) ?: return null
        return withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.absolutePath) }
    }
}

// ====================================================================== UI

private fun durText(ms: Long): String {
    val s = (ms / 1000).toInt()
    return (s / 60).toString() + ":" + (s % 60).toString().padStart(2, '0')
}

/** The preview inside a message bubble: the small picture, with a play button and the length on a video. Tap = open it. */
@Composable
internal fun MediaThumb(m: ChatMessage, onLongPress: () -> Unit = {}, onClick: () -> Unit) {
    val bmp = remember(m.id, m.thumb) { m.thumb?.let { decodeUserPhoto(it) } }
    val ratio = if (m.w > 0 && m.h > 0) (m.w.toFloat() / m.h).coerceIn(0.6f, 1.8f) else 1f
    Box(
        Modifier
            .width(240.dp)
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFE3E6EC))
            .pointerInput(m.id) { detectTapGestures(onTap = { onClick() }, onLongPress = { onLongPress() }) }
    ) {
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (m.kind == "video") {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(52.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(R.drawable.ic_play, Color.White, 28.dp) }
            if (m.durMs > 0) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    BasicText(durText(m.durMs), style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- album (several files sent together)

/** How many cells in each row of an album bubble, by the number of files. */
private val ALBUM_ROWS: Map<Int, List<Int>> = mapOf(
    2 to listOf(2), 3 to listOf(1, 2), 4 to listOf(2, 2), 5 to listOf(2, 3), 6 to listOf(3, 3),
    7 to listOf(1, 3, 3), 8 to listOf(2, 3, 3), 9 to listOf(3, 3, 3), 10 to listOf(2, 3, 3, 2)
)

/** The files of one album drawn as a single block of small pictures (tap one = open it). Same width as [MediaThumb]. */
@Composable
internal fun AlbumThumbs(items: List<ChatMessage>, onLongPress: () -> Unit = {}, onClick: (ChatMessage) -> Unit) {
    val sizes = ALBUM_ROWS[items.size] ?: run {
        val l = ArrayList<Int>()
        var left = items.size
        while (left > 0) {
            val k = min(3, left)
            l.add(k)
            left -= k
        }
        l
    }
    val gap = 2.dp
    Column(
        Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(16.dp)),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        var start = 0
        for (k in sizes) {
            val rowItems = items.subList(start, start + k)
            start += k
            val rowH = when (k) {
                1 -> 160.dp
                2 -> 120.dp
                else -> 80.dp
            }
            Row(
                Modifier.fillMaxWidth().height(rowH),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                for (m in rowItems) AlbumCell(m, k, Modifier.weight(1f).fillMaxHeight(), onLongPress, onClick)
            }
        }
    }
}

@Composable
private fun AlbumCell(m: ChatMessage, perRow: Int, modifier: Modifier, onLongPress: () -> Unit, onClick: (ChatMessage) -> Unit) {
    val bmp = remember(m.id, m.thumb) { m.thumb?.let { decodeUserPhoto(it) } }
    Box(
        modifier
            .background(Color(0xFFE3E6EC))
            .pointerInput(m.id) { detectTapGestures(onTap = { onClick(m) }, onLongPress = { onLongPress() }) }
    ) {
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (m.kind == "video") {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(if (perRow >= 3) 30.dp else 40.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(R.drawable.ic_play, Color.White, if (perRow >= 3) 18.dp else 24.dp) }
            if (m.durMs > 0 && perRow < 3) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    BasicText(durText(m.durMs), style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium))
                }
            }
        }
    }
}

private fun clock(ms: Int): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return (t / 60).toString().padStart(2, '0') + ":" + (t % 60).toString().padStart(2, '0')
}

/**
 * Full screen video. The file is downloaded ONCE (with a percentage) and kept on the phone, so the next time it opens at
 * once. The controls are our own (glass buttons, a seek bar, the time): a tap on the video shows / hides them; they hide
 * by themselves only while the video is playing, and stay while it is paused or finished.
 */
@Composable
internal fun VideoPlayerOverlay(channelId: String, m: ChatMessage, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember(m.id) { mutableStateOf(ChatMedia.localFile(ctx, m)) }
    var progress by remember(m.id) { mutableFloatStateOf(0f) }
    var failed by remember(m.id) { mutableStateOf(false) }
    LaunchedEffect(m.id) {
        if (file == null) {
            val f = ChatMedia.fetchFile(ctx, channelId, m) { progress = it }
            if (f == null) failed = true else file = f
        }
    }

    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var posMs by remember { mutableIntStateOf(0) }
    var durMs by remember { mutableIntStateOf(m.durMs.toInt()) }
    var showControls by remember { mutableStateOf(true) }
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    var touchTick by remember { mutableIntStateOf(0) }         // every touch restarts the hide timer

    // the position moves while it plays
    LaunchedEffect(view, playing) {
        val v = view ?: return@LaunchedEffect
        while (isActive) {
            if (dragFrac == null) posMs = v.currentPosition
            delay(200)
        }
    }
    // controls hide 4 s after the last touch, only while playing
    LaunchedEffect(showControls, playing, touchTick, dragFrac) {
        if (showControls && playing && dragFrac == null) {
            delay(4000)
            showControls = false
        }
    }

    fun togglePlay() {
        val v = view ?: return
        touchTick++
        if (v.isPlaying) {
            v.pause()
            playing = false
        } else {
            if (durMs > 0 && v.currentPosition >= durMs - 300) v.seekTo(0)
            v.start()
            playing = true
        }
    }
    fun seekBy(deltaMs: Int) {
        val v = view ?: return
        touchTick++
        val to = (v.currentPosition + deltaMs).coerceIn(0, maxOf(durMs, 0))
        v.seekTo(to)
        posMs = to
    }

    // saving to the gallery (Android 9 and older ask for the storage permission first)
    var saving by remember { mutableStateOf(false) }
    val savedMsg = stringResource(R.string.chat_video_saved)
    val failedMsg = stringResource(R.string.chat_video_save_failed)
    val permMsg = stringResource(R.string.image_need_permission)
    fun doSave() {
        val f = file ?: return
        if (saving) return
        saving = true
        scope.launch {
            val ok = ChatMedia.saveVideoToGallery(ctx, f, "Duties_" + System.currentTimeMillis())
            saving = false
            Toast.makeText(ctx, if (ok) savedMsg else failedMsg, Toast.LENGTH_SHORT).show()
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) doSave() else Toast.makeText(ctx, permMsg, Toast.LENGTH_LONG).show()
    }
    fun save() {
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) permLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else doSave()
    }

    BackHandler(onBack = onDismiss)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val f = file
            if (f != null) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        VideoView(c).apply {
                            setVideoPath(f.absolutePath)
                            setOnPreparedListener { mp ->
                                if (mp.duration > 0) durMs = mp.duration
                                ready = true
                                start()
                                playing = true
                            }
                            setOnCompletionListener {
                                playing = false
                                showControls = true
                            }
                            view = this
                        }
                    },
                    onRelease = {
                        it.stopPlayback()
                        view = null
                    }
                )
                // the tap layer: show / hide the controls
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures(onTap = { showControls = !showControls; touchTick++ }) }
                )
            } else {
                // downloading: only the first time (afterwards the video is on the phone)
                BasicText(
                    if (failed) stringResource(R.string.chat_media_load_failed)
                    else stringResource(R.string.chat_media_loading) + " " + (progress * 100).toInt() + "%",
                    modifier = Modifier.align(Alignment.Center),
                    style = TextStyle(color = Color.White, fontSize = 15.sp)
                )
            }

            // top: close (left) and save to the gallery (right)
            AnimatedVisibility(
                visible = showControls || f == null,
                modifier = Modifier.align(Alignment.TopCenter),
                enter = fadeIn(), exit = fadeOut()
            ) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(R.drawable.ic_close, Color.White, 22.dp) }
                    Spacer(Modifier.weight(1f))
                    if (f != null) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .pointerInput(Unit) { detectTapGestures(onTap = { save() }) },
                            contentAlignment = Alignment.Center
                        ) { GlyphIcon(R.drawable.ic_download, Color.White, 22.dp) }
                    }
                }
            }

            // bottom: seek bar + time, rewind / play / forward
            AnimatedVisibility(
                visible = showControls && f != null && ready,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(), exit = fadeOut()
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .background(Color(0xFF1C1C1E).copy(alpha = 0.82f), RoundedCornerShape(28.dp))
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    androidx.compose.foundation.layout.Column {
                        val shown = dragFrac?.let { (it * durMs).toInt() } ?: posMs
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(clock(shown), style = TextStyle(color = Color.White, fontSize = 12.sp))
                            var barW by remember { mutableIntStateOf(1) }
                            val frac = dragFrac ?: if (durMs > 0) (posMs.toFloat() / durMs).coerceIn(0f, 1f) else 0f
                            val accent = AppAccent.pick(Color(0xFFFF9A2E))
                            Canvas(
                                Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .padding(horizontal = 10.dp)
                                    .onSizeChanged { barW = max(1, it.width) }
                                    .pointerInput(durMs) {
                                        detectTapGestures { o ->
                                            val v = view ?: return@detectTapGestures
                                            val to = ((o.x / size.width).coerceIn(0f, 1f) * durMs).toInt()
                                            v.seekTo(to)
                                            posMs = to
                                            touchTick++
                                        }
                                    }
                                    .pointerInput(durMs) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { o -> dragFrac = (o.x / size.width).coerceIn(0f, 1f) },
                                            onDragEnd = {
                                                val fr = dragFrac
                                                if (fr != null) {
                                                    val to = (fr * durMs).toInt()
                                                    view?.seekTo(to)
                                                    posMs = to
                                                }
                                                dragFrac = null
                                            },
                                            onDragCancel = { dragFrac = null },
                                            onHorizontalDrag = { change, _ ->
                                                dragFrac = (change.position.x / size.width).coerceIn(0f, 1f)
                                            }
                                        )
                                    }
                            ) {
                                val cy = size.height / 2f
                                val th = 4.dp.toPx()
                                drawRoundRect(
                                    Color.White.copy(alpha = 0.25f),
                                    topLeft = Offset(0f, cy - th / 2),
                                    size = Size(size.width, th),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(th / 2)
                                )
                                drawRoundRect(
                                    accent,
                                    topLeft = Offset(0f, cy - th / 2),
                                    size = Size(size.width * frac, th),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(th / 2)
                                )
                                drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(size.width * frac, cy))
                            }
                            BasicText(clock(durMs), style = TextStyle(color = Color.White, fontSize = 12.sp))
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            Box(
                                Modifier.size(48.dp).pointerInput(Unit) { detectTapGestures(onTap = { seekBy(-10_000) }) },
                                contentAlignment = Alignment.Center
                            ) { GlyphIcon(R.drawable.ic_rewind, Color.White, 28.dp) }
                            Spacer(Modifier.width(22.dp))
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .background(Color.White.copy(alpha = 0.18f), CircleShape)
                                    .pointerInput(Unit) { detectTapGestures(onTap = { togglePlay() }) },
                                contentAlignment = Alignment.Center
                            ) { GlyphIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, Color.White, 32.dp) }
                            Spacer(Modifier.width(22.dp))
                            Box(
                                Modifier.size(48.dp).pointerInput(Unit) { detectTapGestures(onTap = { seekBy(10_000) }) },
                                contentAlignment = Alignment.Center
                            ) { GlyphIcon(R.drawable.ic_forward, Color.White, 28.dp) }
                        }
                    }
                }
            }
        }
    }
}
