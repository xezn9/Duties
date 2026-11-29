package com.duties.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * ChatMenuSheet.kt — what the gear button at the top of the chat opens: a bottom sheet in the iOS 27 style, made after
 * the "share" sheet of the Notes app (the screenshots):
 *
 *   - it comes up as a floating card (a little away from the edges) that covers about half of the screen;
 *   - drag it UP (by the grabber, the header or anywhere on it) and it grows to the full height, edge to edge, with
 *     the same spring as iOS; drag it down and it goes back to the half height; drag it down more (or fling it)
 *     and it closes. A tap on the dark area above it closes it too, and so does the X button and the Back button;
 *   - header: the photo of the channel, its name, the number of members, and the round X at the other end;
 *   - the options are in grouped rounded cards (one icon + one label per row, a thin line between two rows).
 *
 * The options: بحث عن رسالة (opens the search bar, ChatSearch.kt), خلفية المحادثة, إلى البداية, إلى النهاية and
 * مغادرة القناة. Only the search one does something; the others are empty for now (they only close the sheet).
 * The sheet always has the iOS look (flat, solid): it does not change with the glass style of the app.
 */

internal enum class ChatMenuItem { Search, Background, ToStart, ToEnd, Leave }

private class SheetRowDef(
    val item: ChatMenuItem,
    val icon: Int,
    val label: Int,
    val danger: Boolean = false
)

/** The rows, in the groups of the screenshots (a group = one rounded card). */
private val SHEET_GROUPS: List<List<SheetRowDef>> = listOf(
    listOf(
        SheetRowDef(ChatMenuItem.Search, R.drawable.ic_search, R.string.chat_menu_search),
        SheetRowDef(ChatMenuItem.Background, R.drawable.ios_photo, R.string.chat_menu_background)
    ),
    listOf(
        SheetRowDef(ChatMenuItem.ToStart, R.drawable.ios_to_top, R.string.chat_menu_start),
        SheetRowDef(ChatMenuItem.ToEnd, R.drawable.ios_to_bottom, R.string.chat_menu_end)
    ),
    listOf(
        SheetRowDef(ChatMenuItem.Leave, R.drawable.ic_logout, R.string.chat_menu_leave, danger = true)
    )
)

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

/**
 * [visible] = true opens it (it springs up), false closes it (it slides down). [onDismiss] is called when the person
 * closes it (X, a tap outside, Back, a drag down): the caller sets [visible] to false. [onItem] = an option was tapped
 * (the caller closes the sheet).
 */
@Composable
internal fun ChatMenuSheet(
    visible: Boolean,
    channel: Channel,
    dark: Boolean,
    onDismiss: () -> Unit,
    onItem: (ChatMenuItem) -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (visible) shown = true }
    if (!shown) return

    val density = LocalDensity.current
    val sheetColor = if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    val cardColor = if (dark) Color(0xFF2C2C2E) else Color.White
    val fg = if (dark) Color.White else Color(0xFF101114)
    val sub = if (dark) Color(0xFF8E8E93) else Color(0xFF6C6C70)
    val line = fg.copy(alpha = 0.12f)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val hidden = with(density) { maxHeight.toPx() }
        val full = WindowInsets.statusBars.getTop(density).toFloat() + with(density) { 10.dp.toPx() }
        val medium = hidden * MEDIUM_TOP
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

        // ---- drag: up = grows to full, down = back to half or closes (with the speed of the finger)
        val dragState = rememberDraggableState { d ->
            scope.launch { top.snapTo((top.value + d).coerceIn(full, hidden)) }
        }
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
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    onDragStopped = { v -> settle(v) }
                )
        ) {
            // taller than the box when it is at half height: the rest is cut off (and comes in when the sheet grows)
            Column(
                Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.Top, unbounded = true)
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

                // header: photo + name + members (right), X (left)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Avatar(channel.photo, channel.name, 66.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(
                        Modifier.weight(1f).height(66.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        BasicText(
                            channel.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        )
                        BasicText(
                            stringResource(R.string.chat_members, channel.memberCount),
                            maxLines = 1,
                            style = TextStyle(color = sub, fontSize = 16.sp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    // the round X
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(AppStyle.dialogButton(dark))
                            .border(0.8.dp, AppStyle.buttonRing(dark), CircleShape)
                            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            colorFilter = ColorFilter.tint(fg)
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .height(0.7.dp)
                        .background(line)
                )
                Spacer(Modifier.height(28.dp))

                // the groups
                SHEET_GROUPS.forEachIndexed { gi, group ->
                    if (gi > 0) Spacer(Modifier.height(28.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(26.dp))
                            .background(cardColor)
                    ) {
                        group.forEachIndexed { ri, def ->
                            if (ri > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 62.dp, end = 18.dp)
                                        .height(0.7.dp)
                                        .background(line)
                                )
                            }
                            SheetRow(
                                icon = def.icon,
                                label = stringResource(def.label),
                                color = if (def.danger) AppStyle.destructive(dark) else fg,
                                onClick = { onItem(def.item) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

/** One option: the icon at the start (right), the label next to it, a soft highlight while it is pressed. */
@Composable
private fun SheetRow(icon: Int, label: String, color: Color, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val hi by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 700f), label = "sheetRowHi")
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(color.copy(alpha = 0.10f * hi))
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
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlyphIcon(icon, color, 26.dp)
        Spacer(Modifier.width(16.dp))
        BasicText(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = color, fontSize = 20.sp)
        )
    }
}
