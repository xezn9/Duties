package com.duties.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.SoftReference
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

private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    val v = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return v * v * (3f - 2f * v)
}

// ---------------------------------------------------------------------------------------------
// pictures
// ---------------------------------------------------------------------------------------------
private object AerisImages {
    private var lowCache: SoftReference<Array<ImageBitmap>>? = null

    fun decode(ctx: Context, idx: Int, sample: Int): ImageBitmap {
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = ctx.assets.open("aeris/p%02d.webp".format(idx)).use {
            BitmapFactory.decodeStream(it, null, opts)!!
        }
        bmp.setHasMipMap(true)
        return bmp.asImageBitmap()
    }

    fun low(ctx: Context): Array<ImageBitmap> {
        lowCache?.get()?.let { return it }
        return Array(LAST + 1) { decode(ctx, it, 2) }.also { lowCache = SoftReference(it) }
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
            nt = T_STOP
            if (speed > 0f) speed = 0f
        } else if (nt <= 0f) {
            nt = 0f
            if (speed < 0f) speed = 0f
        }
        t = nt
    }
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
    var lo by remember { mutableStateOf<Array<ImageBitmap>?>(null) }
    val hi = remember { mutableStateMapOf<Int, ImageBitmap>() }
    var loginOn by remember { mutableStateOf(false) }
    val fade = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // NEXT / swipe up at the door: zoom into the door until the small sign-in screen fills the phone
    val openLogin = remember {
        {
            if (!s.locked) {
                s.locked = true
                s.speed = 0f
                scope.launch {
                    Animatable(s.t).animateTo(T_END, tween(950, easing = TRANSITION)) { s.t = value }
                    s.opened = true
                }
            }
        }
    }
    // swipe down on the sign-in page: back to the door
    val closeLogin = remember {
        {
            if (s.opened) {
                s.opened = false
                scope.launch {
                    Animatable(s.t).animateTo(T_STOP, tween(800, easing = TRANSITION)) { s.t = value }
                    s.speed = 0f
                    s.dir = 1
                    s.locked = false
                    s.impulse++
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        lo = withContext(Dispatchers.IO) { AerisImages.low(ctx) }
        fade.animateTo(1f, tween(700))
        delay(450)
        reveal.animateTo(1f, tween(900, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
    }
    val ready = lo != null

    // the sharp (2048 px) copy of the picture in front and the one after it
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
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
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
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
        }
    }

    // the small sign-in screen is composed only when the door is near (so its own entrance plays each time)
    LaunchedEffect(Unit) {
        snapshotFlow { s.t }.collect {
            if (!loginOn && it > 8.0f) loginOn = true
            else if (loginOn && it < 7.8f) loginOn = false
        }
    }

    val nextIdx by remember { derivedStateOf { min(s.t.roundToInt() + 1, LAST + 1) } }
    val showCard by remember { derivedStateOf { s.t < 10.6f } }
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
        val pics = lo
        if (pics != null) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
                drawDive(s.t, pics, hi)
                // the soft shades of the page (top and bottom), fading away when the sign-in screen opens
                val shade = 1f - smoothstep(10.2f, 10.8f, s.t)
                if (shade > 0.01f) {
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color(0xFF080E1A).copy(alpha = 0.42f * shade), Color.Transparent),
                            startY = 0f, endY = size.height * 0.24f
                        ),
                        size = Size(size.width, size.height * 0.24f)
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
        }

        // The sign-in screen inside the door of the last picture: the screen is laid out like the full page and
        // scaled to the size of the door opening, which grows with the zoom until it fills the phone.
        if (loginOn) {
            val panel = AppStyle.bg(dark)
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val side = max(size.width, size.height) * windowScale(s.t)
                        val l = size.width / 2f - side / 2f + side * WIN_L
                        val r = size.width / 2f + side / 2f - side * WIN_R
                        val tp = size.height / 2f - side / 2f + side * WIN_T
                        val b = size.height / 2f + side / 2f - side * WIN_B
                        if (r - l > 2f && b - tp > 2f) {
                            drawRect(panel, topLeft = Offset(l, tp), size = Size(r - l, b - tp))
                            clipRect(l, tp, r, b) { this@drawWithContent.drawContent() }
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
                    LoginScreen(dark, onButtonCenter = onButtonCenter, background = {})
                }
            }
        }

        if (pics != null && showCard) {
            NextCard(
                idx = nextIdx,
                pics = pics,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(20.dp)
                    .graphicsLayer {
                        alpha = reveal.value * (1f - smoothstep(10.05f, 10.5f, s.t))
                        translationY = (1f - reveal.value) * 16.dp.toPx()
                    },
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
// the NEXT card (white, thumbnail + title + subtitle), without the arrow like the phone layout of the page
// ---------------------------------------------------------------------------------------------
@Composable
private fun NextCard(idx: Int, pics: Array<ImageBitmap>, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .shadow(18.dp, shape, clip = false)
            .background(Color.White, shape)
            .clip(shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Crossfade(targetState = idx, animationSpec = tween(160), label = "next") { i ->
            val pic = PICS.getOrNull(i) ?: SIGN_IN
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    bitmap = pics[min(i, LAST)],
                    contentDescription = pic.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp, 52.dp).clip(RoundedCornerShape(13.dp))
                )
                Column(Modifier.weight(1f)) {
                    BasicText(
                        "NEXT",
                        style = TextStyle(
                            color = Color(0xFF9AA1AD), fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold, letterSpacing = 2.2.sp
                        )
                    )
                    BasicText(
                        pic.title,
                        modifier = Modifier.padding(top = 6.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = Color(0xFF121418), fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                        )
                    )
                    BasicText(
                        pic.sub,
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = Color(0xFF6B7280), fontSize = 11.sp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// drawing: the three nested pictures (same as main() of the page's shader)
// ---------------------------------------------------------------------------------------------
private fun DrawScope.drawDive(tIn: Float, lo: Array<ImageBitmap>, hi: Map<Int, ImageBitmap>) {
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
        val bmp = hi[idx] ?: lo[idx]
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
