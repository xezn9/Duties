package com.duties.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * IosMenu.kt — the iOS 27 menu card (used by the search button of Home and the bell button of the settings page
 * when the app style is iOS 27; the liquid style keeps its slow gooey morph).
 *
 * It is a flat rounded card that hangs below its button and grows OUT of the button with one quick spring
 * (about 0.25 s, no goo / blur / glass stages), a soft scrim behind it, and it shrinks back into the button when it
 * closes (0.17 s). Concentric corners like iOS: the card radius is bigger than the button's.
 */

/** Corner radius of the card (the round buttons are 48dp). */
internal val IOS_CARD_RADIUS = 30.dp

/** Space between the button and the card. */
private val IOS_CARD_GAP = 10.dp

/** Space between the card and the edge of the screen. */
private val IOS_CARD_MARGIN = 12.dp

/**
 * @param anchor the button the card grows out of (screen coordinates, e.g. `morph.buttonBounds`)
 * @param anchorOnRight the button is at the RIGHT side of the screen: the card is aligned to the right (else to the left)
 * @param maxWidth the card is this wide at most (default: the whole width minus the margins)
 * @param maxHeight the card is this high at most (default: down to the bottom of the screen / the keyboard)
 * @param fixedHeight true = always exactly the biggest height (a search card whose list changes); false = wraps its content
 * @param avoidKeyboard the card stops above the keyboard
 */
@Composable
internal fun IosPopover(
    visible: Boolean,
    dark: Boolean,
    anchor: Rect,
    anchorOnRight: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = Dp.Unspecified,
    maxHeight: Dp = Dp.Unspecified,
    fixedHeight: Boolean = false,
    avoidKeyboard: Boolean = false,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            // one quick spring: lands in ~0.25 s with a very small overshoot
            progress.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 900f))
        } else {
            progress.animateTo(0f, tween(170, easing = FastOutLinearInEasing))
            shown = false
        }
    }
    if (!shown) return

    val density = LocalDensity.current
    val margin = with(density) { IOS_CARD_MARGIN.toPx() }
    val gap = with(density) { IOS_CARD_GAP.toPx() }
    val ime = if (avoidKeyboard) WindowInsets.ime.getBottom(density).toFloat() else 0f
    var origin by remember { mutableStateOf<Offset?>(null) }
    var layerSize by remember { mutableStateOf(IntSize.Zero) }
    val shape = RoundedCornerShape(IOS_CARD_RADIUS)

    // the geometry is in absolute pixels: the layer is laid out LTR (the content is switched back to RTL inside)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    origin = it.positionInRoot()
                    layerSize = it.size
                }
                // covers the page below; a tap outside the card closes it
                .pointerInput(Unit) { detectTapGestures { if (visible) onDismiss() } }
        ) {
            // the soft dark veil behind the card
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = if (dark) 0.42f else 0.20f))
            )

            val o = origin
            if (o != null && layerSize.width > 0 && anchor.width > 0f) {
                val a = Rect(anchor.left - o.x, anchor.top - o.y, anchor.right - o.x, anchor.bottom - o.y)
                val layerW = layerSize.width.toFloat()
                val layerH = layerSize.height.toFloat()
                val wanted = if (maxWidth == Dp.Unspecified) Float.MAX_VALUE else with(density) { maxWidth.toPx() }
                val cardW = min(layerW - 2f * margin, wanted)
                val align = with(density) { 8.dp.toPx() }
                val left = if (anchorOnRight) {
                    ((a.right + align).coerceAtMost(layerW - margin) - cardW).coerceAtLeast(margin)
                } else {
                    (a.left - align).coerceAtLeast(margin).coerceAtMost(layerW - margin - cardW)
                }
                val top = a.bottom + gap
                val room = (layerH - ime - margin - top).coerceAtLeast(with(density) { 140.dp.toPx() })
                val cap = if (maxHeight == Dp.Unspecified) room else min(room, with(density) { maxHeight.toPx() })
                val capDp = with(density) { cap.toDp() }

                Box(
                    Modifier
                        .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                        .width(with(density) { cardW.toDp() })
                        .then(if (fixedHeight) Modifier.height(capDp) else Modifier.heightIn(max = capDp))
                        .graphicsLayer {
                            val p = progress.value
                            val s = 0.16f + 0.84f * p
                            scaleX = s
                            scaleY = s
                            alpha = (p * 2.6f).coerceIn(0f, 1f)
                            // it grows out of the button (which is above the card, so the pivot is above it)
                            transformOrigin = TransformOrigin(
                                (a.center.x - left) / size.width.coerceAtLeast(1f),
                                (a.center.y - top) / size.height.coerceAtLeast(1f)
                            )
                            shadowElevation = 24.dp.toPx() * p.coerceIn(0f, 1f)
                            this.shape = shape
                            clip = false
                            ambientShadowColor = Color.Black
                            spotShadowColor = Color.Black
                        }
                        .iosSurface(shape, AppStyle.dialog(dark), AppStyle.buttonRing(dark))
                        .clip(shape)
                        // taps on the card never close it
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    Box(
                        Modifier.graphicsLayer { alpha = ((progress.value - 0.18f) / 0.45f).coerceIn(0f, 1f) }
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { content() }
                    }
                }
            }
        }
    }
}
