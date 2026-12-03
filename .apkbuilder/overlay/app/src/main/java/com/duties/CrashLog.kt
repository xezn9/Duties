package com.duties

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The developer's "Log" page (Settings > Log, visible only to @xezn99, see LogScreen.kt).
 *
 * Every crash / freeze / error on ANY user's phone ends up in the Firestore collection `crashLogs`:
 *
 *  1. When the app crashes (or an error is reported with [ErrorReport]) the report is written at once to a small file inside
 *     the app ([record]).
 *  2. RIGHT AWAY, inside the crash handler, it is sent to Firestore ([flushBlocking]): a plain HTTPS request (Firestore REST),
 *     not the Firebase SDK, so it needs no sign-in and no SDK start-up, and the crash handler waits for it at most ~4 seconds
 *     before the app closes. If it did not go (no internet) the file stays and is sent the next time the app starts
 *     ([uploadPending]). The document id is the file name, so a repeated send never makes a duplicate.
 *  3. A freeze: a watchdog thread notices when the main thread does not answer for 5 seconds and reports it at that moment
 *     ([startWatchdog]). A native crash kills the app without any Kotlin code running, so on the next start Android's own
 *     exit history is read ([scanExitReasons], Android 11+).
 *
 * kind = "crash" (the app closed), "error" (a caught error that did not close the app), "anr" (the app froze), "native" (a crash of
 * the system / native code).
 */
object CrashLog {
    private const val DIR = "crashlog_pending"
    private const val PREFS = "crashlog"
    private const val MAX_PENDING = 30
    private const val TRACE_MAX = 9000

    private val uploading = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Called once from [DutiesApplication.onCreate]. */
    fun start(context: Context) {
        val app = context.applicationContext
        // off the main thread (reading the freeze trace can be slow); the sending starts only after the scan, so the freezes of
        // the last run go out with the others (and everything that could not be sent when it happened)
        scope.launch {
            runCatching { scanExitReasons(app) }
            uploadPending(app)
        }
        runCatching { startWatchdog(app) }
    }

    // ------------------------------------------------------------------ writing

    /** Writes the report of a Throwable (synchronously and fast: it may run inside the crash handler). */
    fun record(
        context: Context,
        kind: String,
        thread: Thread?,
        error: Throwable,
        place: String = "",
        details: String = ""
    ) {
        try {
            val chain = generateSequence(error) { it.cause }.take(10).toList()
            val root = chain.last()
            fun ourFrame(t: Throwable) = t.stackTrace.firstOrNull { it.className.startsWith("com.duties") }
            val ours = ourFrame(root) ?: chain.asReversed().firstNotNullOfOrNull { ourFrame(it) }
            val top = root.stackTrace.firstOrNull()
            val frame = ours ?: top
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            write(
                context = context,
                kind = kind,
                time = System.currentTimeMillis(),
                reason = root.javaClass.name + (root.message?.let { ": $it" } ?: ""),
                file = frame?.fileName ?: "?",
                line = frame?.lineNumber ?: -1,
                where = frame?.let { "${it.className}.${it.methodName}" } ?: "?",
                inApp = ours != null,
                trace = trace,
                thread = thread?.name ?: "",
                place = place,
                details = details
            )
        } catch (_: Throwable) {
            // writing the log must never hide the real crash
        }
    }

    private fun write(
        context: Context,
        kind: String,
        time: Long,
        reason: String,
        file: String,
        line: Int,
        where: String,
        inApp: Boolean,
        trace: String,
        thread: String,
        place: String,
        details: String
    ) {
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull().orEmpty()
        val prof = if (uid.isNotEmpty()) context.getSharedPreferences("profile_$uid", Context.MODE_PRIVATE) else null
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val device = if (model.startsWith(manufacturer, ignoreCase = true)) model
        else "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
        // the name the owner gave to his phone in the system settings (falls back to the model)
        val deviceName = runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: device
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

        val json = JSONObject().apply {
            put("kind", kind)
            put("time", time)
            put("device", device.take(100))
            put("deviceName", deviceName.take(100))
            put("manufacturer", manufacturer.take(60))
            put("model", model.take(60))
            put("androidVersion", (Build.VERSION.RELEASE ?: "?").take(20))
            put("sdk", Build.VERSION.SDK_INT)
            put("appVersion", version.take(30))
            put("uid", uid.take(128))
            put("username", (prof?.getString("username", "") ?: "").take(24))
            put("name", (prof?.getString("name", "") ?: "").take(24))
            put("file", file.take(120))
            put("line", line)
            put("where", where.take(300))
            put("inApp", inApp)
            put("reason", reason.take(1500))
            put("trace", trace.take(TRACE_MAX))
            put("thread", thread.take(60))
            put("place", place.take(300))
            put("details", details.take(1500))
        }

        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        // an old pile (rules not published yet / no internet for weeks) never grows without end
        val old = dir.listFiles()?.sortedBy { it.name }.orEmpty()
        if (old.size >= MAX_PENDING) old.take(old.size - MAX_PENDING + 1).forEach { it.delete() }
        val id = "%013d_%04d".format(java.util.Locale.ROOT, time, (0..9999).random())
        File(dir, "$id.json").writeText(json.toString())
    }

    // ------------------------------------------------------------------ sending

    /**
     * Sends every waiting report NOW and waits for it (at most [timeoutMs]). Meant for the crash handler: the process is about to
     * die, so the sending runs on its own thread (the crash may be on the main thread) and the handler waits for that thread.
     */
    fun flushBlocking(context: Context, timeoutMs: Long = 4000) {
        val app = context.applicationContext
        val t = Thread { runCatching { sendAll(app, sdkFallback = false) } }
        t.isDaemon = true
        t.start()
        runCatching { t.join(timeoutMs) }
    }

    /** Sends every waiting report in the background (an error, the next start, ...). Does nothing if it is already running. */
    fun uploadPending(context: Context) {
        val app = context.applicationContext
        if (!uploading.compareAndSet(false, true)) return
        scope.launch {
            try {
                sendAll(app, sdkFallback = true)
            } finally {
                uploading.set(false)
            }
        }
    }

    private fun sendAll(context: Context, sdkFallback: Boolean) {
        val files = File(context.filesDir, DIR).listFiles { f -> f.extension == "json" }?.sortedBy { it.name }.orEmpty()
        for (f in files) {
            try {
                val json = JSONObject(f.readText())
                val code = postRest(context, f.nameWithoutExtension, json)
                // 200 = saved, 409 = this report is already there (sent twice): both mean "done"
                var ok = code == 200 || code == 409
                // the REST call was refused (for example the API key is restricted): try through the Firebase SDK
                if (!ok && sdkFallback && code != -1) ok = sendViaSdk(f.nameWithoutExtension, json)
                if (ok) f.delete() else if (code == -1) break // no internet: the next reports would fail too
            } catch (e: org.json.JSONException) {
                f.delete() // a broken file is useless
            } catch (e: Exception) {
                // tried again next time
            }
        }
    }

    /**
     * One HTTPS POST to the Firestore REST API (no sign-in, no SDK). The project id and the API key come from
     * google-services.json (through FirebaseApp). Returns the HTTP code, or -1 when there is no connection.
     */
    private fun postRest(context: Context, id: String, json: JSONObject): Int {
        return try {
            val opts = FirebaseApp.getInstance().options
            val projectId = opts.projectId ?: return -1
            val url = URL(
                "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/crashLogs" +
                    "?documentId=$id&key=${opts.apiKey}"
            )
            val fields = JSONObject()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = json.get(k)
                fields.put(
                    k, when (v) {
                        is Boolean -> JSONObject().put("booleanValue", v)
                        is Int, is Long -> JSONObject().put("integerValue", v.toString())
                        else -> JSONObject().put("stringValue", v.toString())
                    }
                )
            }
            val body = JSONObject().put("fields", fields).toString().toByteArray(Charsets.UTF_8)
            val c = url.openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.connectTimeout = 3000
                c.readTimeout = 3000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                // lets an API key that is restricted to this Android app accept the call
                c.setRequestProperty("X-Android-Package", context.packageName)
                certSha1(context)?.let { c.setRequestProperty("X-Android-Cert", it) }
                c.outputStream.use { it.write(body) }
                c.responseCode
            } finally {
                c.disconnect()
            }
        } catch (_: IOException) {
            -1
        } catch (_: Exception) {
            -2
        }
    }

    private fun certSha1(context: Context): String? = runCatching {
        val pm = context.packageManager
        val sig = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        }
        MessageDigest.getInstance("SHA-1").digest(sig!!.toByteArray()).joinToString("") { "%02X".format(java.util.Locale.ROOT, it) }
    }.getOrNull()

    /** Fallback: the same document through the Firebase SDK (only from the background, never inside the crash handler). */
    private fun sendViaSdk(id: String, json: JSONObject): Boolean = try {
        val data = hashMapOf<String, Any>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            data[k] = json.get(k)
        }
        kotlinx.coroutines.runBlocking {
            // offline, set() only finishes when the server answers: wait a little, then try again next start
            withTimeoutOrNull(15_000) {
                FirebaseFirestore.getInstance().collection("crashLogs").document(id).set(data).await()
                true
            } == true
        }
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------------ freeze watchdog

    /** The "exception" of a freeze: only carries the stack of the main thread at the moment it was stuck. */
    class AppFrozenException(message: String) : Exception(message)

    /**
     * A background thread posts a tiny task to the main thread every second. When one is not answered for 5 seconds (the same
     * time Android uses for an ANR) the main thread is stuck: its stack (= the exact line where the app is stuck) is recorded and
     * sent AT THAT MOMENT, without waiting for the user to close the app.
     */
    private fun startWatchdog(context: Context) {
        if (Debug.isDebuggerConnected()) return
        val main = Handler(Looper.getMainLooper())
        val mainThread = Looper.getMainLooper().thread
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val t = Thread {
            val acked = AtomicBoolean(true)
            var pendingSince = 0L
            var reported = false
            while (true) {
                val before = SystemClock.uptimeMillis()
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                val now = SystemClock.uptimeMillis()
                // this thread itself slept far too long: the whole app was frozen by the system (background), not a stuck screen
                if (now - before > 2500) {
                    pendingSince = 0L
                    acked.set(true)
                    continue
                }
                if (pendingSince == 0L) {
                    acked.set(false)
                    pendingSince = now
                    main.post { acked.set(true) }
                } else if (acked.get()) {
                    pendingSince = 0L
                    reported = false
                } else if (!reported && now - pendingSince >= 5000) {
                    reported = true
                    val e = AppFrozenException("The main thread did not answer for ${(now - pendingSince) / 1000}s (the app froze)")
                    e.stackTrace = mainThread.stackTrace
                    prefs.edit().putLong("last_watchdog_ts", System.currentTimeMillis()).apply()
                    record(context, "anr", mainThread, e, place = "the app froze (the main thread was blocked)")
                    uploadPending(context)
                }
            }
        }
        t.isDaemon = true
        t.name = "duties-watchdog"
        t.start()
    }

    // ------------------------------------------------------------------ freezes (ANR) and native crashes

    /**
     * Android 11+: reads why the app process ended the last times. A freeze (ANR) and a native crash do not pass through the
     * Kotlin crash handler, so this is the only way to know about them. Only the exits that happened since the last start count.
     */
    private fun scanExitReasons(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val list = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
        val newest = list.maxOfOrNull { it.timestamp } ?: 0L
        val last = prefs.getLong("last_exit_ts", -1L)
        // first start with this feature: the old history is not reported
        if (last < 0) {
            prefs.edit().putLong("last_exit_ts", newest).apply()
            return
        }
        for (info in list.sortedBy { it.timestamp }) {
            if (info.timestamp <= last) continue
            when (info.reason) {
                // the watchdog already reported this freeze while it happened
                ApplicationExitInfo.REASON_ANR ->
                    if (info.timestamp - prefs.getLong("last_watchdog_ts", 0L) !in 0L..90_000L) recordAnr(context, info)
                ApplicationExitInfo.REASON_CRASH_NATIVE -> recordNative(context, info)
            }
        }
        prefs.edit().putLong("last_exit_ts", maxOf(newest, last)).apply()
    }

    private fun recordAnr(context: Context, info: ApplicationExitInfo) {
        // the stack of the "main" thread at the moment of the freeze (where the app was stuck)
        val text = runCatching {
            info.traceInputStream?.bufferedReader()?.use { r ->
                val buf = CharArray(400_000)
                val n = r.read(buf)
                if (n > 0) String(buf, 0, n) else ""
            }
        }.getOrNull().orEmpty()
        val lines = text.lines()
        val start = lines.indexOfFirst { it.startsWith("\"main\"") }
        val block = if (start >= 0) lines.drop(start).takeWhile { it.isNotBlank() } else emptyList()
        val frameRe = Regex("""^\s*at\s+(\S+)\((.*?):(\d+)\)""")
        val frames = block.mapNotNull { frameRe.find(it) }
        val ours = frames.firstOrNull { it.groupValues[1].startsWith("com.duties") }
        val pick = ours ?: frames.firstOrNull()
        write(
            context = context,
            kind = "anr",
            time = info.timestamp,
            reason = "ANR: " + (info.description?.takeIf { it.isNotBlank() } ?: "the app stopped responding"),
            file = pick?.groupValues?.get(2) ?: "?",
            line = pick?.groupValues?.get(3)?.toIntOrNull() ?: -1,
            where = pick?.groupValues?.get(1) ?: "?",
            inApp = ours != null,
            trace = block.joinToString("\n"),
            thread = "main",
            place = "the app froze (ANR)",
            details = ""
        )
    }

    private fun recordNative(context: Context, info: ApplicationExitInfo) {
        write(
            context = context,
            kind = "native",
            time = info.timestamp,
            reason = "Native crash: " + (info.description?.takeIf { it.isNotBlank() } ?: "signal ${info.status}"),
            file = "?",
            line = -1,
            where = "native code (no Kotlin line)",
            inApp = false,
            trace = "",
            thread = "",
            place = "crash of the system / native code",
            details = "status=${info.status}"
        )
    }
}
