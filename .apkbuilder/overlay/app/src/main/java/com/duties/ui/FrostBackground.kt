package com.duties.ui

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.ref.SoftReference
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * FrostBackground.kt — the scene of frostgate-kitchen.html ("dive" through a snowy monastery: sky, terraces and
 * stairs, the hall, the monks walking up, trees, houses, then the ice arch, the frozen lake and the hanging
 * flags) drawn NATIVELY, as the background of the "app color" page.
 *
 * In the HTML the scroll of the page (0..1) drives everything. Here the position of the color wheel drives it:
 * the first color = the start of the dive, the last color = the end (see AppColorScreen).
 *
 * Every number is the one of the HTML (LAYERS, KB, sp(), the masks, the arch / cave / flags formulas).
 * The pictures are the ones downloaded by FrostAssets (read from the phone, full resolution, only the strip
 * of every picture that a phone can show).
 *
 * The HTML has 13 pictures, 11 were given: "pav" and "walls" are skipped when they are missing.
 * HTML name -> file: sky=sky, side=monastery, stairs, hall, people=monks, larch, mid=houses, near=spruce, lake, arch, flags.
 */

// ---------------------------------------------------------------------------------------------
// the numbers of the HTML
// ---------------------------------------------------------------------------------------------
private const val KB = 0.42f

private fun herm(p0: Float, p1: Float, m0: Float, m1: Float, h: Float, t: Float): Float {
    val t2 = t * t
    val t3 = t2 * t
    return (2f * t3 - 3f * t2 + 1f) * p0 + (t3 - 2f * t2 + t) * h * m0 + (-2f * t3 + 3f * t2) * p1 + (t3 - t2) * h * m1
}

/** sp(u, A, B, C) of the HTML: a smooth curve through A (u = 0), B (u = KB) and C (u = 1). */
private fun spline(u: Float, a: Float, b: Float, c: Float): Float {
    val h0 = KB
    val h1 = 1f - KB
    val d0 = (b - a) / h0
    val d1 = (c - b) / h1
    val m = if (d0 * d1 > 0f) (h0 + h1) / (h0 / d0 + h1 / d1) else 0f
    return if (u <= h0) herm(a, b, 0f, m, h0, u / h0) else herm(b, c, m, 0f, h1, (u - h0) / h1)
}

private fun clamp01(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v

// ---------------------------------------------------------------------------------------------
// masks (the CSS mask-image: linear-gradient(to bottom, ...) of the HTML)
// ---------------------------------------------------------------------------------------------
private val CLEAR = 0x00000000
private val BLACK = 0xFF000000.toInt()

private class Mask(val pos: FloatArray, val col: IntArray)

/** P2 / P3 of the HTML: the walking monks are only seen through a thin band / the lower part of their picture. */
private val MASK_P2 = Mask(
    floatArrayOf(0f, 0.668f, 0.668f, 0.680f, 0.680f, 1f),
    intArrayOf(CLEAR, CLEAR, BLACK, BLACK, CLEAR, CLEAR)
)
private val MASK_P3 = Mask(
    floatArrayOf(0f, 0.675f, 0.680f, 1f),
    intArrayOf(CLEAR, CLEAR, BLACK, BLACK)
)
private val MASK_FLAGS = Mask(floatArrayOf(0f, 0.01f, 0.13f), intArrayOf(CLEAR, CLEAR, BLACK))
private val MASK_CAVE = Mask(floatArrayOf(0f, 1f), intArrayOf(CLEAR, BLACK))

/** The mask of a moving layer: [top] (% from which it shows, -1 = none) and [f] (% that fades at the bottom). */
private fun movingMask(top: Float, f: Float): Mask {
    val pos = ArrayList<Float>(4)
    val col = ArrayList<Int>(4)
    if (top >= 0f) {
        pos.add(top / 100f); col.add(CLEAR)
        pos.add((top + 1.2f) / 100f); col.add(BLACK)
    } else {
        pos.add(0f); col.add(BLACK)
    }
    if (f > 0f) {
        pos.add((100f - f) / 100f); col.add(BLACK)
        pos.add(1f); col.add(CLEAR)
    }
    return Mask(pos.toFloatArray(), col.toIntArray())
}

// ---------------------------------------------------------------------------------------------
// the layers (LAYERS of the HTML, back to front)
// ---------------------------------------------------------------------------------------------
/**
 * [img] file name, [y0] [y1] [y2] = the vertical movement (fraction of the frame height) at the start / at KB / at the end,
 * [half] -1 = left half only, +1 = right half only (they drift apart by [dx] of the width), [fade] = % that fades at the
 * bottom while it moves up, [top] = % from which the picture shows (-1 = from the top), [speed] = how fast the fade comes.
 */
private class FrostLayer(
    val img: String,
    val y0: Float, val y1: Float, val y2: Float,
    val half: Int = 0,
    val dx: Float = 0f,
    val fade: Float = 0f,
    val top: Float = -1f,
    val speed: Float = 6f,
    val staticMask: Mask? = null
)

private val LAYERS: List<FrostLayer> = listOf(
    FrostLayer("sky", 0f, 0f, -.12f),
    FrostLayer("monastery", 0f, -.15f, -.6f, fade = 10f),                       // "side"
    FrostLayer("stairs", 0f, -.1f, -.6f),
    FrostLayer("hall", 0f, -.1f, -.6f),
    FrostLayer("stairs", 0f, -.15f, -.63f, top = 66f, fade = 5f, speed = 40f),
    FrostLayer("monks", 0f, -.15f, -.63f, staticMask = MASK_P2),                 // "people"
    FrostLayer("stairs", 0f, -.2f, -.66f, top = 72f, fade = 7f, speed = 30f),
    FrostLayer("monks", 0f, -.2f, -.66f, staticMask = MASK_P3),
    FrostLayer("larch", 0f, -.2f, -.8f, half = -1, dx = .07f, fade = 30f),
    FrostLayer("larch", 0f, -.2f, -.8f, half = 1, dx = .07f, fade = 30f),
    FrostLayer("pav", 0f, -.2f, -.85f, fade = 14f),                              // not given: skipped
    FrostLayer("houses", 0f, -.27f, -.95f, half = -1, dx = .05f, fade = 18f),    // "mid"
    FrostLayer("houses", 0f, -.27f, -.95f, half = 1, dx = .05f, fade = 18f),
    FrostLayer("spruce", 0f, -.36f, -1.2f, half = -1, dx = .06f, fade = 34f),    // "near"
    FrostLayer("spruce", 0f, -.36f, -1.2f, half = 1, dx = .06f, fade = 34f)
)

/** All the files the scene may use. "pav" and "walls" are optional (skipped when they are not in the zip). */
private val SCENE_FILES = listOf(
    "sky", "monastery", "stairs", "hall", "monks", "larch", "pav", "houses", "spruce", "walls", "lake", "arch", "flags"
)

// ---------------------------------------------------------------------------------------------
// loading: only the middle strip of every picture, at full resolution (3 pictures at the same time)
// ---------------------------------------------------------------------------------------------
private fun loadLayers(ctx: Context, w: Int, h: Int): Map<String, FrostAssets.Region> {
    // the frame of the HTML: 16:9, at least as wide as the screen and as tall as the screen
    val fW = max(w.toFloat(), 1.7778f * h)
    val fH = fW * 9f / 16f
    val vis = (w / fW).coerceAtMost(1f)            // the part of the frame width that the screen shows
    val pad = 0.012f
    val a = (0.5f - vis / 2f - pad).coerceAtLeast(0f)
    val b = (0.5f + vis / 2f + pad).coerceAtMost(1f)
    // the lake is drawn at scale 0.8 at the beginning: it needs a wider strip
    val lakeHalf = (vis / 2f / 0.8f + pad * 2f).coerceAtMost(0.5f)
    val pool = Executors.newFixedThreadPool(3)
    try {
        val jobs = SCENE_FILES.map { name ->
            pool.submit(Callable<FrostAssets.Region?> {
                try {
                    if (name == "lake") FrostAssets.region(ctx, name, 0.5f - lakeHalf, 0.5f + lakeHalf, fH.toInt())
                    else FrostAssets.region(ctx, name, a, b, fH.toInt())
                } catch (_: Throwable) {
                    null                             // (out of memory, bad file...) the layer is just skipped
                }
            })
        }
        val out = HashMap<String, FrostAssets.Region>()
        SCENE_FILES.forEachIndexed { i, name -> jobs[i].get()?.let { out[name] = it } }
        return out
    } finally {
        pool.shutdown()
    }
}

/**
 * The decoded pictures of the scene, prepared in the background when the app starts (and right after the
 * download), so the color page shows the scene at once. They are kept with a SoftReference: if the phone
 * needs the memory they are dropped and decoded again the next time the page opens.
 */
object FrostScene {
    private val loadLock = Any()
    @Volatile private var ref: SoftReference<Map<String, FrostAssets.Region>>? = null
    @Volatile private var cw = 0
    @Volatile private var ch = 0
    private val warming = AtomicBoolean(false)

    private fun fits(w: Int, h: Int) = cw > 0 && abs(w - cw) <= cw * 0.1f && abs(h - ch) <= ch * 0.1f

    /** The prepared pictures for this screen, or null (never waits). */
    fun cached(ctx: Context): Map<String, FrostAssets.Region>? {
        val dm = ctx.resources.displayMetrics
        val m = ref?.get() ?: return null
        return if (fits(dm.widthPixels, dm.heightPixels)) m else null
    }

    /** The pictures for a [w] x [h] screen: from the cache, or decoded now (waits if the warm-up is still running). */
    fun obtain(ctx: Context, w: Int, h: Int): Map<String, FrostAssets.Region> = synchronized(loadLock) {
        val m = ref?.get()
        if (m != null && fits(w, h)) return m
        val out = loadLayers(ctx.applicationContext, w, h)
        cw = w
        ch = h
        ref = SoftReference(out)
        out
    }

    /** Prepares the pictures in the background (does nothing when they are not downloaded yet or already prepared). */
    fun warmUp(ctx: Context) {
        val app = ctx.applicationContext
        if (!FrostAssets.isReady(app) || cached(app) != null) return
        if (!warming.compareAndSet(false, true)) return
        Thread({
            try {
                Thread.sleep(1200)                   // let the app finish starting first
                val dm = app.resources.displayMetrics
                obtain(app, dm.widthPixels, dm.heightPixels)
            } catch (_: Throwable) {
            } finally {
                warming.set(false)
            }
        }, "frost-warmup").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }.start()
    }
}

// ---------------------------------------------------------------------------------------------
// drawing
// ---------------------------------------------------------------------------------------------
private val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
private val layerMatrix = Matrix()

/**
 * Draws one picture. The picture's box on the screen is ([bl], [bt], [bw], [bh]) (already moved / scaled);
 * [r] holds only the strip x0..x1 of it. [clip0]..[clip1] = the part of the box that is drawn (a half).
 * The mask fades the alpha along y = [maskTop] (alpha of the first stop) .. [maskBottom] (alpha of the last stop).
 */
private fun drawLayer(
    canvas: android.graphics.Canvas, r: FrostAssets.Region?, screenW: Float, screenH: Float,
    bl: Float, bt: Float, bw: Float, bh: Float,
    clip0: Float = 0f, clip1: Float = 1f,
    mask: Mask? = null, maskTop: Float = bt, maskBottom: Float = bt + bh,
    alpha: Float = 1f
) {
    if (r == null || alpha <= 0f || bw <= 0f || bh <= 0f) return
    val bmp = r.bitmap
    val destL = bl + r.x0 * bw
    val destR = bl + r.x1 * bw
    val left = max(max(destL, bl + clip0 * bw), 0f)
    val right = min(min(destR, bl + clip1 * bw), screenW)
    val top = max(bt, 0f)
    val bottom = min(bt + bh, screenH)
    if (right <= left || bottom <= top) return

    layerMatrix.reset()
    layerMatrix.setScale((destR - destL) / bmp.width, bh / bmp.height)
    layerMatrix.postTranslate(destL, bt)
    val bs = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    bs.setLocalMatrix(layerMatrix)
    layerPaint.shader = if (mask == null || maskBottom <= maskTop) {
        bs
    } else {
        val g = LinearGradient(0f, maskTop, 0f, maskBottom, mask.col, mask.pos, Shader.TileMode.CLAMP)
        ComposeShader(bs, g, PorterDuff.Mode.DST_IN)
    }
    layerPaint.alpha = (clamp01(alpha) * 255f).roundToInt()
    canvas.drawRect(left, top, right, bottom, layerPaint)
}

/** [u] = the dive 0..1 (the "u" of the HTML). */
private fun drawScene(
    canvas: android.graphics.Canvas, ls: Map<String, FrostAssets.Region>,
    w: Float, h: Float, u: Float, dark: Boolean
) {
    canvas.drawColor(0xFFC3C3CD.toInt())                          // --lilac-2

    // the frame: 16:9, covers the screen; when it is taller than the screen it slides up with the dive
    val fW = max(w, 1.7778f * h)
    val fH = fW * 9f / 16f
    val fLeft = (w - fW) / 2f
    val spare = h - fH
    val fTop = if (spare < 0f) spare * 0.6f * spline(u, 0f, 1f, 1f) else 0f

    // 1) the moving layers
    for (l in LAYERS) {
        val yv = spline(u, l.y0, l.y1, l.y2)
        val bt = fTop + yv * fH
        val dxPx = if (l.half != 0) l.half * l.dx * fW else 0f
        val mask: Mask? = if (l.staticMask != null) {
            l.staticMask
        } else {
            val f = if (l.fade > 0f) max(0f, l.fade * min(1f, -yv * l.speed)) else 0f
            if (l.top < 0f && f <= 0f) null else movingMask(l.top, f)
        }
        val c0 = if (l.half > 0) 0.5f else 0f
        val c1 = if (l.half < 0) 0.5f else 1f
        drawLayer(canvas, ls[l.img], w, h, fLeft + dxPx, bt, fW, fH, c0, c1, mask)
    }

    // 2) the arch (grows from its bottom and goes down) and the cave behind it (frozen lake, seen only below "seal")
    val ay = spline(u, 1f, .16f, -.07f)
    val asc = spline(u, 1f, 1f, 1.75f)
    val seal = (1f + (.6f - 1f) * asc + ay) * 100f
    val fe = 11f * asc
    if (seal - fe < 100f) {
        val ty = spline(u, .22f, .2f, 0f)
        val sc = spline(u, .8f, .8f, 1f)
        val cx = fLeft + fW / 2f
        val cy = fTop + fH / 2f
        drawLayer(
            canvas, ls["lake"], w, h,
            cx + sc * (fLeft - cx), cy + sc * (fTop - cy) + ty * fH, sc * fW, sc * fH,
            0f, 1f, MASK_CAVE, fTop + (seal - fe) / 100f * fH, fTop + seal / 100f * fH
        )
        drawLayer(                                                  // "walls" (only if it was given)
            canvas, ls["walls"], w, h,
            fLeft, fTop, fW, fH,
            0f, 1f, MASK_CAVE, fTop + (seal - fe) / 100f * fH, fTop + seal / 100f * fH
        )
    }
    val pvx = fLeft + fW / 2f
    val pvy = fTop + fH
    val archMask: Mask? = if (u > KB) {
        val fb = 26f * clamp01(clamp01((u - KB) / (1f - KB)) / .35f)
        Mask(floatArrayOf(0f, (100f - fb) / 100f, 1f), intArrayOf(BLACK, BLACK, CLEAR))
    } else null
    drawLayer(
        canvas, ls["arch"], w, h,
        pvx + asc * (fLeft - pvx), pvy + asc * (fTop - pvy) + ay * fH, asc * fW, asc * fH,
        0f, 1f, archMask
    )

    // 3) the flags (come down from the top and appear in the second half)
    val fty = spline(u, .14f, .14f, 0f)
    drawLayer(canvas, ls["flags"], w, h, fLeft, fTop + fty * fH, fW, fH, 0f, 1f, MASK_FLAGS, alpha = clamp01((u - .55f) / .35f))

    // dark theme: the scene is light, so it is darkened (the white texts of the page stay readable)
    if (dark) canvas.drawColor(0x940A0B14.toInt())
}

// ---------------------------------------------------------------------------------------------
// the composable
// ---------------------------------------------------------------------------------------------
/**
 * The scene as a full-size background. [progress] = 0..1, how far the dive is (read while drawing, so it
 * follows the color wheel every frame with no recomposition).
 *
 * When the pictures are already prepared (FrostScene.warmUp) the scene is there from the first frame. Otherwise the
 * colors of the sky are shown at once (never a black page) and the scene fades in as soon as it is decoded.
 * Calls [onShown] when the scene is on the screen.
 */
@Composable
fun FrostBackground(progress: () -> Float, dark: Boolean, onShown: () -> Unit = {}) {
    val ctx = LocalContext.current
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var layers by remember { mutableStateOf<Map<String, FrostAssets.Region>?>(FrostScene.cached(ctx)) }
    val ready = FrostAssets.status == FrostAssets.Status.Ready

    // the first download failed (no internet at that time)? this tries again every time the page opens
    LaunchedEffect(Unit) { FrostAssets.start(ctx) }

    LaunchedEffect(ready, boxSize) {
        if (!ready || boxSize.width <= 0 || boxSize.height <= 0) return@LaunchedEffect
        if (layers != null) return@LaunchedEffect
        val w = boxSize.width
        val h = boxSize.height
        layers = withContext(Dispatchers.IO) { FrostScene.obtain(ctx, w, h) }
    }

    val appear = remember { Animatable(if (layers != null) 1f else 0f) }
    LaunchedEffect(layers) {
        if (layers != null) {
            if (appear.value < 1f) appear.animateTo(1f, tween(350))
            onShown()
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { boxSize = it }) {
        if (ready) {
            // the colors of the sky, at once (instead of a black page) until the scene is drawn over it
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFFB4BDEC), Color(0xFFD9D8F5), Color(0xFFCDD0F3))))
                    .then(if (dark) Modifier.background(Color(0x940A0B14)) else Modifier)
            )
        }
        val ls = layers
        if (ls != null && ls.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = appear.value }) {
                val p = progress().coerceIn(0f, 1f)
                val u = clamp01((p - .03f) / .94f)
                val cw = this.size.width
                val ch = this.size.height
                drawIntoCanvas { c -> drawScene(c.nativeCanvas, ls, cw, ch, u, dark) }
            }
        }
    }
}
