package com.duties.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.layer.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import com.duties.R
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * "About the app" page, in the style of the Vante site:
 *
 *  - a pinned stage (the screen stays still while you scroll): the logo on top, a big thin headline whose two lines
 *    run across the page in opposite directions, a small caption in the middle, and a ribbon of the app's feature
 *    cards that sweeps through space and then lands in a grid.
 *  - after the stage, the page goes on normally: the description, the version and every feature with its text.
 *
 * Removed on purpose (as asked): the "LET'S TALK" and "MENU" buttons, the paragraph at the bottom left,
 * "VIEW SHOWREEL" and the line after it. Only the close button stays (the page needs a way out).
 */

private const val CARD_W = 3.1f
private const val CARD_H = 1.949f
private const val STEP = CARD_W + 0.03f
private const val RIB_A = 0.14f
private const val RIB_B = 0.63f
private const val TRACK_SCREENS = 6f
private const val NX = 28          // mesh columns of a card (it bends along the ribbon, like the site's 28x3 plane)
private const val NY = 3
private const val GZ = 8f          // depth of the grid
private const val HALF_W = 0.561f  // half of the view width per unit of depth (same camera as the site)
private const val VERT_COUNT = (NX + 1) * (NY + 1)

private fun vnClamp(x: Float, a: Float = 0f, b: Float = 1f) = min(b, max(a, x))
private fun vnMix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun vnEase(t: Float) = t * t * (3f - 2f * t)
private fun vnOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
private fun vnSpan(p: Float, a: Float, b: Float) = vnClamp((p - a) / (b - a))

// Aurora palette (the page is always dark: the aurora needs a deep ground)
private val AU_BASE = Color(0xFF05000F)
private val AU_VIOLET = Color(0xFF5D34D0)
private val AU_PURPLE = Color(0xFFA855F7)
private val AU_MAGENTA = Color(0xFFFF006E)
private val AU_CYAN = Color(0xFF00F0FF)
private val AU_BLUE = Color(0xFF3B82F6)
private const val TWO_PI = 6.2831855f

@Composable
fun AboutScreen(
    dark: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val version = remember { appVersionName(context) }
    val ink = Color(0xFFF6F3FF)
    val mid = Color(0xFFB9ADDC)
    val line = ink.copy(alpha = 0.14f)

    // every feature of the page: title + description (strings are in strings.xml)
    val features = listOf(
        stringResource(R.string.about_feat_channels_title) to stringResource(R.string.about_feat_channels_desc),
        stringResource(R.string.about_feat_invites_title) to stringResource(R.string.about_feat_invites_desc),
        stringResource(R.string.about_feat_chat_title) to stringResource(R.string.about_feat_chat_desc),
        stringResource(R.string.about_feat_msg_title) to stringResource(R.string.about_feat_msg_desc),
        stringResource(R.string.about_feat_shared_title) to stringResource(R.string.about_feat_shared_desc),
        stringResource(R.string.about_feat_manage_title) to stringResource(R.string.about_feat_manage_desc),
        stringResource(R.string.about_feat_home_title) to stringResource(R.string.about_feat_home_desc),
        stringResource(R.string.about_feat_notif_title) to stringResource(R.string.about_feat_notif_desc),
        stringResource(R.string.about_feat_look_title) to stringResource(R.string.about_feat_look_desc),
        stringResource(R.string.about_feat_profile_title) to stringResource(R.string.about_feat_profile_desc),
    )

    // the headline: "حول التطبيق" split in two lines (first word / the rest)
    val aboutTitle = stringResource(R.string.about_title)
    val head1 = aboutTitle.substringBefore(' ')
    val head2 = aboutTitle.substringAfter(' ', aboutTitle)
    val tagline = stringResource(R.string.about_tagline)
    val descTitle = stringResource(R.string.about_desc_title)
    val desc = stringResource(R.string.about_desc)
    val subtitle = stringResource(R.string.about_subtitle)
    val featuresTitle = stringResource(R.string.about_features_title)
    val featuresSub = stringResource(R.string.about_features_sub)
    val appName = stringResource(R.string.app_name)

    val scroll = rememberScrollState()
    val path = remember { RibbonPath() }

    // the page's clock (0..2π every 30 s): everything that breathes uses whole multiples of it, so it loops without a seam
    val clock = rememberInfiniteTransition(label = "about-clock").animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(tween(30000, easing = LinearEasing)),
        label = "clock"
    )

    BoxWithConstraints(Modifier.fillMaxSize().background(AU_BASE)) {
        val dens = LocalDensity.current
        val wPx = with(dens) { maxWidth.toPx() }
        val hPx = with(dens) { maxHeight.toPx() }
        val trackPx = hPx * TRACK_SCREENS
        val trackDp = with(dens) { trackPx.toDp() }
        val pinPx = trackPx - hPx

        // the smoothed progress of the stage (0..1): it follows the scroll with a soft lag
        val p = remember { mutableFloatStateOf(0f) }
        LaunchedEffect(pinPx) {
            snapshotFlow { scroll.value }.collectLatest { sv ->
                val target = vnClamp(sv / pinPx)
                var last = 0L
                while (abs(target - p.floatValue) > 0.00005f) {
                    withFrameNanos { now ->
                        val dt = if (last == 0L) 16_666_667L else now - last
                        last = now
                        val k = 1f - 0.91f.pow(dt / 16_666_667f)
                        p.floatValue = p.floatValue + (target - p.floatValue) * k
                    }
                }
                p.floatValue = target
            }
        }

        // the aurora: slow colour fields that drift with time and flow with the scroll
        AuroraBackground(clock, p) { 1f - 0.45f * vnSpan(scroll.value.toFloat(), pinPx, pinPx + hPx) }

        // the scrolling world: an empty track (where the stage stays pinned), then the normal content
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Spacer(Modifier.height(trackDp))
            AboutContent(
                ink = ink, mid = mid,
                scroll = scroll, wPx = wPx, hPx = hPx,
                appName = appName, version = version,
                subtitle = subtitle, descTitle = descTitle, desc = desc,
                featuresTitle = featuresTitle, featuresSub = featuresSub,
                features = features
            )
        }

        // the pinned stage; when the track ends it moves up and away with the scroll
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = -max(0f, scroll.value - pinPx)
                    clip = true
                }
        ) {
            AboutStage(
                p = p, clock = clock, wPx = wPx, hPx = hPx, path = path, features = features,
                head1 = head1, head2 = head2, tagline = tagline, ink = ink, mid = mid
            )
        }

        // the header stays on top: the logo and the close button
        Box(Modifier.fillMaxWidth().align(Alignment.TopStart)) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = vnSpan(scroll.value.toFloat(), pinPx, pinPx + 0.15f * hPx) }
                    .background(Brush.verticalGradient(listOf(AU_BASE.copy(alpha = 0.95f), AU_BASE.copy(alpha = 0f))))
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.about_app_icon),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        appName.uppercase(),
                        style = TextStyle(
                            color = ink,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.7.sp
                        )
                    )
                    Spacer(Modifier.weight(1f))
                    // a glass button (the page needs a way out)
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                            .pointerInput(onClose) { detectTapGestures { onClose() } },
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(R.drawable.ic_close, ink, 16.dp) }
                }
            }
        }
    }
}

/** The moving colour fields behind everything (violet, magenta, cyan, blue), drifting on the clock and with the scroll. */
@Composable
private fun AuroraBackground(clock: State<Float>, p: State<Float>, fade: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val t = clock.value
        val pp = p.value
        val w = size.width
        val h = size.height
        val k = fade()
        fun blob(color: Color, cx: Float, cy: Float, r: Float, a: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(color.copy(alpha = a * k), color.copy(alpha = 0f)),
                    center = Offset(cx, cy),
                    radius = r
                ),
                radius = r,
                center = Offset(cx, cy)
            )
        }
        blob(AU_VIOLET, w * (0.25f + 0.20f * sin(t)), h * (0.20f + 0.10f * cos(t * 2f)) + pp * h * 0.25f, w * 1.15f, 0.90f)
        blob(AU_MAGENTA, w * (0.88f + 0.14f * cos(t * 2f)), h * (0.45f + 0.12f * sin(t)) - pp * h * 0.10f, w * 0.95f, 0.55f)
        blob(AU_CYAN, w * (0.12f + 0.18f * sin(t * 2f + 1f)), h * (0.86f - 0.12f * cos(t)) - pp * h * 0.20f, w * 0.90f, 0.42f)
        blob(AU_BLUE, w * (0.70f + 0.20f * cos(t + 2f)), h * (0.10f + 0.08f * sin(t * 3f)) + pp * h * 0.50f, w * 0.80f, 0.50f)
    }
}

// =====================================================================================================
//  THE STAGE
// =====================================================================================================

@Composable
private fun AboutStage(
    p: State<Float>,
    clock: State<Float>,
    wPx: Float,
    hPx: Float,
    path: RibbonPath,
    features: List<Pair<String, String>>,
    head1: String,
    head2: String,
    tagline: String,
    ink: Color,
    mid: Color
) {
    val dens = LocalDensity.current
    val baseWdp = 190.dp
    val baseHdp = baseWdp * (CARD_H / CARD_W)
    val fs = 80.sp
    val fsPx = with(dens) { fs.toPx() }
    val n = features.size
    val cols = 2
    val rows = (n + cols - 1) / cols
    val headBrush = remember { Brush.horizontalGradient(listOf(AU_CYAN, AU_PURPLE, AU_MAGENTA)) }
    val cam = remember { Cam() }
    val scene = remember { Scene3D() }

    // the stage is always left-to-right (like the site); the Arabic words still read right-to-left by themselves
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize()) {
            // three dashed rings turning around the centre: they come in with the headline and leave when the grid lands
            Canvas(Modifier.fillMaxSize()) {
                val pp = p.value
                val a = vnSpan(pp, 0.02f, 0.18f) * (1f - vnSpan(pp, 0.66f, 0.86f))
                if (a > 0.01f) {
                    val f01 = clock.value / TWO_PI
                    val c = Offset(size.width / 2f, size.height * 0.5f)
                    val radii = floatArrayOf(0.62f, 0.98f, 1.36f)
                    val tints = arrayOf(AU_CYAN, AU_PURPLE, AU_MAGENTA)
                    for (k in 0..2) {
                        val dash = 10.dp.toPx()
                        val gap = (8 + k * 8).dp.toPx()
                        val dir = if (k % 2 == 0) 1f else -1f
                        drawCircle(
                            color = tints[k].copy(alpha = 0.55f * a),
                            radius = size.width * radii[k] * (0.92f + 0.08f * vnEase(vnSpan(pp, 0f, 0.3f))),
                            center = c,
                            style = Stroke(
                                width = 1.5f * density,
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(dash, gap),
                                    dir * f01 * (dash + gap) * 40f
                                )
                            )
                        )
                    }
                }
            }

            // the headline: two lines running across the page in opposite directions
            BasicText(
                head1,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, (hPx * 0.5f - 0.98f * fsPx).roundToInt()) }
                    .graphicsLayer {
                        val pp = p.value
                        val rise = 1f - vnOut(vnSpan(pp, 0f, 0.12f))
                        val run = vnMix(-50f, 76f, vnSpan(pp, 0f, 0.58f))
                        translationX = run * wPx / 100f - 0.075f * wPx
                        translationY = rise * 0.34f * hPx
                    },
                style = TextStyle(
                    color = ink,
                    fontSize = fs,
                    lineHeight = fs,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(Color.White.copy(alpha = 0.35f), blurRadius = 36f)
                ),
                softWrap = false,
                maxLines = 1
            )
            BasicText(
                head2,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, (hPx * 0.5f + 0.03f * fsPx).roundToInt()) }
                    .graphicsLayer {
                        val pp = p.value
                        val rise = 1f - vnOut(vnSpan(pp, 0f, 0.12f))
                        val run = vnMix(-50f, 76f, vnSpan(pp, 0f, 0.58f))
                        translationX = -run * wPx / 100f + 0.075f * wPx
                        translationY = rise * 0.34f * hPx
                    },
                style = TextStyle(
                    brush = headBrush,
                    fontSize = fs,
                    lineHeight = fs,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(AU_MAGENTA.copy(alpha = 0.55f), blurRadius = 48f)
                ),
                softWrap = false,
                maxLines = 1
            )

            // the small caption in the middle (gone when the ribbon takes over)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BasicText(
                    tagline,
                    modifier = Modifier
                        .width(190.dp)
                        .graphicsLayer {
                            val pp = p.value
                            val rise = 1f - vnOut(vnSpan(pp, 0f, 0.12f))
                            alpha = 1f - vnSpan(pp, 0.52f, 0.57f)
                            translationY = rise * 0.34f * hPx
                        },
                    style = TextStyle(
                        color = ink,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                )
            }

            // the scroll hint: a capsule with a dot that keeps sliding down (leaves with the first scroll)
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 120.dp)
                    .graphicsLayer { alpha = 1f - vnSpan(p.value, 0f, 0.05f) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(24.dp, 40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, ink.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .graphicsLayer {
                                val s01 = sin(clock.value * 12f) * 0.5f + 0.5f
                                translationY = s01 * 12.dp.toPx()
                                alpha = 1f - 0.6f * s01
                            }
                            .size(4.dp, 8.dp)
                            .clip(CircleShape)
                            .background(ink)
                    )
                }
                Spacer(Modifier.height(10.dp))
                BasicText("اسحب لأعلى", style = TextStyle(color = mid, fontSize = 12.sp, fontWeight = FontWeight.Medium))
            }

            // the folio: a glowing progress line and a counter of the cards that have landed
            val landed by remember(n) {
                derivedStateOf { (vnSpan(p.value, RIB_A, RIB_B + 0.08f) * n).toInt().coerceIn(0, n) }
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = 18.dp)
            ) {
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = p.value
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .background(Brush.horizontalGradient(listOf(AU_CYAN, AU_PURPLE, AU_MAGENTA)))
                    )
                }
                Spacer(Modifier.height(10.dp))
                BasicText(
                    "%02d / %02d".format(landed, n),
                    style = TextStyle(color = ink, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                )
            }

            // the faces of the cards: each one is drawn once into a bitmap (invisible here) ...
            val faces = remember(n) { mutableStateListOf<Bitmap?>().apply { repeat(n) { add(null) } } }
            val padDp = 4.dp // transparent margin so the bent edges are smooth (anti-aliased)
            val padX = padDp.value / baseWdp.value
            val padY = padDp.value / baseHdp.value
            features.forEachIndexed { i, (title, _) ->
                val look = FEATURE_LOOKS[i % FEATURE_LOOKS.size]
                val layer = rememberGraphicsLayer()
                LaunchedEffect(title) {
                    var tries = 0
                    while (layer.size == IntSize.Zero && tries < 60) { withFrameNanos { }; tries++ }
                    withFrameNanos { }
                    withFrameNanos { }
                    try {
                        val src = layer.toImageBitmap().asAndroidBitmap()
                        faces[i] = if (src.config == Bitmap.Config.HARDWARE) {
                            src.copy(Bitmap.Config.ARGB_8888, false) ?: src
                        } else src
                    } catch (_: Throwable) {
                    }
                }
                Box(
                    Modifier
                        .size(baseWdp + padDp * 2, baseHdp + padDp * 2)
                        .drawWithContent { layer.record { this@drawWithContent.drawContent() } }
                ) {
                    Box(Modifier.padding(padDp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            RibbonCard(i + 1, title, look, baseWdp, baseHdp)
                        }
                    }
                }
            }

            // the 3D solids that float far behind the ribbon (they share the camera with the cards, so they parallax)
            Canvas(Modifier.fillMaxSize()) {
                cam.update(p.value, clock.value, size.width, size.height)
                scene.draw(this, cam, p.value, clock.value, false)
            }

            // ... then every card is bent along the ribbon as a mesh, sweeps through space and lands in the grid
            val paint = remember {
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            }
            val meshes = remember(n) { List(n) { CardMesh() } }
            val order = remember(n) { IntArray(n) }
            Canvas(Modifier.fillMaxSize()) {
                val pp = p.value
                val t = clock.value
                cam.update(pp, t, size.width, size.height)
                var cnt = 0
                for (i in 0 until n) {
                    val m = meshes[i]
                    m.visible = false
                    if (faces[i] == null) continue
                    meshCard(i, n, pp, wPx, hPx, cols, rows, padX, padY, path, t, cam, m)
                    if (m.visible) order[cnt++] = i
                }
                // far cards first, near cards on top
                for (a in 1 until cnt) {
                    val v = order[a]
                    var b = a - 1
                    while (b >= 0 && meshes[order[b]].depth < meshes[v].depth) {
                        order[b + 1] = order[b]
                        b--
                    }
                    order[b + 1] = v
                }
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    for (a in 0 until cnt) {
                        val i = order[a]
                        val bmp = faces[i] ?: continue
                        nc.drawBitmapMesh(bmp, NX, NY, meshes[i].out, 0, null, 0, paint)
                    }
                }
            }

            // a few small solids pass in front of the cards (closer to the camera than the ribbon)
            Canvas(Modifier.fillMaxSize()) {
                cam.update(p.value, clock.value, size.width, size.height)
                scene.draw(this, cam, p.value, clock.value, true)
            }
        }
    }
}

/**
 * One card of the ribbon (drawn at a fixed size; the mesh bends it): a glass card in the feature's own colours -
 * a glossy wash from the top corner, a bright rim, a frosted icon bubble, a huge ghost number and the title.
 */
@Composable
private fun RibbonCard(
    number: Int,
    title: String,
    look: FeatureLook,
    w: Dp,
    h: Dp
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .size(w, h)
            .clip(shape)
            .background(Brush.linearGradient(listOf(look.from, look.to)))
            .border(
                1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.30f))),
                shape
            )
    ) {
        // glossy wash: light from the top corner, a little shade at the bottom
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.34f),
                        0.45f to Color.White.copy(alpha = 0.03f),
                        1f to Color.Black.copy(alpha = 0.30f)
                    )
                )
        )
        // the huge ghost number, half out of the card
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BasicText(
                "%02d".format(number),
                modifier = Modifier.align(Alignment.BottomEnd).absoluteOffset(x = 6.dp, y = 22.dp),
                style = TextStyle(
                    color = Color.White.copy(alpha = 0.16f),
                    fontSize = 104.sp,
                    lineHeight = 104.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-4).sp
                ),
                softWrap = false,
                maxLines = 1
            )
        }
        // frosted bubble with the icon
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.22f))
                .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(look.icon, Color.White, 20.dp) }
        BasicText(
            title,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 13.dp),
            style = TextStyle(
                color = Color.White,
                fontSize = 17.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(Color.Black.copy(alpha = 0.35f), blurRadius = 8f)
            ),
            maxLines = 2
        )
    }
}

// =====================================================================================================
//  THE CONTENT AFTER THE STAGE
// =====================================================================================================

@Composable
private fun AboutContent(
    ink: Color,
    mid: Color,
    scroll: ScrollState,
    wPx: Float,
    hPx: Float,
    appName: String,
    version: String,
    subtitle: String,
    descTitle: String,
    desc: String,
    featuresTitle: String,
    featuresSub: String,
    features: List<Pair<String, String>>
) {
    val n = features.size
    val tops = remember(n) { FloatArray(n) }
    val heights = remember(n) { FloatArray(n) }
    val bigFs = with(LocalDensity.current) { (wPx * 0.19f).toSp() }
    val pad = 24.dp
    val rim = Color.White.copy(alpha = 0.16f)

    // how "lit" a row is: 1 when it crosses the reading line (a bit below the middle of the screen), 0 far from it
    fun focusOf(i: Int): Float {
        val c = tops[i] + heights[i] / 2f - scroll.value
        return vnEase(1f - vnClamp(abs(c - hPx * 0.55f) / (hPx * 0.30f)))
    }

    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(top = 96.dp, bottom = 40.dp)
    ) {
        Row(
            Modifier
                .padding(horizontal = pad)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(1.dp, rim, CircleShape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(AU_CYAN))
            Spacer(Modifier.width(8.dp))
            BasicText(subtitle, style = TextStyle(color = ink, fontSize = 12.sp, fontFamily = FontFamily.Monospace))
        }
        Spacer(Modifier.height(20.dp))
        BasicText(
            descTitle,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = ink, fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold)
        )
        Spacer(Modifier.height(20.dp))
        BasicText(
            desc,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = ink.copy(alpha = 0.84f), fontSize = 16.sp, lineHeight = 28.sp, textAlign = TextAlign.Start)
        )

        // two real numbers on glass tiles
        Spacer(Modifier.height(36.dp))
        Row(
            Modifier.padding(horizontal = pad),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AboutStat("$n", "ميزة", mid, AU_CYAN, AU_BLUE)
            if (version.isNotEmpty()) AboutStat(version, "الإصدار", mid, AU_PURPLE, AU_MAGENTA)
        }

        Spacer(Modifier.height(72.dp))
        BasicText(
            featuresTitle,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = ink, fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold)
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            featuresSub,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = mid, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        )
        Spacer(Modifier.height(24.dp))

        features.forEachIndexed { i, (title, body) ->
            AboutFeatureRow(
                index = i, title = title, body = body,
                ink = ink, mid = mid,
                focus = { focusOf(i) },
                onPlaced = { top, h ->
                    tops[i] = top + scroll.value
                    heights[i] = h
                }
            )
        }

        // the name of the app, as wide as the page, in aurora colours
        Spacer(Modifier.height(56.dp))
        BasicText(
            appName.uppercase(),
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(
                brush = Brush.horizontalGradient(listOf(AU_CYAN, AU_PURPLE, AU_MAGENTA)),
                fontSize = bigFs,
                lineHeight = bigFs,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-3).sp,
                shadow = Shadow(AU_MAGENTA.copy(alpha = 0.45f), blurRadius = 60f)
            ),
            softWrap = false,
            maxLines = 1
        )
        if (version.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                BasicText(
                    "v$version",
                    modifier = Modifier.padding(horizontal = pad),
                    style = TextStyle(color = mid, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                )
            }
        }
    }
}

/** One number on a glass tile: the value (left-to-right, in a two-colour gradient) and its label. */
@Composable
private fun RowScope.AboutStat(value: String, label: String, mid: Color, from: Color, to: Color) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .weight(1f)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BasicText(
                value,
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(from, to)),
                    fontSize = 54.sp,
                    lineHeight = 58.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        Spacer(Modifier.height(4.dp))
        BasicText(label, style = TextStyle(color = mid, fontSize = 13.sp))
    }
}

/**
 * One feature on a glass card. While the card crosses the reading line it grows a little, glows in the feature's own
 * colours, its rim lights up, its number fills with colour and its badge pops.
 */
@Composable
private fun AboutFeatureRow(
    index: Int,
    title: String,
    body: String,
    ink: Color,
    mid: Color,
    focus: () -> Float,
    onPlaced: (top: Float, height: Float) -> Unit
) {
    val look = FEATURE_LOOKS[index % FEATURE_LOOKS.size]
    val num = "%02d".format(index + 1)
    val shape = RoundedCornerShape(26.dp)
    val tint = Brush.linearGradient(listOf(look.from, look.to))
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 7.dp)
            .onGloballyPositioned { onPlaced(it.positionInRoot().y, it.size.height.toFloat()) }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val f = focus()
                    scaleX = 1f + 0.025f * f
                    scaleY = 1f + 0.025f * f
                    alpha = 0.72f + 0.28f * f
                }
                .clip(shape)
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
        ) {
            // the glow in the feature's colour, and a lit rim
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = focus() }
                    .background(Brush.radialGradient(listOf(look.from.copy(alpha = 0.38f), Color.Transparent)))
            )
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = focus() }
                    .border(1.dp, tint, shape)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(Modifier.width(78.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        val st = TextStyle(fontSize = 48.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold)
                        BasicText(
                            num,
                            modifier = Modifier.graphicsLayer { alpha = (1f - focus()) * 0.30f },
                            style = st.copy(color = ink)
                        )
                        BasicText(
                            num,
                            modifier = Modifier.graphicsLayer { alpha = focus() },
                            style = st.copy(brush = tint)
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    BasicText(
                        title,
                        style = TextStyle(color = ink, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        body,
                        style = TextStyle(
                            color = ink.copy(alpha = 0.72f),
                            fontSize = 15.sp,
                            lineHeight = 25.sp,
                            textAlign = TextAlign.Start
                        )
                    )
                }
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.graphicsLayer {
                        val sc = 0.88f + 0.17f * focus()
                        scaleX = sc
                        scaleY = sc
                    }
                ) { FeatureBadge(look, 44.dp, 20.dp, ink) }
            }
        }
    }
}

/** The look of one feature: its icon and the two colors of its gradient. */
private class FeatureLook(@DrawableRes val icon: Int, val from: Color, val to: Color)

private val FEATURE_LOOKS = listOf(
    FeatureLook(R.drawable.ic_globe, Color(0xFF0A84FF), Color(0xFF64D2FF)),         // channels: blue
    FeatureLook(R.drawable.ic_link, Color(0xFFBF5AF2), Color(0xFF5E5CE6)),          // invites: violet
    FeatureLook(R.drawable.ic_chat, Color(0xFF30D158), Color(0xFF00C7BE)),          // chat: green
    FeatureLook(R.drawable.ic_reply, Color(0xFFFF9F0A), Color(0xFFFF6A3D)),         // message tools: orange
    FeatureLook(R.drawable.ic_file, Color(0xFF32ADE6), Color(0xFF5E5CE6)),          // archive: sky
    FeatureLook(R.drawable.ic_lock, Color(0xFFFF453A), Color(0xFFFF2D78)),          // permissions: red
    FeatureLook(R.drawable.ic_tab_home, Color(0xFF5E5CE6), Color(0xFFBF5AF2)),      // chat list: indigo
    FeatureLook(R.drawable.ic_notifications, Color(0xFFFFB800), Color(0xFFFF375F)), // notifications: amber
    FeatureLook(R.drawable.ic_palette, Color(0xFFFF2D78), Color(0xFFBF5AF2)),       // look: pink
    FeatureLook(R.drawable.ic_tab_account, Color(0xFF00C7BE), Color(0xFF0A84FF))    // profile: teal
)

/** A round gradient badge with the feature's icon (white, with a thin edge). */
@Composable
private fun FeatureBadge(look: FeatureLook, size: Dp, iconSize: Dp, edge: Color) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(look.from, look.to)))
            .border(1.dp, edge.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center
    ) { GlyphIcon(look.icon, Color.White, iconSize) }
}

// =====================================================================================================
//  THE RIBBON: its path in space and the pose of every card (same maths as the site)
// =====================================================================================================

/** The bent mesh of one card: screen positions of its (NX+1)*(NY+1) vertices. */
private class CardMesh {
    val raw = FloatArray(VERT_COUNT * 2)
    val out = FloatArray(VERT_COUNT * 2)
    var visible = false
    var depth = 0f
}

/** The curve the ribbon follows (a long loop that passes close to the camera), sampled evenly by length. */
private class RibbonPath {
    private val n = 1200
    private val xs = FloatArray(n + 1)
    private val ys = FloatArray(n + 1)
    private val zs = FloatArray(n + 1)
    private val txs = FloatArray(n + 1)
    private val tys = FloatArray(n + 1)
    private val tzs = FloatArray(n + 1)
    var length = 1f
        private set

    // the last point asked for (position and direction)
    var ox = 0f
    var oy = 0f
    var oz = -8f
    var otx = 1f
    var oty = 0f
    var otz = 0f

    init {
        val ph0 = -1.5f
        val ph1 = (Math.PI * 2).toFloat() + 1.35f
        val m = 4000
        val dx = FloatArray(m + 1)
        val dy = FloatArray(m + 1)
        val dz = FloatArray(m + 1)
        val cum = FloatArray(m + 1)
        for (i in 0..m) {
            val t = i / m.toFloat()
            val ph = vnMix(ph0, ph1, t)
            val cs = cos(ph)
            val u = 2f * t - 1f
            // a shallow arc close to the camera, then long runs far behind it
            val depth = if (cs > 0f) 7.6f + 16.4f * cs.pow(0.9f) else 7.6f + 2.2f * cs
            val edge = 0.84f + 0.5f * vnSpan(0.14f - t, 0f, 0.14f) + 0.8f * vnSpan(t, 0.84f, 1f)
            dx[i] = edge * sin(ph) * depth * 0.561f
            dy[i] = 0.5f * (if (u < 0f) -1f else 1f) * abs(u).pow(1.4f) * depth * 0.63f
            dz[i] = -depth
            if (i > 0) {
                val ax = dx[i] - dx[i - 1]
                val ay = dy[i] - dy[i - 1]
                val az = dz[i] - dz[i - 1]
                cum[i] = cum[i - 1] + sqrt(ax * ax + ay * ay + az * az)
            }
        }
        length = cum[m]
        var j = 0
        for (i in 0..n) {
            val target = length * i / n
            while (j < m - 1 && cum[j + 1] < target) j++
            val seg = cum[j + 1] - cum[j]
            val k = if (seg > 0f) vnClamp((target - cum[j]) / seg) else 0f
            xs[i] = dx[j] + (dx[j + 1] - dx[j]) * k
            ys[i] = dy[j] + (dy[j + 1] - dy[j]) * k
            zs[i] = dz[j] + (dz[j + 1] - dz[j]) * k
        }
        // directions: short central differences (the cards bend along the curve, so they must follow it closely)
        for (i in 0..n) {
            val a = max(0, i - 3)
            val b = min(n, i + 3)
            val vx = xs[b] - xs[a]
            val vy = ys[b] - ys[a]
            val vz = zs[b] - zs[a]
            val l = sqrt(vx * vx + vy * vy + vz * vz).coerceAtLeast(1e-6f)
            txs[i] = vx / l
            tys[i] = vy / l
            tzs[i] = vz / l
        }
    }

    /** Fills ox..otz with the point at distance [s] along the curve. */
    fun at(s: Float) {
        val f = vnClamp(s / length) * n
        val i = min(n - 1, f.toInt())
        val k = f - i
        ox = xs[i] + (xs[i + 1] - xs[i]) * k
        oy = ys[i] + (ys[i + 1] - ys[i]) * k
        oz = zs[i] + (zs[i + 1] - zs[i]) * k
        val tx = txs[i] + (txs[i + 1] - txs[i]) * k
        val ty = tys[i] + (tys[i + 1] - tys[i]) * k
        val tz = tzs[i] + (tzs[i + 1] - tzs[i]) * k
        val l = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-6f)
        otx = tx / l
        oty = ty / l
        otz = tz / l
    }
}

/**
 * Bends card [i] for the progress [pp] (exactly the maths of the site): while it travels, every vertex of the card
 * sits on the ribbon curve (so the card follows the curve, upright); after that it flies to its slot in the grid.
 * The result is the card's mesh in screen pixels (in [m]).
 */
private fun meshCard(
    i: Int, n: Int, pp: Float, wPx: Float, hPx: Float, cols: Int, rows: Int,
    padX: Float, padY: Float, path: RibbonPath, t: Float, cam: Cam, m: CardMesh
) {
    val total = path.length + n * STEP
    val head = vnMix(0f, total, vnSpan(pp, RIB_A, RIB_B))
    val s = head - i * STEP
    val end = path.length - CARD_W
    val r = m.raw
    if (s < end) {
        m.visible = s > CARD_W
        if (!m.visible) return
        for (iy in 0..NY) {
            val lv = (0.5f - iy / NY.toFloat()) * (1f + 2f * padY)
            for (ix in 0..NX) {
                val lu = (ix / NX.toFloat() - 0.5f) * (1f + 2f * padX)
                path.at(s + lu * CARD_W)
                // keep the sheet upright, leaning a little into the turn
                val ty = path.oty
                var ux = -ty * path.otx
                var uy = 1f - ty * path.oty
                var uz = -ty * path.otz
                val ul = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-6f)
                ux /= ul; uy /= ul; uz /= ul
                val px = path.ox + ux * lv * CARD_H
                val py = path.oy + uy * lv * CARD_H + sin((s + lu * CARD_W) * 2.2f + t * 6f) * 0.07f // the ribbon ripples like cloth
                val pz = path.oz + uz * lv * CARD_H
                cam.project(px, py, pz)
                val idx = (iy * (NX + 1) + ix) * 2
                r[idx] = cam.sx
                r[idx + 1] = cam.sy
                if (ix == NX / 2 && iy == 0) m.depth = cam.d
            }
        }
    } else {
        val st = vnMix(RIB_A, RIB_B, (end + i * STEP) / total)
        val q = vnOut(vnSpan(pp, st, st + 0.13f))
        m.visible = q > 0.001f
        if (!m.visible) return
        val vw = 2f * HALF_W * GZ
        val vh = vw * hPx / wPx
        val gw = vw * 0.93f
        val gap = gw * 0.017f
        val cw = (gw - gap * (cols - 1)) / cols
        val ch = cw / (CARD_W / CARD_H)
        val gh = ch * rows + gap * 1.6f * (rows - 1)
        val c = i % cols
        val rr = i / cols
        val gx = -gw / 2f + cw / 2f + c * (cw + gap)
        val gy = gh / 2f - ch / 2f - rr * (ch + gap * 1.6f)
        val dxk = (c - (cols - 1) / 2f) * 1.2f
        val dyk = if (rr < rows / 2f) 1f else -1f
        val ox = dxk * vw * 0.62f * (1f - q)
        val oy = dyk * vh * (if (c == 1) 0.95f else 0.34f) * (1f - q)
        val kk = (c - 1).toFloat()
        val tilt = (1f - q) * 0.22f * (if (kk == 0f) 0.5f else kk) * dyk + sin(t * 3f + i * 1.3f) * 0.012f * q
        val cs = cos(tilt)
        val sn = sin(tilt)
        for (iy in 0..NY) {
            val y = (0.5f - iy / NY.toFloat()) * ch * (1f + 2f * padY)
            for (ix in 0..NX) {
                val x = (ix / NX.toFloat() - 0.5f) * cw * (1f + 2f * padX)
                val wx = gx + ox + x * cs - y * sn
                val wy = gy + oy + x * sn + y * cs + sin(t * 6f + i * 0.9f) * 0.06f * q // landed cards float gently
                val d = GZ + (1f - q) * 0.6f * sin(ix / NX.toFloat() * Math.PI.toFloat())
                cam.project(wx, wy, -d)
                val idx = (iy * (NX + 1) + ix) * 2
                r[idx] = cam.sx
                r[idx + 1] = cam.sy
                if (ix == NX / 2 && iy == 0) m.depth = cam.d
            }
        }
    }
    // seen from behind the card would read mirrored: turn the texture back (like the site does)
    val tl = 0
    val tr = NX * 2
    val bl = NY * (NX + 1) * 2
    val br = (NY * (NX + 1) + NX) * 2
    val ax = (r[tr] + r[br] - r[tl] - r[bl]) / 2f
    val ay = (r[tr + 1] + r[br + 1] - r[tl + 1] - r[bl + 1]) / 2f
    val bx = (r[bl] + r[br] - r[tl] - r[tr]) / 2f
    val by = (r[bl + 1] + r[br + 1] - r[tl + 1] - r[tr + 1]) / 2f
    val mirrored = ax * by - ay * bx < 0f
    val o = m.out
    for (iy in 0..NY) {
        for (ix in 0..NX) {
            val src = (iy * (NX + 1) + (if (mirrored) NX - ix else ix)) * 2
            val dst = (iy * (NX + 1) + ix) * 2
            o[dst] = r[src]
            o[dst + 1] = r[src + 1]
        }
    }
}

// =====================================================================================================
//  THE CAMERA AND THE 3D SOLIDS
// =====================================================================================================

private const val PIVOT = 10f // the camera orbits a point 10 units in front of it

/**
 * The scene's camera. Every point (the cards' vertices, the solids) goes through [project]: the world turns around the
 * pivot (yaw, pitch, roll), moves toward / away from the lens (dolly), is zoomed, then is put in perspective.
 * [update] drives it: it swings in at the start, sways and pushes in while the ribbon runs, settles when the grid lands,
 * and breathes a little all the time.
 */
private class Cam {
    var sx = 0f
    var sy = 0f
    var d = 1f
    private var wPx = 1f
    private var hPx = 1f
    private var k = 1f
    private var zoom = 1f
    private var dolly = 0f
    private var cY = 1f
    private var sY = 0f
    private var cP = 1f
    private var sP = 0f
    private var cR = 1f
    private var sR = 0f

    fun update(pp: Float, t: Float, w: Float, h: Float) {
        wPx = w
        hPx = h
        k = w / (2f * HALF_W)
        val rib = vnSpan(pp, RIB_A, RIB_B)
        val settle = 1f - vnEase(vnSpan(pp, 0.60f, 0.86f))
        val intro = 1f - vnEase(vnSpan(pp, 0f, 0.14f))
        val half = (Math.PI).toFloat()
        val yaw = -0.38f * intro + 0.22f * sin(rib * TWO_PI) * settle + 0.03f * sin(t * 2f)
        val pitch = 0.12f * intro + 0.10f * sin(rib * TWO_PI * 1.5f + 0.5f) * settle + 0.02f * sin(t * 3f + 1f)
        val roll = 0.05f * sin(rib * TWO_PI + 1f) * settle + 0.012f * sin(t * 2f + 2f)
        dolly = -2.6f * intro + 1.0f * sin(rib * half) * settle
        zoom = 1f + 0.05f * sin(rib * half) * settle
        cY = cos(yaw); sY = sin(yaw)
        cP = cos(pitch); sP = sin(pitch)
        cR = cos(roll); sR = sin(roll)
    }

    /** Puts the world point (x, y, z) on the screen: fills [sx], [sy] (pixels) and [d] (its depth). */
    fun project(x: Float, y: Float, z: Float) {
        val pz = z + PIVOT
        val x1 = x * cY + pz * sY
        val z1 = -x * sY + pz * cY
        val y2 = y * cP - z1 * sP
        val z2 = y * sP + z1 * cP
        val x3 = x1 * cR - y2 * sR
        val y3 = x1 * sR + y2 * cR
        val zc = z2 - PIVOT + dolly
        d = max(0.4f, -zc)
        sx = wPx / 2f + x3 * k * zoom / d
        sy = hPx / 2f - y3 * k * zoom / d
    }
}

/** A solid: unit-size vertices, triangular faces and the edges taken from them. */
private class Solid(val v: Array<FloatArray>, val f: Array<IntArray>) {
    val e: Array<IntArray> = run {
        val seen = HashSet<Int>()
        val out = ArrayList<IntArray>()
        for (face in f) {
            for (i in face.indices) {
                val a = face[i]
                val b = face[(i + 1) % face.size]
                val key = min(a, b) * 100 + max(a, b)
                if (seen.add(key)) out.add(intArrayOf(a, b))
            }
        }
        out.toTypedArray()
    }
}

private fun unitSolid(raw: Array<FloatArray>, faces: Array<IntArray>): Solid {
    val v = Array(raw.size) { i ->
        val r = raw[i]
        val l = sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2])
        floatArrayOf(r[0] / l, r[1] / l, r[2] / l)
    }
    return Solid(v, faces)
}

/** The floating solids (an icosahedron, an octahedron, a torus): drawn in software with the shared camera. */
private class Scene3D {
    private class Item(
        val kind: Int, // 0 icosahedron, 1 octahedron, 2 torus
        val fx: Float, // position as a fraction of the half-width / half-height visible at its depth
        val fy: Float,
        val z: Float,
        val scale: Float,
        val spin: Float,
        val phase: Float,
        val c1: Color,
        val c2: Color,
        val front: Boolean
    )

    private val ico: Solid
    private val octa: Solid
    private val items: List<Item>
    private val path = Path()
    private val wX = FloatArray(256)
    private val wY = FloatArray(256)
    private val wZ = FloatArray(256)
    private val scrX = FloatArray(256)
    private val scrY = FloatArray(256)
    private val scrD = FloatArray(256)
    private val order = IntArray(24)
    private val fd = FloatArray(24)

    init {
        val p = 1.618034f
        ico = unitSolid(
            arrayOf(
                floatArrayOf(-1f, p, 0f), floatArrayOf(1f, p, 0f), floatArrayOf(-1f, -p, 0f), floatArrayOf(1f, -p, 0f),
                floatArrayOf(0f, -1f, p), floatArrayOf(0f, 1f, p), floatArrayOf(0f, -1f, -p), floatArrayOf(0f, 1f, -p),
                floatArrayOf(p, 0f, -1f), floatArrayOf(p, 0f, 1f), floatArrayOf(-p, 0f, -1f), floatArrayOf(-p, 0f, 1f)
            ),
            arrayOf(
                intArrayOf(0, 11, 5), intArrayOf(0, 5, 1), intArrayOf(0, 1, 7), intArrayOf(0, 7, 10), intArrayOf(0, 10, 11),
                intArrayOf(1, 5, 9), intArrayOf(5, 11, 4), intArrayOf(11, 10, 2), intArrayOf(10, 7, 6), intArrayOf(7, 1, 8),
                intArrayOf(3, 9, 4), intArrayOf(3, 4, 2), intArrayOf(3, 2, 6), intArrayOf(3, 6, 8), intArrayOf(3, 8, 9),
                intArrayOf(4, 9, 5), intArrayOf(2, 4, 11), intArrayOf(6, 2, 10), intArrayOf(8, 6, 7), intArrayOf(9, 8, 1)
            )
        )
        octa = unitSolid(
            arrayOf(
                floatArrayOf(1f, 0f, 0f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 1f, 0f),
                floatArrayOf(0f, -1f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 0f, -1f)
            ),
            arrayOf(
                intArrayOf(0, 2, 4), intArrayOf(2, 1, 4), intArrayOf(1, 3, 4), intArrayOf(3, 0, 4),
                intArrayOf(2, 0, 5), intArrayOf(1, 2, 5), intArrayOf(3, 1, 5), intArrayOf(0, 3, 5)
            )
        )
        items = listOf(
            Item(0, -0.55f, 0.62f, -16f, 3.0f, 1f, 0.0f, AU_CYAN, AU_PURPLE, false),
            Item(2, 0.62f, -0.55f, -18f, 3.2f, 2f, 1.2f, AU_MAGENTA, AU_PURPLE, false),
            Item(1, 0.60f, 0.78f, -13f, 1.5f, 3f, 2.1f, AU_CYAN, AU_BLUE, false),
            Item(0, -0.62f, -0.78f, -12f, 1.3f, 2f, 3.3f, AU_MAGENTA, AU_CYAN, false),
            Item(1, 0.58f, -0.30f, -4.8f, 0.45f, 3f, 0.7f, AU_CYAN, AU_MAGENTA, true),
            Item(0, -0.62f, 0.35f, -4.6f, 0.38f, 2f, 1.9f, AU_PURPLE, AU_CYAN, true)
        )
    }

    fun draw(ds: DrawScope, cam: Cam, pp: Float, t: Float, front: Boolean) {
        with(ds) {
            val fade = (1f - 0.5f * vnSpan(pp, 0.70f, 0.90f)) * (if (front) 0.8f else 1f)
            val aspect = size.height / size.width
            for (s in items) {
                if (s.front != front) continue
                val hw = HALF_W * -s.z
                val hh = hw * aspect
                val par = 12f / -s.z
                val px = s.fx * hw
                val py = s.fy * hh + sin(t * 3f + s.phase) * 0.15f * s.scale - pp * hh * 0.18f * par
                val rx = t * s.spin + s.phase + pp * 2.5f
                val ry = t * (s.spin + 1f) + pp * 4f
                val rz = t * s.spin * 0.5f + s.phase
                when (s.kind) {
                    0 -> drawSolid(ico, s, px, py, cam, rx, ry, rz, fade)
                    1 -> drawSolid(octa, s, px, py, cam, rx, ry, rz, fade)
                    else -> drawTorus(s, px, py, cam, rx, ry, rz, fade)
                }
            }
        }
    }

    private fun DrawScope.drawSolid(
        sol: Solid, s: Item, px: Float, py: Float, cam: Cam, rx: Float, ry: Float, rz: Float, a: Float
    ) {
        val cx = cos(rx); val sxn = sin(rx)
        val cy = cos(ry); val syn = sin(ry)
        val cz = cos(rz); val szn = sin(rz)
        val n = sol.v.size
        for (i in 0 until n) {
            val v = sol.v[i]
            val y1 = v[1] * cx - v[2] * sxn
            val z1 = v[1] * sxn + v[2] * cx
            val x2 = v[0] * cy + z1 * syn
            val z2 = -v[0] * syn + z1 * cy
            val x3 = x2 * cz - y1 * szn
            val y3 = x2 * szn + y1 * cz
            wX[i] = x3; wY[i] = y3; wZ[i] = z2
            cam.project(px + x3 * s.scale, py + y3 * s.scale, s.z + z2 * s.scale)
            scrX[i] = cam.sx; scrY[i] = cam.sy; scrD[i] = cam.d
        }
        // faces: far first, shaded by how much they face the light
        val nf = sol.f.size
        for (fi in 0 until nf) {
            val f = sol.f[fi]
            fd[fi] = (scrD[f[0]] + scrD[f[1]] + scrD[f[2]]) / 3f
            order[fi] = fi
        }
        for (i in 1 until nf) {
            val v = order[i]
            var j = i - 1
            while (j >= 0 && fd[order[j]] < fd[v]) {
                order[j + 1] = order[j]
                j--
            }
            order[j + 1] = v
        }
        for (oi in 0 until nf) {
            val fi = order[oi]
            val f = sol.f[fi]
            val ax = wX[f[1]] - wX[f[0]]; val ay = wY[f[1]] - wY[f[0]]; val az = wZ[f[1]] - wZ[f[0]]
            val bx = wX[f[2]] - wX[f[0]]; val by = wY[f[2]] - wY[f[0]]; val bz = wZ[f[2]] - wZ[f[0]]
            val nx = ay * bz - az * by
            val ny = az * bx - ax * bz
            val nz = ax * by - ay * bx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            val shade = abs((nx * 0.4f + ny * 0.7f + nz * 0.6f) / nl)
            path.reset()
            path.moveTo(scrX[f[0]], scrY[f[0]])
            path.lineTo(scrX[f[1]], scrY[f[1]])
            path.lineTo(scrX[f[2]], scrY[f[2]])
            path.close()
            drawPath(path, lerp(s.c1, s.c2, fi / (nf - 1f)).copy(alpha = (0.08f + 0.26f * shade) * a))
        }
        // edges: a soft wide stroke (glow), then a crisp thin one
        val edge = lerp(s.c1, s.c2, 0.5f)
        for (pass in 0..1) {
            val w = if (pass == 0) 5.dp.toPx() else 1.2.dp.toPx()
            val al = (if (pass == 0) 0.12f else 0.85f) * a
            for (e in sol.e) {
                drawLine(
                    edge.copy(alpha = al),
                    Offset(scrX[e[0]], scrY[e[0]]),
                    Offset(scrX[e[1]], scrY[e[1]]),
                    strokeWidth = w,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    private fun DrawScope.drawTorus(
        s: Item, px: Float, py: Float, cam: Cam, rx: Float, ry: Float, rz: Float, a: Float
    ) {
        val cx = cos(rx); val sxn = sin(rx)
        val cy = cos(ry); val syn = sin(ry)
        val cz = cos(rz); val szn = sin(rz)
        val nu = 24
        val nv = 8
        for (u in 0 until nu) {
            val th = u * TWO_PI / nu
            for (v in 0 until nv) {
                val ph = v * TWO_PI / nv
                val ring = 1f + 0.34f * cos(ph)
                val x = ring * cos(th)
                val y = ring * sin(th)
                val z = 0.34f * sin(ph)
                val y1 = y * cx - z * sxn
                val z1 = y * sxn + z * cx
                val x2 = x * cy + z1 * syn
                val z2 = -x * syn + z1 * cy
                val x3 = x2 * cz - y1 * szn
                val y3 = x2 * szn + y1 * cz
                cam.project(px + x3 * s.scale, py + y3 * s.scale, s.z + z2 * s.scale)
                scrX[u * nv + v] = cam.sx
                scrY[u * nv + v] = cam.sy
            }
        }
        path.reset()
        for (u in 0 until nu) { // the little rings around the tube
            for (v in 0..nv) {
                val i = u * nv + (v % nv)
                if (v == 0) path.moveTo(scrX[i], scrY[i]) else path.lineTo(scrX[i], scrY[i])
            }
        }
        for (v in 0 until nv) { // the long rings around the hole
            for (u in 0..nu) {
                val i = (u % nu) * nv + v
                if (u == 0) path.moveTo(scrX[i], scrY[i]) else path.lineTo(scrX[i], scrY[i])
            }
        }
        drawPath(path, s.c1.copy(alpha = 0.12f * a), style = Stroke(width = 5.dp.toPx()))
        drawPath(path, lerp(s.c1, s.c2, 0.5f).copy(alpha = 0.8f * a), style = Stroke(width = 1.dp.toPx()))
    }
}

/** The version of the app ("1.0"), or "" if the system does not tell. */
@Suppress("DEPRECATION")
private fun appVersionName(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
} catch (_: Exception) {
    ""
}
