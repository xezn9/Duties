package com.duties.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.math.ceil
import kotlin.math.floor

/**
 * FrostAssets — the pictures of the "app color" background (11 webp layers, 2688 x 1520).
 *
 * They are NOT inside the APK and NOT loaded from the internet while the screen is open (that is what made it
 * lag / break). On the FIRST launch the app downloads ONE zip from GitHub (frost_images.zip, ~10 MB), unpacks it
 * into the app's private folder (filesDir/frost) and from then on everything is read from the phone, offline.
 *
 *  - [start]  : called from DutiesApplication.onCreate. Does nothing when the pictures are already there.
 *  - [status] / [progress] : Compose states, so a screen can show "downloading 40%" if it wants.
 *  - [bitmap] : decodes one picture from the phone, already scaled down to the screen width (a full
 *               2688 x 1520 bitmap is 16 MB of RAM, eleven of them would be 180 MB), with a small memory cache.
 */
object FrostAssets {

    /**
     * The zip on GitHub (the repository must be PUBLIC). It must be the RAW link
     * (raw.githubusercontent.com/<user>/<repo>/<branch>/frost_images.zip), NOT the github.com/.../blob/... page.
     */
    const val ZIP_URL = "https://raw.githubusercontent.com/xezn9/PhotoWebp/main/frost_images.zip"

    /** Change this number when you upload new pictures: the app then downloads them again. */
    private const val VERSION = 1

    /** The files of the zip (name + ".webp"). */
    val NAMES = listOf(
        "sky", "monastery", "stairs", "hall", "monks", "larch",
        "houses", "spruce", "lake", "arch", "flags"
    )

    enum class Status { Idle, Downloading, Ready, Failed }

    var status by mutableStateOf(Status.Idle)
        private set

    /** 0..1 while downloading. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** The last error (for a crash/error report), null when everything is fine. */
    var lastError: String? = null
        private set

    private val running = AtomicBoolean(false)

    private fun dir(ctx: Context) = File(ctx.applicationContext.filesDir, "frost")

    /** True when all the pictures are on the phone (and they are the version this app wants). */
    fun isReady(ctx: Context): Boolean {
        val d = dir(ctx)
        val v = runCatching { File(d, ".version").readText().trim() }.getOrNull()
        if (v != VERSION.toString()) return false
        return NAMES.all { File(d, "$it.webp").let { f -> f.exists() && f.length() > 0 } }
    }

    /** The file of one picture, or null when it is not downloaded yet. */
    fun file(ctx: Context, name: String): File? =
        File(dir(ctx), "$name.webp").takeIf { it.exists() && it.length() > 0 }

    /**
     * Starts the download in the background when the pictures are missing. Safe to call many times
     * (on every launch, and again from the color screen if the first try failed because there was no internet).
     */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (isReady(app)) {
            progress = 1f
            status = Status.Ready
            return
        }
        if (!running.compareAndSet(false, true)) return
        status = Status.Downloading
        progress = 0f
        Thread({
            try {
                var ok = false
                var attempt = 0
                while (!ok && attempt < 3) {
                    attempt++
                    ok = try {
                        download(app)
                        true
                    } catch (e: Throwable) {
                        lastError = e.javaClass.simpleName + ": " + (e.message ?: "")
                        false
                    }
                    if (!ok && attempt < 3) {
                        try {
                            Thread.sleep(2000L * attempt)
                        } catch (_: InterruptedException) {
                        }
                    }
                }
                if (ok) {
                    lastError = null
                    try {
                        FrostScene.warmUp(app)       // decode the pictures now, so the color page opens with the scene already there
                    } catch (_: Throwable) {
                    }
                }
                progress = if (ok) 1f else 0f
                status = if (ok) Status.Ready else Status.Failed
            } finally {
                running.set(false)
            }
        }, "frost-download").apply { isDaemon = true }.start()
    }

    private fun download(app: Context) {
        if (ZIP_URL.contains("USERNAME")) {
            throw IllegalStateException("FrostAssets.ZIP_URL still has USERNAME/REPO: put your GitHub link in FrostAssets.kt")
        }
        // 1) the zip -> cache folder (a ".part" file, so a half download is never used)
        val part = File(app.cacheDir, "frost_images.zip.part")
        val conn = (URL(ZIP_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${conn.responseCode} for $ZIP_URL")
            }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        // download = 85% of the bar, unpacking = the rest
                        progress = if (total > 0) 0.85f * (done.toFloat() / total) else 0.85f * (done / 11_000_000f).coerceAtMost(1f)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }

        // 2) unpack into a temporary folder; only the expected names are taken (nothing can be written elsewhere)
        val tmp = File(app.filesDir, "frost_tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        ZipInputStream(part.inputStream().buffered()).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                val base = entry.name.substringAfterLast('/')
                if (!entry.isDirectory && base.endsWith(".webp") && base.removeSuffix(".webp") in NAMES) {
                    File(tmp, base).outputStream().use { zin.copyTo(it) }
                }
                entry = zin.nextEntry
            }
        }
        val missing = NAMES.filter { File(tmp, "$it.webp").length() <= 0L }
        if (missing.isNotEmpty()) {
            tmp.deleteRecursively()
            throw IOException("the zip has no: " + missing.joinToString())
        }
        File(tmp, ".version").writeText(VERSION.toString())

        // 3) swap the folders (the old pictures, if any, are replaced only now that the new ones are complete)
        val target = dir(app)
        target.deleteRecursively()
        if (!tmp.renameTo(target)) {
            tmp.deleteRecursively()
            throw IOException("could not move the pictures into place")
        }
        part.delete()
    }

    // ---------------------------------------------------------------------------------------------
    // reading a picture
    // ---------------------------------------------------------------------------------------------
    private val cache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /**
     * One picture from the phone, scaled down by a power of two so that it is still at least [targetWidthPx] wide
     * (default 1344 = half of the original, plenty for a phone screen). Null when it is not downloaded yet.
     */
    suspend fun bitmap(ctx: Context, name: String, targetWidthPx: Int = 1344): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val f = file(ctx, name) ?: return@withContext null
            val key = "$name@$targetWidthPx"
            cache.get(key)?.let { return@withContext it.asImageBitmap() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetWidthPx) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeFile(f.path, opts) ?: return@withContext null
            cache.put(key, bmp)
            bmp.asImageBitmap()
        }

    /** A vertical strip of one picture: [bitmap] covers the part x0..x1 (fractions 0..1 of the full picture width). */
    class Region(val bitmap: Bitmap, val x0: Float, val x1: Float)

    /**
     * Decodes ONLY the strip x0f..x1f of a picture (full height). On a phone (portrait) the scene shows just the
     * middle of the 16:9 pictures, so this keeps them at FULL resolution (no blur) with a quarter of the memory.
     * The picture is only reduced (power of two) when it is bigger than needed for [targetHeightPx].
     * Call it from a background thread. Null when the picture is missing.
     */
    fun region(ctx: Context, name: String, x0f: Float, x1f: Float, targetHeightPx: Int): Region? {
        val f = file(ctx, name) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (h / (sample * 2) >= targetHeightPx) sample *= 2
        val px0 = floor(x0f.coerceIn(0f, 1f) * w).toInt().coerceIn(0, w - 1)
        val px1 = ceil(x1f.coerceIn(0f, 1f) * w).toInt().coerceIn(px0 + 1, w)
        @Suppress("DEPRECATION")
        val decoder = BitmapRegionDecoder.newInstance(f.path, false) ?: return null
        try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = decoder.decodeRegion(Rect(px0, 0, px1, h), opts) ?: return null
            return Region(bmp, px0.toFloat() / w, px1.toFloat() / w)
        } finally {
            decoder.recycle()
        }
    }
}
