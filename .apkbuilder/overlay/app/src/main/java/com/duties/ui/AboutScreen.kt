package com.duties.ui

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import com.duties.R
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.atan2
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

private const val CARD_W = 2.1f
private const val CARD_H = 1.32f
private const val STEP = CARD_W + 0.03f
private const val RIB_A = 0.14f
private const val RIB_B = 0.63f
private const val TRACK_SCREENS = 6f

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
    val bg = if (dark) Color(0xFF0A0A0B) else Color(0xFFF4F1EA)
    val ink = if (dark) Color(0xFFF4F1EA) else Color(0xFF0A0A0B)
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
                ink = ink, mid = mid, line = line,
                subtitle = subtitle, descTitle = descTitle, desc = desc,
                versionText = versionText,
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
                bg = bg, ink = ink, mid = mid, line = line, dark = dark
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
                        modifier = Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)),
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
                            .height(32.dp)
                            .width(46.dp)
                            .border(1.dp, ink.copy(alpha = 0.55f), CircleShape)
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
    dark: Boolean
) {
    val dens = LocalDensity.current
    val baseWdp = 190.dp
    val baseHdp = baseWdp * (CARD_H / CARD_W)
    val baseWpx = with(dens) { baseWdp.toPx() }
    val fs = 56.sp
    val fsPx = with(dens) { fs.toPx() }
    val n = features.size
    val cols = 2
    val rows = (n + cols - 1) / cols
    val poses = remember(n) { List(n) { CardPose() } }

    // the stage is always left-to-right (like the site); the Arabic words still read right-to-left by themselves
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize()) {
            // soft light from the top (fades out at the start)
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.42f)
                    .graphicsLayer { alpha = 1f - vnSpan(p.value, 0f, 0.05f) }
                    .background(Brush.verticalGradient(listOf(ink.copy(alpha = 0.10f), ink.copy(alpha = 0f))))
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
                style = TextStyle(color = ink, fontSize = fs, lineHeight = fs, textAlign = TextAlign.Center),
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
                style = TextStyle(color = ink, fontSize = fs, lineHeight = fs, textAlign = TextAlign.Center),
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

            // the ribbon of feature cards: sweeps through space, then lands in the grid
            features.forEachIndexed { i, (title, _) ->
                val look = FEATURE_LOOKS[i % FEATURE_LOOKS.size]
                Box(
                    Modifier
                        .size(baseWdp, baseHdp)
                        .graphicsLayer {
                            val ps = poses[i]
                            poseCard(i, n, p.value, wPx, hPx, cols, rows, baseWpx, path, ps)
                            if (!ps.visible) {
                                alpha = 0f
                            } else {
                                alpha = 1f
                                translationX = ps.x - size.width / 2f
                                translationY = ps.y - size.height / 2f
                                scaleX = ps.scale
                                scaleY = ps.scale
                                rotationY = ps.rotY
                                rotationZ = ps.rotZ
                                cameraDistance = 14f * density
                            }
                        }
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        RibbonCard(i + 1, title, look, dark, ink, mid, baseWdp, baseHdp)
                    }
                }
            }
        }
    }
}

/** One card of the ribbon (drawn at a fixed size; the pose scales it). */
@Composable
private fun RibbonCard(
    number: Int,
    title: String,
    look: FeatureLook,
    dark: Boolean,
    ink: Color,
    mid: Color,
    w: Dp,
    h: Dp
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(w, h)
            .clip(shape)
            .background(if (dark) Color(0xFF131315) else Color(0xFFE9E5DC))
            .border(1.dp, ink.copy(alpha = 0.10f), shape)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(look.from.copy(alpha = 0.30f), look.to.copy(alpha = 0.03f))))
        )
        GlyphIcon(look.icon, look.to, 34.dp, Modifier.align(Alignment.TopStart).padding(12.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BasicText(
                "%02d".format(number),
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                style = TextStyle(color = mid, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            )
        }
        BasicText(
            title,
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
            style = TextStyle(color = ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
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
    subtitle: String,
    descTitle: String,
    desc: String,
    versionText: String,
    featuresTitle: String,
    featuresSub: String,
    features: List<Pair<String, String>>
) {
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 96.dp, bottom = 48.dp)
    ) {
        BasicText(
            "/  $subtitle",
            style = TextStyle(color = mid, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        )
        Spacer(Modifier.height(18.dp))
        BasicText(
            descTitle,
            style = TextStyle(color = ink, fontSize = 46.sp, lineHeight = 50.sp)
        )
        Spacer(Modifier.height(20.dp))
        BasicText(
            desc,
            style = TextStyle(color = ink.copy(alpha = 0.82f), fontSize = 16.sp, lineHeight = 28.sp, textAlign = TextAlign.Start)
        )

        if (versionText.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            Row(
                Modifier
                    .border(1.dp, ink.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 15.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(ink))
                Spacer(Modifier.width(9.dp))
                BasicText(
                    versionText,
                    style = TextStyle(color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                )
            }
        }

        Spacer(Modifier.height(72.dp))
        BasicText(
            featuresTitle,
            style = TextStyle(color = ink, fontSize = 46.sp, lineHeight = 50.sp)
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            featuresSub,
            style = TextStyle(color = mid, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        )
        Spacer(Modifier.height(28.dp))

        features.forEachIndexed { i, (title, body) ->
            AboutFeatureRow(i, title, body, ink, mid, line)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
    }
}

@Composable
private fun AboutFeatureRow(index: Int, title: String, body: String, ink: Color, mid: Color, line: Color) {
    val look = FEATURE_LOOKS[index % FEATURE_LOOKS.size]
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalAlignment = Alignment.Top) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.width(40.dp)) {
                    BasicText(
                        "%02d".format(index + 1),
                        modifier = Modifier.padding(top = 5.dp),
                        style = TextStyle(color = mid, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                BasicText(
                    title,
                    style = TextStyle(color = ink, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium)
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    body,
                    style = TextStyle(
                        color = ink.copy(alpha = 0.62f),
                        fontSize = 15.sp,
                        lineHeight = 25.sp,
                        textAlign = TextAlign.Start
                    )
                )
            }
            Spacer(Modifier.width(14.dp))
            FeatureBadge(look, 40.dp, 19.dp, ink)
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

private class CardPose {
    var visible = false
    var x = 0f
    var y = 0f
    var scale = 1f
    var rotY = 0f
    var rotZ = 0f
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
        // directions: wide central differences (smooth, so the cards do not jerk when the curve turns)
        for (i in 0..n) {
            val a = max(0, i - 18)
            val b = min(n, i + 18)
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
 * Where card [i] is for the progress [pp]: on the ribbon while it travels, then flying to its slot in the grid.
 * Positions are in pixels (the centre of the card), the scale is relative to the card's base width.
 */
private fun poseCard(
    i: Int, n: Int, pp: Float, wPx: Float, hPx: Float, cols: Int, rows: Int,
    baseWpx: Float, path: RibbonPath, o: CardPose
) {
    val total = path.length + n * STEP
    val head = vnMix(0f, total, vnSpan(pp, RIB_A, RIB_B))
    val s = head - i * STEP
    val end = path.length - CARD_W
    if (s < end) {
        o.visible = s > CARD_W
        if (!o.visible) return
        path.at(s)
        val d = max(0.5f, -path.oz)
        val ppu = wPx / (2f * 0.561f * d) // pixels per world unit at that depth
        o.x = wPx / 2f + path.ox * ppu
        o.y = hPx / 2f - path.oy * ppu
        o.scale = ppu * CARD_W / baseWpx
        // the card turns with the curve; seen from behind it is turned back so the text never reads mirrored
        val sg = if (path.otx < 0f) -1f else 1f
        val yaw = Math.toDegrees(atan2((-path.otz * sg).toDouble(), (path.otx * sg).toDouble())).toFloat()
        o.rotY = yaw.coerceIn(-80f, 80f)
        o.rotZ = 0f
    } else {
        val st = vnMix(RIB_A, RIB_B, (end + i * STEP) / total)
        val q = vnOut(vnSpan(pp, st, st + 0.13f))
        o.visible = q > 0.001f
        if (!o.visible) return
        val gw = wPx * 0.88f
        val gap = gw * 0.017f
        val cw = (gw - gap * (cols - 1)) / cols
        val ch = cw / (CARD_W / CARD_H)
        val gh = ch * rows + gap * 1.6f * (rows - 1)
        val c = i % cols
        val r = i / cols
        val gx = -gw / 2f + cw / 2f + c * (cw + gap)
        val gy = gh / 2f - ch / 2f - r * (ch + gap * 1.6f)
        val dx = (c - (cols - 1) / 2f) * 1.2f
        val dy = if (r < rows / 2f) 1f else -1f
        val ox = dx * wPx * 0.62f * (1f - q)
        val oy = dy * hPx * (if (c == 1) 0.95f else 0.34f) * (1f - q)
        val k = (c - 1).toFloat()
        val tilt = (1f - q) * 0.22f * (if (k == 0f) 0.5f else k) * dy
        o.x = wPx / 2f + gx + ox
        o.y = hPx / 2f - (gy + oy)
        o.scale = cw / baseWpx
        o.rotY = 0f
        o.rotZ = -Math.toDegrees(tilt.toDouble()).toFloat()
    }
}

/** The version of the app ("1.0"), or "" if the system does not tell. */
@Suppress("DEPRECATION")
private fun appVersionName(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
} catch (_: Exception) {
    ""
}
