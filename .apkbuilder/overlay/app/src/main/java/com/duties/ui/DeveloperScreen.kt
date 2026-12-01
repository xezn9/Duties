package com.duties.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.duties.R
import kotlinx.coroutines.delay

private val PAGE_BG = Color(0xFF120F0B)
private const val BASE_URL = "https://developer.duties.app/"
private const val PREFS = "developer_page"
private const val KEY_AR = "ar"

/**
 * "App developer" page (Settings). It grows out of its row like the theme / about pages (PushStack).
 *
 * The page itself is assets/developer.html (the litho.html design: a cloud of light particles that changes shape while
 * you scroll, big outlined titles, moving strips). Its top bar was removed; the developer's accounts are only shown as
 * moving strips (TikTok xezn99, Telegram xezn9) with an "open" button each. The buttons are not <a href>: a tap goes through
 * [PageBridge.openUrl], so a long press has no link to copy; nothing in the page can be selected / copied either.
 *
 * Touch: the cloud of particles swells around the finger while it DRAGS over the page (not only on a tap).
 * Language: the EN / AR button lives INSIDE developer.html (it appears together with the page, not before it) and switches
 * the page between English and Arabic with a wave. The app only tells the page where to put the button (the corner opposite
 * the close button) and which language to start in, and remembers the choice ([LangBridge]).
 *
 * The WebView starts a moment AFTER the page has grown: while the page is being clipped / blurred by the push
 * animation a WebView is drawn in patches (see the note in QasrBackground.kt).
 */
@Composable
fun DeveloperScreen(dark: Boolean, onClose: () -> Unit) {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(550)
        ready = true
    }
    // the close button sits at the start corner (statusBarsPadding + 10dp): the page puts its language button on the other one
    val langSide = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "left" else "right"
    val langTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value + 10f

    Box(Modifier.fillMaxSize().background(PAGE_BG)) {
        if (ready) DeveloperWeb(Modifier.fillMaxSize(), langSide, langTop)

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
    }
}

/** What the page may ask the app: remember the language, open one of the two developer accounts. */
private class PageBridge(private val context: Context) {
    @JavascriptInterface
    fun saveLang(lang: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AR, lang == "ar").apply()
    }

    /** The page has no href at all (a long press has no link to copy); a tap on "open" arrives here. Only the two accounts open. */
    @JavascriptInterface
    fun openUrl(url: String) {
        if (url != "https://www.tiktok.com/@xezn99" && url != "https://t.me/xezn9") return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** The page in a WebView. No selection, no long-press menu, no navigation; accounts open only through [PageBridge]. */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun DeveloperWeb(modifier: Modifier, langSide: String, langTop: Float) {
    val context = LocalContext.current
    val web = remember {
        WebView(context).apply {
            setBackgroundColor(0xFF120F0B.toInt())
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            // no text selection / copy / share menu
            isLongClickable = false
            isHapticFeedbackEnabled = false
            setOnLongClickListener { true }
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(PageBridge(context), "DutiesBridge")
            webViewClient = object : WebViewClient() {
                // the page has no href links: the WebView never navigates anywhere
                override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean = true
            }
            val arabic = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AR, false)
            val html = context.assets.open("developer.html").bufferedReader().use { it.readText() }
                .replace("__INIT_LANG__", if (arabic) "ar" else "en")
                .replace("__LANG_SIDE__", langSide)
                .replace("__LANG_TOP__", langTop.toString())
            loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
        }
    }
    DisposableEffect(web) {
        onDispose {
            web.stopLoading()
            web.destroy()
        }
    }
    AndroidView(factory = { web }, modifier = modifier)
}
