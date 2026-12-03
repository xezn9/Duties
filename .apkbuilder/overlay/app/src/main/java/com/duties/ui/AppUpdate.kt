package com.duties.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.duties.R
import com.google.firebase.firestore.FirebaseFirestore
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * A new version of the app, published in Firebase (Firestore document  appConfig/update ):
 *   versionCode : number         - the versionCode of the new APK (must be bigger than the installed one)
 *   versionName : string         - the big number of the update sheet, e.g. "1.2.0" (the versionCode is shown if it is empty)
 *   url         : string         - a DIRECT https link of the new APK (the app downloads and installs it itself)
 *   notes       : array of text  - "What's New": one line per change (a single text with line breaks works too)
 *   enabled     : bool           - false hides the button without deleting the document (optional, default true)
 */
internal class AppUpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val url: String,
    val notes: List<String>
)

/** What the Home button and the update sheet share. */
internal object AppUpdate {
    /** null = no update (or the installed app is already that version / newer). */
    var info by mutableStateOf<AppUpdateInfo?>(null)
    /** The update sheet is open. */
    var sheetOpen by mutableStateOf(false)
    /** [IDLE] = nothing happens; 0..1 = the APK is downloading; [INSTALLING] = downloaded, the system installer opens. */
    var progress by mutableFloatStateOf(IDLE)

    const val IDLE = -1f
    const val INSTALLING = 2f
}

private val UpdateAccent = Color(0xFFFF6246)
private val UpdateAccentLight = Color(0xFFFF8A65)

private val Poppins = FontFamily(
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold)
)
// Tajawal has both Arabic and Latin letters: the notes can be written in either
private val Tajawal = FontFamily(
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold)
)

private fun readNotes(raw: Any?): List<String> = when (raw) {
    is List<*> -> raw.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
    is String -> raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    else -> emptyList()
}

/**
 * Put it once over the whole screen (MainScreen): it listens to appConfig/update and draws the update sheet. The
 * sheet is the shared iOS bottom sheet, so the grabber at its top closes it when it is dragged down.
 */
@Composable
internal fun AppUpdateHost(dark: Boolean) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        val installed = installedVersionCode(context)
        val reg = FirebaseFirestore.getInstance().collection("appConfig").document("update")
            .addSnapshotListener { snap, err ->
                // an error (offline, not signed in yet...) keeps what is shown; a missing document removes the button
                if (err != null || snap == null) return@addSnapshotListener
                val code = snap.getLong("versionCode")
                val url = snap.getString("url").orEmpty().trim()
                val enabled = snap.getBoolean("enabled") != false
                AppUpdate.info =
                    if (snap.exists() && enabled && code != null && code > installed && url.startsWith("https://"))
                        AppUpdateInfo(code, snap.getString("versionName").orEmpty().trim(), url, readNotes(snap.get("notes")))
                    else null
            }
        onDispose { reg.remove() }
    }
    // the sheet keeps the last update while it slides away
    var last by remember { mutableStateOf<AppUpdateInfo?>(null) }
    val info = AppUpdate.info
    LaunchedEffect(info) { if (info != null) last = info }
    val shown = info ?: last ?: return
    UpdateSheet(
        shown, dark,
        visible = AppUpdate.sheetOpen && info != null,
        onDismiss = { AppUpdate.sheetOpen = false },
        onDownload = { startUpdate(context, scope, shown) }
    )
}

private fun installedVersionCode(context: Context): Long = runCatching {
    PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
}.getOrDefault(Long.MAX_VALUE)

/**
 * The whole update inside the app: asks (once) for the "install unknown apps" permission, downloads the APK to
 * cache/updates, checks that it is really THIS app (same package, newer version) and opens the system installer.
 * The signature is always the same (fixed keystore), so the new version installs over the old one.
 */
private fun startUpdate(context: Context, scope: CoroutineScope, info: AppUpdateInfo) {
    if (AppUpdate.progress != AppUpdate.IDLE) return
    if (!context.packageManager.canRequestPackageInstalls()) {
        Toast.makeText(context, context.getString(R.string.update_allow_install), Toast.LENGTH_LONG).show()
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        return
    }
    AppUpdate.progress = 0f
    scope.launch {
        try {
            val file = downloadApk(context, info.url) { AppUpdate.progress = it.coerceIn(0f, 0.99f) }
            @Suppress("DEPRECATION")
            val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            if (archive == null || archive.packageName != context.packageName ||
                PackageInfoCompat.getLongVersionCode(archive) <= installedVersionCode(context)
            ) {
                file.delete()
                Toast.makeText(context, context.getString(R.string.update_bad_file), Toast.LENGTH_LONG).show()
                return@launch
            }
            AppUpdate.progress = AppUpdate.INSTALLING
            val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            AppUpdate.sheetOpen = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.update_failed), Toast.LENGTH_LONG).show()
        } finally {
            AppUpdate.progress = AppUpdate.IDLE
        }
    }
}

/** Downloads [url] to cache/updates/update.apk. [onProgress] gets 0..1 (it stays 0 when the server does not say the size). */
private suspend fun downloadApk(context: Context, url: String, onProgress: (Float) -> Unit): File =
    withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "update.apk")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP " + conn.responseCode)
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                out.outputStream().use { sink ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPercent = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        sink.write(buf, 0, n)
                        done += n
                        ensureActive()
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent / 100f)
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        out
    }

@Composable
private fun UpdateSheet(
    info: AppUpdateInfo,
    dark: Boolean,
    visible: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit
) {
    val fg = IosSheetColors.fg(dark)
    val card = IosSheetColors.card(dark)
    val versionText = info.versionName.ifEmpty { info.versionCode.toString() }

    IosBottomSheet(
        visible = visible,
        dark = dark,
        onDismiss = onDismiss,
        mediumTop = 0.26f,
        background = { UpdateBlurBackground(dark) }
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(26.dp))
            Reveal(delayMs = 60) {
                Image(
                    painter = painterResource(R.drawable.about_app_icon),
                    contentDescription = null,
                    modifier = Modifier
                        .size(112.dp)
                        .shadow(22.dp, RoundedCornerShape(27.dp), clip = false, ambientColor = UpdateAccent.copy(alpha = 0.55f), spotColor = UpdateAccent.copy(alpha = 0.55f))
                        .clip(RoundedCornerShape(27.dp))
                )
            }
            Spacer(Modifier.height(18.dp))
            Reveal(delayMs = 130) {
                BasicText(
                    stringResource(R.string.update_new_version),
                    style = TextStyle(color = fg.copy(alpha = 0.92f), fontSize = 22.sp, fontFamily = Tajawal, fontWeight = FontWeight.Medium)
                )
            }
            Reveal(delayMs = 190) {
                BasicText(
                    versionText,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        brush = Brush.verticalGradient(listOf(UpdateAccentLight, UpdateAccent)),
                        fontSize = 66.sp,
                        lineHeight = 78.sp,
                        fontFamily = Poppins,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.5).sp
                    )
                )
            }
            if (info.notes.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Reveal(delayMs = 260, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(card)
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                    ) {
                        BasicText(
                            stringResource(R.string.update_whats_new),
                            style = TextStyle(color = fg, fontSize = 18.sp, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(Modifier.height(12.dp))
                        info.notes.forEachIndexed { i, note ->
                            if (i > 0) Spacer(Modifier.height(9.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Box(
                                    Modifier
                                        .padding(top = 10.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(UpdateAccent)
                                )
                                Spacer(Modifier.width(11.dp))
                                BasicText(
                                    note,
                                    modifier = Modifier.weight(1f),
                                    style = TextStyle(
                                        color = fg.copy(alpha = 0.88f),
                                        fontSize = 16.sp,
                                        lineHeight = 25.sp,
                                        fontFamily = Tajawal,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            Reveal(delayMs = 340, modifier = Modifier.fillMaxWidth(0.76f)) {
                DownloadButton(progress = AppUpdate.progress, onClick = onDownload)
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

/**
 * The same picture as the icon, as wide as the sheet and a little blurred, behind everything. It stays visible at the
 * top and fades away only toward its bottom edge, into the colour of the sheet.
 */
@Composable
private fun UpdateBlurBackground(dark: Boolean) {
    if (Build.VERSION.SDK_INT < 31) return          // no blur below Android 12: the plain sheet is better than a sharp picture
    val sheet = IosSheetColors.sheet(dark)
    // clipToBounds: the picture is scaled up a little (so the blurred edges are not seen); without the clip it would spill out
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()) {
        Image(
            painter = painterResource(R.drawable.about_app_icon),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.12f
                    scaleY = 1.12f
                    alpha = if (dark) 0.62f else 0.45f
                    renderEffect = blurEffect(11.dp.toPx())
                }
        )
        // clear for the upper part, then it melts into the sheet colour at the bottom edge of the picture
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Transparent, 0.38f to Color.Transparent, 1f to sheet)
            )
        )
    }
}

/**
 * The big orange pill. Idle: "Download now" (it shrinks a little under the finger). While the APK downloads the pill
 * fills with the progress; when it is downloaded it says "Installing…" (the system installer opens).
 */
@Composable
private fun DownloadButton(progress: Float, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val idle = progress == AppUpdate.IDLE
    var pressed by remember { mutableStateOf(false) }
    val k by animateFloatAsState(
        if (pressed && idle) 0.95f else 1f, spring(dampingRatio = 0.55f, stiffness = 420f), label = "downloadPress"
    )
    val fill by animateFloatAsState(
        if (idle || progress >= AppUpdate.INSTALLING) 1f else progress.coerceIn(0f, 1f),
        tween(220), label = "downloadFill"
    )
    val label = when {
        idle -> stringResource(R.string.update_download)
        progress >= AppUpdate.INSTALLING -> stringResource(R.string.update_installing)
        progress > 0f -> stringResource(R.string.update_downloading) + "  " + (progress * 100f).toInt().toString() + "%"
        else -> stringResource(R.string.update_downloading) + "…"
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .graphicsLayer { scaleX = k; scaleY = k }
            .shadow(16.dp, CircleShape, clip = false, ambientColor = UpdateAccent.copy(alpha = 0.6f), spotColor = UpdateAccent.copy(alpha = 0.6f))
            .clip(CircleShape)
            .background(UpdateAccent.copy(alpha = 0.28f))
            .pointerInput(idle) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        if (idle) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClick()
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(fill)
                .background(Brush.verticalGradient(listOf(UpdateAccentLight, UpdateAccent)))
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (idle) {
                GlyphIcon(R.drawable.ic_download, Color.White, 26.dp)
                Spacer(Modifier.width(10.dp))
            }
            BasicText(
                label,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(color = Color.White, fontSize = 20.sp, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

/** The round "update" button of Home: only exists while a newer version is published in Firebase. A tap opens the sheet. */
@Composable
internal fun HomeUpdateButton(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    delayMs: Int = 0,
    replayKey: Int = 0
) {
    val info = AppUpdate.info ?: return
    val enter = remember { Animatable(0f) }
    LaunchedEffect(replayKey, info.versionCode) {
        if (replayKey > 0 || enter.value > 0f) enter.snapTo(0f)
        delay(delayMs.toLong())
        enter.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 220f))
    }
    Box(
        modifier.graphicsLayer {
            val e = enter.value
            scaleX = e
            scaleY = e
            alpha = (e * 2.2f).coerceIn(0f, 1f)
        }
    ) {
        LiquidButton(
            onClick = { AppUpdate.sheetOpen = true },
            backdrop = backdrop,
            tint = AppAccent.deep(Color(0xFFDB7608)),
            modifier = Modifier.size(48.dp),
            horizontalPadding = 0.dp
        ) {
            GlyphIcon(R.drawable.ic_download, Color.White, 22.dp)
        }
    }
}
