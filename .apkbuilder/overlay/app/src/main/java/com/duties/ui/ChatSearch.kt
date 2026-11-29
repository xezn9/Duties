package com.duties.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import com.kyant.backdrop.Backdrop

/*
 * ChatSearch.kt — the "search for a message" bar of the chat (opened from the chat settings sheet, ChatMenuSheet.kt).
 *
 * It takes the place of the writing bar (so the keyboard stays where it was): a capsule with the field, the counter
 * ("2 من 5") and a small X (clears the text; when the text is already empty it closes the search), and two round
 * buttons: arrow UP = the previous (older) result, arrow DOWN = the next (newer) result. The match that is selected
 * flashes in the chat (ChatScreen.kt does the scrolling). Same look as the writing bar: liquidCard + GlassSurface, so
 * it follows the app style (iOS 27 flat / liquid glass).
 */

/**
 * Makes the search forgiving for Arabic: no diacritics / tatweel, all the forms of alef are one, ى = ي, ة = ه,
 * and lower case for latin letters.
 */
internal fun searchNorm(s: String): String {
    val sb = StringBuilder(s.length)
    for (ch in s.lowercase()) {
        when {
            ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == '\u0640' -> Unit
            ch == '\u0623' || ch == '\u0625' || ch == '\u0622' || ch == '\u0671' -> sb.append('\u0627')
            ch == '\u0649' -> sb.append('\u064A')
            ch == '\u0629' -> sb.append('\u0647')
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

private val ARROW_BUTTON = 44.dp

/**
 * [total] = how many messages were found, [position] = which one is selected (0 = the newest).
 * [onOlder] = arrow up, [onNewer] = arrow down, [onClose] = leave the search.
 */
@Composable
internal fun ChatSearchBar(
    backdrop: Backdrop,
    dark: Boolean,
    fg: Color,
    sub: Color,
    glassFill: Color,
    query: String,
    onQuery: (String) -> Unit,
    total: Int,
    position: Int,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    onClose: () -> Unit,
    focus: FocusRequester,
    modifier: Modifier = Modifier
) {
    // it comes up from the bottom with a soft spring
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 420f)) }

    val hasQuery = query.isNotBlank()
    val canOlder = hasQuery && position + 1 < total
    val canNewer = hasQuery && position > 0

    Row(
        modifier.graphicsLayer {
            alpha = enter.value.coerceIn(0f, 1f)
            translationY = (1f - enter.value) * 24.dp.toPx()
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ---- the capsule (right-to-left: the magnifier is at the right end, the X at the left end)
        Row(
            Modifier
                .weight(1f)
                .height(BAR_BUTTON)
                .liquidCard(backdrop, RoundedCornerShape(26.dp), dark)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlyphIcon(R.drawable.ic_search, sub, 19.dp)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    BasicText(
                        stringResource(R.string.chat_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = sub, fontSize = 16.sp)
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = fg, fontSize = 16.sp, textDirection = TextDirection.Content),
                    cursorBrush = SolidColor(AppAccent.pick(Color(0xFFFF9A2E))),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    // the search key of the keyboard = the next (older) result
                    keyboardActions = KeyboardActions(onSearch = { if (canOlder) onOlder() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
            }
            if (hasQuery) {
                Spacer(Modifier.width(6.dp))
                BasicText(
                    if (total == 0) stringResource(R.string.chat_search_none)
                    else stringResource(R.string.chat_search_count, position + 1, total),
                    maxLines = 1,
                    style = TextStyle(
                        color = sub,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
            Spacer(Modifier.width(8.dp))
            // X: clears the text; when there is nothing to clear it closes the search
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(sub.copy(alpha = 0.22f))
                    .pointerInput(query.isEmpty()) {
                        detectTapGestures(onTap = { if (query.isEmpty()) onClose() else onQuery("") })
                    },
                contentAlignment = Alignment.Center
            ) {
                // the plain X (GlyphIcon would turn it into the back chevron in the iOS style)
                Image(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    colorFilter = ColorFilter.tint(sub)
                )
            }
        }
        // ---- arrow up = older result, arrow down = newer result
        GlassSurface(
            backdrop = backdrop,
            container = glassFill,
            modifier = Modifier
                .size(ARROW_BUTTON)
                .graphicsLayer { alpha = if (canOlder) 1f else 0.38f },
            onClick = if (canOlder) onOlder else null
        ) { GlyphIcon(R.drawable.ios_chevron_up, fg, 22.dp) }
        GlassSurface(
            backdrop = backdrop,
            container = glassFill,
            modifier = Modifier
                .size(ARROW_BUTTON)
                .graphicsLayer { alpha = if (canNewer) 1f else 0.38f },
            onClick = if (canNewer) onNewer else null
        ) { GlyphIcon(R.drawable.ios_chevron_down, fg, 22.dp) }
    }
}
