package com.duties.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import com.kyant.backdrop.Backdrop

/*
 * Pins.kt — pinned messages (the bar under the name bar + the list to choose from) and the quote of a reply.
 *
 *  - PinnedBar        : under the top bar, shows the newest pinned message. One pin = a tap goes straight to it;
 *                       several pins = a tap opens [PinPickerOverlay] and the person chooses which one to go to.
 *  - ReplyQuote       : the small quote at the top of a bubble that answers another message (tap = go to that message).
 *  - messageSnippet   : the short text that stands for a message (its text, or "picture" / "video").
 */

private val PIN_ACCENT_FALLBACK = Color(0xFFFF9A2E)

/** A short one-line text that stands for [m] in the pinned bar, the list and the reply strip. */
internal fun messageSnippet(ctx: Context, m: ChatMessage): String = when (m.kind) {
    "image" -> ctx.getString(R.string.chat_media_image)
    "video" -> ctx.getString(R.string.chat_media_video)
    "audio" -> ctx.getString(R.string.chat_media_voice)
    else -> m.text.replace('\n', ' ').trim().take(100)
}

/** What a reply to this message (or album) points to. */
internal fun replyRefOf(ctx: Context, msgs: List<ChatMessage>): ReplyRef {
    val m = msgs.first()
    val text = if (msgs.size > 1) ctx.getString(R.string.chat_media_album, msgs.size) else messageSnippet(ctx, m)
    return ReplyRef(m.id, m.name, text)
}

@Composable
internal fun PinnedBar(
    count: Int,
    text: String,
    backdrop: Backdrop,
    dark: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val accent = AppAccent.pick(PIN_ACCENT_FALLBACK)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 6.dp)
            .height(50.dp)
            .liquidCard(backdrop, shape, dark)
            .background(Color.White.copy(alpha = 0.80f), shape)
            .clip(shape)
            .pointerInput(count) { detectTapGestures(onTap = { onClick() }) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).height(30.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            BasicText(
                if (count == 1) stringResource(R.string.pin_bar_one) else stringResource(R.string.pin_bar_many, count),
                maxLines = 1,
                style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            )
            BasicText(
                text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = WhiteButtonInk, fontSize = 14.sp, textDirection = TextDirection.Content)
            )
        }
        Spacer(Modifier.width(8.dp))
        GlyphIcon(R.drawable.ic_pin, Color(0xFF6B6F7B), 20.dp)
    }
}

/**
 * The list of the pinned messages (newest first). Tapping one closes the list and [onPick] takes the chat to that message.
 * [topPx] = the height of the top bars, the list opens right under them.
 */
@Composable
internal fun PinPickerOverlay(
    open: Boolean,
    items: List<ChatMessage>,
    topPx: Int,
    dark: Boolean,
    backdrop: Backdrop,
    textOf: (ChatMessage) -> String,
    timeOf: (ChatMessage) -> String,
    onPick: (ChatMessage) -> Unit,
    onDismiss: () -> Unit
) {
    val p = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    var shownItems by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    if (open) shownItems = items
    LaunchedEffect(open) {
        if (open) {
            visible = true
            p.snapTo(0f)
            p.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 430f))
        } else if (visible) {
            p.animateTo(0f, tween(140))
            visible = false
        }
    }
    if (!visible) return
    BackHandler(enabled = open) { onDismiss() }

    val fg = if (dark) Color.White else Color(0xFF101114)
    val sub = if (dark) Color(0xFFB0B3B8) else Color(0xFF6B6F7B)
    val accent = AppAccent.pick(PIN_ACCENT_FALLBACK)
    val density = LocalDensity.current
    val shape = RoundedCornerShape(26.dp)

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    ) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = with(density) { topPx.toDp() } + 2.dp)
                .padding(horizontal = 12.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val k = p.value
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    val s = 0.9f + 0.1f * k
                    scaleX = s
                    scaleY = s
                    alpha = (k * 1.8f).coerceIn(0f, 1f)
                    translationY = (1f - k.coerceIn(0f, 1f)) * -10.dp.toPx()
                }
                .liquidCard(backdrop, shape, dark)
                .background(
                    if (dark) Color(0xFF16161C).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.90f),
                    shape
                )
                .pointerInput(Unit) { detectTapGestures { } }          // taps on the list do not close it
                .padding(8.dp)
        ) {
            BasicText(
                stringResource(R.string.pin_picker_title),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = TextStyle(color = sub, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            )
            LazyColumn(Modifier.heightIn(max = 330.dp)) {
                items(shownItems, key = { it.id }) { m ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .pointerInput(m.id) { detectTapGestures(onTap = { onPick(m) }) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) { GlyphIcon(R.drawable.ic_pin, accent, 18.dp) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                textOf(m),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(color = fg, fontSize = 15.sp, lineHeight = 20.sp, textDirection = TextDirection.Content)
                            )
                            BasicText(
                                timeOf(m),
                                maxLines = 1,
                                style = TextStyle(color = sub, fontSize = 11.sp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The quote at the top of a bubble that answers another message. Tap = go to the message, long press = the message menu. */
@Composable
internal fun ReplyQuote(
    name: String,
    text: String,
    isMedia: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val accent = AppAccent.pick(PIN_ACCENT_FALLBACK)
    Row(
        Modifier
            .padding(if (isMedia) PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 6.dp) else PaddingValues(bottom = 6.dp))
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.12f))
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() }) }
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            if (name.isNotBlank()) {
                BasicText(
                    name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                )
            }
            BasicText(
                text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = Color(0xFF55586A), fontSize = 13.sp, lineHeight = 17.sp, textDirection = TextDirection.Content)
            )
        }
    }
}

/** Inside the writing bar, above the text: "Reply to X" + a short piece of that message + a close button. */
@Composable
internal fun ReplyStrip(name: String, text: String, sub: Color, fg: Color, onClose: () -> Unit) {
    val accent = AppAccent.pick(PIN_ACCENT_FALLBACK)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 6.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).height(34.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                stringResource(R.string.reply_to_name, name.ifBlank { "?" }),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            )
            BasicText(
                text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = fg.copy(alpha = 0.8f), fontSize = 13.sp, textDirection = TextDirection.Content)
            )
        }
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) },
            contentAlignment = Alignment.Center
        ) { GlyphIcon(R.drawable.ic_close, sub, 18.dp) }
    }
}
