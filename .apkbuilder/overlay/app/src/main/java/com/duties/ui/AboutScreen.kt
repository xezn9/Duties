package com.duties.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min

/**
 * "About the app" page. It grows out of its row in the settings (PushStack, like the theme page) and its parts
 * come out of the same point (Emerge). Inside:
 *
 *  - the app icon (iOS squircle). It pops in with a spring, a ring of light spreads from it, a soft glow breathes
 *    behind it, a shine sweeps across it from time to time and it floats gently. It is also alive under the finger:
 *    it tilts in 3D toward the touch, shrinks a little and a light follows the finger.
 *  - the name, whose letters rise one after another out of the blur, and the tagline,
 *  - the version pill and a card with a short description of the app.
 *
 * It follows the app style: the iOS 27 style has the flat card and the big title (see [AppStyle]); the liquid style
 * keeps the dotted background and the glass.
 */
@Composable
fun AboutScreen(dark: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val fg = if (dark) Color.White else Color(0xFF101114)
    val ios = AppStyle.ios27
    val accent = AppAccent.pick(Color(0xFF0A84FF))
    val version = remember { appVersionName(context) }

    val glassBackdrop = rememberLayerBackdrop()
    val dots = rememberDotsState()
    val origin = LocalPushOrigin.current
    LaunchedEffect(Unit) { dots.playWave(origin) }

    Box(Modifier.fillMaxSize().dotsTouch(dots)) {
        Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
            DotBackground(dots, dark)
        }
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // ---- top bar: close + title
            Emerge(delayMs = 40, modifier = Modifier.fillMaxWidth()) {
                if (ios) {
                    IosPageHeader(
                        dark = dark,
                        backdrop = glassBackdrop,
                        title = stringResource(R.string.about_title),
                        subtitle = stringResource(R.string.about_subtitle),
                        onClose = onClose
                    )
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        MenuGlassButton(
                            backdrop = glassBackdrop,
                            dark = dark,
                            modifier = Modifier.size(48.dp),
                            horizontalPadding = 0.dp,
                            onClick = onClose
                        ) { GlyphIcon(R.drawable.ic_close, menuInk(dark), 22.dp) }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            BasicText(
                                stringResource(R.string.about_title),
                                style = TextStyle(color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            )
                            BasicText(
                                stringResource(R.string.about_subtitle),
                                style = TextStyle(color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
                            )
                        }
                    }
                }
            }

            // ---- the content sits in the middle of what is left of the page; on a small screen it scrolls
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val minHeight = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = minHeight),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(8.dp))
                        AboutIcon(accent)
                        Spacer(Modifier.height(10.dp))

                        AboutTitle(stringResource(R.string.app_name), fg, startDelay = 420)
                        Spacer(Modifier.height(4.dp))
                        Emerge(delayMs = 700) {
                            BasicText(
                                stringResource(R.string.about_tagline),
                                style = TextStyle(
                                    color = AppStyle.secondaryText(dark),
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center
                                )
                            )
                        }

                        if (version.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            Emerge(delayMs = 780) {
                                BasicText(
                                    stringResource(R.string.about_version, version),
                                    modifier = Modifier
                                        .liquidCard(glassBackdrop, CircleShape, dark)
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    style = TextStyle(
                                        color = fg.copy(alpha = 0.85f),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }
                        }

                        Spacer(Modifier.height(26.dp))
                        Emerge(delayMs = 860, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .liquidCard(glassBackdrop, RoundedCornerShape(30.dp), dark)
                                    .padding(horizontal = 20.dp, vertical = 18.dp)
                            ) {
                                BasicText(
                                    stringResource(R.string.about_desc_title),
                                    style = TextStyle(color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                )
                                Spacer(Modifier.height(10.dp))
                                BasicText(
                                    stringResource(R.string.about_desc),
                                    style = TextStyle(
                                        color = fg.copy(alpha = 0.78f),
                                        fontSize = 16.sp,
                                        lineHeight = 26.sp,
                                        textAlign = TextAlign.Start
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

/**
 * The app icon: a squircle (the corner radius of an iOS icon is 22.37 % of its size) that
 *  - pops in with a spring (scale, small turn and sharpening out of a blur), then a ring of light spreads from it,
 *  - floats up and down, with a glow that breathes behind it and a shine that sweeps across it every few seconds,
 *  - tilts in 3D toward the finger while it is touched, with a light under the finger.
 */
@Composable
private fun AboutIcon(accent: Color) {
    val iconSize = 136.dp
    val shape = RoundedCornerShape(iconSize * 0.2237f)

    // entrance
    val pop = remember { Animatable(0f) }
    val ring = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(180)
        launch {
            delay(260)
            ring.animateTo(1f, tween(1500, easing = EXPO_OUT))
        }
        pop.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 170f))
    }

    // always moving: float, breathing glow, shine (it waits most of the time and then sweeps once)
    val inf = rememberInfiniteTransition(label = "aboutIcon")
    val bob by inf.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob"
    )
    val glow by inf.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow"
    )
    val sheen by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 7000
                0f at 0
                0f at 900 using SETTLE
                1f at 2200
                1f at 7000
            }
        ),
        label = "sheen"
    )

    // the finger: where it is on the icon, from -1 to 1 on both axes (null = not touched)
    var touch by remember { mutableStateOf<Offset?>(null) }
    val tiltSpring = spring<Float>(dampingRatio = 0.45f, stiffness = 260f)
    val tx by animateFloatAsState(touch?.x ?: 0f, tiltSpring, label = "tiltX")
    val ty by animateFloatAsState(touch?.y ?: 0f, tiltSpring, label = "tiltY")
    val press by animateFloatAsState(
        targetValue = if (touch != null) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 380f),
        label = "press"
    )

    Box(Modifier.size(iconSize * 1.5f), contentAlignment = Alignment.Center) {
        // glow + the ring of light
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val base = iconSize.toPx() / 2f
            val p = pop.value.coerceIn(0f, 1f)
            val glowR = base * 1.9f
            drawCircle(
                Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.36f * glow * p), Color.Transparent),
                    center = c, radius = glowR
                ),
                radius = glowR, center = c
            )
            val r = ring.value
            if (r > 0.001f && r < 0.999f) {
                val k = 1f - r
                drawCircle(
                    accent.copy(alpha = 0.6f * k * k),
                    radius = base * (1.05f + 1.0f * r),
                    center = c,
                    style = Stroke(width = (1f + 3f * k) * density)
                )
            }
        }

        // the icon itself
        Box(
            Modifier
                .size(iconSize)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun norm(p: Offset) = Offset(
                            (p.x / size.width * 2f - 1f).coerceIn(-1.2f, 1.2f),
                            (p.y / size.height * 2f - 1f).coerceIn(-1.2f, 1.2f)
                        )
                        touch = norm(down.position)
                        do {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id }
                            if (c != null && c.pressed) touch = norm(c.position)
                        } while (event.changes.any { it.pressed })
                        touch = null
                    }
                }
                .graphicsLayer {
                    val p = pop.value
                    val s = (0.35f + 0.65f * p) * press
                    scaleX = s
                    scaleY = s
                    alpha = (p * 2.2f).coerceIn(0f, 1f)
                    translationY = bob * 4.dp.toPx()
                    rotationZ = (1f - p) * -14f
                    rotationY = tx * 16f
                    rotationX = -ty * 16f
                    cameraDistance = 14f * density
                    renderEffect = blurEffect(20.dp.toPx() * (1f - p.coerceIn(0f, 1f)))
                }
                .clip(shape)
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    // the shine: a diagonal band of light crossing the icon
                    if (sheen > 0f && sheen < 1f) {
                        val x = -w * 0.5f + w * 2.0f * sheen
                        drawRect(
                            Brush.linearGradient(
                                colorStops = arrayOf(
                                    0f to Color.Transparent,
                                    0.5f to Color.White.copy(alpha = 0.40f),
                                    1f to Color.Transparent
                                ),
                                start = Offset(x, 0f),
                                end = Offset(x + w * 0.45f, w * 0.45f)
                            )
                        )
                    }
                    // the light under the finger
                    val k = min(1f, hypot(tx, ty))
                    if (k > 0.02f) {
                        val c = Offset((0.5f + tx * 0.5f) * w, (0.5f + ty * 0.5f) * size.height)
                        drawCircle(
                            Brush.radialGradient(
                                listOf(Color.White.copy(alpha = 0.22f * k), Color.Transparent),
                                center = c, radius = w * 0.7f
                            ),
                            radius = w * 0.7f, center = c
                        )
                    }
                }
        ) {
            Image(
                painter = painterResource(R.drawable.about_app_icon),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            // the thin lit edge of an iOS icon: bright on top, faint at the bottom
            Box(
                Modifier
                    .fillMaxSize()
                    .border(
                        1.2.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.06f))),
                        shape
                    )
            )
        }
    }
}

/**
 * The name of the app: each letter rises out of the blur, one after another.
 * The row is left-to-right, otherwise the page (right-to-left) would write the name backwards.
 */
@Composable
private fun AboutTitle(text: String, color: Color, startDelay: Int) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row {
            text.forEachIndexed { i, ch ->
                val a = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    delay(startDelay + i * 60L)
                    a.animateTo(1f, tween(650, easing = SETTLE))
                }
                BasicText(
                    ch.toString(),
                    modifier = Modifier.graphicsLayer {
                        val t = a.value
                        alpha = (t * 1.6f).coerceIn(0f, 1f)
                        translationY = (1f - t) * 18.dp.toPx()
                        val s = 0.8f + 0.2f * t
                        scaleX = s
                        scaleY = s
                        renderEffect = blurEffect(12.dp.toPx() * (1f - t))
                    },
                    style = TextStyle(color = color, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                )
            }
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
