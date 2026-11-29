package com.duties.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

/**
 * ChatWallpapers — the wallpapers of the chats (the "خلفية المحادثة" button of the chat menu).
 *
 * They are NOT inside the APK. While the app is running it downloads ONE zip from GitHub (now.zip, ~2 MB, 5 pictures),
 * unpacks it into the app's private folder (filesDir/chat_wallpapers) and from then on everything is read from the
 * phone, offline. Same idea as FrostAssets.kt.
 *
 *  - [load]   : called from DutiesApplication.onCreate: reads the chosen wallpaper and the pictures already on the phone.
 *  - [start]  : starts the download in the background when the pictures are missing (safe to call many times; the
 *               picker calls it again when it opens, in case the first try failed because there was no internet).
 *  - [names] / [status] / [progress] / [selected] : Compose states, so the picker and the chat change live.
 *  - [select] : the person taps a wallpaper (null = the normal background). It is saved on the phone and it is the
 *               same wallpaper in every chat.
 *  - [bitmap] : decodes one picture from the phone, already scaled down, with a small memory cache.
 *
 * To change the pictures: upload a new now.zip to GitHub (any .jpg / .jpeg / .png / .webp files inside it, 8 at most)
 * and raise [VERSION]: the app then downloads them again.
 */
object ChatWallpapers {

    /**
     * The zip on GitHub (the repository must be PUBLIC). It must be the RAW link
     * (raw.githubusercontent.com/<user>/<repo>/<branch>/now.zip), NOT the github.com/.../blob/... page.
     */
    const val ZIP_URL = "https://raw.githubusercontent.com/xezn9/PhotoWebp/main/now.zip"

    /** Change this number when you upload new pictures: the app then downloads them again. */
    private const val VERSION = 1

    private const val MAX_FILES = 8     // the picker has no scrolling: 8 pictures + the normal background = 3 rows
    private const val MAX_FILE_BYTES = 12L * 1024 * 1024
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    private const val PREFS = "duties_state"
    private const val KEY_SELECTED = "chat_wallpaper"

    enum class Status { Idle, Downloading, Ready, Failed }

    var status by mutableStateOf(Status.Idle)
        private set

    /** 0..1 while downloading. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** The file names of the wallpapers that are on the phone, in a fixed order (empty until they are downloaded). */
    var names by mutableStateOf<List<String>>(emptyList())
        private set

    /** The file name of the chosen wallpaper, or null = the normal background of the chat. */
    var selected by mutableStateOf<String?>(null)
        private set

    /** The last error (for a crash/error report), null when everything is fine. */
    @Volatile var lastError: String? = null
        private set

    private val running = AtomicBoolean(false)
    @Volatile private var loaded = false

    private fun dir(ctx: Context) = File(ctx.applicationContext.filesDir, "chat_wallpapers")

    private fun isImage(f: File): Boolean =
        f.isFile && f.length() > 0 && f.extension.lowercase() in EXTENSIONS && !f.name.startsWith(".")

    /** The pictures on the phone (sorted by name so the order never changes). */
    private fun list(ctx: Context): List<String> = list(dir(ctx))

    /** True when the pictures are on the phone and they are the version this app wants. */
    private fun isReady(ctx: Context): Boolean {
        val v = runCatching { File(dir(ctx), ".version").readText().trim() }.getOrNull()
        return v == VERSION.toString() && list(ctx).isNotEmpty()
    }

    /** Reads the saved choice and the pictures that are already on the phone. Call it once, when the app starts. */
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val app = ctx.applicationContext
        val onPhone = list(app)
        names = onPhone
        // a saved choice whose picture is not there is not used (but it stays saved: it comes back when the picture does)
        selected = savedChoice(app)?.takeIf { it in onPhone }
    }

    private fun savedChoice(app: Context): String? =
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SELECTED, null)

    /** The person's choice: a file name from [names], or null for the normal background. Saved on the phone. */
    fun select(ctx: Context, name: String?) {
        selected = name
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .also { if (name == null) it.remove(KEY_SELECTED) else it.putString(KEY_SELECTED, name) }
            .apply()
    }

    /**
     * Starts the download in the background when the pictures are missing. Safe to call many times
     * (on every launch, and again when the picker opens if the first try failed because there was no internet).
     */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        load(app)
        if (isReady(app)) {
            names = list(app)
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
                    val now = list(app)
                    names = now
                    selected = savedChoice(app)?.takeIf { it in now }
                }
                progress = if (ok) 1f else 0f
                status = if (ok) Status.Ready else Status.Failed
            } finally {
                running.set(false)
            }
        }, "chat-wallpapers-download").apply { isDaemon = true }.start()
    }

    private fun download(app: Context) {
        // 1) the zip -> cache folder (a ".part" file, so a half download is never used)
        val part = File(app.cacheDir, "chat_wallpapers.zip.part")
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
                        progress = if (total > 0) 0.85f * (done.toFloat() / total).coerceAtMost(1f)
                        else 0.85f * (done / 2_500_000f).coerceAtMost(1f)
                    }
                    // a connection that closed early must not be taken for a complete zip
                    if (total > 0 && done != total) throw IOException("incomplete download: $done of $total bytes")
                }
            }
        } finally {
            conn.disconnect()
        }

        // 2) unpack into a temporary folder; only pictures are taken, with a clean name (nothing can be written elsewhere)
        val tmp = File(app.filesDir, "chat_wallpapers_tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        val taken = HashSet<String>()
        try {
            ZipInputStream(part.inputStream().buffered()).use { zin ->
                var entry = zin.nextEntry
                while (entry != null) {
                    val base = entry.name.substringAfterLast('/')
                    val ext = base.substringAfterLast('.', "").lowercase()
                    if (!entry.isDirectory && !entry.name.contains("__MACOSX") && !base.startsWith(".") &&
                        ext in EXTENSIONS && taken.size < MAX_FILES
                    ) {
                        // a clean file name; a name that is empty after cleaning (e.g. Arabic letters only), too long or
                        // already taken becomes wp<N>.<ext>, so two different pictures never get the same name
                        var safe = base.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
                        if (safe.substringBeforeLast('.').isBlank() || safe.startsWith(".") || safe in taken) {
                            safe = "wp${taken.size}.$ext"
                        }
                        if (taken.add(safe)) copyLimited(zin, File(tmp, safe))
                    }
                    entry = zin.nextEntry
                }
            }
            if (list(tmp).isEmpty()) throw IOException("the zip has no pictures")
            File(tmp, ".version").writeText(VERSION.toString())
        } catch (e: Throwable) {
            tmp.deleteRecursively()
            throw e
        }

        // 3) swap the folders (the old pictures, if any, are replaced only now that the new ones are complete)
        val target = dir(app)
        val old = File(app.filesDir, "chat_wallpapers_old")
        old.deleteRecursively()
        if (target.exists() && !target.renameTo(old)) {
            tmp.deleteRecursively()
            throw IOException("could not replace the old pictures")
        }
        if (!tmp.renameTo(target)) {
            // put the old pictures back: the person must never end up with none
            if (old.exists()) old.renameTo(target)
            tmp.deleteRecursively()
            throw IOException("could not move the pictures into place")
        }
        old.deleteRecursively()
        part.delete()
        cache.evictAll()
        progress = 1f
    }

    private fun list(dir: File): List<String> =
        (dir.listFiles() ?: emptyArray()).filter { isImage(it) }.map { it.name }.sorted()

    /** Copies one zip entry into [out], and stops with an error when it is far bigger than a wallpaper can be. */
    private fun copyLimited(input: ZipInputStream, out: File) {
        out.outputStream().use { o ->
            val buf = ByteArray(64 * 1024)
            var done = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                done += n
                if (done > MAX_FILE_BYTES) throw IOException("a picture in the zip is too big")
                o.write(buf, 0, n)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // reading a picture
    // ---------------------------------------------------------------------------------------------
    private val cache = object : LruCache<String, Bitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /** The picture if it was already decoded (instant, safe on the main thread), otherwise null. */
    fun peek(name: String, targetWidthPx: Int): ImageBitmap? =
        cache.get("$name@$targetWidthPx")?.asImageBitmap()

    /**
     * One picture from the phone, scaled down by a power of two so that it is still at least [targetWidthPx] wide
     * (a small one for the picker, the width of the screen for the chat). Null when it is not on the phone.
     */
    suspend fun bitmap(ctx: Context, name: String, targetWidthPx: Int): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val key = "$name@$targetWidthPx"
            cache.get(key)?.let { return@withContext it.asImageBitmap() }
            val f = File(dir(ctx), name.substringAfterLast('/'))
            if (!f.isFile) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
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
}
