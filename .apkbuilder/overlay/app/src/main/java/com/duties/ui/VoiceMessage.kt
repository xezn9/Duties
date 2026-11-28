package com.duties.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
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
 *   1. The mic button inside the writing bar (next to the clip) starts a recording (it asks for the microphone permission
 *      the first time). The bar then shows: trash (throw it away) - red dot + time - live sound shape - stop.
 *   2. Stop = PREVIEW: trash (cancel) - play / pause - the sound shape (tap = jump there) - time. Nothing is sent yet.
 *      The round send button (the same one as for text) sends it; the trash throws the recording away.
 *   3. In the chat a voice message is a bubble with a play button, the sound shape and the time. The sound is stored like a
 *      video (pieces in chatMedia, see ChatMedia.sendVoice) and is downloaded once, the first time it is played.
 *
 *  Format: AAC in an .m4a file, mono, 16 kHz, 32 kbps (about 1.2 MB for the longest message, 5 minutes).
 */

internal const val VOICE_MAX_MS = 5 * 60 * 1000L
private const val VOICE_MIN_MS = 700L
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

    /** Stops the recording. true = the preview is ready, false = nothing was kept (too short / failed). */
    fun stop(): Boolean {
        val r = rec ?: return false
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
            .padding(horizontal = 4.dp),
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
