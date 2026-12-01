package com.duties.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.duties.R
import kotlinx.coroutines.delay

private val PAGE_BG = Color(0xFF120F0B)
private const val BASE_URL = "https://developer.duties.app/"
private const val BASE_HOST = "developer.duties.app"
private const val PREFS = "developer_page"
private const val KEY_AR = "ar"

/**
 * "App developer" page (Settings). It grows out of its row like the theme / about pages (PushStack).
 *
 * The page itself is assets/developer.html (the litho.html design: a cloud of light particles that changes shape while
 * you scroll, big outlined titles, moving strips). Only its texts were changed, its top bar (logo, "Let's talk", "En",
 * menu) was removed, and the developer's accounts are the moving strips: TikTok xezn99 and Telegram xezn9.
 * A tap on "open" leaves the page and opens the account (see [DeveloperWeb]).
 *
 * Touch: the cloud of particles swells around the finger while it DRAGS over the page (not only on a tap), see the
 * "pointer" part of developer.html. Language: the round button on the opposite corner switches the page between English
 * and Arabic with a wave (window.setLang in developer.html); the choice is remembered.
 *
 * The WebView starts a moment AFTER the page has grown: while the page is being clipped / blurred by the push
 * animation a WebView is drawn in patches (see the note in QasrBackground.kt).
 */
@Composable
fun DeveloperScreen(dark: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    var arabic by remember {
        mutableStateOf(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AR, false))
    }
    LaunchedEffect(Unit) {
        delay(550)
        ready = true
    }
    Box(Modifier.fillMaxSize().background(PAGE_BG)) {
        if (ready) DeveloperWeb(Modifier.fillMaxSize(), arabic)

        // the close button of the app (the page has no top bar of its own): same side as on the other pages
        Box(
            Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 16.dp, top = 10.dp)
                .size(46.dp)
                .bounceClick(onClick = onClose)
                .clip(CircleShape)
                .background(Color(0xCC1A1713))
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(R.drawable.ic_close, Color.White, 22.dp) }

        // language button (opposite corner): "ع" while the page is English, "EN" while it is Arabic
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 16.dp, top = 10.dp)
                .size(46.dp)
                .bounceClick(onClick = {
                    arabic = !arabic
                    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean(KEY_AR, arabic).apply()
                })
                .clip(CircleShape)
                .background(Color(0xCC1A1713))
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Crossfade(targetState = arabic, label = "lang") { ar ->
                BasicText(
                    text = if (ar) "EN" else "ع",
                    style = TextStyle(color = Color.White, fontSize = if (ar) 15.sp else 22.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

/** The page in a WebView. Links to other sites (TikTok, Telegram) open outside the page, in their app or the browser. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun DeveloperWeb(modifier: Modifier, arabic: Boolean) {
    val context = LocalContext.current
    val web = remember {
        WebView(context).apply {
            setBackgroundColor(0xFF120F0B.toInt())
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url
                    if (url.host == BASE_HOST) return false          // moving inside the page itself
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    return true
                }
            }
            val html = context.assets.open("developer.html").bufferedReader().use { it.readText() }
                .replace("__INIT_LANG__", if (arabic) "ar" else "en")
            loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
        }
    }
    // the button was pressed: tell the page (setLang starts the wave; if the page's script is not up yet, it starts in this language)
    LaunchedEffect(arabic) {
        val l = if (arabic) "ar" else "en"
        web.evaluateJavascript("window.INIT_LANG='$l';if(window.setLang)window.setLang('$l');", null)
    }
    DisposableEffect(web) {
        onDispose {
            web.stopLoading()
            web.destroy()
        }
    }
    AndroidView(factory = { web }, modifier = modifier)
}
