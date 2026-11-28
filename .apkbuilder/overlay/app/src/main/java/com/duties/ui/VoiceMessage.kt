package com.duties.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * VoiceMessage.kt — voice messages in the chat.
 *
 *   1. HOLD the mic button inside the writing bar (next to the clip) to record (it asks for the microphone permission the
 *      first time; a quick tap only shows a hint). While the finger is down:
 *         - release                = the voice message is sent at once
 *         - slide to the start side = cancel (the bubble turns red and becomes a trash can)
 *         - slide up               = LOCK: the recording goes on without the finger (trash - red dot + time - live shape - stop)
 *      The animation: the mic grows into a bubble that breathes with the loudness of the voice, ripples go out of it, a lock
 *      capsule floats above it, and the bar shows the red dot, the time and a "slide to cancel" hint (VoiceHoldRow, VoiceHoldOverlay).
 *   2. Stop of a locked recording = PREVIEW: trash (cancel) - play / pause - the sound shape (tap = jump there) - time.
 *      Nothing is sent yet. The round send button (the same one as for text) sends it; the trash throws the recording away.
 *   3. In the chat a voice message is a bubble with a play button, the sound shape and the time. The sound is stored like a
 *      video (pieces in chatMedia, see ChatMedia.sendVoice) and is downloaded once, the first time it is played.
 *
 *  Format: AAC in an .m4a file, mono, 16 kHz, 32 kbps (about 1.2 MB for the longest message, 5 minutes).
 */

internal const val VOICE_MAX_MS = 5 * 60 * 1000L
private const val VOICE_MIN_MS = 700L
/** How long the finger must stay on the mic before the recording starts (a shorter touch is only a tap). */
private const val VOICE_HOLD_MS = 250L
/** How many bars the sound shape has (stored in the message as a string of this many digits 0-9). */
internal const val VOICE_BARS = 40
private const val LIVE_BARS = 40
internal const val VOICE_DRAFT_ID = "voice_draft"

internal fun voiceClock(ms: Long): String {
    val s = (ms / 1000).toInt().coerceAtLeast(0)
    return (s / 60).toString() + ":" + (s % 60).toString().padStart(2, '0')
}

/** A finished recording that waits for the person's decision: play it, send it or throw it away. */
internal class VoiceDraft(val file: File, val durMs: Long, val wave: String)

// ====================================================================== player

/** One voice message plays at a time (a bubble, or the preview in the writing bar). */
internal object VoicePlayer {
    /** The message that is playing or paused ([VOICE_DRAFT_ID] = the preview), null = nothing. */
    var currentId by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var posMs by mutableIntStateOf(0)
        private set
    var durMs by mutableIntStateOf(0)
        private set

    private var mp: MediaPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null

    /** Play, pause or continue [id]. Another message that was playing stops. */
    fun toggle(id: String, file: File, durHintMs: Long) {
        val p = mp
        if (currentId == id && p != null) {
            if (playing) {
                runCatching { p.pause() }
                playing = false
            } else {
                runCatching { p.start() }
                playing = true
                startTicker()
            }
            return
        }
        play(id, file, durHintMs)
    }

    private fun play(id: String, file: File, durHintMs: Long) {
        stop()
        val p = MediaPlayer()
        try {
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            p.setDataSource(file.absolutePath)
            p.setOnCompletionListener { stop() }
            p.setOnErrorListener { _, _, _ ->
                stop()
                true
            }
            p.prepare()
            mp = p
            currentId = id
            durMs = if (p.duration > 0) p.duration else durHintMs.toInt()
            posMs = 0
            p.start()
            playing = true
            startTicker()
        } catch (_: Exception) {
            runCatching { p.release() }
            mp = null
            stop()
        }
    }

    /** Jumps to [fraction] (0..1) of the message that is playing / paused. */
    fun seekTo(fraction: Float) {
        val p = mp ?: return
        val to = (fraction.coerceIn(0f, 1f) * durMs).toInt()
        runCatching { p.seekTo(to) }
        posMs = to
    }

    fun stop() {
        ticker?.cancel()
        ticker = null
        mp?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        mp = null
        playing = false
        posMs = 0
        currentId = null
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val p = mp
                if (p != null && playing) posMs = runCatching { p.currentPosition }.getOrDefault(posMs)
                delay(50)
            }
        }
    }
}

// ====================================================================== recorder

/**
 * Records the microphone into a temporary .m4a file in the cache folder.
 * start() -> recording; stop() -> [draft] (or nothing if it was too short); cancel() throws everything away.
 */
internal class VoiceRecorder(private val context: Context) {
    var recording by mutableStateOf(false)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set
    var draft by mutableStateOf<VoiceDraft?>(null)
        private set

    /** The finger is still on the mic button (release = send, slide = cancel / lock). */
    var holding by mutableStateOf(false)
        private set
    /** The recording was locked (slid up): it goes on without the finger, the bar has the trash / stop buttons. */
    var locked by mutableStateOf(false)
        private set
    /** Where the finger is, for the animation: pixels on the screen (dragX is toward the cancel side, dragY is negative = up). */
    var dragX by mutableFloatStateOf(0f)
        private set
    var dragY by mutableFloatStateOf(0f)
        private set
    /** How far the finger is from cancelling / locking (0..1). They stay as they were when the finger leaves, so the bubble can finish its animation. */
    var cancelFrac by mutableFloatStateOf(0f)
        private set
    var lockFrac by mutableFloatStateOf(0f)
        private set

    /** The latest sound levels (0..1, newest last): the live shape drawn while recording. */
    val live = mutableStateListOf<Float>()

    private var rec: MediaRecorder? = null
    private var file: File? = null
    private var startAt = 0L
    private val amps = ArrayList<Int>()
    private var ticker: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()

    /** false = the microphone could not be opened (used by another app, no microphone...). */
    fun start(): Boolean {
        if (recording) return true
        cancel()
        VoicePlayer.stop()
        // recordings that an old session left behind (a file that is uploading right now is younger than an hour)
        runCatching {
            val old = System.currentTimeMillis() - 3_600_000L
            context.cacheDir.listFiles { f -> f.name.startsWith("voice_draft_") && f.lastModified() < old }?.forEach { it.delete() }
        }
        val f = File(context.cacheDir, "voice_draft_" + System.currentTimeMillis() + ".m4a")
        val r = newRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16000)
            r.setAudioEncodingBitRate(32000)
            r.setMaxDuration((VOICE_MAX_MS + 2000L).toInt())   // our own timer stops first (a recorder that stopped by itself would make stop() throw)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (_: Exception) {
            runCatching { r.release() }
            f.delete()
            return false
        }
        rec = r
        file = f
        amps.clear()
        live.clear()
        startAt = SystemClock.elapsedRealtime()
        elapsedMs = 0L
        recording = true
        ticker = scope.launch {
            while (isActive) {
                val cur = rec ?: break
                elapsedMs = SystemClock.elapsedRealtime() - startAt
                val a = runCatching { cur.maxAmplitude }.getOrDefault(0)
                amps.add(a)
                live.add(sqrt(a / 32767f).coerceIn(0f, 1f))
                if (live.size > LIVE_BARS) live.removeAt(0)
                if (elapsedMs >= VOICE_MAX_MS) {
                    stop()
                    break
                }
                delay(80)
            }
        }
        return true
    }

    /** The finger went down on the mic and stayed: starts the recording in "holding" mode. false = it could not start. */
    fun beginHold(): Boolean {
        if (recording) return false      // already recording (locked): a touch under the bar must not start a second one
        if (!start()) return false
        dragX = 0f
        dragY = 0f
        cancelFrac = 0f
        lockFrac = 0f
        locked = false
        holding = true
        return true
    }

    fun moveHold(x: Float, y: Float, cancelF: Float, lockF: Float) {
        if (!holding) return
        dragX = x
        dragY = y
        cancelFrac = cancelF
        lockFrac = lockF
    }

    /** The finger slid up far enough: the recording goes on without it. */
    fun lock() {
        if (!holding) return
        holding = false
        locked = true
        lockFrac = 1f
    }

    /** Stops the recording. true = the preview is ready, false = nothing was kept (too short / failed). */
    fun stop(): Boolean {
        val r = rec ?: return false
        holding = false
        locked = false
        ticker?.cancel()
        ticker = null
        val elapsed = SystemClock.elapsedRealtime() - startAt
        var ok = true
        try {
            r.stop()
        } catch (_: RuntimeException) {
            ok = false      // stopped before any sound was written
        }
        runCatching { r.release() }
        rec = null
        recording = false
        val f = file
        file = null
        if (!ok || f == null || elapsed < VOICE_MIN_MS || f.length() <= 0L) {
            f?.delete()
            amps.clear()
            live.clear()
            return false
        }
        // the real length of the file (the clock above is only a fallback)
        var dur = elapsed
        val mr = MediaMetadataRetriever()
        try {
            mr.setDataSource(f.absolutePath)
            mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }?.let { dur = it }
        } catch (_: Exception) {
        } finally {
            runCatching { mr.release() }
        }
        draft = VoiceDraft(f, dur, waveOf(amps))
        amps.clear()
        live.clear()
        return true
    }

    /** Throws away the recording that is running and / or the preview that waits. */
    fun cancel() {
        ticker?.cancel()
        ticker = null
        rec?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        rec = null
        recording = false
        file?.delete()
        file = null
        draft?.let {
            if (VoicePlayer.currentId == VOICE_DRAFT_ID) VoicePlayer.stop()
            it.file.delete()
        }
        draft = null
        amps.clear()
        live.clear()
        elapsedMs = 0L
        holding = false
        locked = false
    }

    /** The send button was pressed: the preview goes to the sender, which deletes the file when it is done. */
    fun takeDraft(): VoiceDraft? {
        val d = draft
        draft = null
        return d
    }

    /** The sending failed: the recording comes back to the preview, so nothing is lost. */
    fun restore(d: VoiceDraft) {
        if (draft == null && !recording) draft = d else d.file.delete()
    }

    /** 40 digits (0-9), the loudness of each bar of the message, the loudest bar is 9. */
    private fun waveOf(a: List<Int>): String {
        if (a.isEmpty()) return "3".repeat(VOICE_BARS)
        val out = FloatArray(VOICE_BARS)
        for (i in 0 until VOICE_BARS) {
            val from = (i * a.size / VOICE_BARS).coerceAtMost(a.size - 1)
            val to = max(from + 1, ((i + 1) * a.size / VOICE_BARS)).coerceAtMost(a.size)
            var sum = 0f
            for (k in from until to) sum += a[k]
            out[i] = sqrt((sum / (to - from)) / 32767f)
        }
        // the floor keeps a silent recording from blowing its noise up to full height
        val peak = max(out.maxOrNull() ?: 0f, 0.25f)
        val sb = StringBuilder()
        for (v in out) sb.append(((v / peak) * 9f).roundToInt().coerceIn(0, 9))
        return sb.toString()
    }
}

// ====================================================================== bars inside the writing bar

@Composable
private fun VoiceRoundButton(icon: Int, bg: Color, tint: Color, size: Dp = 40.dp, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    Box(
        Modifier
            .size(size)
            .background(bg, CircleShape)
            .pointerInput(Unit) { detectTapGestures(onTap = { click() }) },
        contentAlignment = Alignment.Center
    ) { GlyphIcon(icon, tint, 22.dp) }
}

/** While recording: [trash] [red dot + time] [live sound shape] [stop]. */
@Composable
internal fun VoiceRecordingRow(recorder: VoiceRecorder, fg: Color, onCancel: () -> Unit, onStop: () -> Unit) {
    val accent = AppAccent.pick(Color(0xFFFF9A2E))
    val danger = Color(0xFFFF453A)
    val pulse = rememberInfiniteTransition(label = "recDot")
    val dotAlpha by pulse.animateFloat(
        0.3f, 1f,
        infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "recDotAlpha"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = BAR_BUTTON)
            .padding(horizontal = 4.dp)
            // a touch on the hidden writing row below must not open the keyboard or start another recording
            .pointerInput(Unit) { detectTapGestures { } },
        verticalAlignment = Alignment.CenterVertically
    ) {
        VoiceRoundButton(R.drawable.ic_delete, danger.copy(alpha = 0.14f), danger, onClick = onCancel)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(9.dp).background(danger.copy(alpha = dotAlpha), CircleShape))
        Spacer(Modifier.width(6.dp))
        BasicText(
            voiceClock(recorder.elapsedMs),
            modifier = Modifier.width(40.dp),
            style = TextStyle(color = fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Start)
        )
        Spacer(Modifier.width(6.dp))
        // the live shape: the newest level is at the right end
        val levels = recorder.live.toList()
        Canvas(Modifier.weight(1f).height(32.dp)) {
            val slot = size.width / LIVE_BARS
            val bw = slot * 0.56f
            val minH = size.height * 0.12f
            val first = LIVE_BARS - levels.size
            for ((k, v) in levels.withIndex()) {
                val h = minH + (size.height - minH) * v
                val x = (first + k) * slot + (slot - bw) / 2f
                drawRoundRect(
                    fg.copy(alpha = 0.55f),
                    topLeft = Offset(x, (size.height - h) / 2f),
                    size = Size(bw, h),
                    cornerRadius = CornerRadius(bw / 2f)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        VoiceRoundButton(R.drawable.ic_stop, accent, Color.White, onClick = onStop)
    }
}

// ====================================================================== hold to record

/**
 * The mic button of the writing bar.
 *   hold (about a quarter of a second) = [onStart] (asks for the permission / starts the recording, false = it did not start)
 *   release                            = [onRelease] (the caller stops the recording and sends it)
 *   slide to the start side            = cancel,   slide up = lock (the recording goes on without the finger)
 *   quick tap                          = [onHint] (tells the person to hold)
 * [onCenter] gets the place of the button on the screen: [VoiceHoldOverlay] grows out of that point.
 *
 * The finger is followed in SCREEN coordinates, because the bar can move while the finger is down (the keyboard closes).
 * This composable stays in the writing bar the whole time, otherwise the gesture would be cancelled when the recording starts.
 */
@Composable
internal fun VoiceMicButton(
    voice: VoiceRecorder,
    tint: Color,
    modifier: Modifier = Modifier,
    onCenter: (Offset) -> Unit,
    onHint: () -> Unit,
    onStart: () -> Boolean,
    onRelease: () -> Unit
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val hint by rememberUpdatedState(onHint)
    val start by rememberUpdatedState(onStart)
    val release by rememberUpdatedState(onRelease)
    val center by rememberUpdatedState(onCenter)
    var nodePos by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .size(40.dp)
            .onGloballyPositioned {
                nodePos = it.positionInRoot()
                center(it.boundsInRoot().center)
            }
            .pointerInput(rtl) {
                // the mic is at the END of the bar: cancel = slide toward the START (right in Arabic, left in English)
                val cancelSign = if (rtl) 1f else -1f
                val cancelDist = 110.dp.toPx()
                val lockDist = 84.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var tapped = false
                    val held = withTimeoutOrNull(VOICE_HOLD_MS) {
                        tapped = waitForUpOrCancellation() != null
                        false
                    } ?: true
                    if (!held) {
                        if (tapped) hint()
                        return@awaitEachGesture
                    }
                    if (!start()) {
                        // no permission yet / microphone busy: wait for the finger to leave
                        waitForUpOrCancellation()
                        return@awaitEachGesture
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val startPos = nodePos + down.position
                    var axis = 0            // 0 = not decided yet, 1 = sliding to cancel, 2 = sliding up to lock
                    var finished = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                finished = true
                                release()
                                break
                            }
                            val cur = nodePos + ch.position
                            val dx = ((cur.x - startPos.x) * cancelSign).coerceIn(0f, cancelDist)
                            val dy = (startPos.y - cur.y).coerceIn(0f, lockDist)
                            var cf = dx / cancelDist
                            var lf = dy / lockDist
                            // the first clear direction wins, so a slightly diagonal finger does not do both
                            if (axis == 0) {
                                if (cf > 0.18f && cf >= lf) axis = 1 else if (lf > 0.18f) axis = 2
                            }
                            if (axis == 1) lf = 0f
                            if (axis == 2) cf = 0f
                            voice.moveHold(cancelSign * cf * cancelDist, -lf * lockDist, cf, lf)
                            ch.consume()
                            if (cf >= 1f) {
                                finished = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                voice.cancel()
                                waitForUpOrCancellation()
                                break
                            }
                            if (lf >= 1f) {
                                finished = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                voice.lock()
                                waitForUpOrCancellation()
                                break
                            }
                        }
                    } finally {
                        // the gesture was taken away (the screen closed...): nothing is kept
                        if (!finished) voice.cancel()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) { GlyphIcon(R.drawable.ic_mic, tint, 24.dp) }
}

/** While the finger holds the mic: [red dot + time] [chevron + "slide to cancel", it follows the finger and fades out]. */
@Composable
internal fun VoiceHoldRow(recorder: VoiceRecorder, fg: Color, sub: Color) {
    val danger = Color(0xFFFF453A)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cancelSign = if (rtl) 1f else -1f
    val tr = rememberInfiniteTransition(label = "holdRow")
    val dotAlpha by tr.animateFloat(
        0.3f, 1f,
        infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "holdDot"
    )
    val nudge by tr.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "holdNudge"
    )
    // the row slides in from the side of the mic
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0f, tween(240), label = "holdEnter")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = BAR_BUTTON)
            .padding(horizontal = 4.dp)
            .graphicsLayer {
                alpha = enter
                translationX = -cancelSign * (1f - enter) * 36.dp.toPx()
            }
            // a touch on the hidden writing field below must not open the keyboard while recording
            .pointerInput(Unit) { detectTapGestures { } },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(14.dp))
        Box(Modifier.size(10.dp).background(danger.copy(alpha = dotAlpha), CircleShape))
        Spacer(Modifier.width(8.dp))
        BasicText(
            voiceClock(recorder.elapsedMs),
            modifier = Modifier.width(44.dp),
            style = TextStyle(color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Start)
        )
        // the hint: it moves with the finger and disappears when the cancel is near
        Box(
            Modifier
                .weight(1f)
                .padding(end = 52.dp)
                .graphicsLayer {
                    translationX = recorder.dragX * 0.55f
                    alpha = (1f - recorder.cancelFrac * 1.4f).coerceIn(0f, 1f)
                },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(
                    R.drawable.ic_chevron_left, sub, 20.dp,
                    Modifier.graphicsLayer {
                        scaleX = if (rtl) -1f else 1f
                        // the arrow keeps pushing toward the cancel side
                        translationX = cancelSign * nudge * 8.dp.toPx()
                        alpha = 1f - nudge * 0.75f
                    }
                )
                Spacer(Modifier.width(4.dp))
                BasicText(
                    stringResource(R.string.voice_slide_cancel),
                    style = TextStyle(color = sub, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                )
            }
        }
    }
}

private fun DrawScope.drawGlyph(p: Painter, center: Offset, size: Float, alpha: Float, tint: Color) {
    if (alpha <= 0.01f) return
    translate(center.x - size / 2f, center.y - size / 2f) {
        with(p) { draw(Size(size, size), alpha = alpha.coerceAtMost(1f), colorFilter = ColorFilter.tint(tint)) }
    }
}

/**
 * The animation of the recording, drawn over the whole screen (so it can grow out of the writing bar):
 *  - the mic pops into a big bubble (a spring) that follows the finger,
 *  - the bubble breathes with the loudness of the voice and two ripples go out of it all the time,
 *  - above it a lock capsule with an arrow that bobs up; the bubble climbs into the capsule while the finger slides up,
 *  - sliding to the side turns the bubble red and the mic into a trash can,
 *  - when the finger leaves, the bubble shrinks back into the mic button.
 * It draws only; touches go through it. [micCenter] is the place of the mic button on the screen.
 */
@Composable
internal fun VoiceHoldOverlay(voice: VoiceRecorder, micCenter: () -> Offset, fg: Color, dark: Boolean) {
    val appearRaw by animateFloatAsState(
        if (voice.holding) 1f else 0f,
        spring(dampingRatio = 0.5f, stiffness = 380f),
        label = "holdAppear"
    )
    val appear = appearRaw.coerceAtLeast(0f)
    if (!voice.holding && appear < 0.004f) return

    val accent = AppAccent.pick(Color(0xFFFF9A2E))
    val danger = Color(0xFFFF453A)
    val level by animateFloatAsState(voice.live.lastOrNull() ?: 0f, tween(90), label = "holdLevel")
    val tr = rememberInfiniteTransition(label = "holdFx")
    val ripple by tr.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "holdRipple"
    )
    val bob by tr.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "holdBob"
    )
    val micP = painterResource(iosIcon(R.drawable.ic_mic))
    val trashP = painterResource(iosIcon(R.drawable.ic_delete))
    val lockP = painterResource(iosIcon(R.drawable.ic_lock))
    val arrowP = painterResource(iosIcon(R.drawable.ic_chevron_left))
    val capFill = if (dark) Color(0xFF2B303B) else Color.White
    val capEdge = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val origin = remember { floatArrayOf(0f, 0f) }

    Canvas(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val o = it.positionInRoot()
                origin[0] = o.x
                origin[1] = o.y
            }
    ) {
        val c = micCenter() - Offset(origin[0], origin[1])
        val fade = appear.coerceIn(0f, 1f)
        val cf = voice.cancelFrac
        val lf = voice.lockFrac
        val base = 20.dp.toPx()
        // the bubble pops up (a little too far, then settles) and gets smaller while it climbs into the capsule
        val r = base * (1f + 0.95f * appear) * (1f - 0.18f * lf)
        val bx = c.x + voice.dragX * fade
        val by = c.y + voice.dragY * fade
        val bubble = Offset(bx, by)
        val tone = lerp(accent, danger, cf)

        // ---- lock capsule (stays where the mic is, the bubble climbs into it)
        val capAlpha = fade * (1f - cf) * (1f - 0.85f * lf)
        if (capAlpha > 0.01f) {
            val capW = 46.dp.toPx()
            val capH = 112.dp.toPx() * (1f - 0.35f * lf)
            val capTop = c.y - 52.dp.toPx() - capH + (1f - fade) * 24.dp.toPx()
            val capLeft = c.x - capW / 2f
            drawRoundRect(
                capFill.copy(alpha = 0.96f * capAlpha),
                topLeft = Offset(capLeft, capTop),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capW / 2f)
            )
            drawRoundRect(
                capEdge.copy(alpha = capEdge.alpha * capAlpha),
                topLeft = Offset(capLeft, capTop),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capW / 2f),
                style = Stroke(1.dp.toPx())
            )
            val ic = 20.dp.toPx()
            drawGlyph(lockP, Offset(c.x, capTop + 24.dp.toPx()), ic, capAlpha * (1f - lf), fg)
            // the arrow points up and bobs: "slide up"
            val ay = capTop + 56.dp.toPx() - bob * 5.dp.toPx()
            rotate(90f, Offset(c.x, ay)) {
                drawGlyph(arrowP, Offset(c.x, ay), ic, capAlpha * (1f - lf) * (0.45f + 0.55f * (1f - bob)), fg)
            }
        }

        // ---- ripples + breathing halo + the bubble
        if (fade > 0.01f) {
            for (k in 0..1) {
                val t = (ripple + k * 0.5f) % 1f
                drawCircle(tone.copy(alpha = 0.30f * (1f - t) * fade), radius = r * (1f + 0.75f * t), center = bubble)
            }
            drawCircle(tone.copy(alpha = 0.20f * fade), radius = r + level * 22.dp.toPx(), center = bubble)
            drawCircle(tone.copy(alpha = fade), radius = r, center = bubble)
            // mic -> trash can while the finger goes toward the cancel
            val ic = 26.dp.toPx() * (0.8f + 0.2f * fade)
            drawGlyph(micP, bubble, ic, (1f - cf * 1.6f).coerceIn(0f, 1f) * fade, Color.White)
            drawGlyph(trashP, bubble, ic * (0.7f + 0.3f * cf), ((cf - 0.35f) * 1.6f).coerceIn(0f, 1f) * fade, Color.White)
        }
    }
}

/** After the recording, before sending: [trash = cancel] [play / pause] [sound shape, tap to jump] [time]. */
@Composable
internal fun VoicePreviewRow(d: VoiceDraft, fg: Color, sub: Color, onCancel: () -> Unit) {
    val accent = AppAccent.pick(Color(0xFFFF9A2E))
    val danger = Color(0xFFFF453A)
    val cur = VoicePlayer.currentId == VOICE_DRAFT_ID
    val playing = cur && VoicePlayer.playing
    val total = if (cur && VoicePlayer.durMs > 0) VoicePlayer.durMs.toLong() else d.durMs
    val frac = if (cur && VoicePlayer.durMs > 0) (VoicePlayer.posMs.toFloat() / VoicePlayer.durMs).coerceIn(0f, 1f) else 0f
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = BAR_BUTTON)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VoiceRoundButton(R.drawable.ic_delete, danger.copy(alpha = 0.14f), danger, onClick = onCancel)
        Spacer(Modifier.width(10.dp))
        VoiceRoundButton(
            if (playing) R.drawable.ic_pause else R.drawable.ic_play, accent, Color.White,
            onClick = { VoicePlayer.toggle(VOICE_DRAFT_ID, d.file, d.durMs) }
        )
        Spacer(Modifier.width(10.dp))
        VoiceWave(
            d.wave, frac, accent, sub.copy(alpha = 0.35f),
            Modifier.weight(1f).height(32.dp),
            onTap = { f -> if (cur) VoicePlayer.seekTo(f) else VoicePlayer.toggle(VOICE_DRAFT_ID, d.file, d.durMs) },
            onLongPress = {}
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            voiceClock(if (cur) VoicePlayer.posMs.toLong() else total),
            modifier = Modifier.width(40.dp),
            style = TextStyle(color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        )
    }
}

// ====================================================================== sound shape + bubble

/** The sound shape: [VOICE_BARS] rounded bars, the ones before [progress] (0..1) in [active]. A tap tells where (0..1). */
@Composable
private fun VoiceWave(
    wave: String?,
    progress: Float,
    active: Color,
    idle: Color,
    modifier: Modifier,
    onTap: ((Float) -> Unit)?,
    onLongPress: () -> Unit
) {
    val levels = remember(wave) {
        IntArray(VOICE_BARS) { i ->
            val c = wave?.getOrNull(i)
            if (c != null && c in '0'..'9') c - '0' else 3
        }
    }
    val tap by rememberUpdatedState(onTap)
    val press by rememberUpdatedState(onLongPress)
    Canvas(
        modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { o -> tap?.invoke((o.x / size.width).coerceIn(0f, 1f)) },
                onLongPress = { press() }
            )
        }
    ) {
        val slot = size.width / VOICE_BARS
        val bw = slot * 0.56f
        val minH = size.height * 0.14f
        for (i in 0 until VOICE_BARS) {
            val h = minH + (size.height - minH) * (levels[i] / 9f)
            val x = i * slot + (slot - bw) / 2f
            val on = (i + 0.5f) / VOICE_BARS <= progress
            drawRoundRect(
                if (on) active else idle,
                topLeft = Offset(x, (size.height - h) / 2f),
                size = Size(bw, h),
                cornerRadius = CornerRadius(bw / 2f)
            )
        }
    }
}

/**
 * The content of a voice message bubble. Tap the button = play / pause (the first time the sound is downloaded, with a ring that
 * fills up, then it starts by itself). The shape is drawn left to right in every language, like the sound itself.
 */
@Composable
internal fun VoiceBubble(m: ChatMessage, channelId: String, onLongPress: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = AppAccent.pick(Color(0xFFFF9A2E))
    var file by remember(m.id) { mutableStateOf(ChatMedia.localFile(ctx, m)) }
    var loading by remember(m.id) { mutableStateOf(false) }
    var progress by remember(m.id) { mutableFloatStateOf(0f) }
    val failedText = stringResource(R.string.chat_media_load_failed)

    val cur = VoicePlayer.currentId == m.id
    val playing = cur && VoicePlayer.playing
    val total = if (cur && VoicePlayer.durMs > 0) VoicePlayer.durMs.toLong() else m.durMs
    val frac = if (cur && VoicePlayer.durMs > 0) (VoicePlayer.posMs.toFloat() / VoicePlayer.durMs).coerceIn(0f, 1f) else 0f

    fun toggle() {
        val f = file
        if (f != null) {
            VoicePlayer.toggle(m.id, f, m.durMs)
            return
        }
        if (loading) return
        loading = true
        progress = 0f
        scope.launch {
            val got = ChatMedia.fetchFile(ctx, channelId, m) { progress = it }
            loading = false
            if (got != null) {
                file = got
                VoicePlayer.toggle(m.id, got, m.durMs)
            } else {
                Toast.makeText(ctx, failedText, Toast.LENGTH_SHORT).show()
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier
                .width(232.dp)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(accent, CircleShape)
                    .pointerInput(m.id) { detectTapGestures(onTap = { toggle() }, onLongPress = { onLongPress() }) },
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    Canvas(Modifier.size(24.dp)) {
                        val sw = 2.5.dp.toPx()
                        drawCircle(Color.White.copy(alpha = 0.3f), style = Stroke(sw))
                        drawArc(
                            color = Color.White,
                            startAngle = -90f,
                            sweepAngle = 360f * progress.coerceIn(0.06f, 1f),
                            useCenter = false,
                            style = Stroke(sw, cap = StrokeCap.Round)
                        )
                    }
                } else {
                    GlyphIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, Color.White, 24.dp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                VoiceWave(
                    m.wave, frac, accent, Color(0xFFC3C8D1),
                    Modifier.fillMaxWidth().height(30.dp),
                    onTap = { f -> if (cur) VoicePlayer.seekTo(f) else toggle() },
                    onLongPress = onLongPress
                )
                BasicText(
                    voiceClock(if (cur) VoicePlayer.posMs.toLong() else total),
                    modifier = Modifier.padding(top = 2.dp),
                    style = TextStyle(color = Color(0xFF8A8F98), fontSize = 11.sp)
                )
            }
        }
    }
}
