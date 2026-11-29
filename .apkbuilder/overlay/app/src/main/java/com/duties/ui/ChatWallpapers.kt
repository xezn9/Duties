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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.net.Uri
import android.media.ExifInterface
import android.graphics.Matrix
import java.io.File
import java.io.InputStream

/**
 * ChatWallpapers — the wallpapers of the chats (the "خلفية المحادثة" button of the chat menu).
 *
 * The person can also import one picture from the phone ([importFrom]); it is kept in the app's private folder.
 * The 5 wallpapers are INSIDE the APK now (assets/chat_wallpapers: aurora, sunset, ocean, topo, crystal). Nothing is
 * downloaded any more; the old pictures that the previous versions downloaded from GitHub (now.zip) are deleted from the
 * phone the first time the app starts.
 *
 *  - [load]   : called from DutiesApplication.onCreate: reads the list, the chosen wallpaper and the blur switch.
 *  - [start]  : kept so old callers still compile; it does nothing but make sure everything is loaded.
 *  - [names] / [status] / [progress] / [selected] / [blur] : Compose states, so the picker and the chat change live.
 *  - [select] : the person taps a wallpaper (null = the normal background). Saved on the phone, same in every chat.
 *  - [setBlur]: the toggle of the picker: the wallpaper is shown blurred (soft) in the chats.
 *  - [bitmap] : decodes one picture from the assets, already scaled down, with a small memory cache.
 *
 * To change the pictures: put other .webp / .jpg / .png files in assets/chat_wallpapers (8 at most; sorted by name)
 * and raise nothing else — the old choice is simply ignored when its file is not there.
 */
object ChatWallpapers {

    private const val FOLDER = "chat_wallpapers"
    private const val MAX_FILES = 8     // the picker has no scrolling: 8 pictures + the normal background = 3 rows
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    private const val PREFS = "duties_state"
    private const val KEY_SELECTED = "chat_wallpaper"
    private const val KEY_BLUR = "chat_wallpaper_blur"

    /** The wallpaper the person imported from the phone (one slot: importing again replaces it). */
    private const val CUSTOM_PREFIX = "custom_"
    private const val CUSTOM_FOLDER = "chat_wallpapers_custom"
    private const val CUSTOM_MAX_SIDE = 2200

    enum class Status { Idle, Downloading, Ready, Failed }

    /** Always Ready: the pictures are inside the app. */
    var status by mutableStateOf(Status.Ready)
        private set

    var progress by mutableFloatStateOf(1f)
        private set

    /** The file names of the wallpapers, in a fixed order. */
    var names by mutableStateOf<List<String>>(emptyList())
        private set

    /** The file name of the chosen wallpaper, or null = the normal background of the chat. */
    var selected by mutableStateOf<String?>(null)
        private set

    /** True = the wallpaper is shown blurred (the toggle in the picker). */
    var blur by mutableStateOf(false)
        private set

    @Volatile var lastError: String? = null
        private set

    @Volatile private var loaded = false

    private fun listAssets(ctx: Context): List<String> =
        (runCatching { ctx.applicationContext.assets.list(FOLDER) }.getOrNull() ?: emptyArray())
            .filter { it.substringAfterLast('.', "").lowercase() in EXTENSIONS && !it.startsWith(".") }
            .sorted()
            .take(MAX_FILES)

    private fun customDir(ctx: Context) = File(ctx.applicationContext.filesDir, CUSTOM_FOLDER)

    private fun listCustom(ctx: Context): List<String> =
        (customDir(ctx).listFiles() ?: emptyArray())
            .filter { it.isFile && it.length() > 0 && it.name.startsWith(CUSTOM_PREFIX) }
            .map { it.name }.sorted()

    /** The pictures of the app + the imported one (last). */
    private fun everything(ctx: Context): List<String> = listAssets(ctx) + listCustom(ctx)

    /** Reads the pictures, the saved choice and the blur switch. Call it once, when the app starts. */
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val app = ctx.applicationContext
        deleteOldDownloads(app)
        val all = everything(app)
        names = all
        status = Status.Ready
        progress = 1f
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // a saved choice whose picture is not there any more (e.g. one of the old downloaded ones) is not used
        selected = prefs.getString(KEY_SELECTED, null)?.takeIf { it in all }
        if (selected == null && prefs.contains(KEY_SELECTED)) prefs.edit().remove(KEY_SELECTED).apply()
        blur = prefs.getBoolean(KEY_BLUR, false)
    }

    /** The old wallpapers downloaded from GitHub by the previous versions are removed from the phone. */
    private fun deleteOldDownloads(app: Context) {
        runCatching {
            File(app.filesDir, "chat_wallpapers").deleteRecursively()
            File(app.filesDir, "chat_wallpapers_tmp").deleteRecursively()
            File(app.filesDir, "chat_wallpapers_old").deleteRecursively()
            File(app.cacheDir, "chat_wallpapers.zip.part").delete()
        }
    }

    /** Nothing to download any more (kept so the old calls still compile). */
    fun start(ctx: Context) {
        load(ctx)
    }

    /** The person's choice: a file name from [names], or null for the normal background. Saved on the phone. */
    fun select(ctx: Context, name: String?) {
        selected = name
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .also { if (name == null) it.remove(KEY_SELECTED) else it.putString(KEY_SELECTED, name) }
            .apply()
    }

    /** The blur toggle of the picker. Saved on the phone. */
    fun setBlur(ctx: Context, on: Boolean) {
        blur = on
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_BLUR, on)
            .apply()
    }

    /**
     * Copies a picture chosen from the phone (the photo picker gives a content:// uri) into the app: it is shrunk to a
     * wallpaper size, turned upright (EXIF), saved as a JPEG, becomes the chosen wallpaper and replaces the previous
     * imported one. Returns false when the picture could not be read.
     */
    suspend fun importFrom(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        try {
            val resolver = app.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= CUSTOM_MAX_SIDE) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return@withContext false
            // the camera stores many photos sideways + an "orientation" flag: turn them upright
            val degrees = runCatching {
                resolver.openInputStream(uri)?.use { st ->
                    when (ExifInterface(st).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                }
            }.getOrNull() ?: 0f
            if (degrees != 0f) {
                val m = Matrix().apply { postRotate(degrees) }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            val dir = customDir(app)
            dir.mkdirs()
            val out = File(dir, CUSTOM_PREFIX + System.currentTimeMillis() + ".jpg")
            val part = File(dir, out.name + ".part")
            part.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (!part.renameTo(out)) return@withContext false
            // the previous imported picture is deleted (only one slot)
            (dir.listFiles() ?: emptyArray()).forEach { if (it.name != out.name) it.delete() }
            names = everything(app)
            select(app, out.name)
            true
        } catch (e: Throwable) {
            lastError = e.javaClass.simpleName + ": " + (e.message ?: "")
            false
        }
    }

    private fun openPicture(ctx: Context, name: String): InputStream? {
        val clean = name.substringAfterLast('/')
        return if (clean.startsWith(CUSTOM_PREFIX)) {
            File(customDir(ctx), clean).takeIf { it.isFile }?.inputStream()
        } else {
            runCatching { ctx.applicationContext.assets.open("$FOLDER/$clean") }.getOrNull()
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
     * One picture from the assets, scaled down by a power of two so that it is still at least [targetWidthPx] wide
     * (a small one for the picker, the width of the screen for the chat). Null when it is not there.
     */
    suspend fun bitmap(ctx: Context, name: String, targetWidthPx: Int): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val key = "$name@$targetWidthPx"
            cache.get(key)?.let { return@withContext it.asImageBitmap() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { openPicture(ctx, name)?.use { BitmapFactory.decodeStream(it, null, bounds) } }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetWidthPx) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = runCatching { openPicture(ctx, name)?.use { BitmapFactory.decodeStream(it, null, opts) } }.getOrNull()
                ?: return@withContext null
            cache.put(key, bmp)
            bmp.asImageBitmap()
        }

    /**
     * A soft (blurred) copy of a picture for phones older than Android 12, where Modifier.blur does nothing:
     * the picture is shrunk a lot with filtering and then stretched back by the Image, which looks like a blur.
     */
    fun softened(src: ImageBitmap): ImageBitmap {
        val b = src.asAndroidBitmap()
        val w = (b.width / 28).coerceAtLeast(8)
        val h = (b.height / 28).coerceAtLeast(8)
        return Bitmap.createScaledBitmap(b, w, h, true).asImageBitmap()
    }
}
