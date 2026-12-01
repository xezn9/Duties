package com.duties.ui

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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawBehind
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import android.widget.Toast
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import kotlinx.coroutines.delay

/**
 * Home tab: the channels of the account as a chat list (photo, name, last line, number of members).
 * The newest channel is on top. Empty for now when there are no channels. The rows sit directly on the dotted
 * page (no glass plate behind them).
 *
 * Archive: archived channels leave the main list and wait in a "Archived" section on top (tap it to open / close it).
 * Mute: a muted channel shows a small crossed bell and a grey unread badge (no push notification, see Push.kt).
 *
 * Entering the tab: the rows come in one after another, right behind the title (HyperSpring cascade: each row
 * rises, sharpens from a blur and settles). Long press on a row: a small menu (see ChannelMenu.kt).
 */
@Composable
internal fun HomePage(
    dark: Boolean,
    backdrop: Backdrop,
    channels: List<Channel>,
    invites: List<Invite>,
    cascade: Cascade,
    onAccept: (Invite) -> Unit,
    onDecline: (Invite) -> Unit,
    onConfirmRequest: (ConfirmRequest) -> Unit,
    modifier: Modifier = Modifier,
    /** The channel whose chat is open / opening: its row is hidden because the chat grows out of it (see Chat.kt). */
    hiddenChannelId: String? = null,
    /** Goes up each time the tab is shown again: everything comes in again (see MainScreen). */
    replay: Int = 0,
    /** Tap on a row: the channel, where its row is (root coordinates) and a way to ask where it is NOW. */
    onOpenChat: (Channel, Rect, () -> Rect?) -> Unit = { _, _, _ -> }
) {
    val textColor = if (dark) Color.White else Color(0xFF101114)
    val subColor = if (dark) Color(0xFFB0B3B8) else Color(0xFF55586A)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // long press menu ("are you sure?" is a LiquidDialog drawn by MainScreen, over the whole screen)
    var menu by remember { mutableStateOf<MenuTarget?>(null) }
    val menuP = remember { Animatable(0f) }
    val context = LocalContext.current
    // archived channels wait in their own section (closed until the person taps it)
    val archivedIds = ChannelPrefs.archived
    val activeChannels = channels.filter { it.id !in archivedIds }
    val archivedChannels = channels.filter { it.id in archivedIds }
    var showArchived by remember { mutableStateOf(false) }
    val archivedOpen = showArchived && archivedChannels.isNotEmpty()
    // rows that already came in: they do not come in again when they are scrolled back into view
    val played = remember { HashSet<String>() }
    // the tab is shown again: forget what came in, so the rows come in again
    remember(replay) { played.clear() }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(modifier.fillMaxWidth()) {
            if (channels.isEmpty() && invites.isEmpty()) {
                key(replay) {
                    Reveal(delayMs = remember { cascade.take() }, modifier = Modifier.fillMaxSize(), dy = 14.dp) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 60.dp), contentAlignment = Alignment.TopCenter) {
                            BasicText(
                                stringResource(R.string.home_empty),
                                style = TextStyle(color = subColor, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                            )
                        }
                    }
                }
            } else {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // while the menu is open the list behind it softly blurs
                            val v = menuP.value.coerceIn(0f, 1f)
                            renderEffect = blurEffect(5.dp.toPx() * v)
                        },
                    contentPadding = PaddingValues(top = 8.dp, bottom = 130.dp + navBottom)
                ) {
                    if (invites.isNotEmpty()) {
                        item(key = "invites-title") {
                            Entrance("invites-title", played, cascade, true, replay, Modifier.animateItem()) {
                                BasicText(
                                    stringResource(R.string.home_invites_title) + "  (" + invites.size + ")",
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                                    style = TextStyle(color = subColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                        items(invites, key = { "inv-" + it.id }) { inv ->
                            Entrance("inv-" + inv.id, played, cascade, true, replay, Modifier.animateItem()) {
                                InviteCard(
                                    inv, dark, backdrop, textColor, subColor,
                                    onAccept = { onAccept(inv) },
                                    onDecline = { onDecline(inv) }
                                )
                            }
                        }
                        if (channels.isNotEmpty()) {
                            item(key = "chats-title") {
                                Entrance("chats-title", played, cascade, true, replay, Modifier.animateItem()) {
                                    BasicText(
                                        stringResource(R.string.home_channels_title),
                                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 2.dp),
                                        style = TextStyle(color = subColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }
                    if (archivedChannels.isNotEmpty()) {
                        item(key = "archive-header") {
                            Entrance("archive-header", played, cascade, true, replay, Modifier.animateItem()) {
                                ArchiveHeader(
                                    count = archivedChannels.size,
                                    open = archivedOpen,
                                    textColor = textColor,
                                    subColor = subColor,
                                    onClick = { showArchived = !showArchived }
                                )
                            }
                        }
                        if (archivedOpen) {
                            items(archivedChannels, key = { "ch-" + it.id }) { ch ->
                                Entrance("ch-" + ch.id, played, cascade, false, replay, Modifier.animateItem()) {
                                    ChannelRow(
                                        ch, dark, textColor, subColor,
                                        hidden = ch.id == hiddenChannelId,
                                        onOpen = { bounds, now -> onOpenChat(ch, bounds, now) },
                                        onLongPress = { bounds ->
                                            if (menu == null) menu = MenuTarget(ch, bounds)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(activeChannels, key = { _, ch -> "ch-" + ch.id }) { index, ch ->
                        // only the rows that are on the screen when the tab opens come in one by one
                        Entrance("ch-" + ch.id, played, cascade, index < FIRST_SCREEN_ROWS, replay, Modifier.animateItem()) {
                            ChannelRow(
                                ch, dark, textColor, subColor,
                                hidden = ch.id == hiddenChannelId,
                                onOpen = { bounds, now -> onOpenChat(ch, bounds, now) },
                                onLongPress = { bounds ->
                                    if (menu == null) menu = MenuTarget(ch, bounds)
                                }
                            )
                        }
                    }
                }
            }

            ChannelActionOverlay(
                target = menu,
                p = menuP,
                dark = dark,
                backdrop = backdrop,
                onDismiss = { menu = null },
                onAction = { ch, action ->
                    menu = null
                    when (action) {
                        ChannelAction.Archive -> {
                            val now = ChannelPrefs.toggleArchived(context, ch.id)
                            Toast.makeText(
                                context,
                                context.getString(if (now) R.string.home_toast_archived else R.string.home_toast_unarchived),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        ChannelAction.Mute -> {
                            val now = ChannelPrefs.toggleMuted(context, ch.id)
                            Toast.makeText(
                                context,
                                context.getString(if (now) R.string.home_toast_muted else R.string.home_toast_unmuted),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        ChannelAction.Delete, ChannelAction.Leave -> onConfirmRequest(ConfirmRequest(ch, action))
                    }
                }
            )
        }
    }
}

private const val FIRST_SCREEN_ROWS = 9

/**
 * How far a row has come in (0..1, a little over 1 while the spring settles). The parts of a row (photo, texts, the
 * members pill) read it to come in one after another. Outside of the Home list (the chat animation draws the same
 * row) it is 1: nothing is animated.
 */
internal val LocalRowIntro = compositionLocalOf<() -> Float> { { 1f } }

/** "Back out": 0 -> 1 with a small overshoot (the photo / pill pops in a little too big, then settles). */
private fun backOut(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val u = x - 1f
    return 1f + c3 * u * u * u + c1 * u * u
}

/** [v] mapped from [from]..[from]+[len] to 0..1. */
private fun part(v: Float, from: Float, len: Float): Float = ((v - from) / len).coerceIn(0f, 1f)

/**
 * HyperSpring entrance of one list element: it waits for its turn in the tab's [cascade], then rises on a soft spring,
 * sharpens from a blur and settles; inside a channel row the photo pops, the texts slide out from the photo and the
 * members pill pops last (see [ChannelRowContent]). [animate] = false (rows far below the screen) shows it at once, and
 * an element that already came in once ([played]) is never animated again, until [replay] goes up (the tab is shown
 * again).
 */
@Composable
private fun Entrance(
    key: String,
    played: MutableSet<String>,
    cascade: Cascade,
    animate: Boolean,
    replay: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val skip = remember(replay) { !animate || key in played }
    val delayMs = remember(replay) { if (skip) 0 else cascade.take() }
    val a = remember(replay) { Animatable(if (skip) 1f else 0f) }
    LaunchedEffect(replay) {
        played += key
        if (!skip) {
            delay(delayMs.toLong())
            a.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 190f))
        }
    }
    val intro = remember(a) { { a.value } }
    CompositionLocalProvider(LocalRowIntro provides intro) {
        Box(
            modifier.graphicsLayer {
                val t = a.value
                alpha = (t * 1.6f).coerceIn(0f, 1f)
                translationY = (1f - t) * 34.dp.toPx()
                val s = 0.92f + 0.08f * t
                scaleX = s
                scaleY = s
                renderEffect = blurEffect((12.dp.toPx() * (1f - t)).coerceAtLeast(0f))
            }
        ) { content() }
    }
}

/** The "Archived" line on top of the list (like Telegram): tap it to show / hide the archived channels. */
@Composable
private fun ArchiveHeader(
    count: Int,
    open: Boolean,
    textColor: Color,
    subColor: Color,
    onClick: () -> Unit
) {
    val turn by animateFloatAsState(if (open) -90f else 0f, spring(dampingRatio = 0.7f, stiffness = 400f), label = "archiveChevron")
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "archivePress")
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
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
            .padding(horizontal = ROW_PAD_H, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(ROW_AVATAR).clip(CircleShape).background(subColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(R.drawable.ic_archive, subColor, 28.dp) }
        Spacer(Modifier.width(14.dp))
        BasicText(
            stringResource(R.string.home_archived_title),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            style = TextStyle(color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        )
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(subColor.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                count.toString(),
                style = TextStyle(color = subColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            )
        }
        Spacer(Modifier.width(8.dp))
        GlyphIcon(R.drawable.ic_chevron_left, subColor, 20.dp, Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** An invitation: who invited me to which channel, with Accept / Decline. */
@Composable
private fun InviteCard(
    inv: Invite,
    dark: Boolean,
    backdrop: Backdrop,
    textColor: Color,
    subColor: Color,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .liquidCard(backdrop, shape, dark)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(inv.photo, inv.channelName, 54.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    stringResource(R.string.home_invite_label),
                    style = TextStyle(color = AppAccent.pick(Color(0xFFFF9A2E)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    inv.channelName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    stringResource(R.string.home_invite_from, inv.fromUsername.ifBlank { inv.fromName }),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = subColor, fontSize = 13.sp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiquidButton(
                onClick = onAccept,
                backdrop = backdrop,
                tint = AppAccent.deep(Color(0xFFDB7608)),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                BasicText(
                    stringResource(R.string.home_invite_accept),
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                )
            }
            LiquidButton(
                onClick = onDecline,
                backdrop = backdrop,
                surfaceColor = if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.30f),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                BasicText(
                    stringResource(R.string.home_invite_decline),
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(color = textColor, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

/** Channel photo, or the first letter on a colourful circle. */
@Composable
internal fun Avatar(
    photo: android.graphics.Bitmap?,
    name: String,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFFFF8A00), Color(0xFFFF375F)))),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            val img = remember(photo) { photo.asImageBitmap() }
            Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            BasicText(
                name.trim().take(1).uppercase(),
                style = TextStyle(color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun ChannelRow(
    ch: Channel,
    dark: Boolean,
    textColor: Color,
    subColor: Color,
    hidden: Boolean,
    onOpen: (Rect, () -> Rect?) -> Unit,
    onLongPress: (Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val boundsNow: () -> Rect? = remember {
        {
            val c = coords[0]
            if (c != null && c.isAttached) c.boundsInRoot() else null
        }
    }
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed) 0.965f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "rowPress")
    Box(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords[0] = it }
            .graphicsLayer {
                scaleX = press
                scaleY = press
                // the chat grows out of this row, so the row itself is not drawn while the chat is open
                alpha = if (hidden) 0f else 1f
            }
            .pointerInput(ch.id) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        val c = coords[0]
                        if (c != null && c.isAttached) onOpen(c.boundsInRoot(), boundsNow)
                    },
                    onLongPress = {
                        val c = coords[0]
                        if (c != null && c.isAttached) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPress(c.boundsInRoot())
                        }
                    }
                )
            }
    ) {
        ChannelRowContent(ch, textColor, subColor, hideAvatar = false, unread = ChatUnread.counts[ch.id] ?: 0)
    }
}

/**
 * What a channel row looks like. Shared with the chat animation (Chat.kt), which draws the very same row while
 * it grows into the chat (the avatar is drawn by the animation itself, so it can fly to the chat's top bar).
 */
@Composable
internal fun ChannelRowContent(
    ch: Channel,
    textColor: Color,
    subColor: Color,
    hideAvatar: Boolean,
    modifier: Modifier = Modifier,
    /** Unread messages: shows the orange badge (0 = none). The chat animation draws the row without it. */
    unread: Int = 0
) {
    // how far the row has come in (see Entrance): the parts of the row come in one after another
    val intro = LocalRowIntro.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = ROW_PAD_H, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(
            ch.photo, ch.name, ROW_AVATAR,
            Modifier.graphicsLayer {
                alpha = if (hideAvatar) 0f else 1f
                // the photo pops first
                val s = 0.5f + 0.5f * backOut(part(intro(), 0.05f, 0.65f))
                scaleX = s
                scaleY = s
            }
        )
        Spacer(Modifier.width(14.dp))
        Column(
            Modifier
                .weight(1f)
                .graphicsLayer {
                    // the texts slide out from the photo
                    val k = part(intro(), 0.15f, 0.65f)
                    alpha = k
                    translationX = (1f - k) * 24.dp.toPx() * (if (rtl) 1f else -1f)
                }
        ) {
            BasicText(
                ch.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(3.dp))
            BasicText(
                if (ch.bio.isNotBlank()) ch.bio else "@" + ch.username,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = subColor, fontSize = 14.sp)
            )
        }
        Spacer(Modifier.width(10.dp))
        // muted channel (see ChannelPrefs): a small crossed bell, and the unread badge turns grey
        val muted = ChannelPrefs.isMuted(ch.id)
        if (muted) {
            GlyphIcon(R.drawable.ic_mute, subColor, 16.dp)
            Spacer(Modifier.width(8.dp))
        }
        if (unread > 0) {
            UnreadBadge(unread, muted)
            Spacer(Modifier.width(8.dp))
        }
        // how many people are in the channel right now
        Row(
            Modifier
                .graphicsLayer {
                    // the members pill pops last
                    val k = part(intro(), 0.35f, 0.6f)
                    alpha = k
                    val s = 0.3f + 0.7f * backOut(k)
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(50))
                .background(subColor.copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlyphIcon(R.drawable.ic_people, subColor, 16.dp)
            Spacer(Modifier.width(5.dp))
            BasicText(
                ch.memberCount.toString(),
                style = TextStyle(color = subColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

internal val ROW_AVATAR = 58.dp
internal val ROW_PAD_H = 20.dp

/** Orange round badge (grey when the channel is muted) with the number of unread messages; it pops in with a spring each time the number changes. */
@Composable
private fun UnreadBadge(count: Int, muted: Boolean = false) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(count) {
        pop.snapTo(0.75f)
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
    }
    Box(
        Modifier
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
            .defaultMinSize(minWidth = 26.dp, minHeight = 26.dp)
            .clip(RoundedCornerShape(50))
            .background(
                if (muted) Brush.linearGradient(listOf(Color(0xFF7C7F88), Color(0xFF7C7F88)))
                else Brush.linearGradient(listOf(Color(0xFFFF8A00), Color(0xFFFF375F)))
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            if (count > 99) "99+" else count.toString(),
            maxLines = 1,
            softWrap = false,
            style = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        )
    }
}
