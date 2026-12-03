package com.duties.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import com.duties.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * AerisIntro.kt - the "AERIS Sky Homes" endless dive (aeris-sky-homes.html) drawn NATIVELY with Compose, used as the
 * entrance of the app. The last picture (11, "Bronze Doors") ends the dive. The sign-in screen lives INSIDE the door
 * opening of that picture (the square where the next picture would be nested), as a small screen. Tapping NEXT
 * (or swiping up) at the end zooms into the door until that small screen fills the phone: it becomes the sign-in
 * page. Swiping down on the sign-in page goes back to the door.
 *
 * The NEXT card is not just faded away when the sign-in page opens: it moves, changes its shape and turns INTO the "Continue with Google"
 * button (and back into the card when the person swipes down), see NextCard / morphP.
 *
 * Same idea and same numbers as the page:
 *  - the pictures are nested: picture k+1 is the centre of picture k, so zooming into the centre of one picture lands
 *    exactly on the next one. t = k + f, the picture k is drawn at scale 2^f, k+1 at half of it, k+2 at a quarter.
 *  - the speed: it drifts forward by itself (0.085 / s), a drag adds speed (0.008 per dp), the NEXT card adds 1.5,
 *    the speed fades back to the drift (FAST_DECAY / SLOW_DECAY), max 3.2.
 *  - drag UP = go forward (deeper), drag DOWN = go back.
 *
 * What was removed on purpose: the AERIS logo, the "01 . THE TOWER" label, the "Fall Into the Sky" headline and the
 * "212 m above sea level" card. Not ported: the water ripple / glint of the shader and its sharpening.
 *
 * Pictures: assets/aeris/p00.webp .. p10.webp (2048 x 2048). All of them are decoded once at 1024 px; the one in
 * front (k and k+1) is decoded again at 2048 px while it is near the screen.
 *
 * Instant start: the decoding of the pictures starts when the APP starts (DutiesApplication -> AerisImages.preload), in 3 threads,
 * the three pictures of the first frame first. So the intro is complete from its very first frame: no empty screen, no fade, and the
 * NEXT card is there at once.
 *
 * The title "Duties" and the text under it are shown from the start over the pictures (top of the screen). When the sign-in page opens
 * they travel (together with the zoom) to their place on the sign-in page, above the Google button (see DutiesHeader).
 */

private class Pic(val title: String, val sub: String)

private val PICS = listOf(
    Pic("Open Water", "The city on the horizon"),
    Pic("The Bay", "Skyline at golden hour"),
    Pic("The Waterfront", "Riverside promenade"),
    Pic("AERIS Tower", "52 floors of sky homes"),
    Pic("The Crown", "Rooftop terrace, level 52"),
    Pic("Infinity Pool", "Heated, 25 m, level 52"),
    Pic("Pool Pavilion", "Sliding glass front"),
    Pic("Sky Lounge", "Double-aspect living"),
    Pic("Travertine Portal", "Lounge to dining"),
    Pic("Dining Room", "A table for twelve"),
    Pic("Bronze Doors", "Dining to gallery")
)
private val SIGN_IN = Pic("Sign in", "Continue to Duties")

private const val LAST = 10                // the last picture (the 11th)
private const val T_STOP = 10f             // the dive stops here: the last picture, the door with the small sign-in screen
private const val T_END = 11f              // t where the sign-in screen fills the phone
private const val INITIAL_T = 4.1f         // like the page: starts at "The Crown"
private const val DRIFT_SPEED = 0.085f
private const val MAX_SPEED = 3.2f
private const val DRAG_FACTOR = 0.008f
private const val CARD_IMPULSE = 1.5f
private const val FAST_DECAY = 1.6f
private const val SLOW_DECAY = 0.8f

// The door opening of picture 11 inside the nested square (0.25..0.75 of the picture), measured on the picture:
// how much of that square (as a fraction of its side) is the frame, on each side.
private const val WIN_L = 0.015f
private const val WIN_R = 0.012f
private const val WIN_T = 0.007f
private const val WIN_B = 0.002f
private val TRANSITION = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

private val LAYER_SCALE = floatArrayOf(1f, 0.5f, 0.25f)

// the title + text: where they stand over the pictures (distance under the status bar) and how they travel to the sign-in page
private val HEADER_INTRO_TOP = 56.dp
private const val HEADER_DELAY_MS = 120L
private val LOGIN_BLUR = 6.dp     // blur of the sign-in picture once the page is open
private const val LOGIN_OPEN_MS = 950           // the zoom into the door AND the NEXT card turning into the Google button (same length, they land together)
private const val LOGIN_CLOSE_MS = 800          // the way back
private const val LOGIN_LAND_MS = 120           // the real Google button fades in under the card that has just landed on it
private val HEADER_MOVE = spring<Float>(dampingRatio = 0.86f, stiffness = 130f)

private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    val v = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return v * v * (3f - 2f * v)
}

// ---------------------------------------------------------------------------------------------
// pictures
// ---------------------------------------------------------------------------------------------
internal object AerisImages {
    private val futures = ConcurrentHashMap<Int, Future<ImageBitmap>>()
    private val pool: ThreadPoolExecutor by lazy {
        ThreadPoolExecutor(3, 3, 3L, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>()).apply { allowCoreThreadTimeOut(true) }
    }

    /** how many intro screens are on right now (main thread) */
    private var inUse = 0

    /** The order the pictures are needed in: the start picture and the two inside it (the first frame), then forward, then back. */
    /** The picture of the sign-in page (p11.webp): the picture that sits inside the door of the last one. Decoded at full size. */
    const val BG = LAST + 1

    private val AHEAD: List<Int> = (floor(INITIAL_T).toInt()..LAST).toList()

    /** The pictures the first frame draws. */
    val FIRST: List<Int> = AHEAD.take(3)

    /** First the first frame, then the sign-in picture (it is in the door from the start), then forward, then back. */
    val ORDER: List<Int> = FIRST + BG + AHEAD.drop(3) + (floor(INITIAL_T).toInt() - 1 downTo 0).toList()

    fun decode(ctx: Context, idx: Int, sample: Int): ImageBitmap {
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = ctx.assets.open("aeris/p%02d.webp".format(java.util.Locale.ROOT, idx)).use {
            BitmapFactory.decodeStream(it, null, opts)!!
        }
        bmp.setHasMipMap(true)
        return bmp.asImageBitmap()
    }

    /** the 11 dive pictures at half size, the sign-in picture (already small) at full size */
    private fun sampleOf(idx: Int) = if (idx > LAST) 1 else 2

    private fun low(ctx: Context, idx: Int): Future<ImageBitmap> {
        futures[idx]?.let { return it }
        return synchronized(this) {
            futures.getOrPut(idx) { pool.submit(Callable<ImageBitmap> { decode(ctx, idx, sampleOf(idx)) }) }
        }
    }

    /** The picture [idx] at half size (1024 px). Waits when it is still being decoded; decodes it right now when nobody asked before. */
    fun get(ctx: Context, idx: Int): ImageBitmap =
        try {
            low(ctx.applicationContext, idx).get()
        } catch (e: Exception) {
            futures.remove(idx)
            decode(ctx, idx, sampleOf(idx))
        }

    /** Starts decoding all the pictures in the background. Called when the app starts and nobody is saved on the phone. */
    fun preload(ctx: Context) {
        val app = ctx.applicationContext
        for (i in ORDER) low(app, i)
        // if the intro never opens (the person was signed in after all), the memory is let go
        Handler(Looper.getMainLooper()).postDelayed({ if (inUse == 0) futures.clear() }, 20_000L)
    }

    fun enter() {
        inUse++
    }

    /** The intro left the screen: the pictures are let go (they are decoded again if the intro comes back, after a sign out). */
    fun leave() {
        inUse--
        if (inUse <= 0) {
            inUse = 0
            futures.clear()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// motion
// ---------------------------------------------------------------------------------------------
@Stable
private class DiveState {
    var t by mutableFloatStateOf(INITIAL_T)
    var impulse by mutableIntStateOf(0)
    var speed = DRIFT_SPEED
    var dir = 1

    /** true while the zoom into the door runs, and while the sign-in page is open: the drift is off */
    var locked = false
    /** true when the sign-in page fills the phone */
    var opened = false

    /** The dive does not stop at the door: when it gets there by itself the sign-in page opens (see the loop). Off after the person came back from the sign-in page. */
    var autoOpen = true
    var arrived = false

    fun push(delta: Float) {
        if (delta == 0f || locked) return
        speed = (speed + delta).coerceIn(-MAX_SPEED, MAX_SPEED)
        dir = if (delta > 0f) 1 else -1
        impulse++
    }

    fun atRest(): Boolean = locked || (t >= T_STOP && speed == 0f && dir == 1)

    fun step(dt: Float) {
        if (locked) return
        val target = dir * DRIFT_SPEED
        val rate = if (abs(speed) > abs(target)) FAST_DECAY else SLOW_DECAY
        speed = (target + (speed - target) * exp(-rate * dt)).coerceIn(-MAX_SPEED, MAX_SPEED)
        var nt = t + speed * dt
        if (nt >= T_STOP) {
            // it got to the door while moving forward (the speed is still forward, or the drift is forward). `dir` alone is not enough:
            // a flick followed by a tiny move back of the finger flips `dir` to -1 while the speed is still forward, and then the dive
            // stopped at the door and drifted back instead of opening the sign-in page.
            val forward = speed > 0f || dir == 1
            nt = T_STOP
            if (speed > 0f) speed = 0f
            if (autoOpen && forward) arrived = true     // got to the door: keep going, into the sign-in page
        } else if (nt <= 0f) {
            nt = 0f
            if (speed < 0f) speed = 0f
        }
        if (nt < 9f) autoOpen = true      // went back into the pictures: forward again will open the page again
        t = nt
    }
}

/** The door opening of picture 11 on the screen at dive time [t]: the nested square minus the frame (the frame insets fade into a small overshoot at the end, so no strip of the picture is left at the edges). */
private fun windowRect(w: Float, h: Float, t: Float): Rect {
    val side = max(w, h) * windowScale(t)
    val m = 1f - 2f * smoothstep(10.4f, 11f, t)
    val l = w / 2f - side / 2f + side * WIN_L * m
    val r = w / 2f + side / 2f - side * WIN_R * m
    val tp = h / 2f - side / 2f + side * WIN_T * m
    val b = h / 2f + side / 2f - side * WIN_B * m
    return Rect(l, tp, r, b)
}

/** Size of the sign-in window relative to the screen layout: the nested square of picture 11 (0.5 of picture 10). */
private fun windowScale(tIn: Float): Float {
    val t = tIn.coerceIn(0f, T_END)
    val k = min(floor(t).toInt(), LAST)
    return 2f.pow(t - k) * 0.5f.pow(LAST + 1 - k)
}

// ---------------------------------------------------------------------------------------------
// the screen
// ---------------------------------------------------------------------------------------------
@Composable
fun AerisIntro(dark: Boolean, onButtonCenter: (Offset) -> Unit = {}) {
    val ctx = LocalContext.current.applicationContext
    val s = remember { DiveState() }
    // The three pictures of the first frame are taken NOW (already decoded by the background threads that started with the app, or
    // decoded right here): the screen is complete from its first frame. The others arrive one by one in the background.
    val lo = remember {
        mutableStateMapOf<Int, ImageBitmap>().also { m ->
            for (i in AerisImages.FIRST) m[i] = AerisImages.get(ctx, i)
        }
    }
    val hi = remember { mutableStateMapOf<Int, ImageBitmap>() }
    // 0 = the title and the text under it stand at the top of the intro, 1 = they stand in their place on the sign-in page
    val headerP = remember { Animatable(0f) }
    // The NEXT card turns INTO the Google button: 0 = the NEXT card at the bottom of the intro, 1 = the "Continue with Google" button
    // exactly where the sign-in page keeps its own button. It runs together with the zoom into the door (same length, same easing).
    val morphP = remember { Animatable(0f) }
    // 0..1: the real Google button of the sign-in page fades in under the card the moment the card has landed on it, then the card goes
    val landP = remember { Animatable(0f) }
    var cardGone by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        AerisImages.enter()
        onDispose { AerisImages.leave() }
    }

    // NEXT / swipe up at the door: zoom into the door until the small sign-in screen fills the phone
    val openLogin = remember {
        {
            if (!s.locked) {
                s.locked = true
                s.speed = 0f
                scope.launch {
                    Animatable(s.t).animateTo(T_END, tween(LOGIN_OPEN_MS, easing = TRANSITION)) { s.t = value }
                    s.opened = true
                }
                // the title and the text under it travel to their place on the sign-in page while the page opens
                scope.launch {
                    delay(HEADER_DELAY_MS)
                    headerP.animateTo(1f, HEADER_MOVE)
                }
                // the NEXT card itself moves, changes its shape and turns into the Google button; when it has landed, the real button
                // (identical, same place) takes over under it
                scope.launch {
                    morphP.animateTo(1f, tween(LOGIN_OPEN_MS, easing = TRANSITION))
                    landP.animateTo(1f, tween(LOGIN_LAND_MS))
                    cardGone = true
                }
            }
        }
    }
    // swipe down on the sign-in page: back to the door
    val closeLogin = remember {
        {
            if (s.opened) {
                s.opened = false
                s.autoOpen = false
                scope.launch {
                    headerP.animateTo(0f, tween(750, easing = TRANSITION))
                }
                // the Google button turns back into the NEXT card: the card comes back on top of it (same look, same place) and
                // morphs back while the door zooms out
                cardGone = false
                scope.launch {
                    landP.snapTo(0f)
                    morphP.animateTo(0f, tween(LOGIN_CLOSE_MS, easing = TRANSITION))
                }
                scope.launch {
                    Animatable(s.t).animateTo(T_STOP, tween(LOGIN_CLOSE_MS, easing = TRANSITION)) { s.t = value }
                    s.speed = 0f
                    s.dir = 1
                    s.locked = false
                    s.impulse++
                }
            }
        }
    }

    // the rest of the pictures (far ahead / far behind the first frame): one by one, in the background
    LaunchedEffect(Unit) {
        for (i in AerisImages.ORDER) {
            if (i in lo) continue
            val b = withContext(Dispatchers.IO) { AerisImages.get(ctx, i) }
            lo[i] = b
        }
    }

    // the sharp (2048 px) copy of the picture in front and the one after it
    LaunchedEffect(Unit) {
        snapshotFlow { min(floor(s.t).toInt(), LAST) }.collectLatest { k ->
            val want = listOf(k, k + 1).filter { it in 0..LAST }
            for (i in hi.keys.toList()) if (i !in want) hi.remove(i)
            for (i in want) {
                if (i in hi) continue
                hi[i] = withContext(Dispatchers.IO) { AerisImages.decode(ctx, i, 1) }
            }
        }
    }

    // the loop: drift + the speed of the finger. It sleeps when the sign-in screen is open and nothing moves.
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            if (s.atRest()) {
                val seen = s.impulse
                snapshotFlow { s.impulse }.first { it != seen }
                last = withFrameNanos { it }
            }
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9f).coerceIn(0.001f, 0.1f)
            last = now
            s.step(dt)
            if (s.arrived) {
                s.arrived = false
                openLogin()
            }
        }
    }

    val nextIdx by remember { derivedStateOf { min(s.t.roundToInt() + 1, LAST + 1) } }
    val density = LocalDensity.current.density

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0D1420))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    var moved = 0f      // dp of this gesture, + = finger up
                    var fired = false
                    do {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        if (c.pressed && c.positionChanged()) {
                            // finger up = forward, finger down = back (like the page)
                            val dy = (c.previousPosition.y - c.position.y) / density
                            moved += dy
                            if (!s.locked) {
                                s.push(dy * DRAG_FACTOR)
                                // at the door, a swipe up opens the sign-in page
                                if (!fired && s.t >= T_STOP - 0.01f && moved > 24f) {
                                    fired = true
                                    openLogin()
                                }
                            } else if (!fired && s.opened && moved < -48f) {
                                fired = true
                                closeLogin()
                            }
                            c.consume()
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawDive(s.t, lo, hi)
            // the soft shades of the page (top and bottom), fading away when the sign-in screen opens
            val shade = 1f - smoothstep(10.2f, 10.8f, s.t)
            if (shade > 0.01f) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF080E1A).copy(alpha = 0.50f * shade), Color.Transparent),
                        startY = 0f, endY = size.height * 0.26f
                    ),
                    size = Size(size.width, size.height * 0.26f)
                )
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xFF060A14).copy(alpha = 0.6f * shade)),
                        startY = size.height * 0.56f, endY = size.height
                    ),
                    topLeft = Offset(0f, size.height * 0.56f),
                    size = Size(size.width, size.height * 0.44f)
                )
            }
        }

        // The sign-in screen inside the door of the last picture. Two layers:
        //  1. the sign-in picture (+ soft shades) filling the door opening. When the page opens (t 10.6 -> 11) this layer gets a light blur.
        //  2. the sign-in screen itself (laid out like the full page, scaled to the door opening, which grows with the zoom until it
        //     fills the phone), clipped to the same opening.
        // Its own title / text are hidden (showHeader = false): the title and the text of DutiesHeader below take their place.
        val panel = AppStyle.bg(dark)
        val blurMax = with(LocalDensity.current) { LOGIN_BLUR.toPx() }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // light blur of the picture, growing while the sign-in page opens (Android 12+; below that only the extra shade)
                    renderEffect = blurEffect(blurMax * smoothstep(10.6f, 11f, s.t), TileMode.Clamp)
                }
                .drawBehind {
                    val rc = windowRect(size.width, size.height, s.t)
                    val l = rc.left
                    val r = rc.right
                    val tp = rc.top
                    val b = rc.bottom
                    if (r - l > 2f && b - tp > 2f) {
                        val bg = lo[AerisImages.BG]
                        if (bg != null) {
                            // the sign-in picture fills the door opening (it is the next picture of the dive)
                            drawImage(
                                bg,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(bg.width, bg.height),
                                dstOffset = IntOffset(l.roundToInt(), tp.roundToInt()),
                                dstSize = IntSize((r - l).roundToInt().coerceAtLeast(1), (b - tp).roundToInt().coerceAtLeast(1)),
                                filterQuality = FilterQuality.Medium
                            )
                            // soft shades so the title, the text and the button read well on the picture
                            drawRect(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.28f),
                                    0.18f to Color.Transparent,
                                    0.42f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.66f),
                                    startY = tp, endY = b
                                ),
                                topLeft = Offset(l, tp), size = Size(r - l, b - tp)
                            )
                            // a little darker once the page is open (the blur makes it calm, this makes the text clear)
                            val calm = smoothstep(10.6f, 11f, s.t)
                            if (calm > 0.01f) {
                                drawRect(
                                    Color.Black.copy(alpha = 0.16f * calm),
                                    topLeft = Offset(l, tp), size = Size(r - l, b - tp)
                                )
                            }
                        } else {
                            drawRect(panel, topLeft = Offset(l, tp), size = Size(r - l, b - tp))
                        }
                    }
                }
        )
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    val rc = windowRect(size.width, size.height, s.t)
                    if (rc.width > 2f && rc.height > 2f) {
                        clipRect(rc.left, rc.top, rc.right, rc.bottom) { this@drawWithContent.drawContent() }
                    }
                }
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val u = windowScale(s.t)
                    scaleX = u
                    scaleY = u
                }
            ) {
                LoginScreen(
                    dark, onButtonCenter = onButtonCenter, background = {}, showHeader = false,
                    buttonEnter = { 1f },
                    // hidden while the NEXT card is on its way (and sitting on it), shown when the card has landed
                    buttonAlpha = { if (cardGone) 1f else landP.value },
                    buttonEnabled = cardGone
                )
            }
        }

        // "Duties" + the text under it: over the pictures from the first frame, then they travel to the sign-in page
        DutiesHeader(dark = dark, progress = { headerP.value })

        if (!cardGone) {
            NextCard(
                dark = dark,
                idx = nextIdx,
                pics = lo,
                morph = { morphP.value },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                onClick = {
                    // at the last picture NEXT opens the sign-in page, before that it pushes forward
                    if (!s.locked) {
                        if (s.t >= 9.5f) openLogin() else s.push(CARD_IMPULSE)
                    }
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// "Duties" + the text under it. They stand over the pictures from the first frame (top of the screen), and when the sign-in
// page opens they travel to the place they have on that page (above the Google button). This block is laid out EXACTLY like the
// bottom of LoginScreen (same paddings, same gaps, the button's height left empty), so where it lands is where the sign-in
// page expects the title.
// ---------------------------------------------------------------------------------------------
@Composable
private fun DutiesHeader(dark: Boolean, progress: () -> Float) {
    val density = LocalDensity.current
    val introTop = WindowInsets.statusBars.getTop(density) + with(density) { HEADER_INTRO_TOP.toPx() }
    var finalTop by remember { mutableFloatStateOf(-1f) }

    // white all the way, in both themes: the sign-in page is a picture now, like the intro
    val titleColor = Color.White
    val subColor = Color.White.copy(alpha = 0.82f)

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = LOGIN_PAD_H, vertical = LOGIN_PAD_V)
    ) {
        Spacer(Modifier.weight(1f))
        Column(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { finalTop = it.positionInRoot().y }
                .graphicsLayer {
                    val ft = finalTop
                    if (ft < 0f) {
                        alpha = 0f      // not measured yet (first frame)
                    } else {
                        translationY = (introTop - ft) * (1f - progress())
                    }
                }
        ) {
            SplitTitle(
                text = stringResource(R.string.app_name),
                delayMs = 40,
                color = titleColor,
                fontSize = LOGIN_TITLE_SIZE,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Reveal(delayMs = 200) {
                BasicText(
                    stringResource(R.string.login_subtitle),
                    style = TextStyle(color = subColor, fontSize = 17.sp)
                )
            }
        }
        Spacer(Modifier.height(LOGIN_GAP_ABOVE_BUTTON + LOGIN_BUTTON_H))
    }
}

// ---------------------------------------------------------------------------------------------
// the NEXT card (thumbnail + title + subtitle), without the arrow like the phone layout of the page.
// iOS 27 style (AppStyle.ios27, the default of the app): a flat card of the app's card color with the thin lit ring, big round corners,
// grey secondary text and the soft press of the app's buttons. The liquid glass style keeps the white card of the page.
// ---------------------------------------------------------------------------------------------
@Composable
private fun NextCard(
    dark: Boolean,
    idx: Int,
    pics: Map<Int, ImageBitmap>,
    /** 0 = the NEXT card, 1 = the "Continue with Google" button of the sign-in page (same size, same place, same look) */
    morph: () -> Float,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val m = morph()
    val ios = AppStyle.ios27
    // the shape: big round corners -> the full pill of the Google button
    val shape = RoundedCornerShape(lerpDp(if (ios) 28.dp else 20.dp, LOGIN_BUTTON_H / 2, m))
    // the place: 20 dp from the sides / bottom -> exactly the paddings of the sign-in page; the height: the card -> the button
    val padH = lerpDp(20.dp, LOGIN_PAD_H, m)
    val padB = lerpDp(20.dp, LOGIN_PAD_V, m)
    val h = lerpDp(if (ios) 78.dp else 76.dp, LOGIN_BUTTON_H, m)
    // the content: the NEXT texts and the thumbnail fade out first, then the G and "Continue with Google" fade in
    val nextA = 1f - smoothstep(0.05f, 0.40f, m)
    val googleA = smoothstep(0.55f, 0.95f, m)

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "nextPress"
    )

    val glassFill = if (dark) Color(0xFF121212).copy(0.4f) else Color(0xFFFAFAFA).copy(0.5f)
    // the shadow of the card goes away while it turns into the (flat) button
    val surface: Modifier = if (ios) {
        Modifier
            .shadow(
                (22f * (1f - m)).dp, shape, clip = false,
                ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f)
            )
            .iosSurface(shape, AppStyle.card(dark), AppStyle.buttonRing(dark))
    } else {
        Modifier
            .shadow((18f * (1f - m)).dp, shape, clip = false)
            .background(lerp(Color.White, glassFill, m), shape)
    }
    val labelInk = if (ios) AppStyle.secondaryText(dark) else Color(0xFF9AA1AD)
    val titleInk = if (ios) (if (dark) Color.White else Color.Black) else Color(0xFF121418)
    val subInk = if (ios) AppStyle.secondaryText(dark) else Color(0xFF6B7280)
    val googleInk = if (dark) Color.White else Color(0xFF101114)
    val pad = if (ios) 10.dp else 12.dp

    Box(modifier.padding(start = padH, end = padH, bottom = padB)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(h)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .then(surface)
                .clip(shape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick
                )
        ) {
            if (nextA > 0.01f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = nextA }) {
                    Crossfade(targetState = idx, animationSpec = tween(160), label = "next") { i ->
                        val pic = PICS.getOrNull(i) ?: SIGN_IN
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = pad),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (ios) 14.dp else 12.dp)
                        ) {
                            val thumbShape = RoundedCornerShape(if (ios) 18.dp else 13.dp)
                            val thumbSize = if (ios) Modifier.size(58.dp) else Modifier.size(64.dp, 52.dp)
                            val bmp = pics[i] ?: pics[min(i, LAST)]
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = pic.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = thumbSize.clip(thumbShape)
                                )
                            } else {
                                Box(thumbSize.clip(thumbShape).background(labelInk.copy(alpha = 0.25f)))
                            }
                            Column(Modifier.weight(1f).padding(end = if (ios) 6.dp else 0.dp)) {
                                BasicText(
                                    "NEXT",
                                    style = TextStyle(
                                        color = labelInk, fontSize = if (ios) 11.sp else 10.sp,
                                        fontWeight = FontWeight.SemiBold, letterSpacing = if (ios) 1.8.sp else 2.2.sp
                                    )
                                )
                                BasicText(
                                    pic.title,
                                    modifier = Modifier.padding(top = if (ios) 4.dp else 6.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        color = titleInk, fontSize = if (ios) 17.sp else 15.sp, fontWeight = FontWeight.SemiBold
                                    )
                                )
                                BasicText(
                                    pic.sub,
                                    modifier = Modifier.padding(top = 2.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(color = subInk, fontSize = if (ios) 13.sp else 11.sp)
                                )
                            }
                        }
                    }
                }
            }
            if (googleA > 0.01f) {
                // the same content as the Google button of LoginScreen (the G and the text)
                Row(
                    Modifier.fillMaxSize().graphicsLayer { alpha = googleA },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_google),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    BasicText(
                        text = stringResource(R.string.continue_google),
                        softWrap = false,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 12.dp),
                        style = TextStyle(color = googleInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// drawing: the three nested pictures (same as main() of the page's shader)
// ---------------------------------------------------------------------------------------------
private fun DrawScope.drawDive(tIn: Float, lo: Map<Int, ImageBitmap>, hi: Map<Int, ImageBitmap>) {
    val w = size.width
    val h = size.height
    val s0 = max(w, h)
    val t = tIn.coerceIn(0f, T_END)
    val k = min(floor(t).toInt(), LAST)
    val f = t - k
    val zoom = 2f.pow(f)

    for (i in 0..2) {
        val idx = k + i
        if (idx > LAST) break
        val bmp = hi[idx] ?: lo[idx] ?: continue   // a far picture not decoded yet: nothing is drawn for it
        val sz = s0 * zoom * LAYER_SCALE[i]
        val left = (w - sz) / 2f
        val top = (h - sz) / 2f
        val sc = sz / bmp.width
        // the border of an inner picture melts into the one under it (3 % of its size, like the shader)
        val feather = when (i) {
            0 -> 0f
            1 -> 0.03f * (1f - smoothstep(0.72f, 1f, f))
            else -> 0.03f
        }

        if (feather * sz < 1.5f) {
            withTransform({
                translate(left, top)
                scale(sc, sc, Offset.Zero)
            }) { drawImage(bmp, filterQuality = FilterQuality.Medium) }
        } else {
            val bounds = Rect(max(left, 0f), max(top, 0f), min(left + sz, w), min(top + sz, h))
            drawContext.canvas.saveLayer(bounds, Paint())
            withTransform({
                translate(left, top)
                scale(sc, sc, Offset.Zero)
            }) { drawImage(bmp, filterQuality = FilterQuality.Medium) }
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent, feather to Color.Black,
                    1f - feather to Color.Black, 1f to Color.Transparent,
                    startX = left, endX = left + sz
                ),
                topLeft = Offset(left, top), size = Size(sz, sz), blendMode = BlendMode.DstIn
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent, feather to Color.Black,
                    1f - feather to Color.Black, 1f to Color.Transparent,
                    startY = top, endY = top + sz
                ),
                topLeft = Offset(left, top), size = Size(sz, sz), blendMode = BlendMode.DstIn
            )
            drawContext.canvas.restore()
        }
    }
}
