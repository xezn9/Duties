package com.duties.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One report of the Firestore collection `crashLogs` (written by CrashLog.kt on the user's phone). */
private class LogItem(
    val id: String,
    val kind: String,
    val time: Long,
    val device: String,
    val deviceName: String,
    val androidVersion: String,
    val sdk: Long,
    val appVersion: String,
    val username: String,
    val name: String,
    val file: String,
    val line: Long,
    val where: String,
    val inApp: Boolean,
    val reason: String,
    val trace: String,
    val thread: String,
    val place: String,
    val details: String
) {
    val timeText: String get() = SimpleDateFormat("yyyy-MM-dd  HH:mm:ss", Locale.US).format(Date(time))
    val fileLine: String get() = if (line >= 0) "$file : $line" else file

    /** The whole report as plain text (what the copy button puts on the clipboard). */
    fun asText(): String = buildString {
        appendLine("Kind: $kind")
        appendLine("Time: $timeText")
        appendLine("Device: $device" + if (deviceName != device) "  (name: $deviceName)" else "")
        appendLine("Android: $androidVersion (API $sdk)   App: $appVersion")
        if (username.isNotBlank() || name.isNotBlank()) appendLine("User: @$username  $name")
        appendLine("File: $fileLine" + if (!inApp) "   (not in the app code: a library / the system)" else "")
        appendLine("Where: $where")
        appendLine("Reason: $reason")
        if (thread.isNotBlank()) appendLine("Thread: $thread")
        if (place.isNotBlank()) appendLine("Place: $place")
        if (details.isNotBlank()) appendLine("Details: $details")
        if (trace.isNotBlank()) {
            appendLine()
            appendLine(trace)
        }
    }
}

private fun DocumentSnapshot.toLogItem(): LogItem? = try {
    LogItem(
        id = id,
        kind = getString("kind") ?: "crash",
        time = getLong("time") ?: 0L,
        device = getString("device").orEmpty(),
        deviceName = getString("deviceName").orEmpty(),
        androidVersion = getString("androidVersion").orEmpty(),
        sdk = getLong("sdk") ?: 0L,
        appVersion = getString("appVersion").orEmpty(),
        username = getString("username").orEmpty(),
        name = getString("name").orEmpty(),
        file = getString("file").orEmpty(),
        line = getLong("line") ?: -1L,
        where = getString("where").orEmpty(),
        inApp = getBoolean("inApp") ?: true,
        reason = getString("reason").orEmpty(),
        trace = getString("trace").orEmpty(),
        thread = getString("thread").orEmpty(),
        place = getString("place").orEmpty(),
        details = getString("details").orEmpty()
    )
} catch (_: Exception) {
    null
}

private val KindCrash = Color(0xFFFF453A)
private val KindError = Color(0xFFFF9F0A)
private val KindAnr = Color(0xFFFFD60A)
private val KindNative = Color(0xFFBF5AF2)
private val CopyBlue = Color(0xFF0A84FF)

private fun kindColor(kind: String): Color = when (kind) {
    "error" -> KindError
    "anr" -> KindAnr
    "native" -> KindNative
    else -> KindCrash
}

/**
 * Settings > Log (only the developer @xezn99 sees the row; the real protection is in firestore.rules: only he can READ `crashLogs`).
 * Live list (newest first) of the crashes / freezes / errors that happened on every user's phone: device name and type,
 * time, file + line and the reason. Tap a card to open all the details (the full stack trace) and to copy or delete it.
 */
@Composable
fun LogScreen(dark: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val fg = if (dark) Color.White else Color(0xFF101114)
    val ios = AppStyle.ios27

    val screenBackdrop = rememberLayerBackdrop()
    val glassBackdrop = rememberLayerBackdrop()
    val dots = rememberDotsState()
    val origin = LocalPushOrigin.current
    LaunchedEffect(Unit) { dots.playWave(origin) }

    var logs by remember { mutableStateOf<List<LogItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<LogItem?>(null) }

    // live: a new crash of any user shows up here by itself
    DisposableEffect(Unit) {
        val reg = FirebaseFirestore.getInstance().collection("crashLogs")
            .orderBy("time", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                loading = false
                if (err != null) {
                    error = if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) "permission" else err.code.name
                    return@addSnapshotListener
                }
                error = null
                logs = snap?.documents?.mapNotNull { it.toLogItem() }.orEmpty()
            }
        onDispose { reg.remove() }
    }

    val copiedMsg = stringResource(R.string.log_copied)

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(screenBackdrop).dotsTouch(dots)) {
            Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
                DotBackground(dots, dark)
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                // ---- top bar: close + title
                Emerge(delayMs = 40, modifier = Modifier.fillMaxWidth()) {
                    if (ios) IosPageHeader(
                        dark = dark,
                        backdrop = glassBackdrop,
                        title = stringResource(R.string.log_title),
                        subtitle = stringResource(R.string.log_subtitle),
                        onClose = onClose
                    ) else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        MenuGlassButton(
                            backdrop = glassBackdrop,
                            dark = dark,
                            modifier = Modifier.size(48.dp),
                            horizontalPadding = 0.dp,
                            onClick = onClose
                        ) { GlyphIcon(R.drawable.ic_close, menuInk(dark), 22.dp) }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            BasicText(
                                stringResource(R.string.log_title),
                                style = TextStyle(color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            )
                            BasicText(
                                stringResource(R.string.log_subtitle),
                                style = TextStyle(color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                val message = when {
                    error == "permission" -> stringResource(R.string.log_error_permission)
                    error != null -> stringResource(R.string.log_error_other, error!!)
                    loading -> stringResource(R.string.log_loading)
                    logs.isEmpty() -> stringResource(R.string.log_empty)
                    else -> null
                }
                if (message != null) {
                    BasicText(
                        message,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                        style = TextStyle(
                            color = if (error != null) (if (dark) Color(0xFFFF453A) else Color(0xFFE5342B)) else fg.copy(alpha = 0.6f),
                            fontSize = 15.sp
                        )
                    )
                } else {
                    BasicText(
                        stringResource(R.string.log_count, logs.size),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = TextStyle(color = fg.copy(alpha = 0.55f), fontSize = 13.sp)
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(logs, key = { it.id }) { item ->
                            LogCard(
                                item = item,
                                expanded = expandedId == item.id,
                                dark = dark,
                                bd = glassBackdrop,
                                onToggle = { expandedId = if (expandedId == item.id) null else item.id },
                                onCopy = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Duties log", item.asText()))
                                    Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onDelete = { deleteTarget = item }
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        item { Spacer(Modifier.height(20.dp)) }
                    }
                }
            }
        }

        // The dialog is OUTSIDE the box that is recorded (as the LiquidDialog README says).
        LiquidDialog(
            visible = deleteTarget != null,
            onDismiss = { deleteTarget = null },
            backdrop = screenBackdrop,
            dark = dark,
            title = stringResource(R.string.log_delete_title),
            message = stringResource(R.string.log_delete_message),
            confirmText = stringResource(R.string.log_delete),
            dismissText = stringResource(R.string.cancel),
            confirmTint = Color(0xFFFF3B30),
            onConfirm = {
                val target = deleteTarget
                deleteTarget = null
                if (target != null) {
                    // the live list removes the card by itself when the document is gone
                    FirebaseFirestore.getInstance().collection("crashLogs").document(target.id).delete()
                }
            }
        )
    }
}

@Composable
private fun LogCard(
    item: LogItem,
    expanded: Boolean,
    dark: Boolean,
    bd: Backdrop,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val fg = if (dark) Color.White else Color(0xFF101114)
    val dim = fg.copy(alpha = 0.6f)
    val accent = kindColor(item.kind)
    val shape = RoundedCornerShape(if (AppStyle.ios27) 28.dp else 24.dp)
    val kindText = when (item.kind) {
        "error" -> stringResource(R.string.log_kind_error)
        "anr" -> stringResource(R.string.log_kind_anr)
        "native" -> stringResource(R.string.log_kind_native)
        else -> stringResource(R.string.log_kind_crash)
    }
    // technical text is always left-to-right, even inside the right-to-left page
    val tech = TextStyle(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left)

    Column(
        Modifier
            .fillMaxWidth()
            .bounceClick(onClick = onToggle)
            .liquidCard(bd, shape, dark)
            .padding(16.dp)
    ) {
        // ---- kind chip + time
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.18f))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                BasicText(kindText, style = TextStyle(color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(Modifier.weight(1f))
            BasicText(item.timeText, style = tech.merge(TextStyle(color = dim, fontSize = 12.sp)))
        }
        Spacer(Modifier.height(10.dp))

        // ---- device (name + type)
        BasicText(
            item.device.ifBlank { "?" },
            style = tech.merge(TextStyle(color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
        )
        if (item.deviceName.isNotBlank() && item.deviceName != item.device) {
            BasicText(item.deviceName, style = tech.merge(TextStyle(color = dim, fontSize = 12.sp)))
        }
        Spacer(Modifier.height(8.dp))

        // ---- file + line
        BasicText(
            item.fileLine,
            style = tech.merge(
                TextStyle(
                    color = if (item.inApp) accent else dim,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace
                )
            )
        )
        Spacer(Modifier.height(4.dp))

        // ---- reason
        BasicText(
            item.reason,
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
            style = tech.merge(TextStyle(color = fg.copy(alpha = 0.85f), fontSize = 13.sp))
        )

        if (!expanded) return@Column

        // ---- the rest of the details
        Spacer(Modifier.height(12.dp))
        if (!item.inApp) {
            BasicText(
                stringResource(R.string.log_not_in_app),
                style = TextStyle(color = dim, fontSize = 12.sp)
            )
            Spacer(Modifier.height(8.dp))
        }
        LogField(stringResource(R.string.log_f_where), item.where, fg, dim, tech)
        if (item.username.isNotBlank() || item.name.isNotBlank()) {
            LogField(
                stringResource(R.string.log_f_user),
                (if (item.username.isNotBlank()) "@${item.username}  " else "") + item.name,
                fg, dim, tech
            )
        }
        LogField(
            stringResource(R.string.log_f_android),
            "${item.androidVersion} (API ${item.sdk})   ·   v${item.appVersion}",
            fg, dim, tech
        )
        if (item.thread.isNotBlank()) LogField(stringResource(R.string.log_f_thread), item.thread, fg, dim, tech)
        if (item.place.isNotBlank()) LogField(stringResource(R.string.log_f_place), item.place, fg, dim, tech)
        if (item.details.isNotBlank()) LogField(stringResource(R.string.log_f_details), item.details, fg, dim, tech)

        if (item.trace.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            BasicText(stringResource(R.string.log_f_trace), style = TextStyle(color = dim, fontSize = 12.sp))
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(fg.copy(alpha = 0.07f))
                    .padding(10.dp)
            ) {
                BasicText(
                    // the full text is in the copy button; the page shows the first part
                    item.trace.take(3500),
                    style = tech.merge(
                        TextStyle(color = fg.copy(alpha = 0.8f), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp)
                    )
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LogButton(stringResource(R.string.log_copy), CopyBlue, onCopy)
            Spacer(Modifier.width(10.dp))
            LogButton(stringResource(R.string.log_delete), KindCrash, onDelete)
        }
    }
}

@Composable
private fun LogField(label: String, value: String, fg: Color, dim: Color, tech: TextStyle) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        BasicText(label, style = TextStyle(color = dim, fontSize = 12.sp))
        BasicText(value, style = tech.merge(TextStyle(color = fg, fontSize = 13.sp)))
    }
}

@Composable
private fun LogButton(text: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .bounceClick(onClick = onClick)
            .background(tint.copy(alpha = 0.18f))
            .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(text, style = TextStyle(color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
    }
}
