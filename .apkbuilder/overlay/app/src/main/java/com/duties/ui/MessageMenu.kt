package com.duties.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidDialog
import kotlin.math.roundToInt

/*
 * MessageMenu.kt — what a long press on a message (inside a chat) opens.
 *
 *   The owner / a supervisor, on his own message or on the message of another supervisor:
 *        Delete for everyone, Delete for me, Pin (or Unpin), Reply
 *   The owner, on the message of anybody else (an ordinary member / a supervisor that was removed):
 *        Delete for me, Pin (or Unpin) for everybody, Reply
 *   Everybody else (an ordinary member on a message of somebody else):
 *        Pin for me (or Unpin for me), Delete for me
 *
 *  Pin = for everybody (stored in the database, only supervisors), Pin for me = this phone only.
 *  Reply = the message is quoted in the next message that is sent (see ChatScreen / Pins.kt).
 *  The look is the one of the channel menu (ChannelMenu.kt): a small glass menu that springs open next to the bubble.
 */

private val MSG_DANGER = Color(0xFFFF453A)
private val MSG_MENU_W = 220.dp
private val MSG_ITEM_H = 50.dp
private val MSG_MENU_PAD = 8.dp

internal enum class MessageAction { DeleteAll, DeleteMe, Pin, Unpin, PinMe, UnpinMe, Reply }

/** The message (or the album = several messages) that was pressed, where its bubble is, and what the menu offers. */
internal class MessageTarget(
    val msgs: List<ChatMessage>,
    val bubble: Rect,
    val mine: Boolean,
    val actions: List<MessageAction>
)

/**
 * What the person may do with [m] (delete / pin are also enforced by database.rules.json):
 *  - owner / supervisor on his own message or on a message of the owner / another supervisor -> the 4 options
 *  - the owner on any other message -> delete for me, pin / unpin for everybody (the rules already let him), reply
 *  - his own message but he is not a supervisor any more -> delete for everyone, delete for me, pin for me
 *  - anything else -> pin for me, delete for me
 * [pinned] = pinned for everybody, [pinnedMe] = pinned for me only.
 */
internal fun messageActions(
    channel: Channel,
    uid: String,
    m: ChatMessage,
    pinned: Boolean,
    pinnedMe: Boolean
): List<MessageAction> {
    val iAmSupervisor = channel.canWrite(uid)
    val iAmOwner = channel.ownerUid == uid
    val senderIsSupervisor = m.uid == channel.ownerUid || m.uid in channel.admins
    // an ordinary member has nothing to do with a message that is already pinned for everybody
    val pinMe: MessageAction? = when {
        pinnedMe -> MessageAction.UnpinMe
        pinned -> null
        else -> MessageAction.PinMe
    }
    return when {
        iAmSupervisor && (m.uid == uid || senderIsSupervisor) ->
            listOf(
                MessageAction.DeleteAll,
                MessageAction.DeleteMe,
                if (pinned) MessageAction.Unpin else MessageAction.Pin,
                MessageAction.Reply
            )
        // the owner pins whatever he likes, even a message that is not his
        iAmOwner -> listOf(
            MessageAction.DeleteMe,
            if (pinned) MessageAction.Unpin else MessageAction.Pin,
            MessageAction.Reply
        )
        m.uid == uid -> listOfNotNull(MessageAction.DeleteAll, MessageAction.DeleteMe, pinMe)
        else -> listOfNotNull(pinMe, MessageAction.DeleteMe)
    }
}

private fun msgItemProgress(k: Float, index: Int): Float = ((k - 0.18f - index * 0.08f) / 0.45f).coerceIn(0f, 1f)

/** [p] is driven here (0 = closed, 1 = open). [target] null = closing; the menu stays until its closing animation ends. */
@Composable
internal fun MessageActionOverlay(
    target: MessageTarget?,
    p: Animatable<Float, AnimationVector1D>,
    dark: Boolean,
    backdrop: Backdrop,
    onAction: (MessageTarget, MessageAction) -> Unit,
    onDismiss: () -> Unit
) {
    var shown by remember { mutableStateOf<MessageTarget?>(null) }
    LaunchedEffect(target) {
        if (target != null) {
            shown = target
            p.snapTo(0f)
            p.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 420f))
        } else if (shown != null) {
            p.animateTo(0f, tween(150))
            shown = null
        }
    }
    val t = shown ?: return
    BackHandler(enabled = target != null) { onDismiss() }

    val fg = if (dark) Color.White else Color(0xFF101114)
    val density = LocalDensity.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val appDirection = LocalLayoutDirection.current

    // The positions below are absolute screen pixels (bubble.left / right, from positionInRoot). In a right-to-left layout
    // a child of the Box starts at the RIGHT edge, and absoluteOffset is added to that - so the menu (and the lit bubble)
    // landed (maxW - width) pixels too far to the right and came out of the screen. This layer is therefore laid out
    // left-to-right (x = 0 is the left edge, like the pixels), and the content of the menu goes back to the app direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
    ) {
        val w = with(density) { MSG_MENU_W.toPx() }
        val h = with(density) { (MSG_ITEM_H * t.actions.size + MSG_MENU_PAD * 2).toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val gap = with(density) { 6.dp.toPx() }
        val topSafe = with(density) { (statusTop + 76.dp).toPx() }          // under the name bar
        val bottomSafe = with(density) { (navBottom + 84.dp).toPx() }        // above the writing bar
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }

        val b = t.bubble.translate(-origin)
        // under the bubble if there is room, otherwise above it, otherwise over its middle
        val below = b.bottom + gap + h <= maxH - bottomSafe
        val above = !below && b.top - gap - h >= topSafe
        val y = when {
            below -> b.bottom + gap
            above -> b.top - gap - h
            else -> ((topSafe + maxH - bottomSafe - h) / 2f)
        }.coerceIn(margin, (maxH - h - margin).coerceAtLeast(margin))
        // the menu hangs from the side of the bubble that is next to the sender's photo
        val x = (if (t.mine) b.right - w else b.left).coerceIn(margin, (maxW - w - margin).coerceAtLeast(margin))

        // invisible layer: a tap anywhere else closes the menu
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
        )
        // the pressed bubble stays lit
        Box(
            Modifier
                // absoluteOffset: the chat is right-to-left, a plain offset{} would mirror the x of the bubble's real place on the screen
                .absoluteOffset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                .size(with(density) { b.width.toDp() }, with(density) { b.height.toDp() })
                .graphicsLayer { alpha = p.value.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(20.dp))
                .background(fg.copy(alpha = 0.10f))
        )

        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier
                .absoluteOffset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .width(MSG_MENU_W)
                .graphicsLayer {
                    val k = p.value
                    val open = k.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(if (t.mine) 1f else 0f, if (below) 0f else 1f)
                    val s = 0.55f + 0.45f * k
                    scaleX = s
                    scaleY = s
                    alpha = (open * 1.7f).coerceIn(0f, 1f)
                    translationY = (1f - open) * (if (below) -10.dp.toPx() else 10.dp.toPx())
                    renderEffect = blurEffect(14.dp.toPx() * (1f - open))
                }
                .liquidCard(backdrop, shape, dark)
                .background(
                    if (dark) Color(0xFF16161C).copy(alpha = 0.84f) else Color.White.copy(alpha = 0.88f),
                    shape
                )
                .pointerInput(Unit) { detectTapGestures { } }            // taps on the menu do not close it
                .padding(MSG_MENU_PAD)
        ) {
          CompositionLocalProvider(LocalLayoutDirection provides appDirection) {
            t.actions.forEachIndexed { i, a ->
                val danger = a == MessageAction.DeleteAll || a == MessageAction.DeleteMe
                MsgMenuItem(
                    icon = when (a) {
                        MessageAction.DeleteAll -> R.drawable.ic_delete_all
                        MessageAction.DeleteMe -> R.drawable.ic_delete
                        MessageAction.Pin, MessageAction.PinMe, MessageAction.Unpin, MessageAction.UnpinMe -> R.drawable.ic_pin
                        MessageAction.Reply -> R.drawable.ic_reply
                    },
                    label = stringResource(
                        when (a) {
                            MessageAction.DeleteAll -> R.string.msg_menu_delete_all
                            MessageAction.DeleteMe -> R.string.msg_menu_delete_me
                            MessageAction.Pin -> R.string.msg_menu_pin
                            MessageAction.PinMe -> R.string.msg_menu_pin_me
                            MessageAction.Unpin -> R.string.msg_menu_unpin
                            MessageAction.UnpinMe -> R.string.msg_menu_unpin_me
                            MessageAction.Reply -> R.string.msg_menu_reply
                        }
                    ),
                    color = if (danger) MSG_DANGER else fg,
                    progress = { msgItemProgress(p.value, i) },
                    below = below,
                    onClick = { onAction(t, a) }
                )
            }
          }
        }
    }
    }
}

@Composable
private fun MsgMenuItem(
    icon: Int,
    label: String,
    color: Color,
    progress: () -> Float,
    below: Boolean,
    onClick: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val bg by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 600f), label = "msgItemBg")
    Row(
        Modifier
            .fillMaxWidth()
            .height(MSG_ITEM_H)
            .graphicsLayer {
                val v = progress()
                alpha = v
                translationY = (1f - v) * (if (below) -8.dp.toPx() else 8.dp.toPx())
                val sc = 0.94f + 0.06f * v
                scaleX = sc
                scaleY = sc
            }
            .clip(RoundedCornerShape(18.dp))
            .background(color.copy(alpha = 0.14f * bg))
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
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(icon, color, 20.dp) }
        Spacer(Modifier.width(12.dp))
        BasicText(
            label,
            maxLines = 1,
            style = TextStyle(color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        )
    }
}

/** "Delete for everyone?" — the app's liquid glass dialog (same as the channel delete one). */
@Composable
internal fun MessageDeleteDialog(
    request: List<ChatMessage>?,
    dark: Boolean,
    backdrop: Backdrop,
    onConfirm: (List<ChatMessage>) -> Unit,
    onDismiss: () -> Unit
) {
    var shown by remember { mutableStateOf<List<ChatMessage>?>(null) }
    if (request != null) shown = request
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        LiquidDialog(
            visible = request != null,
            onDismiss = onDismiss,
            backdrop = backdrop,
            dark = dark,
            title = stringResource(R.string.msg_confirm_delete_all_title),
            message = stringResource(R.string.msg_confirm_delete_all_msg),
            confirmText = stringResource(R.string.msg_confirm_delete_yes),
            dismissText = stringResource(R.string.home_confirm_cancel),
            confirmTint = MSG_DANGER,
            onConfirm = { shown?.let(onConfirm) }
        )
    }
}
