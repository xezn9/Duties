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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R

/*
 * ChatMenuSheet.kt — what the gear button at the top of the chat opens: a bottom sheet in the iOS 27 style, made after
 * the "share" sheet of the Notes app (the screenshots). The sheet itself (floating card, drag to full height, veil,
 * grabber) is IosBottomSheet.kt; this file is what is inside it:
 *
 *   - header: the photo of the channel, its name, the number of members, and the round X at the other end;
 *   - the options are in grouped rounded cards (one icon + one label per row, a thin line between two rows).
 *
 * The options: بحث عن رسالة (opens the search bar, ChatSearch.kt), خلفية المحادثة (opens the background picker,
 * ChatBackgroundSheet.kt), إلى البداية, إلى النهاية, الإبلاغ عن القناة (opens ReportSheet.kt; only for ordinary members:
 * the owner and the supervisors do not see it) and مغادرة القناة.
 */

internal enum class ChatMenuItem { Search, Background, ToStart, ToEnd, Report, Leave }

private class SheetRowDef(
    val item: ChatMenuItem,
    val icon: Int,
    val label: Int,
    val danger: Boolean = false
)

/** The rows, in the groups of the screenshots (a group = one rounded card). */
private val SHEET_GROUPS: List<List<SheetRowDef>> = listOf(
    listOf(
        SheetRowDef(ChatMenuItem.Search, R.drawable.ic_search, R.string.chat_menu_search),
        SheetRowDef(ChatMenuItem.Background, R.drawable.ios_photo, R.string.chat_menu_background)
    ),
    listOf(
        SheetRowDef(ChatMenuItem.ToStart, R.drawable.ios_to_top, R.string.chat_menu_start),
        SheetRowDef(ChatMenuItem.ToEnd, R.drawable.ios_to_bottom, R.string.chat_menu_end)
    ),
    listOf(
        SheetRowDef(ChatMenuItem.Leave, R.drawable.ic_logout, R.string.chat_menu_leave, danger = true)
    )
)

/** The report row: only people who are not the owner / a supervisor of the channel get it (above "leave"). */
private val REPORT_ROW = SheetRowDef(ChatMenuItem.Report, R.drawable.ic_flag, R.string.chat_menu_report)

/**
 * [visible] = true opens it (it springs up), false closes it (it slides down). [onDismiss] is called when the person
 * closes it (X, a tap outside, Back, a drag down): the caller sets [visible] to false. [onItem] = an option was tapped
 * (the caller closes the sheet).
 */
@Composable
internal fun ChatMenuSheet(
    visible: Boolean,
    channel: Channel,
    dark: Boolean,
    showReport: Boolean = false,
    onDismiss: () -> Unit,
    onItem: (ChatMenuItem) -> Unit
) {
    val cardColor = IosSheetColors.card(dark)
    val fg = IosSheetColors.fg(dark)
    val sub = IosSheetColors.sub(dark)
    val line = fg.copy(alpha = 0.12f)
    val groups = remember(showReport) {
        if (showReport) SHEET_GROUPS.dropLast(1) + listOf(listOf(REPORT_ROW) + SHEET_GROUPS.last()) else SHEET_GROUPS
    }

    IosBottomSheet(visible = visible, dark = dark, onDismiss = onDismiss) {
        // header: photo + name + members (right), X (left)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Avatar(channel.photo, channel.name, 66.dp)
            Spacer(Modifier.width(14.dp))
            Column(
                Modifier.weight(1f).height(66.dp),
                verticalArrangement = Arrangement.Center
            ) {
                BasicText(
                    channel.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                )
                BasicText(
                    stringResource(R.string.chat_members, channel.memberCount),
                    maxLines = 1,
                    style = TextStyle(color = sub, fontSize = 16.sp)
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
        Spacer(Modifier.height(28.dp))

        // the groups
        groups.forEachIndexed { gi, group ->
            if (gi > 0) Spacer(Modifier.height(28.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(cardColor)
            ) {
                group.forEachIndexed { ri, def ->
                    if (ri > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 62.dp, end = 18.dp)
                                .height(0.7.dp)
                                .background(line)
                        )
                    }
                    SheetRow(
                        icon = def.icon,
                        label = stringResource(def.label),
                        color = if (def.danger) AppStyle.destructive(dark) else fg,
                        onClick = { onItem(def.item) }
                    )
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

/** One option: the icon at the start (right), the label next to it, a soft highlight while it is pressed. */
@Composable
private fun SheetRow(icon: Int, label: String, color: Color, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val hi by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 700f), label = "sheetRowHi")
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(color.copy(alpha = 0.10f * hi))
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
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlyphIcon(icon, color, 26.dp)
        Spacer(Modifier.width(16.dp))
        BasicText(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = color, fontSize = 20.sp)
        )
    }
}
