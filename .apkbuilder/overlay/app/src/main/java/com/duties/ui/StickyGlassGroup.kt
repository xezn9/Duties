package com.duties.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * StickyGlassGroup.kt — STICKY liquid glass for the glass buttons that sit next to each other.
 *
 * Wrap a row of glass buttons in a StickyGlassGroup and they stop being separate pieces of glass: the group draws ONE
 * glass surface for all of them with the smooth union of StickyLens.kt, so neighbours are joined by a viscous neck
 * (the picker's close button + title, the chat's back + name bar + settings, ...). Pressing a button swells it and
 * pulls on the neck.
 *
 * Nothing has to change in the buttons themselves: WhiteLiquidButton / MenuGlassButton look for the group around
 * them (LocalStickyGroup); inside a group whose tint is THEIR color they only draw their content and let the group
 * draw their glass, anywhere else they are the usual LiquidButton. A group holds up to 3 buttons (the shader's limit),
 * a 4th one simply stays a normal button. Without AGSL (Android < 13) the group does nothing.
 */

/** The glass color of WhiteLiquidButton, for the tint of a group of white buttons. */
val StickyWhite: Color = Color.White.copy(alpha = 0.90f)

/** How far two buttons reach for each other. The gap between the buttons is 10dp, this makes the neck. */
private val STICKY_BUTTON_REACH = 34.dp

/** The glass element is bigger than the group by this much on every side, so a swollen button is never cut. */
private val STICKY_GROUP_MARGIN = 16.dp

private const val STICKY_GROUP_MAX = 3

/** One button of a group: where it is (root coordinates) and how much it is swollen right now. */
@Stable
class StickyMember internal constructor() {
    internal val swell = Animatable(1f)
    internal var rect by mutableStateOf(Rect.Zero)
}

@Stable
class StickyGroupState internal constructor(val backdrop: Backdrop, tint: Color) {
    var tint by mutableStateOf(tint)
    internal var origin by mutableStateOf(Offset.Zero)     // root position of the glass element
    internal val members = ArrayList<StickyMember>()       // plain list: only the draw reads it, `changes` tells it
    internal val changes = mutableIntStateOf(0)
    private var counter = 0

    internal fun register(): StickyMember? {
        if (members.size >= STICKY_GROUP_MAX) return null
        val m = StickyMember()
        members.add(m)
        counter++
        changes.intValue = counter
        return m
    }

    internal fun unregister(m: StickyMember) {
        if (members.remove(m)) {
            counter++
            changes.intValue = counter
        }
    }
}

val LocalStickyGroup = compositionLocalOf<StickyGroupState?> { null }

/** A bigger copy of the parent: lays out at the size of the parent but is measured / placed [m] px larger on each side. */
private fun Modifier.expandedBy(m: Int): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth + 2 * m
    val h = constraints.maxHeight + 2 * m
    val p = measurable.measure(Constraints.fixed(w, h))
    layout(constraints.maxWidth, constraints.maxHeight) { p.place(-m, -m) }
}

/**
 * The group. [content] is usually the Row of the buttons. [tint] must be the color of the buttons that should join
 * (StickyWhite for WhiteLiquidButton, menuGlassColor(dark) for MenuGlassButton). [modifier] goes on the box around
 * the content (the glass fills it).
 */
@Composable
fun StickyGlassGroup(
    backdrop: Backdrop,
    tint: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (Build.VERSION.SDK_INT < 33) {
        Box(modifier) { content() }
        return
    }
    val state = remember(backdrop) { StickyGroupState(backdrop, tint) }
    if (state.tint != tint) state.tint = tint
    val margin = with(LocalDensity.current) { STICKY_GROUP_MARGIN.toPx() }.roundToInt()

    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .expandedBy(margin)
                .onGloballyPositioned { state.origin = it.positionInRoot() }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    highlight = null,
                    shadow = null,
                    effects = {
                        state.changes.intValue            // read: a button joined / left
                        val ox = state.origin.x
                        val oy = state.origin.y
                        val shapes = ArrayList<StickyRoundRect>(STICKY_GROUP_MAX)
                        for (m in state.members) {
                            val r = m.rect
                            if (r.width <= 0f || r.height <= 0f) continue
                            val s = m.swell.value
                            val hw = r.width / 2f * s
                            val hh = r.height / 2f * s
                            shapes.add(StickyRoundRect(r.center.x - ox, r.center.y - oy, hw, hh, min(hw, hh)))
                        }
                        // the same glass settings as LiquidButton: the buttons keep following the glass theme
                        vibrancy()
                        blur(2f.dp.toPx() * GlassTheme.blurScale)
                        stickyLens(
                            shapes = shapes,
                            smoothness = STICKY_BUTTON_REACH.toPx(),
                            refractionHeight = 12f.dp.toPx() * GlassTheme.lensScale,
                            refractionAmount = 24f.dp.toPx() * GlassTheme.lensScale,
                            chromaticAberration = GlassTheme.surfaceDispersion,
                            tint = state.tint,
                            rimWidth = 1.5f.dp.toPx(),
                            rimAlpha = 0.35f
                        )
                    }
                )
        ) {}
        CompositionLocalProvider(LocalStickyGroup provides state) { content() }
    }
}

/**
 * Asks the group around (if any, and if its tint is [fill]) for a place. Not null = the button must be drawn with
 * [StickyMemberButton]; null = it is a normal button.
 */
@Composable
internal fun rememberStickyMember(fill: Color): StickyMember? {
    val group = LocalStickyGroup.current
    val member = remember(group, fill) {
        if (group != null && group.tint == fill) group.register() else null
    }
    DisposableEffect(member) {
        onDispose { if (member != null) group?.unregister(member) }
    }
    return member
}

/** A button of a group: only its content (its glass is drawn by the group), press = swell. Same layout as LiquidButton. */
@Composable
internal fun StickyMemberButton(
    member: StickyMember,
    modifier: Modifier,
    horizontalPadding: Dp,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    LaunchedEffect(pressed) {
        member.swell.animateTo(if (pressed) 1.08f else 1f, spring(dampingRatio = 0.5f, stiffness = 400f))
    }
    Row(
        modifier
            .onGloballyPositioned { c ->
                val p = c.positionInRoot()
                val r = Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
                if (member.rect != r) member.rect = r
            }
            .graphicsLayer {
                val s = member.swell.value
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(48.dp)
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
