package com.duties.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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

/*
 * AttachMicPill.kt — the clip button (picture / video) and the mic button of the writing bar as ONE button on ONE card.
 *
 * Nothing typed:  [ mic | clip ]   a pill with both buttons.
 * A letter typed: [ clip ]         the mic melts INTO the clip button and becomes part of it (the pill shrinks to a circle).
 * The letter deleted: the mic comes back out of the clip button and the pill grows again.
 *
 * The motion is the one of the "Edit" button of the reference video: the card changes its width with a soft spring (it
 * overshoots a little and settles), the content that goes blurs out while it shrinks and sharpens while it comes back,
 * and the button that stays gulps once while the other one is swallowed / given back.
 */

private val SLOT = 40.dp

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
    // 1 = both buttons, 0 = only the clip button. The spring overshoots a little, like the edit button of the video
    val frac by animateFloatAsState(
        targetValue = if (micOn) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "micMerge"
    )
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ios = AppStyle.ios27
    val fill = when {
        ios -> AppStyle.button(dark)
        dark -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.65f)
    }
    val ring: Brush = when {
        ios -> AppStyle.buttonRing(dark)
        else -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.08f)))
    }
    val width = lerp(SLOT, SLOT * 2, frac).coerceAtLeast(SLOT * 0.85f)

    Box(
        modifier
            .width(width)
            .height(SLOT)
            .clip(CircleShape)
            .background(fill, CircleShape)
            .border(0.8.dp, ring, CircleShape)
    ) {
        // the row is always two slots wide; the pill is only a window on it (the clip button is at the END and stays put)
        Row(
            Modifier
                .requiredWidth(SLOT * 2)
                .fillMaxHeight()
                .align(Alignment.CenterEnd)
        ) {
            // ---- the mic: it blurs and shrinks into the clip button when it goes, sharpens and grows when it comes back
            Box(
                Modifier
                    .size(SLOT)
                    .graphicsLayer {
                        val f = frac.coerceIn(0f, 1f)
                        val shown = seg(f, 0.30f, 0.95f)
                        alpha = shown
                        val k = 0.45f + 0.55f * shown
                        scaleX = k
                        scaleY = k
                        // it comes out of / goes into the clip button: a little shift toward it
                        translationX = (1f - shown) * 14.dp.toPx() * (if (rtl) 1f else -1f)
                        renderEffect = blurEffect(10.dp.toPx() * (1f - seg(f, 0.15f, 0.9f)))
                    },
                contentAlignment = Alignment.Center
            ) {
                if (micOn || frac > 0.01f) mic()
            }
            // ---- the clip button: one small gulp while the mic is swallowed / given back
            Box(
                Modifier
                    .size(SLOT)
                    .graphicsLayer {
                        val g = 1f + 0.10f * sin(PI.toFloat() * frac.coerceIn(0f, 1f))
                        scaleX = g
                        scaleY = g
                    },
                contentAlignment = Alignment.Center
            ) { attach() }
        }
    }
}
