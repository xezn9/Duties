package com.duties.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

private const val TIKTOK_USER = "xezn99"
private const val TELEGRAM_USER = "xezn9"

/**
 * "App developer" page (Settings). It grows out of its row like the theme / about pages (PushStack) and its parts come
 * out of the same point (Emerge). Inside: the developer's photo, name, and a row for each of his accounts
 * (TikTok, Telegram) that opens the account in the app (or the browser). The header is part of the page and scrolls.
 */
@Composable
fun DeveloperScreen(dark: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val fg = if (dark) Color.White else Color(0xFF101114)
    val ios = AppStyle.ios27
    val accent = AppAccent.pick(Color(0xFFFF9F0A))

    val glassBackdrop = rememberLayerBackdrop()
    val dots = rememberDotsState()
    val origin = LocalPushOrigin.current
    LaunchedEffect(Unit) { dots.playWave(origin) }

    val failText = stringResource(R.string.dev_open_fail)
    val openLink: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Toast.makeText(context, failText, Toast.LENGTH_SHORT).show() }
    }

    // the photo pops in with a spring
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(260)
        pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 170f))
    }

    Box(Modifier.fillMaxSize().dotsTouch(dots)) {
        Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
            DotBackground(dots, dark)
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---- header: close + title (part of the page)
            Emerge(delayMs = 40, modifier = Modifier.fillMaxWidth()) {
                if (ios) {
                    IosPageHeader(
                        dark = dark,
                        backdrop = glassBackdrop,
                        title = stringResource(R.string.dev_title),
                        subtitle = stringResource(R.string.dev_subtitle),
                        onClose = onClose
                    )
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        MenuGlassButton(
                            backdrop = glassBackdrop,
                            dark = dark,
                            modifier = Modifier.size(48.dp),
                            horizontalPadding = 0.dp,
                            onClick = onClose
                        ) { GlyphIcon(R.drawable.ic_close, menuInk(dark), 22.dp) }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            BasicText(
                                stringResource(R.string.dev_title),
                                style = TextStyle(color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            )
                            BasicText(
                                stringResource(R.string.dev_subtitle),
                                style = TextStyle(color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))

            // ---- the photo (round, with a soft coloured ring)
            Box(
                Modifier
                    .graphicsLayer {
                        val k = pop.value
                        alpha = k.coerceIn(0f, 1f)
                        scaleX = 0.4f + 0.6f * k
                        scaleY = 0.4f + 0.6f * k
                    }
                    .size(148.dp)
                    .border(
                        3.dp,
                        Brush.linearGradient(listOf(accent, Color(0xFFFF375F))),
                        CircleShape
                    )
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.developer_photo),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(16.dp))
            Emerge(delayMs = 420) {
                BasicText(
                    stringResource(R.string.dev_name),
                    style = TextStyle(color = fg, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                )
            }
            Spacer(Modifier.height(4.dp))
            Emerge(delayMs = 500) {
                BasicText(
                    stringResource(R.string.dev_role),
                    style = TextStyle(color = AppStyle.secondaryText(dark), fontSize = 16.sp, textAlign = TextAlign.Center)
                )
            }

            Spacer(Modifier.height(30.dp))
            Emerge(delayMs = 580, modifier = Modifier.fillMaxWidth()) {
                BasicText(
                    stringResource(R.string.dev_accounts),
                    modifier = Modifier.padding(horizontal = 6.dp),
                    style = TextStyle(color = AppStyle.secondaryText(dark), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(Modifier.height(10.dp))

            // ---- TikTok
            Emerge(delayMs = 640, modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    bd = glassBackdrop,
                    dark = dark,
                    icon = R.drawable.ic_tiktok,
                    tint = Color(0xFFFE2C55),
                    title = stringResource(R.string.dev_tiktok),
                    subtitle = TIKTOK_USER,
                    titleColor = fg,
                    subtitleColor = fg.copy(alpha = 0.6f),
                    chevron = true
                ) { openLink("https://www.tiktok.com/@$TIKTOK_USER") }
            }
            Spacer(Modifier.height(12.dp))

            // ---- Telegram
            Emerge(delayMs = 700, modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    bd = glassBackdrop,
                    dark = dark,
                    icon = R.drawable.ic_telegram,
                    tint = Color(0xFF2AABEE),
                    title = stringResource(R.string.dev_telegram),
                    subtitle = TELEGRAM_USER,
                    titleColor = fg,
                    subtitleColor = fg.copy(alpha = 0.6f),
                    chevron = true
                ) { openLink("https://t.me/$TELEGRAM_USER") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
