package com.duties.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R

/*
 * ReportSheet.kt — "الإبلاغ عن القناة": the bottom sheet (same iOS look as the chat menu) with the reasons of a report.
 *
 * The person taps one reason and the report is sent at once (ChatScreen saves it with ChannelReports.report). The sheet then shows
 * what happened: sending / received / already reported / failed (with a retry button that brings the list back).
 * What happens to the report (the verification and the 3-day block) is in push-worker/worker.js, /report.
 */

private val REASON_GROUPS: List<List<ReportReason>> = listOf(
    listOf(ReportReason.Violence, ReportReason.Abuse, ReportReason.Sexual, ReportReason.Hate, ReportReason.Child),
    listOf(ReportReason.Scam, ReportReason.Spam, ReportReason.Other)
)

@Composable
internal fun ReportSheet(
    visible: Boolean,
    dark: Boolean,
    ui: ReportUi,
    onDismiss: () -> Unit,
    onPick: (ReportReason) -> Unit,
    onRetry: () -> Unit
) {
    val cardColor = IosSheetColors.card(dark)
    val fg = IosSheetColors.fg(dark)
    val sub = IosSheetColors.sub(dark)
    val line = fg.copy(alpha = 0.12f)
    val accent = AppStyle.destructive(dark)

    IosBottomSheet(visible = visible, dark = dark, onDismiss = onDismiss) {
        // header: title + one line (right), X (left)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 16.dp),
            verticalAlignment = Alignment.Top
        ) {
            GlyphIcon(R.drawable.ic_flag, accent, 30.dp, Modifier.padding(top = 4.dp, end = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    stringResource(R.string.report_title),
                    style = TextStyle(color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    stringResource(R.string.report_subtitle),
                    style = TextStyle(color = sub, fontSize = 14.sp, lineHeight = 20.sp)
                )
            }
            Spacer(Modifier.width(8.dp))
            SheetCloseButton(dark, onDismiss)
        }
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(0.7.dp)
                .background(line)
        )
        Spacer(Modifier.height(24.dp))

        if (ui == ReportUi.Idle) {
            REASON_GROUPS.forEachIndexed { gi, group ->
                if (gi > 0) Spacer(Modifier.height(24.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(cardColor)
                ) {
                    group.forEachIndexed { ri, reason ->
                        if (ri > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .height(0.7.dp)
                                    .background(line)
                            )
                        }
                        ReasonRow(
                            label = stringResource(reason.label),
                            hint = stringResource(reason.hint),
                            fg = fg,
                            sub = sub,
                            onClick = { onPick(reason) }
                        )
                    }
                }
            }
        } else {
            val title: String
            val msg: String
            when (ui) {
                ReportUi.Sending -> { title = stringResource(R.string.report_sending); msg = "" }
                ReportUi.Done -> { title = stringResource(R.string.report_done_title); msg = stringResource(R.string.report_done_msg) }
                ReportUi.Already -> { title = stringResource(R.string.report_already_title); msg = stringResource(R.string.report_already_msg) }
                else -> { title = stringResource(R.string.report_failed_title); msg = stringResource(R.string.report_failed_msg) }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(cardColor)
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                BasicText(
                    title,
                    style = TextStyle(color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                )
                if (msg.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        msg,
                        style = TextStyle(color = sub, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                    )
                }
                if (ui == ReportUi.Failed) {
                    Spacer(Modifier.height(18.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .pointerInput(Unit) { detectTapGestures(onTap = { onRetry() }) }
                            .padding(horizontal = 28.dp, vertical = 12.dp)
                    ) {
                        BasicText(
                            stringResource(R.string.report_try_again),
                            style = TextStyle(color = accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

/** One reason: its name, one line under it, a soft highlight while it is pressed. */
@Composable
private fun ReasonRow(label: String, hint: String, fg: androidx.compose.ui.graphics.Color, sub: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val hi by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 700f), label = "reasonRowHi")
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .background(fg.copy(alpha = 0.10f * hi))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() }
                )
            }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center
    ) {
        BasicText(label, style = TextStyle(color = fg, fontSize = 19.sp))
        Spacer(Modifier.height(2.dp))
        BasicText(hint, style = TextStyle(color = sub, fontSize = 13.sp, lineHeight = 18.sp))
    }
}
