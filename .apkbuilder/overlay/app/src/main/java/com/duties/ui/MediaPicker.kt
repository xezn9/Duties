package com.duties.ui

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.duties.R
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/*
 * MediaPicker.kt — the gallery INSIDE the app (opens from the clip button of the writing bar).
 *
 * It reads the pictures and videos of the phone itself (MediaStore), shows them as a grid with folder / type filters,
 * and lets the person select several of them (numbered in the order they were tapped, up to ChatMedia.MAX_ALBUM).
 * A long press on a file opens a full screen preview (zoomable picture / playing video) with a select button.
 * "Send" gives the picked files to ChatState.sendAlbum, which sends them together as ONE album bubble.
 *
 * Without the permission the screen asks for it; if it is refused there are buttons for the app settings and for the
 * system picker (which needs no permission) as a fallback.
 */

/** One picture / video of the phone. */
internal class PickerItem(
    val uri: Uri,
    val video: Boolean,
    val dateMs: Long,
    val size: Long,
    val durMs: Long,
    val bucket: String
)

internal object MediaStoreReader {
    private const val CAP = 4000          // newest files of each kind (a phone can have tens of thousands)

    suspend fun load(ctx: Context): List<PickerItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<PickerItem>()
        for (video in booleanArrayOf(false, true)) {
            try {
                query(ctx.contentResolver, video, out)
            } catch (_: Exception) {
                // no permission for this kind (Android 13+ asks for pictures and videos separately)
            }
        }
        out.sortByDescending { it.dateMs }
        out
    }

    private fun query(cr: ContentResolver, video: Boolean, out: MutableList<PickerItem>) {
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val proj = if (video) arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATE_TAKEN,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION
        ) else arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, MediaStore.MediaColumns.DATE_ADDED + " DESC")
            putInt(ContentResolver.QUERY_ARG_LIMIT, CAP)
        }
        cr.query(base, proj, args, null)?.use { c ->
            var count = 0
            while (c.moveToNext() && count < CAP) {
                count++
                val id = c.getLong(0)
                val taken = c.getLong(1)
                val added = c.getLong(2)
                out.add(
                    PickerItem(
                        uri = ContentUris.withAppendedId(base, id),
                        video = video,
                        dateMs = if (taken > 0) taken else added * 1000L,
                        size = c.getLong(3),
                        durMs = if (video) c.getLong(5) else 0L,
                        bucket = c.getString(4) ?: ""
                    )
                )
            }
        }
    }
}

/** Small previews of the grid: loaded in the background and kept in a memory cache. */
internal object PickerThumbs {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val gate = Semaphore(4)

    fun peek(uri: Uri): Bitmap? = cache.get(uri.toString())

    suspend fun load(ctx: Context, item: PickerItem): Bitmap? {
        peek(item.uri)?.let { return it }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                val bmp = try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        ctx.contentResolver.loadThumbnail(item.uri, Size(320, 320), null)
                    } else {
                        val id = ContentUris.parseId(item.uri)
                        @Suppress("DEPRECATION")
                        if (item.video) {
                            MediaStore.Video.Thumbnails.getThumbnail(
                                ctx.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null
                            )
                        } else {
                            MediaStore.Images.Thumbnails.getThumbnail(
                                ctx.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null
                            )
                        }
                    }
                } catch (_: Exception) {
                    null
                }
                if (bmp != null) cache.put(item.uri.toString(), bmp)
                bmp
            }
        }
    }
}

// ---------------------------------------------------------------------- permission

private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun granted(ctx: Context, p: String): Boolean =
    ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

/** True when the app may read at least some pictures / videos (on Android 14 "selected photos only" counts too). */
private fun hasMediaAccess(ctx: Context): Boolean = when {
    Build.VERSION.SDK_INT >= 34 ->
        (granted(ctx, Manifest.permission.READ_MEDIA_IMAGES) && granted(ctx, Manifest.permission.READ_MEDIA_VIDEO)) ||
            granted(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 ->
        granted(ctx, Manifest.permission.READ_MEDIA_IMAGES) || granted(ctx, Manifest.permission.READ_MEDIA_VIDEO)
    else -> granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
}

// ---------------------------------------------------------------------- UI

private fun pickDur(ms: Long): String {
    val s = (ms / 1000).toInt()
    return (s / 60).toString() + ":" + (s % 60).toString().padStart(2, '0')
}

/**
 * The picker, drawn over the whole chat. [visible] = true slides it up, false slides it down. [onSend] gets the picked
 * files in the order they were selected.
 */
@Composable
internal fun MediaPickerHost(
    visible: Boolean,
    dark: Boolean,
    onDismiss: () -> Unit,
    onSend: (List<Uri>) -> Unit,
    onUseSystemPicker: () -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    val p = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            p.animateTo(1f, tween(340, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
        } else if (shown) {
            p.animateTo(0f, tween(260, easing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)))
            shown = false
        }
    }
    if (!shown) return
    BackHandler(enabled = visible, onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = (1f - p.value) * size.height }
            .pointerInput(Unit) { detectTapGestures { } }          // nothing below can be tapped
    ) {
        PickerContent(dark, onDismiss, onSend, onUseSystemPicker)
    }
}

@Composable
private fun PickerContent(
    dark: Boolean,
    onDismiss: () -> Unit,
    onSend: (List<Uri>) -> Unit,
    onUseSystemPicker: () -> Unit
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val accent = AppAccent.pick(Color(0xFFFF9A2E))
    val fg = if (dark) Color.White else Color(0xFF101114)
    val sub = if (dark) Color(0xFFB0B3B8) else Color(0xFF55586A)
    val bg = if (dark) Color.Black else Color(0xFFF4F5F9)
    val bd = rememberLayerBackdrop()

    // ---- permission
    var access by remember { mutableStateOf(hasMediaAccess(ctx)) }
    var denied by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = hasMediaAccess(ctx)
        denied = !access
    }
    LaunchedEffect(Unit) { if (!access) permLauncher.launch(mediaPermissions()) }
    // back from the app settings: look again
    val owner = ctx as? LifecycleOwner
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) access = hasMediaAccess(ctx)
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }

    // ---- the files
    var all by remember { mutableStateOf<List<PickerItem>?>(null) }
    LaunchedEffect(access) { if (access) all = MediaStoreReader.load(ctx) }

    var filter by remember { mutableStateOf("all") }          // all | img | vid | b:<folder>
    val shownItems = remember(all, filter) {
        val l = all.orEmpty()
        when {
            filter == "img" -> l.filter { !it.video }
            filter == "vid" -> l.filter { it.video }
            filter.startsWith("b:") -> l.filter { "b:" + it.bucket == filter }
            else -> l
        }
    }
    val buckets = remember(all) {
        all.orEmpty().groupingBy { it.bucket }.eachCount()
            .filterKeys { it.isNotBlank() }
            .entries.sortedByDescending { it.value }.map { it.key }
    }

    // ---- selection (in the order of the taps)
    val selected = remember { mutableStateListOf<PickerItem>() }
    val maxMsg = stringResource(R.string.picker_max, ChatMedia.MAX_ALBUM)
    val bigMsg = stringResource(R.string.chat_media_too_big)
    val toggle: (PickerItem) -> Unit = { item ->
        if (item in selected) {
            selected.remove(item)
        } else if (item.video && item.size > ChatMedia.MAX_VIDEO) {
            Toast.makeText(ctx, bigMsg, Toast.LENGTH_SHORT).show()
        } else if (selected.size >= ChatMedia.MAX_ALBUM) {
            Toast.makeText(ctx, maxMsg, Toast.LENGTH_SHORT).show()
        } else {
            selected.add(item)
        }
    }

    var preview by remember { mutableStateOf<PickerItem?>(null) }
    var topPx by remember { mutableIntStateOf(0) }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(bg)) {
        // ---------------- grid (the glass buttons refract it)
        Box(Modifier.fillMaxSize().layerBackdrop(bd)) {
            val list = all
            if (!access) {
                NoAccess(denied, fg, sub, accent, dark,
                    onAllow = { permLauncher.launch(mediaPermissions()) },
                    onSettings = {
                        runCatching {
                            ctx.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    onSystem = onUseSystemPicker
                )
            } else if (list == null) {
                BasicText(
                    stringResource(R.string.picker_loading),
                    modifier = Modifier.align(Alignment.Center),
                    style = TextStyle(color = sub, fontSize = 15.sp)
                )
            } else if (shownItems.isEmpty()) {
                BasicText(
                    stringResource(R.string.picker_empty),
                    modifier = Modifier.align(Alignment.Center),
                    style = TextStyle(color = sub, fontSize = 15.sp, textAlign = TextAlign.Center)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = with(density) { topPx.toDp() } + 4.dp,
                        bottom = navBottom + 92.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(shownItems, key = { it.uri.toString() }) { item ->
                        PickerCell(
                            item = item,
                            number = selected.indexOf(item) + 1,
                            tooBig = item.video && item.size > ChatMedia.MAX_VIDEO,
                            accent = accent,
                            onClick = { toggle(item) },
                            onLongClick = { preview = item }
                        )
                    }
                }
            }
        }

        // ---------------- top: close, title, filters
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { topPx = it.height }
                .statusBarsPadding()
        ) {
            // close + title are ONE piece of sticky liquid glass (StickyGlassGroup)
            StickyGlassGroup(
                backdrop = bd,
                tint = StickyWhite,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WhiteLiquidButton(
                    backdrop = bd,
                    modifier = Modifier.size(BAR_BUTTON),
                    horizontalPadding = 0.dp,
                    onClick = onDismiss
                ) { GlyphIcon(R.drawable.ic_close, WhiteButtonInk, 22.dp) }
                Spacer(Modifier.width(10.dp))
                WhiteLiquidButton(
                    backdrop = bd,
                    modifier = Modifier.weight(1f).height(BAR_BUTTON),
                    horizontalPadding = 8.dp,
                    onClick = { }
                ) {
                    BasicText(
                        if (selected.isEmpty()) stringResource(R.string.picker_title)
                        else stringResource(R.string.picker_selected, selected.size),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        style = TextStyle(color = WhiteButtonInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    )
                }
            }
            }
            if (access && all != null) {
                val chips = buildList {
                    add("all" to stringResource(R.string.picker_all))
                    add("img" to stringResource(R.string.picker_photos))
                    add("vid" to stringResource(R.string.picker_videos))
                    for (b in buckets) add("b:$b" to b)
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(chips, key = { it.first }) { (key, label) ->
                        PickerChip(label, filter == key, dark, accent) { filter = key }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        // ---------------- bottom: send
        AnimatedVisibility(
            visible = selected.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            Box(Modifier.navigationBarsPadding().padding(12.dp)) {
                GlassSurface(
                    backdrop = bd,
                    container = AppAccent.deep(Color(0xFFDB7608)).copy(alpha = 0.92f),
                    modifier = Modifier.height(BAR_BUTTON + 4.dp).widthIn(min = 180.dp),
                    onClick = { if (selected.isNotEmpty()) onSend(selected.map { it.uri }) }
                ) {
                    Row(
                        Modifier.padding(horizontal = 26.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlyphIcon(R.drawable.ic_send, Color.White, 20.dp, Modifier.graphicsLayer { scaleX = -1f })
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            stringResource(R.string.picker_send, selected.size),
                            style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }

        // ---------------- long press: full screen preview
        preview?.let { pv ->
            PickerPreview(
                item = pv,
                number = selected.indexOf(pv) + 1,
                accent = accent,
                onToggle = { toggle(pv) },
                onClose = { preview = null }
            )
        }
    }
}

@Composable
private fun PickerChip(label: String, on: Boolean, dark: Boolean, accent: Color, onClick: () -> Unit) {
    val fill = if (on) accent else if (dark) Color(0xFF2C2C30) else Color.White
    val ink = if (on || dark) Color.White else WhiteButtonInk
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        BasicText(label, maxLines = 1, style = TextStyle(color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium))
    }
}

/** One square of the grid: the preview, a number badge when selected, play + length on a video. */
@Composable
private fun PickerCell(
    item: PickerItem,
    number: Int,
    tooBig: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    var bmp by remember(item.uri) { mutableStateOf(PickerThumbs.peek(item.uri)) }
    LaunchedEffect(item.uri) { if (bmp == null) bmp = PickerThumbs.load(ctx, item) }
    val image = remember(bmp) { bmp?.asImageBitmap() }
    val scale by animateFloatAsState(if (number > 0) 0.86f else 1f, tween(150), label = "pickScale")

    Box(
        Modifier
            .aspectRatio(1f)
            .background(Color(0xFF2A2C33))
            .pointerInput(item.uri) {
                detectTapGestures(
                    onTap = { click() },
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longClick()
                    }
                )
            }
    ) {
        if (image != null) {
            Image(
                image, null,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                contentScale = ContentScale.Crop
            )
        }
        if (tooBig) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        if (item.video) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlyphIcon(R.drawable.ic_play, Color.White, 11.dp)
                if (item.durMs > 0) {
                    Spacer(Modifier.width(3.dp))
                    BasicText(pickDur(item.durMs), style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium))
                }
            }
        }
        // the badge: an empty ring, or the number of the pick
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .size(24.dp)
                .then(
                    if (number > 0) Modifier.background(accent, CircleShape).border(1.5.dp, Color.White, CircleShape)
                    else Modifier.background(Color.Black.copy(alpha = 0.22f), CircleShape).border(1.5.dp, Color.White, CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (number > 0) {
                BasicText(number.toString(), style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun NoAccess(
    denied: Boolean,
    fg: Color,
    sub: Color,
    accent: Color,
    dark: Boolean,
    onAllow: () -> Unit,
    onSettings: () -> Unit,
    onSystem: () -> Unit
) {
    Box(Modifier.fillMaxSize().padding(horizontal = 36.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(
                stringResource(R.string.picker_need_access),
                style = TextStyle(color = sub, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
            )
            Spacer(Modifier.height(4.dp))
            PillButton(stringResource(R.string.picker_allow), accent, Color.White, onAllow)
            if (denied) PillButton(stringResource(R.string.picker_settings), if (dark) Color(0xFF2C2C30) else Color.White, fg, onSettings)
            PillButton(stringResource(R.string.picker_system), Color.Transparent, accent, onSystem)
        }
    }
}

@Composable
private fun PillButton(text: String, fill: Color, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .widthIn(min = 220.dp)
            .clip(RoundedCornerShape(50))
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(text, style = TextStyle(color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
    }
}

// ---------------------------------------------------------------------- long-press preview

/** Decodes [uri] to at most [maxSide] px on the long side, turned the right way up. */
private fun decodePreview(ctx: Context, uri: Uri, maxSide: Int): Bitmap? {
    val cr = ctx.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
    val deg = runCatching { cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } }.getOrNull() ?: 0
    if (deg == 0) return raw
    val m = Matrix().apply { postRotate(deg.toFloat()) }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
}

/**
 * Full screen look at one file of the grid: a picture (pinch / double tap to zoom) or a video (plays at once, tap =
 * pause / play). The button at the bottom selects / unselects it, X (or back) closes the preview.
 */
@Composable
private fun PickerPreview(item: PickerItem, number: Int, accent: Color, onToggle: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = enter.value
                val sc = 0.94f + 0.06f * enter.value
                scaleX = sc
                scaleY = sc
            }
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        if (item.video) PreviewVideo(item) else PreviewImage(item)

        // close
        Box(
            Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(14.dp)
                .size(44.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(R.drawable.ic_close, Color.White, 22.dp) }

        // select / unselect
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(20.dp)
                .clip(RoundedCornerShape(50))
                .background(if (number > 0) accent else Color.White.copy(alpha = 0.22f))
                .clickable(onClick = onToggle)
                .padding(horizontal = 26.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (number > 0) {
                GlyphIcon(R.drawable.ic_check, Color.White, 20.dp)
                Spacer(Modifier.width(8.dp))
            }
            BasicText(
                if (number > 0) stringResource(R.string.picker_selected, number) else stringResource(R.string.picker_select),
                style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun PreviewImage(item: PickerItem) {
    val ctx = LocalContext.current
    // the small preview of the grid shows at once, the sharp picture replaces it when it is decoded
    var bmp by remember(item.uri) { mutableStateOf(PickerThumbs.peek(item.uri)) }
    LaunchedEffect(item.uri) {
        val full = withContext(Dispatchers.IO) { runCatching { decodePreview(ctx, item.uri, 2400) }.getOrNull() }
        if (full != null) bmp = full
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val image = remember(bmp) { bmp?.asImageBitmap() }
    if (image != null) {
        Image(
            image, null,
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale <= 1.01f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else scale = 2.5f
                    })
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
private fun PreviewVideo(item: PickerItem) {
    var playing by remember(item.uri) { mutableStateOf(true) }
    var view by remember(item.uri) { mutableStateOf<VideoView?>(null) }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                VideoView(c).apply {
                    setVideoURI(item.uri)
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        start()
                    }
                    view = this
                }
            },
            onRelease = {
                it.stopPlayback()
                view = null
            }
        )
        // tap anywhere = pause / play
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        val v = view ?: return@detectTapGestures
                        if (v.isPlaying) {
                            v.pause()
                            playing = false
                        } else {
                            v.start()
                            playing = true
                        }
                    })
                }
        )
        if (!playing) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(R.drawable.ic_play, Color.White, 34.dp) }
        }
    }
}
