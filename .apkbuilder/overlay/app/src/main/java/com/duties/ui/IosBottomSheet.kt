package com.duties.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineStart
import com.duties.R
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * IosBottomSheet.kt — the iOS 27 bottom sheet that the chat menu (ChatMenuSheet.kt) and the chat background picker
 * (ChatBackgroundSheet.kt) share. It was moved here from ChatMenuSheet.kt without changing how it behaves:
 *
 *   - it comes up as a floating card (a little away from the edges) that covers about half of the screen;
 *   - drag it UP (by the grabber, the header or anywhere on it) and it grows to the full height, edge to edge, with
 *     the same spring as iOS; drag it down and it goes back to the half height; drag it down more (or fling it)
 *     and it closes. A tap on the dark area above it closes it too, and so does the Back button;
 *   - when the content is taller than the sheet it scrolls (finger up: the sheet grows first, then the content moves;
 *     finger down: the content goes back first, then the sheet goes down) — see the nested scroll below;
 *   - the content (header, cards...) is given by the caller; the grabber is drawn here.
 *
 * The sheet always has the iOS look (flat, solid): it does not change with the glass style of the app.
 */

/** The colors of the sheet and of what is inside it (the same ones in every sheet). */
internal object IosSheetColors {
    fun sheet(dark: Boolean): Color = if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    fun card(dark: Boolean): Color = if (dark) Color(0xFF2C2C2E) else Color.White
    fun fg(dark: Boolean): Color = if (dark) Color.White else Color(0xFF101114)
    fun sub(dark: Boolean): Color = if (dark) Color(0xFF8E8E93) else Color(0xFF6C6C70)
}

private val SHEET_RADIUS = 38.dp
private val SHEET_GAP = 9.dp           // the floating card is this far from the edges of the screen
private const val MEDIUM_TOP = 0.49f   // the half height: the top of the sheet is at this part of the screen height

/** Rounded at the top always; the bottom corners are round only while the sheet floats (they square off at full height). */
private class SheetShape(val floating: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { SHEET_RADIUS.toPx() }
        val b = r * floating()
        return Outline.Rounded(
            RoundRect(
                left = 0f, top = 0f, right = size.width, bottom = size.height,
                topLeftCornerRadius = CornerRadius(r),
                topRightCornerRadius = CornerRadius(r),
                bottomRightCornerRadius = CornerRadius(b),
                bottomLeftCornerRadius = CornerRadius(b)
            )
        )
    }
}

/** The round X at the end of the header of a sheet. */
@Composable
internal fun SheetCloseButton(dark: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(AppStyle.dialogButton(dark))
            .border(0.8.dp, AppStyle.buttonRing(dark), CircleShape)
            .pointerInput(Unit) { detectTapGestures { onClick() } },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            colorFilter = ColorFilter.tint(IosSheetColors.fg(dark))
        )
    }
}

/**
 * [visible] = true opens it (it springs up), false closes it (it slides down). [onDismiss] is called when the person
 * closes it (a tap outside, Back, a drag down): the caller sets [visible] to false. [content] is what is inside the
 * sheet, under the grabber (it is laid out in a scrolling Column with 16.dp at the sides; it may be taller than the half
 * height: the rest comes in when the sheet grows, and when the sheet is full the content scrolls).
 */
@Composable
internal fun IosBottomSheet(
    visible: Boolean,
    dark: Boolean,
    onDismiss: () -> Unit,
    /** The top of the sheet at rest, as a part of the screen height (0.49 = half of the screen). Smaller = taller sheet. */
    mediumTop: Float = MEDIUM_TOP,
    /** Drawn inside the sheet, BEHIND the content (it does not scroll): a picture, a blurred image... */
    background: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (visible) shown = true }
    if (!shown) return

    val density = LocalDensity.current
    val sheetColor = IosSheetColors.sheet(dark)
    val fg = IosSheetColors.fg(dark)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val hidden = with(density) { maxHeight.toPx() }
        val full = WindowInsets.statusBars.getTop(density).toFloat() + with(density) { 10.dp.toPx() }
        val medium = hidden * mediumTop
        val navBottom = WindowInsets.navigationBars.getBottom(density).toFloat()
        val gap = with(density) { SHEET_GAP.toPx() }

        // the top edge of the sheet, in pixels: hidden (below the screen) -> medium (half) -> full
        val top = remember { Animatable(hidden) }
        val scope = rememberCoroutineScope()
        // 0 = the half-height floating card, 1 = full height (edge to edge)
        val grown = { ((medium - top.value) / (medium - full)).coerceIn(0f, 1f) }

        LaunchedEffect(visible) {
            if (visible) {
                top.animateTo(medium, spring(dampingRatio = 0.82f, stiffness = 330f))
            } else {
                top.animateTo(hidden, tween(260, easing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)))
                shown = false
            }
        }
        BackHandler(enabled = visible) { onDismiss() }

        // ---- the dark veil behind (it follows the sheet); a tap on it closes the sheet
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = ((hidden - top.value) / (hidden - medium)).coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (dark) 0.55f else 0.32f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
        )

        // ---- drag: up = grows to full, down = back to half or closes (with the speed of the finger).
        // The content scrolls (verticalScroll below) and the sheet follows the finger through NESTED SCROLL:
        //   - finger up   : the sheet grows first; when it is full, the content scrolls (so the last rows can be reached);
        //   - finger down : the content scrolls back first; when it is at its top, the sheet goes down / closes.
        val settle: (Float) -> Unit = { v ->
            scope.launch {
                val projected = top.value + v * 0.16f
                val closeAt = medium + (hidden - medium) * 0.42f
                if (projected > closeAt) {
                    onDismiss()
                } else {
                    val target = if (abs(projected - full) < abs(projected - medium)) full else medium
                    top.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 380f), initialVelocity = v)
                }
            }
        }
        val settleNow by rememberUpdatedState(settle)
        val scrollState = rememberScrollState()
        val sheetScroll = remember(scrollState, full, hidden) {
            object : NestedScrollConnection {
                private fun moveSheet(to: Float) {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { top.snapTo(to) }
                }

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val dy = available.y
                    if (source == NestedScrollSource.UserInput && dy < 0f && top.value > full) {
                        val next = (top.value + dy).coerceAtLeast(full)
                        val used = next - top.value
                        moveSheet(next)
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    val dy = available.y
                    if (source == NestedScrollSource.UserInput && dy > 0f) {
                        val next = (top.value + dy).coerceAtMost(hidden)
                        val used = next - top.value
                        moveSheet(next)
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    // the sheet is between full and the bottom: it settles (half / full / closed) with the speed of the finger
                    if (top.value > full + 0.5f) {
                        settleNow(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }
        val shape = remember { SheetShape(floating = { 1f - grown() }) }

        Box(
            Modifier
                .absoluteOffset { IntOffset(0, top.value.roundToInt()) }
                .layout { measurable, c ->
                    val k = grown()
                    val side = gap * (1f - k)
                    val w = (c.maxWidth - 2f * side).roundToInt().coerceAtLeast(0)
                    val bottom = (navBottom + gap) * (1f - k)
                    val h = (hidden - top.value - bottom).roundToInt().coerceAtLeast(0)
                    val p = measurable.measure(Constraints.fixed(w, h))
                    // this node is as wide as the screen (so the parent Box cannot push it to the right in RTL);
                    // the card is placed inside it, [side] from the left edge (place = absolute, not mirrored)
                    layout(c.maxWidth, h) { p.place(side.roundToInt(), 0) }
                }
                .clip(shape)
                .background(sheetColor)
                .border(0.8.dp, fg.copy(alpha = 0.08f), shape)
                .pointerInput(Unit) { detectTapGestures { } }          // taps on the sheet do not close it
                .nestedScroll(sheetScroll)
        ) {
            background?.invoke(this)
            // taller than the box when it is at half height: the rest comes in when the sheet grows, and when it is full
            // the content scrolls, so everything inside can be reached
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
            ) {
                // grabber
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .width(54.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(fg.copy(alpha = 0.28f))
                    )
                }
                content()
                // the bottom of the screen (the navigation bar) when the sheet is full height
                Spacer(Modifier.height(with(density) { navBottom.toDp() }))
            }
        }
    }
}
