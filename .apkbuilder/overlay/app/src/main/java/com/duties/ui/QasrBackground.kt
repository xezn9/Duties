package com.duties.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.lang.ref.SoftReference
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * QasrBackground.kt — the background of the Create tab in the iOS 27 style: the scene of qasr.html (night arch, statue,
 * the light that follows the finger, layers that drift), drawn NATIVELY with Compose.
 *
 * Why not a WebView: inside the pages (which are recorded, blurred and faded by the tab animation) a WebView is drawn in
 * patches and at ~14 fps, and the page stretches its 3 pictures to 2240 CSS px (about 5600 px on this phone), which are
 * huge layers that the mask repaints on every move. Here the same pictures are drawn straight to the screen
 * (assets/qasr_*.webp) and nothing runs while the finger is still.
 *
 * Every number below is the one of qasr.html (layout(), the layers' data-k / data-hw / size, the CSS filters of the
 * dark copy, the radial mask of the lit copy, the smoothing times 0.13 s / 0.18 s, the 0.7 s fade-in).
 * Units: "design units" of the page (the frame is 1440 x 960), dp for the screen.
 */

// ---------------------------------------------------------------------------------------------
// layout of the page (same formulas as layout() in qasr.html)
// ---------------------------------------------------------------------------------------------
private class SceneLayout(val u: Float, val fx: Float, val fy: Float, val halfVis: Float, val radius: Float)

private fun layoutOf(vw: Float, vh: Float): SceneLayout {
    val extra = min(250f, max(0f, (vw / vh - 1.6f) * 400f))
    val u = max(vw / (1440f + extra), vh / 960f)
    val fx = (vw - 1440f * u) / 2f
    val fy = min(0f, max(max(vh - 960f * u, vh - 900f * u), -90f * u))
    return SceneLayout(
        u = u, fx = fx, fy = fy,
        halfVis = vw / (2f * u),
        radius = min(320f * u, 0.45f * min(vw, 1.2f * vh))
    )
}

/** One picture of the scene: box in the stack (design units), parallax factor k, limit hw, CSS filter of the dark copy. */
private class LayerSpec(
    val left: Float, val top: Float, val w: Float, val h: Float,
    val k: Float, val hw: Float,
    val brightness: Float, val saturate: Float
)

private val SKY = LayerSpec(0f, 0f, 2240f, 960f, -0.28f, 1120f, 0.15f, 0.55f)
private val ARCADE = LayerSpec(271.15f, 0f, 1697.7f, 960f, 0.175f, 848.85f, 0.42f, 0.6f)
private val STATUE = LayerSpec(690.5f, 226.4f, 859.3f, 570.6f, 0.079f, Float.POSITIVE_INFINITY, 0.2f, 0.5f)

/** CSS filter: brightness(b) saturate(s) as one color matrix (brightness is a uniform scale, so the order does not matter). */
private fun cssFilter(b: Float, s: Float): ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            b * (0.213f + 0.787f * s), b * (0.715f - 0.715f * s), b * (0.072f - 0.072f * s), 0f, 0f,
            b * (0.213f - 0.213f * s), b * (0.715f + 0.285f * s), b * (0.072f - 0.072f * s), 0f, 0f,
            b * (0.213f - 0.213f * s), b * (0.715f - 0.715f * s), b * (0.072f + 0.928f * s), 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

/** The mask of #lit: black with these alphas from the finger outwards (stops are fractions of the radius). */
private val LIT_MASK = arrayOf(
    0.00f to Color.Black,
    0.22f to Color.Black,
    0.30f to Color.Black.copy(alpha = 0.94f),
    0.40f to Color.Black.copy(alpha = 0.75f),
    0.48f to Color.Black.copy(alpha = 0.65f),
    0.58f to Color.Black.copy(alpha = 0.50f),
    0.68f to Color.Black.copy(alpha = 0.30f),
    0.75f to Color.Black.copy(alpha = 0.20f),
    0.85f to Color.Black.copy(alpha = 0.10f),
    1.00f to Color.Transparent
)

// ---------------------------------------------------------------------------------------------
// pictures (decoded once, kept while the memory allows)
// ---------------------------------------------------------------------------------------------
private class QasrImages(val sky: ImageBitmap, val arcade: ImageBitmap, val statue: ImageBitmap) {
    companion object {
        private var cache: SoftReference<QasrImages>? = null

        fun load(ctx: Context): QasrImages {
            cache?.get()?.let { return it }
            fun decode(name: String): ImageBitmap =
                ctx.assets.open(name).use { BitmapFactory.decodeStream(it)!!.asImageBitmap() }
            return QasrImages(decode("qasr_sky.webp"), decode("qasr_arcade.webp"), decode("qasr_statue.webp"))
                .also { cache = SoftReference(it) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// state: where the finger is, and the smoothed light / parallax that follow it
// ---------------------------------------------------------------------------------------------
@Stable
class QasrState {
    internal var viewW by mutableFloatStateOf(0f)     // dp
    internal var viewH by mutableFloatStateOf(0f)

    // all in design units
    internal var targetX by mutableFloatStateOf(720f)
    internal var targetY by mutableFloatStateOf(470f)
    internal var posX by mutableFloatStateOf(720f)
    internal var posY by mutableFloatStateOf(470f)
    internal var par by mutableFloatStateOf(0f)

    /** 0..1: how much of the scene is shown. The Create page sets it: only the empty (free) page shows the scene. */
    internal var visibility by mutableFloatStateOf(0f)

    /** true while the smoothed light / parallax have not reached the finger yet */
    internal fun unsettled(): Boolean =
        abs(targetX - posX) > 0.02f || abs(targetY - posY) > 0.02f || abs(posX - 720f - par) > 0.02f

    /** [xDp], [yDp]: the finger in this view. Like onMove of the page: target = (client - frame offset) / u. */
    internal fun touch(xDp: Float, yDp: Float) {
        if (viewW <= 0f || viewH <= 0f) return
        val l = layoutOf(viewW, viewH)
        targetX = (xDp - l.fx) / l.u
        targetY = (yDp - l.fy) / l.u
    }
}

/** Put it on the parent of [QasrBackground]: the finger moves the light, nothing is consumed. */
fun Modifier.qasrTouch(state: QasrState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val p = ev.changes.firstOrNull { it.pressed } ?: continue
            state.touch(p.position.x / density, p.position.y / density)
        }
    }
}

// ---------------------------------------------------------------------------------------------
@Composable
fun QasrBackground(state: QasrState, modifier: Modifier = Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    var images by remember { mutableStateOf<QasrImages?>(null) }
    val loaded = remember { Animatable(0f) }

    // the pictures are decoded (off the main thread) only when the scene is going to be shown for the first time
    LaunchedEffect(Unit) {
        snapshotFlow { state.visibility }.first { it > 0.001f }
        images = withContext(Dispatchers.IO) { QasrImages.load(ctx.applicationContext) }
        loaded.animateTo(1f, tween(400, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)))
    }

    // The smoothing of the page (tick()): ONE loop that sleeps while nothing moves and runs while the light still has
    // to reach the finger. (Before, it was restarted on every move of the finger, so it never got to update while the
    // finger was moving and the light only jumped after the finger stopped.)
    LaunchedEffect(state) {
        while (true) {
            snapshotFlow { state.unsettled() }.first { it }
            var last = withFrameNanos { it }
            while (state.unsettled()) {
                val now = withFrameNanos { it }
                val dt = min(0.05f, (now - last) / 1e9f)
                last = now
                val k = 1f - exp(-dt / 0.13f)
                val kp = 1f - exp(-dt / 0.18f)
                state.posX += (state.targetX - state.posX) * k
                state.posY += (state.targetY - state.posY) * k
                state.par += (state.posX - 720f - state.par) * kp
            }
        }
    }

    val darkSky = remember { cssFilter(SKY.brightness, SKY.saturate) }
    val darkArcade = remember { cssFilter(ARCADE.brightness, ARCADE.saturate) }
    val darkStatue = remember { cssFilter(STATUE.brightness, STATUE.saturate) }

    Box(
        modifier
            // the whole scene (also its base color) fades with the visibility the Create page gives
            .graphicsLayer { alpha = state.visibility * loaded.value }
            .background(Color(0xFF0D0B14))
            .onSizeChanged {
                state.viewW = it.width / density
                state.viewH = it.height / density
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val img = images ?: return@Canvas
            val l = layoutOf(size.width / density, size.height / density)
            val par = state.par

            // 1) the dark copy of the three pictures
            drawPicture(img.sky, SKY, l, par, density, darkSky)
            drawPicture(img.arcade, ARCADE, l, par, density, darkArcade)
            drawPicture(img.statue, STATUE, l, par, density, darkStatue)

            // 2) the lit copy, only inside the round mask that follows the finger
            val cx = (l.fx + state.posX * l.u) * density
            val cy = (l.fy + state.posY * l.u) * density
            drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
            drawPicture(img.sky, SKY, l, par, density, null)
            drawPicture(img.arcade, ARCADE, l, par, density, null)
            drawPicture(img.statue, STATUE, l, par, density, null)
            drawRect(
                brush = Brush.radialGradient(
                    *LIT_MASK,
                    center = Offset(cx, cy),
                    radius = l.radius * density
                ),
                blendMode = BlendMode.DstIn
            )
            drawContext.canvas.restore()
        }
    }
}

/** One picture at its place in the frame, moved by its parallax (same as .L with --tx). */
private fun DrawScope.drawPicture(
    image: ImageBitmap, s: LayerSpec, l: SceneLayout, par: Float, density: Float, filter: ColorFilter?
) {
    val lim = max(0f, s.hw - l.halfVis)
    val tx = (s.k * par).coerceIn(-lim, lim) * l.u
    // the stack starts 400 design units left of the frame
    val left = (l.fx - 400f * l.u + s.left * l.u + tx) * density
    val top = (l.fy + s.top * l.u) * density
    val w = (s.w * l.u * density).roundToInt()
    val h = (s.h * l.u * density).roundToInt()
    // skip a picture that is completely outside the screen
    if (left > size.width || left + w < 0f || top > size.height || top + h < 0f) return
    translate(left, top) {
        drawImage(image, dstSize = IntSize(w, h), colorFilter = filter, filterQuality = FilterQuality.Medium)
    }
}
