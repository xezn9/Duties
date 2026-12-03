package com.duties.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.core.content.pm.PackageInfoCompat
import com.duties.R
import com.google.firebase.firestore.FirebaseFirestore
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidButton
import kotlinx.coroutines.delay

/**
 * A new version of the app, published in Firebase (Firestore document  appConfig/update ):
 *   versionCode : number         - the versionCode of the new APK (must be bigger than the installed one)
 *   versionName : string         - the big number of the update sheet, e.g. "1.2.0" (the versionCode is shown if it is empty)
 *   url         : string         - where the new APK is downloaded (https link)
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
    DisposableEffect(Unit) {
        val installed = runCatching {
            PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
        }.getOrDefault(Long.MAX_VALUE)
        val reg = FirebaseFirestore.getInstance().collection("appConfig").document("update")
            .addSnapshotListener { snap, err ->
                // an error (offline, not signed in yet...) keeps what is shown; a missing document removes the button
                if (err != null || snap == null) return@addSnapshotListener
                val code = snap.getLong("versionCode")
                val url = snap.getString("url").orEmpty().trim()
                val enabled = snap.getBoolean("enabled") != false
                AppUpdate.info =
                    if (snap.exists() && enabled && code != null && code > installed && url.startsWith("http"))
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
    UpdateSheet(shown, dark, visible = AppUpdate.sheetOpen && info != null, onDismiss = { AppUpdate.sheetOpen = false })
}

@Composable
private fun UpdateSheet(info: AppUpdateInfo, dark: Boolean, visible: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val fg = IosSheetColors.fg(dark)
    val card = IosSheetColors.card(dark)
    val versionText = info.versionName.ifEmpty { info.versionCode.toString() }

    IosBottomSheet(visible = visible, dark = dark, onDismiss = onDismiss, mediumTop = 0.26f) {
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
                DownloadButton(
                    onClick = {
                        val ok = runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(info.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.isSuccess
                        if (ok) onDismiss()
                        else Toast.makeText(context, context.getString(R.string.error_save), Toast.LENGTH_SHORT).show()
                    }
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

/** The big orange pill "Download now": it shrinks a little under the finger and springs back. */
@Composable
private fun DownloadButton(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val k by animateFloatAsState(
        if (pressed) 0.95f else 1f, spring(dampingRatio = 0.55f, stiffness = 420f), label = "downloadPress"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .graphicsLayer { scaleX = k; scaleY = k }
            .shadow(16.dp, CircleShape, clip = false, ambientColor = UpdateAccent.copy(alpha = 0.6f), spotColor = UpdateAccent.copy(alpha = 0.6f))
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(UpdateAccentLight, UpdateAccent)))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClick()
                    }
                )
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlyphIcon(R.drawable.ic_download, Color.White, 26.dp)
        Spacer(Modifier.width(10.dp))
        BasicText(
            stringResource(R.string.update_download),
            maxLines = 1,
            softWrap = false,
            style = TextStyle(color = Color.White, fontSize = 20.sp, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
        )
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
