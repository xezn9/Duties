package com.duties.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import kotlinx.coroutines.launch
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidToggle

/*
 * ChatBackgroundSheet.kt — what the "خلفية المحادثة" row of the chat menu opens: a second bottom sheet with exactly
 * the same iOS 27 look and behaviour as the menu (IosBottomSheet.kt: floating half-height card, drag up to full height,
 * drag down / X / tap outside / Back to close).
 *
 *   - header: the title, a small line under it, and the round X at the other end;
 *   - a card with the liquid switch "تمويه الخلفية": ON = the wallpaper is shown blurred in every chat (ChatWallpapers.blur);
 *   - a grid of 3 columns: the first tile = the normal background of the chat, then the 5 wallpapers of ChatWallpapers.kt
 *     (they are inside the app, nothing is downloaded);
 *   - tap a tile = that wallpaper is used at once in every chat (you can see it change behind the sheet); the chosen
 *     tile has an accent ring and a check mark.
 */

private const val THUMB_WIDTH_PX = 300

private class Tile(val name: String?, val loading: Boolean = false)

@Composable
internal fun ChatBackgroundSheet(
    visible: Boolean,
    dark: Boolean,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val fg = IosSheetColors.fg(dark)
    val sub = IosSheetColors.sub(dark)
    val line = fg.copy(alpha = 0.12f)
    val accent = AppAccent.pick(Color(0xFF0A84FF))

    // "import a wallpaper from the phone": the system photo picker (no permission needed); the picture is copied into the app
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val ok = ChatWallpapers.importFrom(ctx, uri)
                importing = false
                if (!ok) Toast.makeText(ctx, ctx.getString(R.string.chat_bg_import_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    IosBottomSheet(visible = visible, dark = dark, onDismiss = onDismiss) {
        // header: title + line (right), X (left)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                Modifier.weight(1f).height(66.dp),
                verticalArrangement = Arrangement.Center
            ) {
                BasicText(
                    stringResource(R.string.chat_menu_background),
                    maxLines = 1,
                    style = TextStyle(color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                )
                BasicText(
                    stringResource(R.string.chat_bg_subtitle),
                    maxLines = 1,
                    style = TextStyle(color = sub, fontSize = 16.sp)
                )
            }
            Spacer(Modifier.width(8.dp))
            SheetCloseButton(dark, onDismiss)
        }
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(0.7.dp)
                .background(line)
        )
        Spacer(Modifier.height(24.dp))

        // the blur switch: a soft card, the liquid toggle at the far end (it refracts the card behind it)
        val toggleBackdrop = rememberLayerBackdrop()
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .layerBackdrop(toggleBackdrop)
                    .background(IosSheetColors.card(dark))
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        stringResource(R.string.chat_bg_blur),
                        maxLines = 1,
                        style = TextStyle(color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        stringResource(R.string.chat_bg_blur_sub),
                        maxLines = 1,
                        style = TextStyle(color = sub, fontSize = 13.sp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                LiquidToggle(
                    selected = { ChatWallpapers.blur },
                    onSelect = { ChatWallpapers.setBlur(ctx, it) },
                    backdrop = toggleBackdrop,
                    dark = dark
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        // the import button: same card as the switch above
        var importPressed by remember { mutableStateOf(false) }
        val importScale by animateFloatAsState(
            if (importPressed) 0.97f else 1f,
            spring(dampingRatio = 0.7f, stiffness = 500f),
            label = "importButtonScale"
        )
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = importScale
                    scaleY = importScale
                }
                .clip(RoundedCornerShape(22.dp))
                .background(IosSheetColors.card(dark))
                .pointerInput(importing) {
                    detectTapGestures(
                        onPress = {
                            importPressed = true
                            tryAwaitRelease()
                            importPressed = false
                        },
                        onTap = {
                            if (!importing) {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        }
                    )
                }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    stringResource(R.string.chat_bg_import),
                    maxLines = 1,
                    style = TextStyle(color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    stringResource(if (importing) R.string.chat_bg_importing else R.string.chat_bg_import_sub),
                    maxLines = 1,
                    style = TextStyle(color = sub, fontSize = 13.sp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                GlyphIcon(R.drawable.ios_photo, accent, 22.dp)
            }
        }
        Spacer(Modifier.height(20.dp))

        val names = ChatWallpapers.names
        val chosen = ChatWallpapers.selected

        // the first tile is the normal background; then the wallpapers
        val tiles = ArrayList<Tile>()
        tiles.add(Tile(null))
        names.forEach { tiles.add(Tile(it)) }

        tiles.chunked(3).forEachIndexed { rowIndex, rowTiles ->
            if (rowIndex > 0) Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowTiles.forEach { t ->
                    WallpaperTile(
                        tile = t,
                        selected = t.name == chosen,
                        dark = dark,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = { ChatWallpapers.select(ctx, t.name) }
                    )
                }
                repeat(3 - rowTiles.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

/** One tile of the grid: the picture (9:16, like a phone screen) with rounded corners; the chosen one has a ring + a check. */
@Composable
private fun WallpaperTile(
    tile: Tile,
    selected: Boolean,
    dark: Boolean,
    accent: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(22.dp)
    val fg = IosSheetColors.fg(dark)
    val sub = IosSheetColors.sub(dark)
    val name = tile.name
    val click by rememberUpdatedState(onClick)    // the same tile slot goes from "placeholder" to a real picture

    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "wallpaperTileScale"
    )
    val badge by animateFloatAsState(
        if (selected) 1f else 0f,
        spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "wallpaperTileBadge"
    )

    // the small version of the picture (instant when it was already decoded, otherwise decoded in the background)
    var bmp by remember(name) {
        mutableStateOf<ImageBitmap?>(if (name != null) ChatWallpapers.peek(name, THUMB_WIDTH_PX) else null)
    }
    LaunchedEffect(name, ChatWallpapers.status) {
        if (name != null && bmp == null) bmp = ChatWallpapers.bitmap(ctx, name, THUMB_WIDTH_PX)
    }
    val imageAlpha by animateFloatAsState(if (bmp != null) 1f else 0f, tween(220), label = "wallpaperTileImage")

    Box(
        modifier
            .aspectRatio(9f / 16f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (name == null && !tile.loading) AppStyle.bg(dark) else IosSheetColors.card(dark))
            .border(
                width = if (selected) 3.dp else 0.8.dp,
                color = if (selected) accent else fg.copy(alpha = 0.12f),
                shape = shape
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { click() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (name == null && !tile.loading) {
            // the normal background of the chat
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlyphIcon(R.drawable.ios_photo, sub, 30.dp)
                Spacer(Modifier.height(8.dp))
                BasicText(
                    stringResource(R.string.chat_bg_default),
                    maxLines = 1,
                    style = TextStyle(color = sub, fontSize = 14.sp, textAlign = TextAlign.Center)
                )
            }
        }
        val b = bmp
        if (name != null && b != null) {
            Image(
                bitmap = b,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = imageAlpha }
            )
        }
        if (selected || badge > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .graphicsLayer {
                        scaleX = badge
                        scaleY = badge
                        alpha = badge.coerceIn(0f, 1f)
                    }
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ios_check),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    colorFilter = ColorFilter.tint(Color.White)
                )
            }
        }
    }
}
