package com.duties.ui

import android.content.Context
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.offset
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Rect
import android.graphics.Bitmap
import com.google.firebase.auth.FirebaseAuth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.kyant.backdrop.Backdrop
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
fun AboutScreen(
    dark: Boolean,
    onClose: () -> Unit,
    /** My name and photo: they are used by the support chat ("الدعم والشكاوي"). */
    senderName: String = "",
    myPhoto: Bitmap? = null
) {
    val context = LocalContext.current
    val fg = if (dark) Color.White else Color(0xFF101114)
    val ios = AppStyle.ios27
    val accent = AppAccent.pick(Color(0xFF0A84FF))
    val version = remember { appVersionName(context) }

    // the support chat (a chat with the app itself): it opens over this page and closes back into it
    val supportScope = rememberCoroutineScope()
    var supportTarget by remember { mutableStateOf<ChatTarget?>(null) }
    var supportOpen by remember { mutableStateOf(false) }
    val openSupport: () -> Unit = go@{
        val u = FirebaseAuth.getInstance().currentUser?.uid ?: return@go
        if (supportTarget != null) return@go
        supportScope.launch {
            SupportChat.ensureRoom(u)
            if (supportTarget == null) {
                supportTarget = ChatTarget(SupportChat.channel(context, u), Rect.Zero) { null }
                supportOpen = true
            }
        }
    }

    val glassBackdrop = rememberLayerBackdrop()
    val dots = rememberDotsState()
    val origin = LocalPushOrigin.current
    LaunchedEffect(Unit) { dots.playWave(origin) }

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

    Box(Modifier.fillMaxSize().dotsTouch(dots)) {
        Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
            DotBackground(dots, dark)
        }
        // ONE page: the header is the first thing inside the scrolling column, so it rises with everything else.
        // (verticalScroll comes before the paddings, so the content slides under the status bar instead of being cut.)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---- header: close + title (part of the page)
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

            // ---- "الدعم والشكاوي": the first thing under the header, opens a chat with the app itself
            Spacer(Modifier.height(16.dp))
            Emerge(delayMs = 120, modifier = Modifier.fillMaxWidth()) {
                SupportButton(dark = dark, fg = fg, backdrop = glassBackdrop, onClick = openSupport)
            }

            Spacer(Modifier.height(24.dp))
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

            // ---- about card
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

            // ---- the features, one card each
            Spacer(Modifier.height(30.dp))
            Emerge(delayMs = 940, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    BasicText(
                        stringResource(R.string.about_features_title),
                        style = TextStyle(color = fg, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        stringResource(R.string.about_features_sub),
                        style = TextStyle(color = AppStyle.secondaryText(dark), fontSize = 15.sp)
                    )
                }
            }
            features.forEachIndexed { i, (title, body) ->
                Spacer(Modifier.height(12.dp))
                Emerge(delayMs = 1000 + i * 70, modifier = Modifier.fillMaxWidth()) {
                    AboutFeatureCard(
                        index = i,
                        title = title,
                        body = body,
                        fg = fg,
                        dark = dark,
                        backdrop = glassBackdrop
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        // the support chat covers this page (same chat as every other one: pictures, videos, voice messages)
        ChatMorph(
            target = supportTarget,
            open = supportOpen,
            dark = dark,
            uid = FirebaseAuth.getInstance().currentUser?.uid ?: "local",
            senderName = senderName.ifBlank { "User" },
            myPhoto = myPhoto,
            channels = null,
            onClose = { supportOpen = false },
            onDismissed = { supportTarget = null }
        )
    }
}

private val SUPPORT_LOOK = FeatureLook(R.drawable.ic_chat, Color(0xFF30D158), Color(0xFF00C7BE))

/** The "الدعم والشكاوي" button: a glass card with a green chat badge. */
@Composable
private fun SupportButton(dark: Boolean, fg: Color, backdrop: Backdrop, onClick: () -> Unit) {
    val look = SUPPORT_LOOK
    val shape = RoundedCornerShape(26.dp)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 400f),
        label = "supportPress"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidCard(backdrop, shape, dark, borderColor = look.from.copy(alpha = 0.35f))
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(look.from.copy(alpha = if (dark) 0.20f else 0.13f), look.to.copy(alpha = 0.03f))
                )
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() }
                )
            }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FeatureBadge(look, 48.dp, 24.dp, RoundedCornerShape(16.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                stringResource(R.string.support_button_title),
                style = TextStyle(color = fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                stringResource(R.string.support_button_sub),
                style = TextStyle(color = AppStyle.secondaryText(dark), fontSize = 13.sp)
            )
        }
    }
}

/** The look of one feature: its icon and the two colors of its gradient. Every card has its own. */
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

/** A gradient badge with the feature's icon (white, with a lit edge). */
@Composable
private fun FeatureBadge(look: FeatureLook, size: Dp, iconSize: Dp, shape: Shape) {
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(look.from, look.to)))
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.05f))),
                shape
            ),
        contentAlignment = Alignment.Center
    ) { GlyphIcon(look.icon, Color.White, iconSize) }
}

/** The number of the feature, drawn in its own color ("01", "02", ...). */
@Composable
private fun FeatureNumber(number: Int, look: FeatureLook, size: TextUnit, alpha: Float) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BasicText(
            "%02d".format(number),
            style = TextStyle(
                brush = Brush.linearGradient(listOf(look.from.copy(alpha = alpha), look.to.copy(alpha = alpha))),
                fontSize = size,
                fontWeight = FontWeight.Black
            )
        )
    }
}

@Composable
private fun FeatureBody(text: String, fg: Color) {
    BasicText(
        text,
        style = TextStyle(
            color = fg.copy(alpha = 0.74f),
            fontSize = 15.sp,
            lineHeight = 24.sp,
            textAlign = TextAlign.Start
        )
    )
}

/**
 * One feature card. Every card has its own colors and icon, and the layout changes every card (four layouts):
 *  0. a banner: a gradient strip on top with the icon (big and faint behind) and the title in white,
 *  1. a side badge: a rounded-square gradient badge beside the text,
 *  2. a hero: a big round badge with a huge faint number opposite it,
 *  3. a watermark: the card is tinted and a giant faint icon sits in its corner.
 */
@Composable
private fun AboutFeatureCard(
    index: Int,
    title: String,
    body: String,
    fg: Color,
    dark: Boolean,
    backdrop: Backdrop
) {
    val look = FEATURE_LOOKS[index % FEATURE_LOOKS.size]
    val number = index + 1
    val shape = RoundedCornerShape(28.dp)
    val tint = Brush.linearGradient(
        listOf(look.from.copy(alpha = if (dark) 0.20f else 0.13f), look.to.copy(alpha = 0.03f))
    )
    Box(
        Modifier
            .fillMaxWidth()
            .liquidCard(backdrop, shape, dark, borderColor = look.from.copy(alpha = 0.35f))
            .clip(shape)
            .background(tint)
    ) {
        when (index % 4) {
            0 -> Column(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(88.dp)
                        .background(Brush.linearGradient(listOf(look.from, look.to)))
                ) {
                    GlyphIcon(
                        look.icon, Color.White.copy(alpha = 0.22f), 120.dp,
                        Modifier.align(Alignment.CenterEnd).offset(x = 22.dp)
                    )
                    Row(
                        Modifier.align(Alignment.CenterStart).padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlyphIcon(look.icon, Color.White, 28.dp)
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            title,
                            style = TextStyle(color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) { FeatureBody(body, fg) }
            }

            1 -> Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
                FeatureBadge(look, 54.dp, 26.dp, RoundedCornerShape(18.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            title,
                            modifier = Modifier.weight(1f),
                            style = TextStyle(color = fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        )
                        FeatureNumber(number, look, 14.sp, 0.9f)
                    }
                    Spacer(Modifier.height(6.dp))
                    FeatureBody(body, fg)
                }
            }

            2 -> Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FeatureBadge(look, 64.dp, 30.dp, CircleShape)
                    Spacer(Modifier.weight(1f))
                    FeatureNumber(number, look, 46.sp, 0.40f)
                }
                Spacer(Modifier.height(14.dp))
                BasicText(
                    title,
                    style = TextStyle(color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.height(6.dp))
                FeatureBody(body, fg)
            }

            else -> {
                GlyphIcon(
                    look.icon, look.from.copy(alpha = 0.13f), 160.dp,
                    Modifier.align(Alignment.BottomEnd).offset(x = 34.dp, y = 34.dp)
                )
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FeatureBadge(look, 42.dp, 21.dp, CircleShape)
                        Spacer(Modifier.width(12.dp))
                        BasicText(
                            title,
                            modifier = Modifier.weight(1f),
                            style = TextStyle(color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        )
                        FeatureNumber(number, look, 16.sp, 0.9f)
                    }
                    Spacer(Modifier.height(10.dp))
                    FeatureBody(body, fg)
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
