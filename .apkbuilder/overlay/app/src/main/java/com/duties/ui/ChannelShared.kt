package com.duties.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import com.kyant.backdrop.Backdrop
import java.text.DateFormat
import java.util.Date

/*
 * ChannelShared.kt — what the channel page (ChannelEdit.kt) shows under the photo / name:
 *
 *   - a "Members" BUTTON (flat iOS 27 card or liquid glass card, whatever the app style is: it uses [liquidCard]). It opens the
 *     members on a NEW screen with a back button (the cards are drawn by ChannelEdit.kt, this file only gives the screen).
 *   - a BAR under it with 4 options: Media (pictures + videos), Files, Links, Voice messages. Each one opens a new screen with
 *     everything of that kind that was sent in the channel. Every item has an EYE button: it closes the channel page and the chat
 *     scrolls to that message (and the bubble flashes), see ChatMorph's jump request in ChatScreen.kt.
 *
 * The messages come from a second [ChatState] of the same channel (the last 200 messages, the same ones the chat shows).
 * The app has no way to send "files" yet (the chat only sends pictures, videos and voice), so the Files screen shows the
 * messages with kind == "file": it is empty until the chat can send them.
 */

internal const val SUB_NONE = 0
internal const val SUB_MEMBERS = 1
internal const val SUB_MEDIA = 2
internal const val SUB_FILES = 3
internal const val SUB_LINKS = 4
internal const val SUB_VOICE = 5

private val BlueMedia = Color(0xFF0A84FF)
private val OrangeFiles = Color(0xFFFF9F0A)
private val GreenLinks = Color(0xFF30D158)
private val PurpleVoice = Color(0xFFBF5AF2)

/** The messages of the channel for the screens below. [enabled] = false stops listening (nothing is open). */
@Composable
internal fun rememberChannelMessages(
    channelId: String,
    channelName: String,
    uid: String,
    myName: String,
    enabled: Boolean
): ChatState {
    val context = LocalContext.current
    val nameNow by rememberUpdatedState(myName)
    val chat = remember(channelId) { ChatState(context.applicationContext, channelId, uid, channelName) { nameNow } }
    DisposableEffect(chat, enabled) {
        if (enabled) chat.start()
        onDispose { chat.stop() }
    }
    return chat
}

// =====================================================================
// The two cards of the channel page
// =====================================================================

/** The "Members" button: a colored icon, the title, the number of members and an arrow. */
@Composable
internal fun MembersEntryCard(
    subtitle: String,
    dark: Boolean,
    fg: Color,
    accent: Color,
    bd: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier
            .fillMaxWidth()
            .bounceClick(onClick = onClick)
            .liquidCard(bd, shape, dark)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIconSquare(accent, 44.dp) { GlyphIcon(R.drawable.ic_people, Color.White, 24.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                stringResource(R.string.channel_members_btn),
                style = TextStyle(color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(2.dp))
            BasicText(subtitle, style = TextStyle(color = fg.copy(alpha = 0.55f), fontSize = 13.sp))
        }
        Spacer(Modifier.width(8.dp))
        GlyphIcon(R.drawable.ic_chevron_left, fg.copy(alpha = 0.45f), 22.dp)
    }
}

/** The bar under the members button: Media / Files / Links / Voice messages. [onOpen] gets SUB_MEDIA ... SUB_VOICE. */
@Composable
internal fun SharedBar(
    dark: Boolean,
    fg: Color,
    bd: Backdrop,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier
            .fillMaxWidth()
            .liquidCard(bd, shape, dark)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        SharedTile(R.drawable.ic_image, BlueMedia, stringResource(R.string.shared_media), fg, Modifier.weight(1f)) { onOpen(SUB_MEDIA) }
        SharedTile(R.drawable.ic_file, OrangeFiles, stringResource(R.string.shared_files), fg, Modifier.weight(1f)) { onOpen(SUB_FILES) }
        SharedTile(R.drawable.ic_link, GreenLinks, stringResource(R.string.shared_links), fg, Modifier.weight(1f)) { onOpen(SUB_LINKS) }
        SharedTile(R.drawable.ic_mic, PurpleVoice, stringResource(R.string.shared_voice), fg, Modifier.weight(1f)) { onOpen(SUB_VOICE) }
    }
}

@Composable
private fun SharedTile(icon: Int, tint: Color, label: String, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .bounceClick(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(icon, tint, 24.dp) }
        Spacer(Modifier.height(7.dp))
        BasicText(
            label,
            maxLines = 2,
            style = TextStyle(color = fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        )
    }
}

// =====================================================================
// The new screen (members / media / files / links / voice): slides in over the channel page
// =====================================================================

/**
 * Hosts the sub screens. [sub] = SUB_NONE closes it (it slides back out, then it is removed). [content] draws the body of
 * the shown screen; its top padding leaves room for the bar (back button + title) that is drawn over it.
 */
@Composable
internal fun ChannelSubHost(
    sub: Int,
    dark: Boolean,
    fg: Color,
    bd: Backdrop,
    onBack: () -> Unit,
    backgroundContent: @Composable BoxScope.() -> Unit,
    titleOf: @Composable (Int) -> String,
    content: @Composable (shown: Int, topPad: Dp) -> Unit
) {
    val p = remember { Animatable(0f) }
    var shown by remember { mutableIntStateOf(SUB_NONE) }
    LaunchedEffect(sub) {
        if (sub != SUB_NONE) {
            shown = sub
            p.snapTo(0f)
            p.animateTo(1f, tween(360, easing = SETTLE))
        } else if (shown != SUB_NONE) {
            p.animateTo(0f, tween(260, easing = SETTLE))
            shown = SUB_NONE
        }
    }
    if (shown == SUB_NONE) return

    val base = if (dark) Color.Black else Color(0xFFF4F5F9)
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barH = topInset + 10.dp + 48.dp + 14.dp
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                // comes in from the side (the right edge: the page is right-to-left) and fades in
                translationX = (1f - p.value) * size.width * 0.30f
                alpha = p.value.coerceIn(0f, 1f)
            }
            .background(base)
            .pointerInput(Unit) { detectTapGestures { } }          // covers what is below
    ) {
        backgroundContent()
        content(shown, barH)
        // the list scrolls under the bar: a soft fade of the page color behind it
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(barH + 10.dp)
                .background(Brush.verticalGradient(listOf(base.copy(alpha = 0.95f), base.copy(alpha = 0f))))
        )
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassSurface(
                backdrop = bd,
                container = if (dark) Color(0xFF121212).copy(alpha = 0.40f) else Color.White.copy(alpha = 0.50f),
                modifier = Modifier.size(48.dp),
                onClick = onBack
            ) { GlyphIcon(R.drawable.ic_back, fg, 22.dp) }
            Spacer(Modifier.width(14.dp))
            BasicText(
                titleOf(shown),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = fg, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

// =====================================================================
// The eye button + small helpers
// =====================================================================

/** The eye: goes to the message in the chat. [onMedia] = a small dark one that sits on a picture. */
@Composable
internal fun EyeButton(dark: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onMedia: Boolean = false) {
    val fg = if (dark) Color.White else Color(0xFF101114)
    val fill = when {
        onMedia -> Color.Black.copy(alpha = 0.50f)
        AppStyle.ios27 -> AppStyle.button(dark)
        else -> fg.copy(alpha = 0.10f)
    }
    val ink = if (onMedia) Color.White else fg
    Box(
        modifier
            .bounceClick(onClick = onClick)
            .size(if (onMedia) 32.dp else 42.dp)
            .clip(CircleShape)
            .background(fill),
        contentAlignment = Alignment.Center
    ) { GlyphIcon(R.drawable.ic_eye, ink, if (onMedia) 18.dp else 22.dp) }
}

@Composable
private fun SharedEmpty(text: String, loaded: Boolean, fg: Color, topPad: Dp) {
    Box(Modifier.fillMaxSize().padding(top = topPad, start = 40.dp, end = 40.dp, bottom = 80.dp), contentAlignment = Alignment.Center) {
        if (loaded) {
            BasicText(
                text,
                style = TextStyle(color = fg.copy(alpha = 0.55f), fontSize = 16.sp, textAlign = TextAlign.Center)
            )
        }
    }
}

private fun sharedDur(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(s / 60, s % 60)
}

private fun sharedDate(ms: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

// =====================================================================
// Media: pictures and videos, three in a row
// =====================================================================

@Composable
internal fun SharedMediaGrid(
    msgs: List<ChatMessage>,
    loaded: Boolean,
    topPad: Dp,
    dark: Boolean,
    fg: Color,
    onJump: (String) -> Unit
) {
    val items = remember(msgs) { msgs.filter { it.kind == "image" || it.kind == "video" }.sortedByDescending { it.createdAtMs } }
    if (items.isEmpty()) {
        SharedEmpty(stringResource(R.string.shared_empty_media), loaded, fg, topPad)
        return
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad, bottom = bottom + 30.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        gridItems(items, key = { it.id }) { m -> MediaCell(m, dark, onJump) }
    }
}

@Composable
private fun MediaCell(m: ChatMessage, dark: Boolean, onJump: (String) -> Unit) {
    val bmp = remember(m.id) { m.thumb?.let { decodeUserPhoto(it) } }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f))
    ) {
        if (bmp != null) {
            val img = remember(bmp) { bmp.asImageBitmap() }
            Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            GlyphIcon(R.drawable.ic_image, Color.White.copy(alpha = 0.5f), 30.dp, Modifier.align(Alignment.Center))
        }
        if (m.kind == "video") {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(R.drawable.ic_play, Color.White, 20.dp) }
            if (m.durMs > 0) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    BasicText(sharedDur(m.durMs), style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium))
                }
            }
        }
        // the eye, on the corner of every picture / video
        EyeButton(dark, onClick = { onJump(m.id) }, onMedia = true, modifier = Modifier.align(Alignment.TopStart).padding(5.dp))
    }
}

// =====================================================================
// Files (empty until the chat can send files), links, voice messages
// =====================================================================

@Composable
internal fun SharedFilesList(
    msgs: List<ChatMessage>,
    loaded: Boolean,
    topPad: Dp,
    dark: Boolean,
    fg: Color,
    fill: Color,
    onJump: (String) -> Unit
) {
    val items = remember(msgs) { msgs.filter { it.kind == "file" }.sortedByDescending { it.createdAtMs } }
    if (items.isEmpty()) {
        SharedEmpty(stringResource(R.string.shared_empty_files), loaded, fg, topPad)
        return
    }
    SharedColumn(topPad) {
        items(items, key = { it.id }) { m ->
            SharedRow(R.drawable.ic_file, OrangeFiles, m.text.ifBlank { m.name }, null, m.name + " · " + sharedDate(m.createdAtMs), fill, fg, dark, onClick = null) { onJump(m.id) }
        }
    }
}

/** One link of a message (a message can have several). */
private class LinkItem(val key: String, val msgId: String, val url: String, val sender: String, val at: Long)

private val URL_REGEX = Regex("""(?:https?://|www\.)[^\s<>"']+""", RegexOption.IGNORE_CASE)

private fun linksOf(msgs: List<ChatMessage>): List<LinkItem> {
    val out = ArrayList<LinkItem>()
    for (m in msgs) {
        if (m.kind != null) continue
        var i = 0
        for (hit in URL_REGEX.findAll(m.text)) {
            val url = hit.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '»', '،', '؛', '؟')
            if (url.length < 5) continue
            out += LinkItem(m.id + "#" + i++, m.id, url, m.name, m.createdAtMs)
        }
    }
    return out.sortedByDescending { it.at }
}

@Composable
internal fun SharedLinksList(
    msgs: List<ChatMessage>,
    loaded: Boolean,
    topPad: Dp,
    dark: Boolean,
    fg: Color,
    fill: Color,
    onJump: (String) -> Unit
) {
    val context = LocalContext.current
    val links = remember(msgs) { linksOf(msgs) }
    if (links.isEmpty()) {
        SharedEmpty(stringResource(R.string.shared_empty_links), loaded, fg, topPad)
        return
    }
    SharedColumn(topPad) {
        items(links, key = { it.key }) { l ->
            val host = remember(l.url) {
                l.url.substringAfter("://").removePrefix("www.").substringBefore('/').substringBefore('?')
            }
            SharedRow(
                R.drawable.ic_link, GreenLinks, host, l.url, l.sender + " · " + sharedDate(l.at), fill, fg, dark,
                onClick = {
                    // a link: open it (www.… gets https://)
                    val full = if (l.url.startsWith("http", ignoreCase = true)) l.url else "https://" + l.url
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(full)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            ) { onJump(l.msgId) }
        }
    }
}

@Composable
internal fun SharedVoiceList(
    msgs: List<ChatMessage>,
    loaded: Boolean,
    topPad: Dp,
    dark: Boolean,
    fg: Color,
    fill: Color,
    onJump: (String) -> Unit
) {
    val items = remember(msgs) { msgs.filter { it.kind == "audio" }.sortedByDescending { it.createdAtMs } }
    if (items.isEmpty()) {
        SharedEmpty(stringResource(R.string.shared_empty_voice), loaded, fg, topPad)
        return
    }
    SharedColumn(topPad) {
        items(items, key = { it.id }) { m ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(fill)
                    .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(PurpleVoice.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(R.drawable.ic_mic, PurpleVoice, 24.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(
                        m.name.ifBlank { "?" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(Modifier.height(4.dp))
                    WaveBars(m.wave, PurpleVoice, Modifier.width(120.dp).height(20.dp))
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        sharedDur(m.durMs) + " · " + sharedDate(m.createdAtMs),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = fg.copy(alpha = 0.55f), fontSize = 12.sp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                EyeButton(dark, onClick = { onJump(m.id) })
            }
        }
    }
}

/** The shape of a voice message: one bar per digit (0-9) of [wave], at most 30 bars. */
@Composable
private fun WaveBars(wave: String?, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val digits = wave?.filter { it in '0'..'9' }.orEmpty()
        val n = 30
        val gap = 2.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val level = if (digits.isEmpty()) 0.35f
            else (digits[(i * digits.length / n).coerceAtMost(digits.length - 1)] - '0') / 9f
            val h = size.height * (0.18f + 0.82f * level)
            drawRoundRect(
                color.copy(alpha = 0.85f),
                Offset(i * (bw + gap), (size.height - h) / 2f),
                Size(bw, h),
                CornerRadius(bw / 2f)
            )
        }
    }
}

@Composable
private fun SharedColumn(topPad: Dp, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad, bottom = bottom + 30.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

/** A row of the files / links lists: icon, title, a second line (the link), who + when, and the eye. */
@Composable
private fun SharedRow(
    icon: Int,
    tint: Color,
    title: String,
    link: String?,
    meta: String,
    fill: Color,
    fg: Color,
    dark: Boolean,
    onClick: (() -> Unit)?,
    onEye: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .then(if (onClick != null) Modifier.bounceClick(onClick = onClick) else Modifier)
            .background(fill)
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(icon, tint, 24.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
            if (link != null) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    link,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = tint, fontSize = 13.sp)
                )
            }
            Spacer(Modifier.height(3.dp))
            BasicText(
                meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = fg.copy(alpha = 0.55f), fontSize = 12.sp)
            )
        }
        Spacer(Modifier.width(8.dp))
        EyeButton(dark, onClick = onEye)
    }
}
