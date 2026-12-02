package com.duties.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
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

@Composable
fun AboutScreen(
    dark: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val version = remember { appVersionName(context) }
    val bg = if (dark) Color(0xFF0A0A0B) else Color(0xFFF7F7F8)
    val ink = if (dark) Color(0xFFF7F7F8) else Color(0xFF0A0A0B)
    val accent = Color(0xFFFF4F00) // International Orange: the page's only accent
    val mid = Color(0xFF8D8B86)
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
    val versionText = if (version.isNotEmpty()) stringResource(R.string.about_version, version) else ""
    val descTitle = stringResource(R.string.about_desc_title)
    val desc = stringResource(R.string.about_desc)
    val subtitle = stringResource(R.string.about_subtitle)
    val featuresTitle = stringResource(R.string.about_features_title)
    val featuresSub = stringResource(R.string.about_features_sub)
    val appName = stringResource(R.string.app_name)

    val scroll = rememberScrollState()
    val path = remember { RibbonPath() }

    BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
        val dens = LocalDensity.current
        val wPx = with(dens) { maxWidth.toPx() }
        val hPx = with(dens) { maxHeight.toPx() }
        val trackPx = hPx * TRACK_SCREENS
        val trackDp = with(dens) { trackPx.toDp() }
        val pinPx = trackPx - hPx

        // the smoothed progress of the stage (0..1): it follows the scroll with a soft lag, like the site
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

        // the scrolling world: an empty track (where the stage stays pinned), then the normal content
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Spacer(Modifier.height(trackDp))
            AboutContent(
                ink = ink, mid = mid, line = line, accent = accent,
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
                p = p, wPx = wPx, hPx = hPx, path = path, features = features,
                head1 = head1, head2 = head2, tagline = tagline,
                bg = bg, ink = ink, mid = mid, line = line, accent = accent, dark = dark
            )
        }

        // the header stays on top: the logo and the close button
        Box(Modifier.fillMaxWidth().align(Alignment.TopStart)) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = vnSpan(scroll.value.toFloat(), pinPx, pinPx + 0.15f * hPx) }
                    .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.95f), bg.copy(alpha = 0f))))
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
                        modifier = Modifier.size(24.dp).clip(RoundedCornerShape(2.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.width(9.dp))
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
                    // the only button left (the page needs a way out): a thin outlined pill, like the site's
                    Box(
                        Modifier
                            .size(38.dp)
                            .border(1.dp, ink.copy(alpha = 0.55f))
                            .pointerInput(onClose) { detectTapGestures { onClose() } },
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(R.drawable.ic_close, ink, 16.dp) }
                }
            }
        }
    }
}

// =====================================================================================================
//  THE STAGE
// =====================================================================================================

@Composable
private fun AboutStage(
    p: State<Float>,
    wPx: Float,
    hPx: Float,
    path: RibbonPath,
    features: List<Pair<String, String>>,
    head1: String,
    head2: String,
    tagline: String,
    bg: Color,
    ink: Color,
    mid: Color,
    line: Color,
    accent: Color,
    dark: Boolean
) {
    val dens = LocalDensity.current
    val baseWdp = 190.dp
    val baseHdp = baseWdp * (CARD_H / CARD_W)
    val fs = 70.sp
    val fsPx = with(dens) { fs.toPx() }
    val n = features.size
    val cols = 2
    val rows = (n + cols - 1) / cols

    // the stage is always left-to-right (like the site); the Arabic words still read right-to-left by themselves
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize()) {
            // the page's grid: four columns of hairlines (Swiss), flat, no gradients
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        for (k in 1..3) {
                            val x = size.width * k / 4f
                            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        }
                    }
            )
            // the thin cross line with its "swipe up" hint
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
                    .offset { IntOffset(0, (hPx * 0.375f).roundToInt() - 9.dp.roundToPx()) }
                    .graphicsLayer { alpha = 1f - vnSpan(p.value, 0f, 0.05f) },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(line))
                BasicText(
                    "اسحب لأعلى",
                    modifier = Modifier.background(bg).padding(horizontal = 12.dp),
                    style = TextStyle(color = mid, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                )
            }
            // the rule across the middle (draws itself near the end, behind the cards)
            Box(
                Modifier
                    .offset { IntOffset((wPx * 0.035f).roundToInt(), (hPx * 0.5f).roundToInt()) }
                    .fillMaxWidth(0.93f)
                    .height(1.dp)
                    .graphicsLayer {
                        scaleX = vnEase(vnSpan(p.value, 0.72f, 0.86f))
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .background(line)
            )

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
                style = TextStyle(color = ink, fontSize = fs, lineHeight = fs, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp, textAlign = TextAlign.Center),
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
                style = TextStyle(color = accent, fontSize = fs, lineHeight = fs, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp, textAlign = TextAlign.Center),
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

            // the folio: a progress hairline and a counter of the cards that have landed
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
                Box(Modifier.fillMaxWidth().height(2.dp)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(line))
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = p.value
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .background(accent)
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
            val padDp = 3.dp // transparent margin so the bent edges are smooth (anti-aliased)
            val padX = padDp.value / baseWdp.value
            val padY = padDp.value / baseHdp.value
            features.forEachIndexed { i, (title, _) ->
                val look = FEATURE_LOOKS[i % FEATURE_LOOKS.size]
                val layer = rememberGraphicsLayer()
                LaunchedEffect(dark, title) {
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
                            RibbonCard(i + 1, title, look, dark, ink, mid, accent, i % 5 == 0, baseWdp, baseHdp)
                        }
                    }
                }
            }

            // ... then every card is bent along the ribbon as a mesh (like the site), sweeps through space and lands in the grid
            val paint = remember {
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            }
            val meshes = remember(n) { List(n) { CardMesh() } }
            val order = remember(n) { IntArray(n) }
            Canvas(Modifier.fillMaxSize()) {
                val pp = p.value
                var cnt = 0
                for (i in 0 until n) {
                    val m = meshes[i]
                    m.visible = false
                    if (faces[i] == null) continue
                    meshCard(i, n, pp, wPx, hPx, cols, rows, padX, padY, path, m)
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
        }
    }
}

/**
 * One card of the ribbon (drawn at a fixed size; the mesh bends it). A flat Swiss poster: a huge folio number, the
 * feature's icon, a hairline and the title. Every fifth card is filled with the accent.
 */
@Composable
private fun RibbonCard(
    number: Int,
    title: String,
    look: FeatureLook,
    dark: Boolean,
    ink: Color,
    mid: Color,
    accent: Color,
    hot: Boolean,
    w: Dp,
    h: Dp
) {
    val shape = RoundedCornerShape(2.dp)
    val ground = if (hot) accent else if (dark) Color(0xFF151517) else Color(0xFFFFFFFF)
    val fg = if (hot) Color(0xFF0A0A0B) else ink
    val sub = if (hot) Color(0xFF0A0A0B).copy(alpha = 0.55f) else ink.copy(alpha = 0.16f)
    Box(
        Modifier
            .size(w, h)
            .clip(shape)
            .background(ground)
            .border(1.dp, if (hot) accent else ink.copy(alpha = 0.14f), shape)
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BasicText(
                "%02d".format(number),
                modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 6.dp),
                style = TextStyle(
                    color = fg,
                    fontSize = 64.sp,
                    lineHeight = 64.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-2).sp
                )
            )
        }
        GlyphIcon(look.icon, fg, 22.dp, Modifier.align(Alignment.TopEnd).padding(14.dp))
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, end = 12.dp, bottom = 40.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(sub)
        )
        BasicText(
            title,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            style = TextStyle(color = fg, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
            maxLines = 1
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
    line: Color,
    accent: Color,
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
        Row(Modifier.padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(accent))
            Spacer(Modifier.width(10.dp))
            BasicText(subtitle, style = TextStyle(color = mid, fontSize = 12.sp, fontFamily = FontFamily.Monospace))
        }
        Spacer(Modifier.height(18.dp))
        BasicText(
            descTitle,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = ink, fontSize = 46.sp, lineHeight = 50.sp)
        )
        Spacer(Modifier.height(20.dp))
        BasicText(
            desc,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = ink.copy(alpha = 0.82f), fontSize = 16.sp, lineHeight = 28.sp, textAlign = TextAlign.Start)
        )

        // two real numbers, set as a ruled strip
        Spacer(Modifier.height(44.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            AboutStat("$n", "ميزة", ink, mid, accent)
            if (version.isNotEmpty()) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(line))
                AboutStat(version, "الإصدار", ink, mid, accent)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))

        Spacer(Modifier.height(80.dp))
        BasicText(
            featuresTitle,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = ink, fontSize = 46.sp, lineHeight = 50.sp)
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            featuresSub,
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(color = mid, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        )
        Spacer(Modifier.height(32.dp))

        features.forEachIndexed { i, (title, body) ->
            AboutFeatureRow(
                index = i, title = title, body = body,
                ink = ink, mid = mid, line = line, accent = accent,
                focus = { focusOf(i) },
                onPlaced = { top, h ->
                    tops[i] = top + scroll.value
                    heights[i] = h
                }
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))

        // the name of the app, set as wide as the page
        Spacer(Modifier.height(64.dp))
        BasicText(
            appName.uppercase(),
            modifier = Modifier.padding(horizontal = pad),
            style = TextStyle(
                color = ink,
                fontSize = bigFs,
                lineHeight = bigFs,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-3).sp
            ),
            softWrap = false,
            maxLines = 1
        )
        Spacer(Modifier.height(16.dp))
        Box(Modifier.padding(horizontal = pad).width(48.dp).height(3.dp).background(accent))
    }
}

/** One number of the strip: a thin accent bar, the value (always left-to-right), and its label. */
@Composable
private fun RowScope.AboutStat(value: String, label: String, ink: Color, mid: Color, accent: Color) {
    Column(Modifier.weight(1f).padding(horizontal = 24.dp, vertical = 24.dp)) {
        Box(Modifier.width(24.dp).height(2.dp).background(accent))
        Spacer(Modifier.height(16.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BasicText(
                value,
                style = TextStyle(
                    color = ink,
                    fontSize = 52.sp,
                    lineHeight = 54.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1).sp
                ),
                maxLines = 1
            )
        }
        Spacer(Modifier.height(6.dp))
        BasicText(label, style = TextStyle(color = mid, fontSize = 13.sp))
    }
}

/**
 * One feature, ruled like a Swiss index: a huge folio number, the title, the text.
 * While the row crosses the reading line its number turns orange, its rule draws itself and its text brightens.
 */
@Composable
private fun AboutFeatureRow(
    index: Int,
    title: String,
    body: String,
    ink: Color,
    mid: Color,
    line: Color,
    accent: Color,
    focus: () -> Float,
    onPlaced: (top: Float, height: Float) -> Unit
) {
    val look = FEATURE_LOOKS[index % FEATURE_LOOKS.size]
    val num = "%02d".format(index + 1)
    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onPlaced(it.positionInRoot().y, it.size.height.toFloat()) }
    ) {
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = focus()
                        transformOrigin = TransformOrigin(1f, 0.5f)
                    }
                    .background(accent)
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 26.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(Modifier.width(96.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val st = TextStyle(
                        fontSize = 56.sp,
                        lineHeight = 56.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-2).sp
                    )
                    BasicText(
                        num,
                        modifier = Modifier.graphicsLayer { alpha = (1f - focus()) * 0.22f },
                        style = st.copy(color = ink)
                    )
                    BasicText(
                        num,
                        modifier = Modifier.graphicsLayer { alpha = focus() },
                        style = st.copy(color = accent)
                    )
                }
            }
            Column(Modifier.weight(1f).graphicsLayer { alpha = 0.6f + 0.4f * focus() }) {
                BasicText(
                    title,
                    style = TextStyle(color = ink, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium)
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    body,
                    style = TextStyle(
                        color = ink.copy(alpha = 0.7f),
                        fontSize = 15.sp,
                        lineHeight = 25.sp,
                        textAlign = TextAlign.Start
                    )
                )
            }
            Spacer(Modifier.width(14.dp))
            GlyphIcon(
                look.icon, accent, 22.dp,
                Modifier.padding(top = 4.dp).graphicsLayer { alpha = 0.3f + 0.7f * focus() }
            )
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
    padX: Float, padY: Float, path: RibbonPath, m: CardMesh
) {
    val total = path.length + n * STEP
    val head = vnMix(0f, total, vnSpan(pp, RIB_A, RIB_B))
    val s = head - i * STEP
    val end = path.length - CARD_W
    val k = wPx / (2f * HALF_W) // pixels per unit at depth 1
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
                val py = path.oy + uy * lv * CARD_H
                val pz = path.oz + uz * lv * CARD_H
                val d = max(0.5f, -pz)
                val idx = (iy * (NX + 1) + ix) * 2
                r[idx] = wPx / 2f + px * k / d
                r[idx + 1] = hPx / 2f - py * k / d
                if (ix == NX / 2 && iy == 0) m.depth = -path.oz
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
        val tilt = (1f - q) * 0.22f * (if (kk == 0f) 0.5f else kk) * dyk
        val cs = cos(tilt)
        val sn = sin(tilt)
        for (iy in 0..NY) {
            val y = (0.5f - iy / NY.toFloat()) * ch * (1f + 2f * padY)
            for (ix in 0..NX) {
                val x = (ix / NX.toFloat() - 0.5f) * cw * (1f + 2f * padX)
                val wx = gx + ox + x * cs - y * sn
                val wy = gy + oy + x * sn + y * cs
                val d = GZ + (1f - q) * 0.6f * sin(ix / NX.toFloat() * Math.PI.toFloat())
                val idx = (iy * (NX + 1) + ix) * 2
                r[idx] = wPx / 2f + wx * k / d
                r[idx + 1] = hPx / 2f - wy * k / d
                if (ix == NX / 2 && iy == 0) m.depth = d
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

/** The version of the app ("1.0"), or "" if the system does not tell. */
@Suppress("DEPRECATION")
private fun appVersionName(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
} catch (_: Exception) {
    ""
}
