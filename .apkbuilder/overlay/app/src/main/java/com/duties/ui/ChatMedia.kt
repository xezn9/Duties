package com.duties.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import android.widget.MediaController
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
    private const val MAX_IMAGE_SIDE = 1280
    private const val THUMB_SIDE = 240

    enum class Result { OK, TOO_BIG, FAILED }

    /** Lives longer than the chat screen: an upload keeps going if the person leaves the chat. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun db() = FirebaseDatabase.getInstance()

    // ------------------------------------------------------------------ sending

    suspend fun send(
        ctx: Context,
        channelId: String,
        channelName: String,
        uid: String,
        senderName: String,
        uri: Uri,
        onProgress: (Float) -> Unit
    ): Result = try {
        sendInner(ctx, channelId, channelName, uid, senderName, uri, onProgress)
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
        onProgress: (Float) -> Unit
    ): Result {
        val cr = ctx.contentResolver
        val video = cr.getType(uri).orEmpty().startsWith("video")
        val msgRef = db().getReference("chats").child(channelId).child("messages").push()
        val mid = msgRef.key ?: return Result.FAILED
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
            val bmp = decodeScaled(ctx, uri, MAX_IMAGE_SIDE) ?: return Result.FAILED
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
            chunks = (bytes.size + CHUNK_RAW - 1) / CHUNK_RAW
            for (i in 0 until chunks) {
                val off = i * CHUNK_RAW
                if (!putChunk(i, bytes, off, min(CHUNK_RAW, bytes.size - off))) return Result.FAILED
                onProgress(0.05f + 0.9f * (i + 1f) / chunks)
            }
        } else {
            val declared = runCatching { cr.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
            if (declared > MAX_VIDEO) return Result.TOO_BIG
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
            val input = cr.openInputStream(uri) ?: return Result.FAILED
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
                    if (total > MAX_VIDEO) return Result.TOO_BIG
                    if (!putChunk(i, buf, 0, n)) return Result.FAILED
                    i++
                    onProgress(if (declared > 0) min(0.95f, 0.05f + 0.9f * total / declared) else min(0.95f, 0.05f + 0.1f * i))
                    if (n < CHUNK_RAW) break
                }
                chunks = i
            }
        }
        if (chunks <= 0) return Result.FAILED

        val label = ctx.getString(if (video) R.string.chat_media_video else R.string.chat_media_image)
        val map = hashMapOf<String, Any?>(
            "uid" to uid,
            "name" to senderName,
            "text" to label,
            "createdAt" to ServerValue.TIMESTAMP,
            "kind" to if (video) "video" else "image",
            "chunks" to chunks,
            "size" to total,
            "w" to w,
            "h" to h
        )
        if (thumb.isNotEmpty()) map["thumb"] = thumb
        if (durMs > 0) map["dur"] = durMs
        val ok = withTimeoutOrNull(30_000) {
            msgRef.setValue(map).await()
            true
        } ?: false
        if (!ok) return Result.FAILED
        onProgress(1f)
        com.duties.Push.notifyServer(channelId, mid, channelName)
        return Result.OK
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

    private fun cacheFile(ctx: Context, m: ChatMessage, ext: String): File {
        val dir = File(ctx.cacheDir, "chat_media").apply { mkdirs() }
        return File(dir, m.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' } + "." + ext)
    }

    /** Downloads the pieces of the file of [m] into the cache folder (or returns the copy that is already there). Null = failed. */
    suspend fun fetchFile(ctx: Context, channelId: String, m: ChatMessage, onProgress: (Float) -> Unit = {}): File? =
        withContext(Dispatchers.IO) {
            val ext = if (m.kind == "video") "mp4" else "jpg"
            val f = cacheFile(ctx, m, ext)
            if (f.exists() && f.length() > 0) return@withContext f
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
internal fun MediaThumb(m: ChatMessage, onClick: () -> Unit) {
    val bmp = remember(m.id, m.thumb) { m.thumb?.let { decodeUserPhoto(it) } }
    val ratio = if (m.w > 0 && m.h > 0) (m.w.toFloat() / m.h).coerceIn(0.6f, 1.8f) else 1f
    Box(
        Modifier
            .width(240.dp)
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFE3E6EC))
            .pointerInput(m.id) { detectTapGestures(onTap = { onClick() }) }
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

/** Full screen video: it is downloaded first (with a percentage), then plays with the system controls. */
@Composable
internal fun VideoPlayerOverlay(channelId: String, m: ChatMessage, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var file by remember(m.id) { mutableStateOf<File?>(null) }
    var progress by remember(m.id) { mutableFloatStateOf(0f) }
    var failed by remember(m.id) { mutableStateOf(false) }
    LaunchedEffect(m.id) {
        val f = ChatMedia.fetchFile(ctx, channelId, m) { progress = it }
        if (f == null) failed = true else file = f
    }
    BackHandler(onBack = onDismiss)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
            val f = file
            if (f != null) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        VideoView(c).apply {
                            val mc = MediaController(c)
                            mc.setAnchorView(this)
                            setMediaController(mc)
                            setVideoPath(f.absolutePath)
                            setOnPreparedListener { start() }
                        }
                    },
                    onRelease = { it.stopPlayback() }
                )
            } else {
                BasicText(
                    if (failed) stringResource(R.string.chat_media_load_failed)
                    else stringResource(R.string.chat_media_loading) + " " + (progress * 100).toInt() + "%",
                    modifier = Modifier.align(Alignment.Center),
                    style = TextStyle(color = Color.White, fontSize = 15.sp)
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .size(44.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
                contentAlignment = Alignment.Center
            ) { GlyphIcon(R.drawable.ic_close, Color.White, 22.dp) }
        }
    }
}
