package com.duties.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.zIndex
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.animation.Crossfade
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import android.graphics.Bitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.animateFloatAsState
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * ChatScreen.kt — the chat that opens when a channel row in Home is tapped.
 *
 * THE ANIMATION: the row itself grows into the chat.
 *   - [ChatMorph] draws a full-screen layer that is clipped to a rounded rectangle. At the start that rectangle is
 *     exactly the tapped row, then it grows until it covers the screen (and shrinks back into the row when going back).
 *   - The row is drawn again inside the rectangle (its text fades out while it grows) and its avatar FLIES to the
 *     avatar in the top bar. The top bar, the messages and the input bar fade in while the rectangle grows.
 *   - The real row in the list is hidden while the chat is open, so it looks like one thing that changes shape.
 *
 * THE LOOK: the top buttons, the name bar, the input bar and the send button are the same liquid glass as the rest
 * of the app (GlassSurface / liquidCard). They refract the messages and the background that move under them.
 *
 * THE DATA: Chat.kt (Realtime Database only, rules in database.rules.json).
 */

/** The channel that was tapped, where its row is (root coordinates) and a way to ask where the row is now. */
internal class ChatTarget(val channel: Channel, val from: Rect, val currentBounds: () -> Rect?)

internal const val OPEN_MS = 950
internal const val CLOSE_MS = 480
internal val OPEN_EASE = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
internal val CLOSE_EASE = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

// the chat slides in from the side of the screen (only the chat; the profile page keeps OPEN_MS / CLOSE_MS)
private const val SLIDE_OPEN_MS = 380
private const val SLIDE_CLOSE_MS = 320
private val SLIDE_OPEN_EASE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val SLIDE_CLOSE_EASE = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)

private val HDR_AVATAR = 40.dp
internal val BLUR_MAX = 9.dp
internal val BAR_BUTTON = 48.dp

/** Where the circle starts: on the channel's avatar inside the tapped row (the row is right-to-left: avatar at the right end). */
private fun Density.avatarStart(from: Rect): Offset =
    Offset(from.right - ROW_PAD_H.toPx() - ROW_AVATAR.toPx() / 2f, from.center.y)

/** Radius that covers the whole screen from [c]. */
internal fun coverRadius(c: Offset, w: Float, h: Float): Float {
    val dx = maxOf(c.x, w - c.x)
    val dy = maxOf(c.y, h - c.y)
    return kotlin.math.sqrt(dx * dx + dy * dy) + 2f
}

internal class RoundedRectClip(val r: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(r, CornerRadius(radius)))
}

/**
 * Hosts the chat. [target] = the tapped channel (null = nothing), [open] = true while it should be open: setting it
 * to false plays the closing animation, and [onDismissed] is called when the chat has shrunk back into its row.
 */
@Composable
internal fun ChatMorph(
    target: ChatTarget?,
    open: Boolean,
    dark: Boolean,
    uid: String,
    senderName: String,
    myPhoto: Bitmap?,
    channels: ChannelsState,
    onClose: () -> Unit,
    onDismissed: () -> Unit,
    /** The menu > مغادرة القناة was tapped: the host shows the "are you sure?" dialog and does the leaving. */
    onLeaveRequest: (Channel) -> Unit = {}
) {
    val p = remember { Animatable(0f) }
    var shown by remember { mutableStateOf<ChatTarget?>(null) }
    var from by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current

    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val close = {
        focus.clearFocus()
        keyboard?.hide()
        onClose()
    }
    // the profile of a person (opens from his photo in the chat, see UserProfile.kt)
    var profile by remember { mutableStateOf<ProfileTarget?>(null) }
    var profileOpen by remember { mutableStateOf(false) }
    // the channel page (name, @username, photo, members) that opens from the name bar at the top (see ChannelEdit.kt).
    // It uses the HyperSpring push, like the edit-account page: the chat dissolves, the name bar grows into the page and
    // the parts of the page come out of it (PushStack below)
    val editScope = rememberCoroutineScope()
    val editPush = remember { PushController(editScope) }
    LaunchedEffect(open) { if (!open && editPush.request != null) editPush.close() }
    // the eye button of the channel page (media / links / voice): the page closes and the chat scrolls to this message
    var pendingJump by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = open && target != null && profile == null && editPush.request == null) { close() }
    // a photo was tapped (in the chat or in the members list): its profile grows out of it
    val openProfile: (ProfileTarget) -> Unit = { pt ->
        if (profile == null) {
            focus.clearFocus()
            keyboard?.hide()
            profile = pt
            profileOpen = true
        }
    }

    LaunchedEffect(target, open) {
        if (open && target != null) {
            shown = target
            from = target.from
            p.snapTo(0f)
            p.animateTo(1f, tween(SLIDE_OPEN_MS, easing = SLIDE_OPEN_EASE))
        } else if (shown != null) {
            // slide back out to the side
            p.animateTo(0f, tween(SLIDE_CLOSE_MS, easing = SLIDE_CLOSE_EASE))
            shown = null
            onDismissed()
        }
    }

    val t = shown ?: return
    val screenW = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val screenH = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val textColor = if (dark) Color.White else Color(0xFF101114)
    val subColor = if (dark) Color(0xFFB0B3B8) else Color(0xFF55586A)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize()) {
            // ---- the whole chat slides in from the right edge of the screen (and back out when it closes)
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = (1f - p.value) * size.width
                    }
                    .pointerInput(Unit) { detectTapGestures { } }          // covers what is below
            ) {
                // the newest copy of the channel: after an edit (name / photo) the header changes by itself
                val live = channels.channels.firstOrNull { it.id == t.channel.id } ?: t.channel
                PushStack(
                    controller = editPush,
                    modifier = Modifier.fillMaxSize().background(if (dark) Color.Black else Color(0xFFF4F5F9)),
                    edgeLine = false,
                    growFromSource = true,
                    detail = {
                        // the channel page: grows out of the name bar, slides away to the right when it closes
                        ChannelEditPage(
                            channel = live,
                            channels = channels,
                            dark = dark,
                            uid = uid,
                            myName = senderName,
                            myPhoto = myPhoto,
                            onClose = { editPush.close() },
                            onOpenProfile = openProfile,
                            onJumpToMessage = { id ->
                                pendingJump = id
                                editPush.close()
                            }
                        )
                    }
                ) {
                    ChatContent(
                        channel = live,
                        dark = dark,
                        uid = uid,
                        senderName = senderName,
                        myPhoto = myPhoto,
                        reveal = { 1f },
                        onBack = close,
                        jumpRequest = pendingJump,
                        jumpReady = editPush.request == null,
                        onJumpConsumed = { pendingJump = null },
                        onAvatarClick = openProfile,
                        onLeave = { onLeaveRequest(live) },
                        onHeaderClick = { r ->
                            if (editPush.request == null && profile == null) {
                                focus.clearFocus()
                                keyboard?.hide()
                                // circular reveal: a circle is born on the name bar and grows until it covers the screen
                                editPush.open("edit", r.takeIf { it.width > 1f && it.height > 1f }, circular = true)
                            }
                        }
                    )
                }
            }

            // ---- the profile of the person whose photo was tapped: grows out of that photo (same animation)
            UserProfileMorph(
                target = profile,
                open = profileOpen,
                dark = dark,
                onClose = { profileOpen = false },
                onDismissed = { profile = null }
            )
        }
    }
}

// =====================================================================
// The chat itself
// =====================================================================

@Composable
private fun ChatContent(
    channel: Channel,
    dark: Boolean,
    uid: String,
    senderName: String,
    myPhoto: Bitmap?,
    reveal: () -> Float,
    onBack: () -> Unit,
    /** A message to go to (from the eye button of the channel page), and when the page is gone so the scroll can be seen. */
    jumpRequest: String?,
    jumpReady: Boolean,
    onJumpConsumed: () -> Unit,
    onAvatarClick: (ProfileTarget) -> Unit,
    onHeaderClick: (Rect) -> Unit,
    onLeave: () -> Unit = {}
) {
    val fg = if (dark) Color.White else Color(0xFF101114)
    val sub = if (dark) Color(0xFFB0B3B8) else Color(0xFF55586A)
    val glassFill = if (dark) Color(0xFF121212).copy(alpha = 0.40f) else Color.White.copy(alpha = 0.50f)
    val density = LocalDensity.current
    val context = LocalContext.current

    val nameNow by rememberUpdatedState(senderName)
    val chat = remember(channel.id) { ChatState(context.applicationContext, channel.id, uid, channel.name) { nameNow } }
    DisposableEffect(chat) {
        chat.start()
        onDispose { chat.stop() }
    }

    // the messages the person sees ("delete for me" ones are left out); an album is one item of the list
    val listState = rememberLazyListState()
    val msgs = remember(chat.messages, chat.hidden) { chat.messages.filter { it.id !in chat.hidden } }
    val reversed = remember(msgs) { groupAlbums(msgs).asReversed() }
    // the message that the next one will answer (the strip above the writing bar)
    var replyTo by remember { mutableStateOf<ReplyRef?>(null) }

    // requests to join a PRIVATE channel (JoinRequests.kt): only the owner and the supervisors can read them (the rules
    // refuse everybody else), they show as cards at the bottom of the chat. Only the owner has the Accept / Reject buttons.
    val canReview = channel.ownerUid == uid || uid in channel.admins
    val requestsState = remember(channel.id, canReview) { JoinRequestsState(channel.id, canReview) }
    DisposableEffect(requestsState) {
        requestsState.start()
        onDispose { requestsState.stop() }
    }
    val requestScope = rememberCoroutineScope()
    var busyRequests by remember { mutableStateOf<Set<String>>(emptySet()) }
    val requestFailText = stringResource(R.string.join_req_action_failed)

    // records the background and the messages: the glass bars refract them
    val chatBd = rememberLayerBackdrop()
    var topPx by remember { mutableIntStateOf(0) }
    var bottomPx by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var headerBounds by remember { mutableStateOf(Rect.Zero) }     // the name bar (the channel page grows out of it)
    val failText = stringResource(R.string.chat_send_failed)
    val timeFormat = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    // pictures / videos: the clip button in the writing bar opens the gallery, the file is sent as soon as it is picked
    val mediaTooBigText = stringResource(R.string.chat_media_too_big)
    val mediaLoadFailedText = stringResource(R.string.chat_media_load_failed)
    // the clip button opens OUR gallery (MediaPicker.kt): several files can be picked and they go out as one album.
    // The system picker is only the fallback when the person does not give the app access to his pictures.
    var showPicker by remember { mutableStateOf(false) }
    val sendPicked: (List<android.net.Uri>) -> Unit = { uris ->
        val replied = replyTo
        replyTo = null
        chat.sendAlbum(uris, replied) { tooBig ->
            Toast.makeText(context, if (tooBig) mediaTooBigText else failText, Toast.LENGTH_LONG).show()
        }
    }
    val systemPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(ChatMedia.MAX_ALBUM)
    ) { uris -> if (uris.isNotEmpty()) sendPicked(uris) }
    // opening a picture / video from a bubble (the viewers are drawn over the whole chat, at the end of this function)
    val mediaScope = rememberCoroutineScope()
    var viewImage by remember { mutableStateOf<ViewedImage?>(null) }
    var viewVideo by remember { mutableStateOf<ChatMessage?>(null) }
    var openId by remember { mutableStateOf<String?>(null) }
    val openMedia: (ChatMessage) -> Unit = { m ->
        if (m.kind == "video") {
            viewVideo = m
        } else if (m.kind == "image") {
            openId = m.id
            // the small preview shows at once, the full picture replaces it when it has arrived
            m.thumb?.let { t -> decodeUserPhoto(t)?.let { viewImage = ViewedImage(it) } }
            mediaScope.launch {
                val full = ChatMedia.loadImage(context, channel.id, m)
                if (openId == m.id) {
                    if (full != null) viewImage = ViewedImage(full)
                    else Toast.makeText(context, mediaLoadFailedText, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // long press on a message: a small glass menu next to the bubble (MessageMenu.kt)
    val haptic = LocalHapticFeedback.current
    val menuP = remember { Animatable(0f) }
    var menuTarget by remember { mutableStateOf<MessageTarget?>(null) }
    var confirmDelete by remember { mutableStateOf<List<ChatMessage>?>(null) }
    // messages that are turning into vapor right now: id of the item -> what to do when the animation ends (the real delete).
    // The message stays on the screen until then; only after its animation the delete is sent / the message is hidden.
    var vanishing by remember { mutableStateOf<Map<String, () -> Unit>>(emptyMap()) }
    val vanish: (List<ChatMessage>, () -> Unit) -> Unit = { list, action ->
        val id = list.firstOrNull()?.id
        if (id == null) action() else if (id !in vanishing) vanishing = vanishing + (id to action)
    }
    val deleteFailText = stringResource(R.string.msg_delete_failed)
    val pinFailText = stringResource(R.string.msg_pin_failed)
    val focusReq = remember { FocusRequester() }
    // reply (swipe on a bubble, or "Reply" in the long-press menu): focus the writing field AND force the keyboard up.
    // requestFocus() alone does nothing when the field still has the focus after the keyboard was closed (Back button),
    // so the keyboard is also asked for explicitly, one moment later (after the reply strip is composed).
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val kbScope = rememberCoroutineScope()
    val openKeyboard: () -> Unit = {
        kbScope.launch {
            delay(40)
            runCatching { focusReq.requestFocus() }
            keyboardController?.show()
        }
    }

    // voice messages (VoiceMessage.kt): mic button -> recording -> preview (play / cancel) -> send button
    val voice = remember { VoiceRecorder(context.applicationContext) }
    DisposableEffect(voice) {
        onDispose {
            voice.cancel()
            VoicePlayer.stop()
        }
    }
    val micDeniedText = stringResource(R.string.voice_need_permission)
    val voiceFailText = stringResource(R.string.voice_record_failed)
    val voiceShortText = stringResource(R.string.voice_too_short)
    val voiceSendFailText = stringResource(R.string.voice_send_failed)
    val voiceHoldHintText = stringResource(R.string.voice_hold_hint)
    // the permission dialog takes the finger away, so after "allow" the person holds the mic again
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Toast.makeText(context, voiceHoldHintText, Toast.LENGTH_SHORT).show()
        else Toast.makeText(context, micDeniedText, Toast.LENGTH_LONG).show()
    }
    // the finger stayed on the mic: false = nothing started (no permission yet, or the microphone is busy)
    val onMicHoldStart: () -> Boolean = {
        if (voice.recording) {
            false
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            keyboardController?.hide()
            val started = voice.beginHold()
            if (!started) Toast.makeText(context, voiceFailText, Toast.LENGTH_SHORT).show()
            started
        } else {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            false
        }
    }
    // a voice message leaves: the sending runs in the background, if it fails the recording comes back to the preview
    val sendVoiceDraft: (VoiceDraft) -> Unit = { d ->
        VoicePlayer.stop()
        val answered = replyTo
        chat.sendVoice(d.file, d.durMs, d.wave, answered) {
            voice.restore(d)
            replyTo = answered
            Toast.makeText(context, voiceSendFailText, Toast.LENGTH_LONG).show()
        }
        replyTo = null
    }
    // the finger left the mic (and did not slide to cancel / lock): stop and send at once
    val onMicRelease: () -> Unit = {
        if (voice.holding) {
            if (voice.stop()) voice.takeDraft()?.let(sendVoiceDraft)
            else Toast.makeText(context, voiceShortText, Toast.LENGTH_SHORT).show()
        }
    }
    // where the mic button is on the screen (the recording animation grows out of that point)
    val micCenter = remember { mutableStateOf(Offset.Zero) }
    val onStopVoice: () -> Unit = {
        if (!voice.stop()) Toast.makeText(context, voiceShortText, Toast.LENGTH_SHORT).show()
    }

    // pinned messages (for everybody + the ones pinned for me), newest first
    var pickerOpen by remember { mutableStateOf(false) }
    val pinnedMsgs = remember(msgs, chat.pins, chat.localPins) {
        msgs.filter { it.id in chat.pins || it.id in chat.localPins }.sortedByDescending { it.createdAtMs }
    }
    LaunchedEffect(pinnedMsgs.size) { if (pinnedMsgs.size < 2) pickerOpen = false }

    // go to a message (pinned list, tap on a quote): the list scrolls there and the bubble flashes
    var highlightId by remember { mutableStateOf<String?>(null) }
    val reqCount = requestsState.requests.size
    val jumpTo: (String) -> Unit = { id ->
        val idx = reversed.indexOfFirst { ci -> ci.msgs.any { it.id == id } }
        if (idx >= 0) {
            mediaScope.launch {
                val vh = listState.layoutInfo.viewportSize.height
                // the list is upside down (the newest at the bottom): a negative offset leaves room, the bubble lands near the middle
                listState.animateScrollToItem(reqCount + idx, -(vh / 3))
                highlightId = id
                delay(1300)
                if (highlightId == id) highlightId = null
            }
        }
    }

    // the eye button of the channel page asked for a message: once the page is closed, scroll there
    LaunchedEffect(jumpRequest, jumpReady, reversed) {
        val id = jumpRequest ?: return@LaunchedEffect
        if (!jumpReady) return@LaunchedEffect
        if (reversed.any { ci -> ci.msgs.any { it.id == id } }) {
            delay(120)
            jumpTo(id)
            onJumpConsumed()
        } else if (chat.loaded) {
            onJumpConsumed()                  // the message is not in the chat any more
        }
    }

    // menu > إلى البداية / إلى النهاية: 1 = scroll to the first message, 2 = to the last one (0 = nothing to do).
    // It waits until the window of messages that was asked for has arrived (the oldest page for 1, the newest for 2).
    var menuJump by remember { mutableIntStateOf(0) }
    LaunchedEffect(menuJump, reversed, chat.windowIsStart, chat.atStart) {
        when (menuJump) {
            1 -> {
                if (chat.atStart && !chat.windowIsStart) return@LaunchedEffect
                if (reversed.isEmpty() && !chat.loaded) return@LaunchedEffect
                delay(60)
                // the list is upside down: the oldest message is the LAST item; the list stops there, so it lands at the top
                listState.animateScrollToItem((reqCount + reversed.lastIndex).coerceAtLeast(0))
                menuJump = 0
            }
            2 -> {
                if (chat.windowIsStart) return@LaunchedEffect
                delay(60)
                listState.animateScrollToItem(0)
                menuJump = 0
            }
        }
    }

    // ---------------- the gear button: the settings sheet (ChatMenuSheet.kt) + search for a message (ChatSearch.kt)
    var menuOpen by remember { mutableStateOf(false) }
    // "خلفية المحادثة" row of the menu: the menu closes first, then the background picker (ChatBackgroundSheet.kt) comes up
    var bgOpen by remember { mutableStateOf(false) }
    var bgRequested by remember { mutableStateOf(false) }
    LaunchedEffect(bgRequested) {
        if (bgRequested) {
            delay(240)          // the menu takes ~260 ms to slide down; the picker comes up as it leaves
            bgOpen = true
            bgRequested = false
        }
    }
    // "الإبلاغ عن القناة" row of the menu: the menu closes first, then the report sheet (ReportSheet.kt) comes up
    var reportOpen by remember { mutableStateOf(false) }
    var reportRequested by remember { mutableStateOf(false) }
    var reportUi by remember { mutableStateOf(ReportUi.Idle) }
    val reportScope = rememberCoroutineScope()
    LaunchedEffect(reportRequested) {
        if (reportRequested) {
            delay(240)
            reportUi = ReportUi.Idle
            reportOpen = true
            reportRequested = false
        }
    }
    // once the report is received (or was already sent) the sheet closes by itself
    LaunchedEffect(reportUi) {
        if (reportUi == ReportUi.Done || reportUi == ReportUi.Already) {
            delay(2400)
            reportOpen = false
        }
    }
    // the 3-day block of a channel that broke the guidelines (Moderation.kt): the database refuses new messages while it lasts,
    // so the writing bar is replaced by a note. blockLeft = milliseconds left (0 = no block); it ticks until the block ends.
    val block = remember(channel.id) { ChannelBlockState(channel.id) }
    DisposableEffect(block) {
        block.start()
        onDispose { block.stop() }
    }
    val blockLeft by produceState(0L, block.until) {
        while (true) {
            val left = block.remaining()
            value = left
            if (left <= 0L) break
            delay(minOf(left + 50L, 30_000L))
        }
    }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var resultPos by remember { mutableIntStateOf(0) }              // 0 = the newest message that was found
    val searchFocus = remember { FocusRequester() }
    // the messages that contain the text (newest first); an album counts once
    val results = remember(msgs, query, searching) {
        val q = searchNorm(query.trim())
        if (!searching || q.isEmpty()) emptyList()
        else msgs.filter { it.text.isNotBlank() && searchNorm(it.text).contains(q) }
            .distinctBy { it.group ?: it.id }
            .sortedByDescending { it.createdAtMs }
    }
    val pos = if (results.isEmpty()) 0 else resultPos.coerceIn(0, results.lastIndex)
    val resultsNow by rememberUpdatedState(results)
    val searchCurrentId = if (searching) results.getOrNull(pos)?.id else null
    // arrow up = the older result (+1), arrow down = the newer one (-1)
    val searchStep: (Int) -> Unit = { d ->
        val n = pos + d
        if (n in results.indices) {
            resultPos = n
            jumpTo(results[n].id)
        }
    }
    val closeSearch: () -> Unit = {
        searching = false
        query = ""
        resultPos = 0
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    // typing: go to the newest message that matches (after a short pause, so the list does not jump at every letter)
    LaunchedEffect(query) {
        resultPos = 0
        if (query.isNotBlank()) {
            delay(280)
            resultsNow.firstOrNull()?.let { jumpTo(it.id) }
        }
    }
    // the search bar opens with the keyboard
    LaunchedEffect(searching) {
        if (searching) {
            delay(80)
            runCatching { searchFocus.requestFocus() }
            keyboardController?.show()
        }
    }
    BackHandler(enabled = searching && !menuOpen) { closeSearch() }

    Box(Modifier.fillMaxSize()) {
        // ---------------- background + messages
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(chatBd)
        ) {
            ChatBackground(dark, Modifier.fillMaxSize())
            // the profile (bio, @username, banner) of everyone in this chat loads now, so it is ready when a photo is tapped
            LaunchedEffect(msgs.size) { msgs.map { it.uid }.distinct().forEach { UserProfiles.request(context, it) } }
            // files sent together (same album) are one item of the list: one bubble
            val last = msgs.lastOrNull()
            // messages that were there when the chat opened do not animate; the ones that arrive later do
            val known = remember { HashSet<String>() }
            val heights = remember { HashMap<String, Int>() }
            var baselineDone by remember { mutableStateOf(false) }
            LaunchedEffect(chat.loaded, msgs) {
                if (!baselineDone) {
                    known.addAll(msgs.map { it.id })
                    if (chat.loaded) baselineDone = true
                }
            }
            // a new message: the list stays at the bottom (no scroll animation: the message grows in by itself)
            LaunchedEffect(last?.id) {
                // (not while the window shows the FIRST messages of the channel: the menu scrolls there by itself)
                if (last != null && !chat.atStart && !chat.windowIsStart &&
                    (listState.firstVisibleItemIndex <= 2 || last.uid == uid)
                ) {
                    listState.scrollToItem(0)
                }
            }
            // a new request to join: its card is at the bottom, bring it into view if the list is already near the bottom
            LaunchedEffect(requestsState.requests.size) {
                if (requestsState.requests.isNotEmpty() && listState.firstVisibleItemIndex <= 2) listState.scrollToItem(0)
            }
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier
                    .fillMaxSize()
                    // same insets as the writing bar: the list shrinks together with the keyboard, in the same frame
                    .imePadding()
                    .navigationBarsPadding()
                    .graphicsLayer { alpha = reveal() },
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = with(density) { topPx.toDp() } + 10.dp,
                    bottom = with(density) { bottomPx.toDp() } + 10.dp
                ),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // (the list is reversed: the first items are at the BOTTOM) pending requests to join, newest at the very bottom
                items(requestsState.requests.asReversed(), key = { "req-" + it.uid }) { r ->
                    JoinRequestCard(
                        req = r,
                        canDecide = channel.ownerUid == uid,
                        busy = r.uid in busyRequests,
                        onAccept = {
                            if (r.uid !in busyRequests) {
                                busyRequests = busyRequests + r.uid
                                requestScope.launch {
                                    runCatching { JoinRequests.accept(channel, r) }
                                        .onFailure { Toast.makeText(context, requestFailText, Toast.LENGTH_LONG).show() }
                                    busyRequests = busyRequests - r.uid
                                }
                            }
                        },
                        onReject = {
                            if (r.uid !in busyRequests) {
                                busyRequests = busyRequests + r.uid
                                requestScope.launch {
                                    runCatching { JoinRequests.reject(channel.id, r) }
                                        .onFailure { Toast.makeText(context, requestFailText, Toast.LENGTH_LONG).show() }
                                    busyRequests = busyRequests - r.uid
                                }
                            }
                        }
                    )
                }
                itemsIndexed(reversed, key = { _, ci -> ci.id }) { i, item ->
                    val m = item.first
                    val olderSame = i + 1 < reversed.size && reversed[i + 1].first.uid == m.uid
                    val newerSame = i > 0 && reversed[i - 1].first.uid == m.uid
                    val isNew = remember(m.id) { baselineDone && m.id !in known }
                    LaunchedEffect(m.id) { known.add(m.id) }
                    // how far the photo has to fall: from the previous message of the same person down to this one
                    val dropPx = if (olderSame) (heights[reversed[i + 1].id] ?: 0) + with(density) { 3.dp.toPx() } else 0f
                    MessageBubble(
                        m = m,
                        album = item.msgs.takeIf { it.size > 1 },
                        mine = m.uid == uid,
                        showName = false,                       // the sender's name is not shown (only his photo)
                        topGap = !olderSame,
                        showAvatar = !newerSame,
                        myPhoto = myPhoto,
                        isNew = isNew,
                        dropPx = dropPx,
                        onHeight = { heights[m.id] = it },
                        onAvatarClick = onAvatarClick,
                        onOpenMedia = openMedia,
                        channelId = channel.id,
                        onLongPress = { r ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuTarget = MessageTarget(
                                item.msgs, r, m.uid == uid,
                                messageActions(channel, uid, m, m.id in chat.pins, m.id in chat.localPins)
                            )
                        },
                        highlight = (highlightId != null && item.msgs.any { it.id == highlightId }) ||
                            (searchCurrentId != null && item.msgs.any { it.id == searchCurrentId }),
                        vanish = vanishing.containsKey(item.id),
                        onVanished = {
                            val act = vanishing[item.id]
                            vanishing = vanishing - item.id
                            act?.invoke()
                        },
                        canReply = channel.canWrite(uid),
                        onReply = {
                            replyTo = replyRefOf(context, item.msgs)
                            openKeyboard()
                        },
                        onJump = jumpTo,
                        fg = fg,
                        time = timeFormat.format(Date(m.createdAtMs))
                    )
                }
            }
            if (chat.failed || (chat.loaded && msgs.isEmpty() && requestsState.requests.isEmpty())) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 48.dp)
                        .graphicsLayer { alpha = reveal() },
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        stringResource(if (chat.failed) R.string.chat_error else R.string.chat_empty),
                        style = TextStyle(color = sub, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                    )
                }
            }
        }

        // ---------------- top: settings, name bar (photo + name), back
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { topPx = it.height }
                .statusBarsPadding()
                .graphicsLayer { alpha = seg(reveal(), 0.1f, 0.8f) }
        ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // first child = the right end (the app is right-to-left): back
            WhiteLiquidButton(
                backdrop = chatBd,
                modifier = Modifier.size(BAR_BUTTON),
                horizontalPadding = 0.dp,
                onClick = onBack
            ) { GlyphIcon(R.drawable.ic_back, LiquidInk, 24.dp) }
            Spacer(Modifier.width(10.dp))
            // the name bar is now the same white liquid button as the two round buttons beside it
            WhiteLiquidButton(
                backdrop = chatBd,
                modifier = Modifier
                    .weight(1f)
                    .height(BAR_BUTTON)
                    .onGloballyPositioned { headerBounds = it.boundsInRoot() },
                horizontalPadding = 4.dp,
                onClick = { onHeaderClick(headerBounds) }      // opens the channel page: edit name / @username / photo + members
            ) {
                Avatar(channel.photo, channel.name, HDR_AVATAR)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    BasicText(
                        channel.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = LiquidInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    )
                    BasicText(
                        stringResource(R.string.chat_members, channel.memberCount),
                        maxLines = 1,
                        style = TextStyle(color = Color(0xFF6B6F7B), fontSize = 12.sp)
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Spacer(Modifier.width(10.dp))
            // channel settings: opens the settings sheet (ChatMenuSheet.kt)
            WhiteLiquidButton(
                backdrop = chatBd,
                modifier = Modifier.size(BAR_BUTTON),
                horizontalPadding = 0.dp,
                onClick = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    menuOpen = true
                }
            ) {
                // the two-gears picture (res/drawable-nodpi/ic_settings_gear.png: gears on a transparent background).
                // It is painted with the same ink as the other glass-button icons (LiquidInk): BLACK on the light liquid
                // glass buttons, white on the dark ones. The back gear is half transparent in the picture, so it stays a
                // softer second tone of the same colour.
                Image(
                    painter = painterResource(R.drawable.ic_settings_gear),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    colorFilter = ColorFilter.tint(LiquidInk)
                )
            }
        }
        // pinned messages: one = a tap goes to it, several = a tap opens the list to choose from
        if (pinnedMsgs.isNotEmpty()) {
            PinnedBar(
                count = pinnedMsgs.size,
                text = messageSnippet(context, pinnedMsgs.first()),
                backdrop = chatBd,
                dark = dark,
                onClick = {
                    if (pinnedMsgs.size == 1) jumpTo(pinnedMsgs.first().id) else pickerOpen = true
                }
            )
        }
        }

        // ---------------- bottom: writing bar (opens the keyboard) + send
        // a recorded voice message that waits in the preview can be sent too (not while a picture / video is uploading)
        val voiceDraft = voice.draft
        val voiceReady = voiceDraft != null && !voice.recording && chat.uploading == null
        val canSend = draft.isNotBlank() || voiceReady
        val sendFill by animateColorAsState(
            if (canSend) AppAccent.deep(Color(0xFFDB7608)).copy(alpha = 0.92f) else glassFill,
            tween(200), label = "sendFill"
        )
        // only the owner and the supervisors can write: everybody else sees a lock note instead of the writing bar
        val canWrite = channel.canWrite(uid)
        if (searching) {
            ChatSearchBar(
                backdrop = chatBd,
                dark = dark,
                fg = fg,
                sub = sub,
                glassFill = glassFill,
                query = query,
                onQuery = { query = it },
                total = results.size,
                position = pos,
                onOlder = { searchStep(+1) },
                onNewer = { searchStep(-1) },
                onClose = closeSearch,
                focus = searchFocus,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .onSizeChanged { bottomPx = it.height }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        } else if (!canWrite || blockLeft > 0L) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .onSizeChanged { bottomPx = it.height }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .graphicsLayer { alpha = seg(reveal(), 0.1f, 0.8f) }
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .liquidCard(chatBd, RoundedCornerShape(26.dp), dark)
                        .heightIn(min = BAR_BUTTON)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    GlyphIcon(R.drawable.ic_lock, sub, 18.dp)
                    Spacer(Modifier.width(8.dp))
                    val lockText = if (blockLeft > 0L) {
                        val hoursLeft = ((blockLeft + 3_599_999L) / 3_600_000L).toInt()
                        val daysLeft = hoursLeft / 24
                        val extraHours = hoursLeft % 24
                        when {
                            hoursLeft <= 0 -> stringResource(R.string.chat_send_blocked_soon)
                            daysLeft == 0 -> stringResource(R.string.chat_send_blocked_hours, hoursLeft)
                            extraHours == 0 -> stringResource(R.string.chat_send_blocked_days_only, daysLeft)
                            else -> stringResource(R.string.chat_send_blocked_days, daysLeft, extraHours)
                        }
                    } else stringResource(R.string.chat_send_locked)
                    BasicText(
                        lockText,
                        style = TextStyle(color = sub, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
                    )
                }
            }
        } else {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .onSizeChanged { bottomPx = it.height }      // the bar alone, without keyboard / nav bar
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .graphicsLayer {
                        val a = seg(reveal(), 0.1f, 0.8f)
                        alpha = a
                        translationY = (1f - a) * 28.dp.toPx()
                    },
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .liquidCard(chatBd, RoundedCornerShape(26.dp), dark)
                        .heightIn(min = BAR_BUTTON),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Column {
                    replyTo?.let { r ->
                        ReplyStrip(r.name, r.text, sub, fg) { replyTo = null }
                    }
                    if (voiceDraft != null && !voice.recording) {
                        VoicePreviewRow(voiceDraft, fg, sub, onCancel = { voice.cancel() })
                    } else Box {
                    // right-to-left: the text starts at the right, the clip button (picture / video) is at the left end.
                    // While recording this row is only hidden, NOT removed: the finger that holds the mic belongs to it.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 4.dp)
                            .graphicsLayer { alpha = if (voice.recording) 0f else 1f },
                        verticalAlignment = Alignment.Bottom
                    ) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            maxLines = 5,
                            textStyle = TextStyle(
                                color = fg, fontSize = 16.sp, lineHeight = 22.sp,
                                textDirection = TextDirection.Content
                            ),
                            cursorBrush = SolidColor(AppAccent.pick(Color(0xFFFF9A2E))),
                            modifier = Modifier.weight(1f).padding(vertical = 13.dp).focusRequester(focusReq),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (draft.isEmpty()) {
                                        BasicText(
                                            stringResource(R.string.chat_hint),
                                            style = TextStyle(color = sub, fontSize = 16.sp, lineHeight = 22.sp)
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                        val up = chat.uploading
                        val accent = AppAccent.pick(Color(0xFFFF9A2E))
                        // The mic and the clip are ONE button on one card (AttachMicPill.kt). While nothing is typed (and no
                        // picture / video is going up) both are there; when a letter is typed the mic melts into the clip
                        // button, when the text is deleted it comes back out of it (same motion as the edit button).
                        // mic: hold = record (release sends, slide = cancel / lock), see VoiceMessage.kt
                        AttachMicPill(
                            micOn = draft.isBlank() && up == null,
                            dark = dark,
                            modifier = Modifier.padding(bottom = 4.dp),
                            mic = {
                                VoiceMicButton(
                                    voice = voice,
                                    tint = sub,
                                    onCenter = { micCenter.value = it },
                                    onHint = { Toast.makeText(context, voiceHoldHintText, Toast.LENGTH_SHORT).show() },
                                    onStart = onMicHoldStart,
                                    onRelease = onMicRelease
                                )
                            },
                            attach = {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .pointerInput(up == null) {
                                            detectTapGestures(onTap = {
                                                if (up == null) {
                                                    // the keyboard closes by itself when the pictures / videos picker opens
                                                    keyboardController?.hide()
                                                    focusManager.clearFocus()
                                                    showPicker = true
                                                }
                                            })
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (up == null) {
                                        GlyphIcon(R.drawable.ic_attach, sub, 24.dp)
                                    } else {
                                        // sending: a ring that fills up
                                        Canvas(Modifier.size(24.dp)) {
                                            val sw = 2.5.dp.toPx()
                                            drawCircle(sub.copy(alpha = 0.25f), style = Stroke(sw))
                                            drawArc(
                                                color = accent,
                                                startAngle = -90f,
                                                sweepAngle = 360f * up.coerceIn(0.06f, 1f),
                                                useCenter = false,
                                                style = Stroke(sw, cap = StrokeCap.Round)
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                    // recording: the finger is down (red dot, time, "slide to cancel") or it was locked (trash, time, live shape, stop)
                    if (voice.recording) {
                        if (voice.locked) VoiceRecordingRow(voice, fg, onCancel = { voice.cancel() }, onStop = onStopVoice)
                        else VoiceHoldRow(voice, fg, sub)
                    }
                    }
                    }
                }
                GlassSurface(
                    backdrop = chatBd,
                    container = sendFill,
                    modifier = Modifier.size(BAR_BUTTON),
                    onClick = {
                        if (voiceReady) {
                            voice.takeDraft()?.let(sendVoiceDraft)
                        } else if (canSend) {
                            val sent = chat.send(draft, replyTo) {
                                Toast.makeText(context, failText, Toast.LENGTH_SHORT).show()
                            }
                            if (sent) {
                                draft = ""
                                replyTo = null
                            }
                        }
                    }
                ) {
                    GlyphIcon(
                        R.drawable.ic_send,
                        if (canSend) Color.White else fg.copy(alpha = 0.45f),
                        22.dp,
                        // the arrow points to the left: the app is right-to-left
                        Modifier.graphicsLayer { scaleX = -1f }
                    )
                }
            }
        }

        // ---------------- recording animation (the bubble grows out of the mic button, over the whole chat)
        VoiceHoldOverlay(voice, micCenter = { micCenter.value }, fg = fg, dark = dark)

        // ---------------- long press menu + "delete for everyone?"
        MessageActionOverlay(
            target = menuTarget,
            p = menuP,
            dark = dark,
            backdrop = chatBd,
            onAction = { t, a ->
                menuTarget = null
                when (a) {
                    MessageAction.DeleteAll -> confirmDelete = t.msgs
                    MessageAction.DeleteMe -> vanish(t.msgs) { chat.hideForMe(t.msgs) }
                    MessageAction.Pin -> chat.setPinned(t.msgs.first().id, true) {
                        Toast.makeText(context, pinFailText, Toast.LENGTH_LONG).show()
                    }
                    MessageAction.Unpin -> chat.setPinned(t.msgs.first().id, false) {
                        Toast.makeText(context, pinFailText, Toast.LENGTH_LONG).show()
                    }
                    MessageAction.PinMe -> chat.setPinnedForMe(t.msgs.first().id, true)
                    MessageAction.UnpinMe -> chat.setPinnedForMe(t.msgs.first().id, false)
                    MessageAction.Reply -> {
                        replyTo = replyRefOf(context, t.msgs)
                        openKeyboard()
                    }
                }
            },
            onDismiss = { menuTarget = null }
        )
        PinPickerOverlay(
            open = pickerOpen && pinnedMsgs.size > 1,
            items = pinnedMsgs,
            topPx = topPx,
            dark = dark,
            backdrop = chatBd,
            textOf = { messageSnippet(context, it) },
            timeOf = { timeFormat.format(Date(it.createdAtMs)) },
            onPick = { m ->
                pickerOpen = false
                jumpTo(m.id)
            },
            onDismiss = { pickerOpen = false }
        )
        MessageDeleteDialog(
            request = confirmDelete,
            dark = dark,
            backdrop = chatBd,
            onConfirm = { list ->
                confirmDelete = null
                vanish(list) {
                    chat.deleteForAll(list, channel.canWrite(uid)) { Toast.makeText(context, deleteFailText, Toast.LENGTH_LONG).show() }
                }
            },
            onDismiss = { confirmDelete = null }
        )

        // ---------------- the in-app gallery (slides up over the chat)
        MediaPickerHost(
            visible = showPicker,
            dark = dark,
            onDismiss = { showPicker = false },
            onSend = { uris ->
                showPicker = false
                sendPicked(uris)
            },
            onUseSystemPicker = {
                showPicker = false
                systemPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
        )

        // ---------------- the settings sheet (over the chat, under the full screen picture / video)
        ChatMenuSheet(
            visible = menuOpen,
            channel = channel,
            dark = dark,
            showReport = !channel.canWrite(uid),
            onDismiss = { menuOpen = false },
            onItem = { item ->
                menuOpen = false
                when (item) {
                    ChatMenuItem.Search -> searching = true
                    ChatMenuItem.Background -> bgRequested = true
                    // to the first message: when the channel has more than one window of messages, the oldest ones are loaded first
                    ChatMenuItem.ToStart -> {
                        if (!chat.hasFullHistory || chat.windowIsStart) chat.showStart()
                        menuJump = 1
                    }
                    // to the last message: back to the newest window if the oldest one was shown
                    ChatMenuItem.ToEnd -> {
                        chat.showEnd()
                        menuJump = 2
                    }
                    // leave the channel: the host asks "are you sure?" (iOS 27 alert) and then leaves and closes the chat
                    // report the channel: the menu closes first, then the reasons sheet comes up (ReportSheet.kt)
                    ChatMenuItem.Report -> reportRequested = true
                    ChatMenuItem.Leave -> onLeave()
                }
            }
        )

        // ---------------- the background picker (opens from the menu, same style; the wallpaper is saved on the phone)
        ChatBackgroundSheet(
            visible = bgOpen,
            dark = dark,
            onDismiss = { bgOpen = false }
        )

        // ---------------- the report sheet (opens from the menu): the reasons; the report goes to the database and to the Worker
        ReportSheet(
            visible = reportOpen,
            dark = dark,
            ui = reportUi,
            onDismiss = { reportOpen = false },
            onPick = { reason ->
                reportUi = ReportUi.Sending
                reportScope.launch { reportUi = ChannelReports.report(channel.id, uid, reason) }
            },
            onRetry = { reportUi = ReportUi.Idle }
        )

        // ---------------- full screen picture / video (over everything in the chat)
        ImageViewerHost(viewImage) {
            viewImage = null
            openId = null
        }
        viewVideo?.let { vm ->
            VideoPlayerOverlay(channelId = channel.id, m = vm, onDismiss = { viewVideo = null })
        }
    }
}

private val MSG_AVATAR = 34.dp

private val NAME_COLORS = listOf(
    Color(0xFFFF9F0A), Color(0xFF64D2FF), Color(0xFFBF5AF2), Color(0xFF30D158), Color(0xFFFF375F)
)

/** One message: a round white bubble with black text (like Telegram), the sender's photo beside the last message of a group. */
@Composable
private fun MessageBubble(
    m: ChatMessage,
    album: List<ChatMessage>?,
    mine: Boolean,
    showName: Boolean,
    topGap: Boolean,
    showAvatar: Boolean,
    myPhoto: Bitmap?,
    isNew: Boolean,
    dropPx: Float,
    onHeight: (Int) -> Unit,
    onAvatarClick: (ProfileTarget) -> Unit,
    onOpenMedia: (ChatMessage) -> Unit,
    onLongPress: (Rect) -> Unit,
    highlight: Boolean,
    onJump: (String) -> Unit,
    fg: Color,
    time: String,
    modifier: Modifier = Modifier,
    /** the channel of the chat (a voice message downloads its sound from there the first time it is played) */
    channelId: String = "",
    /** true = the message was deleted: it turns into vapor, the row folds up, then [onVanished] runs (the real delete). */
    vanish: Boolean = false,
    onVanished: () -> Unit = {},
    /** true = a swipe to the right on the bubble answers it (only people who can write in the channel). */
    canReply: Boolean = false,
    onReply: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // ---- delete: the bubble evaporates (vapor 0 -> 1: blur + rise + fade + little puffs), then the row folds up (fold 0 -> 1)
    val vapor = remember { Animatable(0f) }
    val fold = remember { Animatable(0f) }
    val puffs = remember(m.id) { vaporSeeds(m.id) }
    val vanishNow by rememberUpdatedState(vanish)
    val onVanishedNow by rememberUpdatedState(onVanished)
    var vanishDone by remember { mutableStateOf(false) }
    LaunchedEffect(vanish) {
        if (vanish) {
            vapor.animateTo(1f, tween(1100, easing = CubicBezierEasing(0.35f, 0f, 0.55f, 1f)))
            fold.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            vanishDone = true
            onVanishedNow()
        }
    }
    // scrolled away (the item left the screen) in the middle of the animation: the delete must still happen
    DisposableEffect(Unit) {
        onDispose {
            if (vanishNow && !vanishDone) {
                vanishDone = true
                onVanishedNow()
            }
        }
    }

    // ---- swipe to the right = reply: the bubble follows the finger (with resistance), a reply button shows in the free space
    val swipeRaw = remember { Animatable(0f) }
    val onReplyNow by rememberUpdatedState(onReply)
    val replyPainter = painterResource(iosIcon(R.drawable.ic_reply))
    // long press anywhere on the bubble (text, picture or album) = the message menu, with the bubble's place on the screen
    var bubbleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val longPress: () -> Unit = {
        if (!vanishNow) bubbleCoords?.takeIf { it.isAttached }?.let { onLongPress(it.boundsInRoot()) }
    }
    val longPressNow by rememberUpdatedState(longPress)
    // after "go to the message" the bubble flashes a warm color for a moment
    val flash by animateFloatAsState(if (highlight) 1f else 0f, tween(350), label = "bubbleFlash")
    val bubbleColor = lerp(Color.White, Color(0xFFFFE3B0), flash)
    LaunchedEffect(m.uid) {
        UserPhotos.request(context, m.uid)
        UserProfiles.request(context, m.uid)
    }
    val photo = (if (mine) myPhoto else null) ?: UserPhotos.photos[m.uid]
    // tap on the sender's photo = open his profile (it grows out of the photo)
    val openProfile: (Rect) -> Unit = { r ->
        onAvatarClick(ProfileTarget(m.uid, m.name, photo, r))
    }

    // a new message pops up from the bottom (where the writing bar is) with a soft spring
    val enter = remember { Animatable(if (isNew) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (isNew) enter.animateTo(1f, tween(320, easing = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)))
    }

    // the tail corner (small) is on the photo's side and only on the last message of a group
    val tail = if (showAvatar) 6.dp else 20.dp
    val shape = RoundedCornerShape(
        topStart = 20.dp, topEnd = 20.dp,
        bottomStart = if (mine) tail else 20.dp,
        bottomEnd = if (mine) 20.dp else tail
    )
    // the item's height grows from 0 to its real height: the older messages slide up smoothly and the new bubble
    // comes out from under them (from the writing bar). It is the only motion: nothing else scrolls or moves.
    Box(
        modifier
            .zIndex(if (vanish) 1f else 0f)                 // the vapor of this message rises over its neighbours
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val h = (placeable.height * enter.value.coerceIn(0f, 1f) * (1f - fold.value)).roundToInt()
                layout(placeable.width, h) { placeable.place(0, 0) }
            }
    ) {
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeight(it.height) }
            .graphicsLayer { alpha = 1f - fold.value }
            .padding(top = if (topGap) 6.dp else 0.dp),
        contentAlignment = if (mine) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        // right-to-left row: mine = [photo][bubble] on the right, the others = [bubble][photo] on the left.
        Row(verticalAlignment = Alignment.Bottom) {
            if (mine) {
                // my bubble moves toward my photo when it is swiped: the photo fades so the bubble does not drive over it
                Box(
                    Modifier.graphicsLayer {
                        val f = swipeBand(swipeRaw.value, SWIPE_MAX.toPx()) / SWIPE_MAX.toPx()
                        alpha = (1f - 1.6f * f).coerceIn(0f, 1f)
                    }
                ) { MsgAvatarSlot(showAvatar, isNew, dropPx, photo, m.name, openProfile) }
                Spacer(Modifier.width(6.dp))
            }
            Column(
                Modifier
                    .widthIn(max = 260.dp)
                    .graphicsLayer {
                        val e = enter.value.coerceIn(0f, 1f)
                        alpha = e
                        val sc = 0.88f + 0.12f * e
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = TransformOrigin(if (mine) 1f else 0f, 0f)
                    }
                    .drawWithContent {
                        drawContent()
                        drawVapor(vapor.value, puffs)          // the little puffs of vapor over the bubble
                    }
            ) {
                if (showName && m.name.isNotBlank()) {
                    BasicText(
                        m.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 2.dp),
                        style = TextStyle(
                            color = NAME_COLORS[(m.uid.hashCode() and 0x7fffffff) % NAME_COLORS.size],
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
                val isAudio = m.kind == "audio"
                val isMedia = m.kind != null && !isAudio
                Box(
                    Modifier
                        .pointerInput(canReply) {
                            if (!canReply) return@pointerInput
                            val maxPx = SWIPE_MAX.toPx()
                            val commitPx = SWIPE_COMMIT.toPx()
                            var armed = false
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    armed = false
                                    scope.launch { swipeRaw.stop() }
                                },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    // only to the right (a positive amount is the right side of the screen in LTR and in RTL)
                                    val raw = (swipeRaw.value + amount).coerceIn(0f, maxPx * 6f)
                                    scope.launch { swipeRaw.snapTo(raw) }
                                    val nowArmed = raw >= commitPx
                                    if (nowArmed != armed) {
                                        armed = nowArmed
                                        if (nowArmed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    val fire = swipeRaw.value >= commitPx
                                    scope.launch { swipeRaw.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 520f)) }
                                    if (fire) onReplyNow()
                                },
                                onDragCancel = {
                                    scope.launch { swipeRaw.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 520f)) }
                                }
                            )
                        }
                        .drawBehind {
                            // the reply button, in the free place that the bubble leaves when it moves to the right
                            val d = swipeBand(swipeRaw.value, SWIPE_MAX.toPx())
                            val prog = ((d - 8.dp.toPx()) / 30.dp.toPx()).coerceIn(0f, 1f)
                            if (prog > 0f) {
                                val armed = swipeRaw.value >= SWIPE_COMMIT.toPx()
                                val c = Offset(d / 2f, size.height / 2f)
                                val r = 15.dp.toPx() * prog * (if (armed) 1.1f else 1f)
                                drawCircle(fg.copy(alpha = if (armed) 0.28f else 0.14f), r, c)
                                val isz = r * 1.2f
                                translate(left = c.x - isz / 2f, top = c.y - isz / 2f) {
                                    with(replyPainter) {
                                        draw(size = Size(isz, isz), colorFilter = ColorFilter.tint(fg.copy(alpha = prog)))
                                    }
                                }
                            }
                        }
                ) {
                Column(
                    Modifier
                        .graphicsLayer {
                            translationX = swipeBand(swipeRaw.value, SWIPE_MAX.toPx())
                            val k = vapor.value
                            if (k > 0f) {
                                // evaporate: it blurs, rises a little, stretches upward and fades out
                                alpha = (1f - (k - 0.1f) / 0.75f).coerceIn(0f, 1f)
                                translationY = -k * 22.dp.toPx()
                                scaleX = 1f + 0.05f * k
                                scaleY = 1f + 0.12f * k
                                transformOrigin = TransformOrigin(0.5f, 1f)
                                renderEffect = blurEffect(22.dp.toPx() * k)
                            }
                        }
                        .onGloballyPositioned { bubbleCoords = it }
                        .pointerInput(Unit) { detectTapGestures(onLongPress = { longPressNow() }) }
                        .background(bubbleColor, shape)
                        .padding(if (isMedia) PaddingValues(4.dp) else PaddingValues(horizontal = 14.dp, vertical = 8.dp))
                ) {
                    val replyId = m.replyId
                    if (replyId != null) {
                        ReplyQuote(
                            name = m.replyName.orEmpty(),
                            text = m.replyText.orEmpty(),
                            isMedia = isMedia,
                            onTap = { onJump(replyId) },
                            onLongPress = { longPressNow() }
                        )
                    }
                    if (album != null) {
                        AlbumThumbs(album, onLongPress = { longPressNow() }) { onOpenMedia(it) }
                    } else if (isMedia) {
                        MediaThumb(m, onLongPress = { longPressNow() }) { onOpenMedia(m) }
                    } else if (isAudio) {
                        VoiceBubble(m, channelId, onLongPress = { longPressNow() })
                    } else {
                        BasicText(
                            m.text,
                            style = TextStyle(
                                color = Color(0xFF101114), fontSize = 16.sp, lineHeight = 22.sp,
                                textDirection = TextDirection.Content
                            )
                        )
                    }
                    BasicText(
                        time,
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(top = 2.dp)
                            .padding(horizontal = if (isMedia) 8.dp else 0.dp)
                            .padding(bottom = if (isMedia) 2.dp else 0.dp),
                        style = TextStyle(color = Color(0xFF8A8F98), fontSize = 11.sp)
                    )
                }
                }
            }
            if (!mine) {
                Spacer(Modifier.width(6.dp))
                MsgAvatarSlot(showAvatar, isNew, dropPx, photo, m.name, openProfile)
            }
        }
    }
    }
}

private val SWIPE_MAX = 44.dp        // how far the bubble can go to the right (the finger can go further, with resistance)
private val SWIPE_COMMIT = 56.dp     // how far the finger must go for the swipe to count as a reply

/** The bubble follows the finger with more and more resistance: 1:1 at the start, never more than [maxPx]. */
private fun swipeBand(raw: Float, maxPx: Float): Float = maxPx * (1f - exp(-raw / maxPx))

private const val VAPOR_PUFFS = 28

/** Random numbers (fixed per message, so the vapor of one message always looks the same): 6 for each puff. */
private fun vaporSeeds(id: String): FloatArray {
    val r = java.util.Random(id.hashCode().toLong() xor 0x5DEECE66DL)
    return FloatArray(VAPOR_PUFFS * 6) { r.nextFloat() }
}

/** Soft little clouds that appear over the bubble, rise, drift sideways and fade (v = 0..1 is the evaporation). */
private fun DrawScope.drawVapor(v: Float, seeds: FloatArray) {
    if (v <= 0f || v >= 1f) return
    val w = size.width
    val h = size.height
    for (i in 0 until VAPOR_PUFFS) {
        val o = i * 6
        val start = seeds[o] * 0.45f                                  // when this puff starts
        val q = ((v - start) / (1f - start)).coerceIn(0f, 1f)         // its own progress 0..1
        if (q <= 0f) continue
        val x0 = seeds[o + 1] * w
        val y0 = (0.1f + 0.9f * seeds[o + 2]) * h
        val rise = (30f + 80f * seeds[o + 3]).dp.toPx() * q
        val drift = (seeds[o + 4] - 0.5f) * 40.dp.toPx() * q +
            sin(q * 2f * PI.toFloat() + seeds[o + 5] * 6.28f) * 5.dp.toPx()
        val radius = (6f + 10f * seeds[o + 5]).dp.toPx() * (0.7f + 0.9f * q)
        val a = sin(PI.toFloat() * q) * 0.6f                          // in, then out
        val c = Offset(x0 + drift, y0 - rise)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFF4F7FC).copy(alpha = a), Color.Transparent), center = c, radius = radius
            ),
            radius = radius,
            center = c
        )
    }
}

/**
 * The place of the sender's photo beside a message. When a new message of the same person arrives, the photo
 * of the old last message is gone and the one of the new message falls from the old message down to its place.
 * (A new person's first message: the photo pops in.)
 */
@Composable
private fun MsgAvatarSlot(show: Boolean, isNew: Boolean, dropPx: Float, photo: Bitmap?, name: String, onClick: (Rect) -> Unit) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val fall = remember { Animatable(if (show && isNew && dropPx > 0f) -dropPx else 0f) }
    val pop = remember { Animatable(if (show && isNew && dropPx <= 0f) 0f else 1f) }
    LaunchedEffect(show) {
        if (show) {
            if (fall.value != 0f) fall.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 200f))
            if (pop.value != 1f) pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f))
        }
    }
    Box(
        Modifier
            .size(MSG_AVATAR)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
    ) {
        if (show) {
            Box(
                Modifier
                    .pointerInput(Unit) { detectTapGestures(onTap = { onClick(bounds) }) }
                    .graphicsLayer {
                    translationY = fall.value
                    val sc = pop.value
                    scaleX = sc
                    scaleY = sc
                }
            ) { Avatar(photo, name, MSG_AVATAR) }
        }
    }
}

/** Calm background for the chats: one soft colour, no bright spots (the glass bars refract it). */
@Composable
private fun ChatBackground(dark: Boolean, modifier: Modifier = Modifier) {
    val base = if (dark) listOf(Color(0xFF2C4468), Color(0xFF283F5F), Color(0xFF233851))
    else listOf(Color(0xFFD3DFEE), Color(0xFFCBD9EB), Color(0xFFC4D3E8))
    val glow = if (dark) Color(0xFF5B83B3).copy(alpha = 0.35f) else Color(0xFFE6EFFA).copy(alpha = 0.60f)
    // iOS 27 style: the same flat page as the rest of the app (pure black / iOS grouped grey), no blue
    val flat = AppStyle.ios27
    Canvas(modifier) {
        if (flat) {
            drawRect(AppStyle.bg(dark))
            return@Canvas
        }
        drawRect(Brush.verticalGradient(base))
        val c = Offset(size.width * 0.5f, size.height * 0.08f)
        val r = size.maxDimension * 0.55f
        drawCircle(Brush.radialGradient(listOf(glow, Color.Transparent), center = c, radius = r), radius = r, center = c)
    }

    // the wallpaper chosen in the menu > خلفية المحادثة (ChatWallpapers.kt) covers the background above, in every chat
    // (it is already decoded when the chat opens again; when another one is chosen the old one stays until the new one is ready)
    val wallpaper = ChatWallpapers.selected
    val wallpaperCtx = LocalContext.current
    val wallpaperWidth = wallpaperCtx.resources.displayMetrics.widthPixels
    var picture by remember { mutableStateOf<ImageBitmap?>(wallpaper?.let { ChatWallpapers.peek(it, wallpaperWidth) }) }
    LaunchedEffect(wallpaper) {
        picture = if (wallpaper == null) null
        else ChatWallpapers.peek(wallpaper, wallpaperWidth)
            ?: ChatWallpapers.bitmap(wallpaperCtx, wallpaper, wallpaperWidth)
            ?: picture
    }
    // the blur toggle of the picker (menu > خلفية المحادثة): the wallpaper becomes soft. Android 12+ blurs with RenderEffect;
    // older phones show a shrunk copy stretched back (ChatWallpapers.softened). The picture is enlarged a little while it is
    // blurred so the blurred edges never show a transparent border at the sides of the screen.
    val blurOn = ChatWallpapers.blur
    val blurRadius by animateFloatAsState(if (blurOn) 26f else 0f, tween(320), label = "chatWallpaperBlur")
    val modern = android.os.Build.VERSION.SDK_INT >= 31
    val grow = blurRadius / 26f
    Crossfade(targetState = picture, modifier = modifier, animationSpec = tween(220), label = "chatWallpaper") { b ->
        if (b != null) {
            val shown = if (!modern && blurOn) remember(b) { ChatWallpapers.softened(b) } else b
            Image(
                bitmap = shown,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = if (!modern && blurOn) FilterQuality.High else FilterQuality.Low,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val z = 1f + 0.14f * grow
                        scaleX = z
                        scaleY = z
                    }
                    .then(
                        if (modern && blurRadius > 0.5f) Modifier.blur(blurRadius.dp, BlurredEdgeTreatment.Unbounded)
                        else Modifier
                    )
            )
        }
    }
}

/** One entry of the chat list: a normal message, or the files of one album (sent together) in their order. */
internal class ChatItem(val msgs: List<ChatMessage>) {
    val first: ChatMessage get() = msgs.first()
    val id: String get() = msgs.first().id
}

/** Puts the messages that belong to the same album (same sender + same group id, next to each other) into one item. */
internal fun groupAlbums(list: List<ChatMessage>): List<ChatItem> {
    val out = ArrayList<ChatItem>(list.size)
    var i = 0
    while (i < list.size) {
        val m = list[i]
        val g = m.group
        if (g == null || m.kind == null) {
            out.add(ChatItem(listOf(m)))
            i++
            continue
        }
        var j = i + 1
        while (j < list.size && list[j].group == g && list[j].uid == m.uid) j++
        out.add(ChatItem(list.subList(i, j).sortedBy { it.gi }))
        i = j
    }
    return out
}
