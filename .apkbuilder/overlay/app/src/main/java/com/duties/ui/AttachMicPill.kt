package com.duties.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.graphics.lerp as colorLerp

/*
 * AttachMicPill.kt — the clip button (picture / video) and the mic button of the writing bar as ONE button on ONE card.
 *
 * Nothing typed:  [ mic | clip ]   a pill with both buttons.
 * A letter typed: [ clip ]         the mic melts INTO the clip button and becomes part of it (the pill shrinks to a circle).
 * The letter deleted: the mic comes back out of the clip button and the pill grows again.
 *
 * This is a second copy of the motion of the "Edit" button of the reference video (the "تحرير" pill <-> the round tick
 * button). What that motion is made of, frame by frame, and where it is here:
 *
 *   1. WIDTH   the card changes its width with a bouncy spring: it overshoots the final width by a few percent and
 *              settles (the pill is wider than "تحرير" for a moment, the circle is a little smaller than the tick button).
 *   2. BULGE   while it is moving the card is also a bit TALLER (soft, jelly-like): the height swells at the middle of
 *              the move and goes back at the end.
 *   3. BLUR    the content is never swapped hard: what goes blurs out while it shrinks and fades, what comes sharpens
 *              out of a blur. The content that stays is blurred and dimmed for a moment too, and gulps once.
 *   4. TINT    in the middle of the move the card takes a muddy mix colour (pink -> maroon -> dark in the video);
 *              here the card is tinted with the app colour and it goes back to normal at the end.
 */

private val SLOT = 40.dp

/** Speed / bounce of the move (the whole animation is driven by one spring). */
private const val MERGE_STIFFNESS = 140f
private const val MERGE_DAMPING = 0.70f

/** 0 -> 1 -> 0 while [f] goes 0 -> 1: the "middle of the move" curve that drives the bulge / gulp / tint / blur. */
private fun mid(f: Float): Float = sin(PI.toFloat() * f.coerceIn(0f, 1f))

/**
 * [micOn] = the mic is separate (true) or merged into the clip button (false).
 * [mic] stays composed while it moves (and while [micOn] is true), so the hold gesture of the mic is never cut.
 * The pill grows from the clip button toward the start side: the clip button does not move.
 */
@Composable
internal fun AttachMicPill(
    micOn: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    mic: @Composable () -> Unit,
    attach: @Composable () -> Unit
) {
    // 1 = both buttons, 0 = only the clip button. Under-damped spring: it goes past the target and comes back,
    // like the edit button of the video (a few % overshoot). Soft stiffness = a slower, smoother move (~0.6 s).
    // To make it faster raise MERGE_STIFFNESS (e.g. 220), slower: lower it (e.g. 100); MERGE_DAMPING < 1 = bouncier.
    val frac by animateFloatAsState(
        targetValue = if (micOn) 1f else 0f,
        animationSpec = spring(dampingRatio = MERGE_DAMPING, stiffness = MERGE_STIFFNESS),
        label = "micMerge"
    )
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ios = AppStyle.ios27
    val accent = AppAccent.pick(Color(0xFFFF9A2E))
    val baseFill = when {
        ios -> AppStyle.button(dark)
        dark -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.65f)
    }
    val ring: Brush = when {
        ios -> AppStyle.buttonRing(dark)
        else -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.08f)))
    }
    // the card takes a little of the app colour in the middle of the move and gives it back at the end
    val fill = colorLerp(baseFill, accent.copy(alpha = if (dark) 0.55f else 0.35f), 0.22f * mid(frac))
    val width = lerp(SLOT, SLOT * 2, frac).coerceAtLeast(SLOT * 0.85f)

    Box(
        modifier
            .width(width)
            .height(SLOT)
            .graphicsLayer {
                // the jelly bulge: taller in the middle of the move (and a hair narrower in its content, see below)
                scaleY = 1f + 0.10f * mid(frac)
            }
            .clip(CircleShape)
            .background(fill, CircleShape)
            .border(0.8.dp, ring, CircleShape)
    ) {
        // the row is always two slots wide; the pill is only a window on it (the clip button is at the END and stays put).
        // wrapContentWidth(End, unbounded) pins the row to the end edge even when the pill is narrower than the row.
        // (requiredWidth does NOT: it centres the row in the pill, so the clip button slid half out of the circle.)
        Row(
            Modifier
                .fillMaxHeight()
                .wrapContentWidth(Alignment.End, unbounded = true)
        ) {
            // ---- the mic: it blurs and shrinks into the clip button when it goes, sharpens and grows when it comes back
            Box(
                Modifier
                    .size(SLOT)
                    .graphicsLayer {
                        val f = frac.coerceIn(0f, 1f)
                        val shown = seg(f, 0.25f, 0.95f)
                        alpha = shown
                        val k = 0.40f + 0.60f * shown
                        // keep the icon round while the card bulges (cancel the vertical swell of the card)
                        scaleX = k
                        scaleY = k / (1f + 0.10f * mid(frac))
                        // it comes out of / goes into the clip button: a shift toward it
                        translationX = (1f - shown) * 16.dp.toPx() * (if (rtl) 1f else -1f)
                        // heavy blur at the start of the move, gone when it is fully there
                        renderEffect = blurEffect(14.dp.toPx() * (1f - seg(f, 0.10f, 0.90f)))
                    },
                contentAlignment = Alignment.Center
            ) {
                if (micOn || frac > 0.01f) mic()
            }
            // ---- the clip button: it gulps once, and is blurred + dimmed for a moment (like "تحرير" in the video)
            Box(
                Modifier
                    .size(SLOT)
                    .graphicsLayer {
                        val m = mid(frac)
                        val g = 1f + 0.12f * m
                        scaleX = g
                        scaleY = g / (1f + 0.10f * m)
                        alpha = 1f - 0.30f * m
                        renderEffect = blurEffect(4.dp.toPx() * m)
                    },
                contentAlignment = Alignment.Center
            ) { attach() }
        }
    }
}
