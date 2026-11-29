package com.duties.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.duties.MissingWebClientIdException
import com.duties.R
import com.duties.signInWithGoogle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// The layout of the sign-in page. AerisIntro's DutiesHeader uses the same numbers, so the title that travels there lands exactly
// where this page keeps its own title.
internal val LOGIN_PAD_H: Dp = 28.dp
internal val LOGIN_PAD_V: Dp = 24.dp
internal val LOGIN_TITLE_SIZE: TextUnit = 56.sp
internal val LOGIN_GAP_ABOVE_BUTTON: Dp = 40.dp
internal val LOGIN_BUTTON_H: Dp = 58.dp

/**
 * @param showHeader false = the title and the text under it keep their space but are not drawn (AerisIntro draws them itself,
 *                   over the pictures, and moves them here).
 */
@Composable
fun LoginScreen(
    dark: Boolean,
    onButtonCenter: (Offset) -> Unit = {},
    background: @Composable () -> Unit = { AppBackground(dark, variant = 0) },
    showHeader: Boolean = true,
    /** 0..1 (a little over 1 is fine): how far the Google button has come in. AerisIntro drives it when the page opens. */
    buttonEnter: () -> Float = { 1f },
    /** 0..1: extra fade of the whole Google button. AerisIntro keeps it at 0 while the NEXT card is still morphing into this button. */
    buttonAlpha: () -> Float = { 1f },
    /** false = the button ignores taps (it is not there yet) */
    buttonEnabled: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backdrop = rememberLayerBackdrop()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val textColor = if (dark) Color.White else Color(0xFF101114)
    val cascade = remember { Cascade(250) }
    val notReadyMessage = stringResource(R.string.google_not_ready)

    Box(Modifier.fillMaxSize()) {
        // The glass button refracts this layer.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            background()
        }

        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = LOGIN_PAD_H, vertical = LOGIN_PAD_V)
        ) {
            Spacer(Modifier.weight(1f))

            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = if (showHeader) 1f else 0f }
            ) {
                SplitTitle(
                    text = stringResource(R.string.app_name),
                    delayMs = remember { cascade.take() },
                    color = textColor,
                    fontSize = LOGIN_TITLE_SIZE,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Reveal(delayMs = remember { cascade.take() }) {
                    BasicText(
                        stringResource(R.string.login_subtitle),
                        style = TextStyle(color = textColor.copy(alpha = 0.65f), fontSize = 17.sp)
                    )
                }
            }

            Spacer(Modifier.height(LOGIN_GAP_ABOVE_BUTTON))

            Reveal(delayMs = remember { cascade.take() }, modifier = Modifier.fillMaxWidth()) {
                GlassGoogleButton(
                    backdrop = backdrop,
                    dark = dark,
                    loading = loading,
                    enabled = buttonEnabled,
                    enter = buttonEnter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { onButtonCenter(it.boundsInRoot().center) }
                        .graphicsLayer {
                            // first the button pops in (rises, grows, fades in) as a small round button with the G
                            val e = buttonEnter()
                            val pop = (e / 0.4f).coerceIn(0f, 1f)
                            alpha = pop * buttonAlpha()
                            translationY = (1f - pop) * 40.dp.toPx()
                            val sc = 0.8f + 0.2f * e
                            scaleX = sc
                            scaleY = sc
                        }
                ) {
                    if (!loading) {
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                signInWithGoogle(context)
                            } catch (e: GetCredentialCancellationException) {
                                // user closed the account picker
                            } catch (e: MissingWebClientIdException) {
                                error = notReadyMessage
                            } catch (e: Exception) {
                                error = e.localizedMessage ?: e.toString()
                            } finally {
                                loading = false
                            }
                        }
                    }
                }
            }

            // The error has NO height in the layout (it is drawn under the button, in the bottom padding), so showing it does not
            // push the title and the button up: they stay exactly where the traveling title lands.
            error?.let {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(0.dp)
                        .wrapContentHeight(align = Alignment.Top, unbounded = true)
                ) {
                    BasicText(
                        it,
                        modifier = Modifier.padding(top = 12.dp),
                        maxLines = 3,
                        style = TextStyle(color = Color(0xFFFF453A), fontSize = 14.sp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassGoogleButton(
    backdrop: Backdrop,
    dark: Boolean,
    loading: Boolean,
    enabled: Boolean = true,
    enter: () -> Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val container =
        if (dark) Color(0xFF121212).copy(0.4f) else Color(0xFFFAFAFA).copy(0.5f)
    val contentColor = if (dark) Color.White else Color(0xFF101114)

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "press"
    )

    // iOS 27 style: a flat pill (the card color with the thin ring); otherwise the glass
    val surface: Modifier = if (AppStyle.ios27) {
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .iosSurface(CircleShape, AppStyle.card(dark), AppStyle.buttonRing(dark))
    } else {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { Capsule() },
            effects = {
                vibrancy()
                blur(8f.dp.toPx())
                lens(16f.dp.toPx(), 32f.dp.toPx())
            },
            layerBlock = {
                scaleX = scale
                scaleY = scale
            },
            onDrawSurface = { drawRect(container) }
        )
    }

    Row(
        modifier
            // the width: a round button (as high as it is wide) that stretches into the full pill
            .layout { measurable, c ->
                val full = c.maxWidth
                val minW = minOf(LOGIN_BUTTON_H.roundToPx(), full)
                val w = (minW + (full - minW) * expandOf(enter())).roundToInt()
                val p = measurable.measure(c.copy(minWidth = w, maxWidth = w))
                layout(full, p.height) { p.place((full - w) / 2, 0) }
            }
            .then(surface)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !loading,
                role = Role.Button,
                onClick = onClick
            )
            .height(LOGIN_BUTTON_H),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_google),
            contentDescription = null,
            modifier = Modifier.size(22.dp)
        )
        // the text unfolds from the G while the button stretches (it is clipped to the width it has so far)
        BasicText(
            text = stringResource(if (loading) R.string.signing_in else R.string.continue_google),
            softWrap = false,
            maxLines = 1,
            modifier = Modifier
                .clipToBounds()
                .graphicsLayer { alpha = expandOf(enter()) }
                .layout { measurable, _ ->
                    val p = measurable.measure(Constraints())
                    val w = (p.width * expandOf(enter())).roundToInt()
                    layout(w, p.height) { p.place(0, 0) }
                }
                .padding(start = 12.dp),
            style = TextStyle(color = contentColor, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        )
    }
}

/** The second half of the button's entrance: 0 while it is still the small round button, 1 when it is the full pill. */
private fun expandOf(e: Float): Float = ((e - 0.35f) / 0.65f).coerceIn(0f, 1f)
