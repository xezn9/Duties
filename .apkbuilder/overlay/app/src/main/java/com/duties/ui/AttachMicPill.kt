package com.duties.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * AttachMicPill.kt — the clip button (picture / video) and the mic button of the writing bar as ONE button on ONE card.
 *
 * Nothing typed:  [ mic | clip ]   a pill with both buttons.
 * A letter typed: [ clip ]         the mic goes and the pill shrinks to a circle.
 * The letter deleted: the pill grows again and the mic comes back.
 *
 * The motion is the UPDATED, frame-by-frame copy of the "Edit" <-> "Done" button (EditDoneToolbar.kt). Every number
 * below (springs, delays, durations, peak scale, blur, colours) is taken from that file WITHOUT any change.
 * Mapping: "تحرير" pill = the wide pill with the mic, the round tick button = the circle with the clip.
 *
 *  - WIDTH   spring (zeta 0.6, stiffness 400): overshoots the target a little and settles.
 *  - PULSE   scale goes linearly to x1.19 in 100 ms, then spring (zeta 0.6, stiffness 200, start velocity 0) back to 1.
 *  - COLOUR  after 30 ms, spring (zeta 1, stiffness 625) between the pill colour and the app colour.
 *  - CONTENT the mic that leaves fades in 40 ms (after 10 ms) with a blur; the one that comes in appears after 160 ms
 *            over 60 ms and sharpens out of the blur.
 *  - PRESS   while a finger is down the colour opens a little (90 ms in, spring zeta 1 / stiffness 500 out).
 *
 * The neighbour button + liquid neck of the video are not here: the writing bar has no button next to the pill
 * (the text field simply gives the room, it is the "neighbour" that moves aside).
 */

private val SLOT = 40.dp

/**
 * How much slower than the original (EditDoneToolbar.kt) the pill moves: 1 = the original speed, 1.5 = one and a half times
 * slower. Durations and delays are multiplied by it and the springs get a softer stiffness (stiffness / slowdown^2 makes a
 * spring take [SLOWDOWN] times longer with the same bounce). Change only this number to make it faster / slower.
 */
private const val SLOWDOWN = 1.6f

private fun slowMs(ms: Int): Int = (ms * SLOWDOWN).toInt()
private fun slowK(stiffness: Float): Float = stiffness / (SLOWDOWN * SLOWDOWN)

// ---- numbers of EditDoneToolbar.kt (the shapes of the motion are unchanged; the time is stretched by SLOWDOWN) ----
private const val EDIT_BLUR_PX = 9f          // max blur while the content is swapped (px on a 1080 wide screen)
private const val EDIT_PEAK_SCALE = 1.19f

/** true = the pill takes the app colour when it is the circle (like the pink tick button of the video). */
private const val EDIT_ACCENT_WHEN_CIRCLE = true

/** Linear mix in sRGB (the video's way; the ready lerp mixes in Oklab). */
private fun mixSrgb(a: Color, b: Color, f: Float): Color = Color(
    red = a.red + (b.red - a.red) * f,
    green = a.green + (b.green - a.green) * f,
    blue = a.blue + (b.blue - a.blue) * f,
    alpha = a.alpha + (b.alpha - a.alpha) * f
)

/**
 * [micOn] = the mic is separate (true) or gone, the pill is only the clip button (false).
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
    val density = LocalDensity.current
    val u = LocalConfiguration.current.screenWidthDp * density.density / 1080f   // 1 on a 1080 wide screen

    // animated values (like EditDoneToolbar: isEditing = !micOn)
    val wide = remember { Animatable(if (micOn) 1f else 0f) }          // 1 = pill with both buttons .. 0 = circle
    val scale = remember { Animatable(1f) }
    val tint = remember { Animatable(if (micOn) 0f else 1f) }          // 0 = pill colour .. 1 = app colour
    val micAlpha = remember { Animatable(if (micOn) 1f else 0f) }
    val press = remember { Animatable(0f) }

    var pressed by remember { mutableStateOf(false) }
    val started = remember { booleanArrayOf(false) }

    // press effect (opens the colour a little)
    LaunchedEffect(pressed) {
        if (pressed) press.animateTo(1f, tween(durationMillis = 90, easing = LinearOutSlowInEasing))
        else press.animateTo(0f, spring(dampingRatio = 1f, stiffness = 500f))
    }

    // the main animation when it toggles (it does not run on the first show)
    LaunchedEffect(micOn) {
        if (!started[0]) {
            started[0] = true
            return@LaunchedEffect
        }
        coroutineScope {
            launch {
                wide.animateTo(
                    if (micOn) 1f else 0f,
                    spring(dampingRatio = 0.6f, stiffness = slowK(400f))
                )
            }
            launch {
                scale.animateTo(EDIT_PEAK_SCALE, tween(durationMillis = slowMs(100), easing = LinearEasing))
                scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = slowK(200f)), initialVelocity = 0f)
            }
            launch {
                delay(slowMs(30).toLong())
                tint.animateTo(
                    if (micOn) 0f else 1f,
                    spring(dampingRatio = 1f, stiffness = slowK(625f))
                )
            }
            launch {
                if (micOn) {
                    micAlpha.animateTo(1f, tween(durationMillis = slowMs(60), delayMillis = slowMs(160), easing = LinearEasing))
                } else {
                    micAlpha.animateTo(0f, tween(durationMillis = slowMs(40), delayMillis = slowMs(10), easing = LinearEasing))
                }
            }
        }
    }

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
    val circleFill = if (EDIT_ACCENT_WHEN_CIRCLE) accent.copy(alpha = if (dark) 0.85f else 0.75f) else baseFill
    val fill = mixSrgb(circleFill, baseFill, 1f - tint.value)
    val width = lerp(SLOT, SLOT * 2, wide.value).coerceAtLeast(SLOT * 0.85f)

    Box(
        modifier
            .width(width)
            .height(SLOT)
            // watches the finger without taking it: the mic hold and the clip tap work as before
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        pressed = ev.changes.any { it.pressed }
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(CircleShape)
            .background(fill, CircleShape)
            .drawBehind {
                // the colour opens a little while pressed
                if (press.value > 0f) {
                    drawRect(
                        if (dark) Color.White.copy(alpha = 0.18f * press.value)
                        else Color.Black.copy(alpha = 0.07f * press.value)
                    )
                }
            }
            .border(0.8.dp, ring, CircleShape)
    ) {
        // the row is always two slots wide; the pill is only a window on it (the clip button is at the END and stays put).
        // wrapContentWidth(End, unbounded) pins the row to the end edge even when the pill is narrower than the row.
        Row(
            Modifier
                .fillMaxHeight()
                .wrapContentWidth(Alignment.End, unbounded = true)
        ) {
            // ---- the mic: fades with a blur (alpha + blur only, like the text of the video)
            Box(
                Modifier
                    .size(SLOT)
                    .graphicsLayer {
                        alpha = micAlpha.value
                        renderEffect = blurEffect(EDIT_BLUR_PX * u * (1f - micAlpha.value))
                    },
                contentAlignment = Alignment.Center
            ) {
                if (micOn || micAlpha.value > 0.01f) mic()
            }
            // ---- the clip button
            Box(
                Modifier.size(SLOT),
                contentAlignment = Alignment.Center
            ) { attach() }
        }
    }
}
