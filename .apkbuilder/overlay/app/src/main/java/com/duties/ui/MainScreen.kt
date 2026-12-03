package com.duties.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import com.duties.DeepLink
import com.duties.Push
import com.duties.R
import com.google.firebase.auth.FirebaseAuth
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val TAB_TITLES = listOf(R.string.tab_home, R.string.tab_create, R.string.tab_account)
// the big title of each page (the tab bar uses TAB_TITLES)
private val PAGE_TITLES = listOf(R.string.title_home, R.string.title_create, R.string.tab_account)
private val TAB_ICONS = listOf(R.drawable.ic_tab_home, R.drawable.ic_tab_create, R.drawable.ic_tab_account)

/** The 3 tabs (Home, Create, Account) with the liquid glass bar and the HyperSpring wave between tabs. */
@Composable
fun MainScreen(dark: Boolean, introDelayMs: Int = 200) {
    val backdrop = rememberLayerBackdrop()
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // the Create guide was read and folded into its small button (stays folded when you come back to the tab).
    // "Read" is saved on the phone (per account), so it is still read after the app is closed and opened again.
    val context = LocalContext.current
    val rulesPrefs = remember { context.getSharedPreferences("duties_state", Context.MODE_PRIVATE) }
    val rulesKey = remember { "rules_read_" + (FirebaseAuth.getInstance().currentUser?.uid ?: "local") }
    var rulesFolded by remember { mutableStateOf(rulesPrefs.getBoolean(rulesKey, false)) }
    // Center of each tab button: the wave starts from the tab you tapped.
    val centers = remember { mutableMapOf<Int, Offset>() }
    val contentColor = if (dark) Color.White else Color.Black

    // Opening animation: the tab bar rises from the bottom with a soft spring (the pages use the cascade).
    val intro = remember { introDelayMs }
    val barSlide = remember { Animatable(1f) }
    val barSlidePx = with(LocalDensity.current) { 150.dp.toPx() }
    LaunchedEffect(Unit) {
        delay((intro / 2).toLong())
        barSlide.animateTo(0f, spring(dampingRatio = 0.74f, stiffness = 170f))
    }

    // Profile (name, @username, bio, photos) and the edit page that opens from the pencil button.
    val user = remember { FirebaseAuth.getInstance().currentUser }
    val profile = rememberProfileState(user?.uid ?: "local", user?.displayName, user?.email)
    // channels of this account (Firestore): created in the Create tab, shown as a chat list in Home
    val channels = remember { ChannelsState(user?.uid ?: "local") }
    // archived / muted channels of this account (saved on the phone): loaded before the first frame of Home
    remember(user?.uid) { if (user != null) ChannelPrefs.load(context, user.uid) }
    DisposableEffect(channels) {
        if (user != null) channels.start()
        onDispose { channels.stop() }
    }
    // delete / leave a channel: run here (not inside the Home page) so they finish even if the tab is left meanwhile
    val channelFailText = stringResource(R.string.error_save)
    val deleteChannel: (Channel) -> Unit = { ch ->
        scope.launch {
            runCatching { channels.deleteChannel(ch) }
                .onFailure { Toast.makeText(context, channelFailText, Toast.LENGTH_LONG).show() }
        }
    }
    val leaveChannel: (Channel) -> Unit = { ch ->
        scope.launch {
            runCatching { channels.leaveChannel(ch) }
                .onFailure { Toast.makeText(context, channelFailText, Toast.LENGTH_LONG).show() }
        }
    }
    // HyperSpring PushMorph: the page below dissolves, the pencil button grows into the edit page and
    // its parts come out of that point. edgeLine = false -> no thin light line around the growing page.
    val push = remember { PushController(scope) }
    // banner / profile photo shown full screen (null = closed); it sits above the tab bar
    var viewImage by remember { mutableStateOf<ViewedImage?>(null) }
    // delete / leave channel confirmation (LiquidDialog): lives here so its scrim and glass cover the whole screen
    var confirm by remember { mutableStateOf<ConfirmRequest?>(null) }
    // the chat that grows out of the tapped channel row (see ChatScreen.kt). chatOpen = false plays the way back,
    // and the chat is removed (chat = null) only when it has shrunk into its row again.
    var chat by remember { mutableStateOf<ChatTarget?>(null) }
    var chatOpen by remember { mutableStateOf(false) }
    // leaving a channel from its own chat (menu > مغادرة القناة): the chat closes first, the channel is left when it is gone,
    // so the chat of the channel never tries to reconnect to a room that the person has just left
    var pendingLeave by remember { mutableStateOf<Channel?>(null) }
    LaunchedEffect(chat, pendingLeave) {
        val ch = pendingLeave
        if (chat == null && ch != null) {
            pendingLeave = null
            leaveChannel(ch)
        }
    }
    // unread counters of the Home rows: one light listener per channel, stopped when the screen leaves
    val channelIds = channels.channels.map { it.id }
    DisposableEffect(channelIds) {
        if (user != null) ChatUnread.watch(context, user.uid, channelIds)
        onDispose { }
    }
    DisposableEffect(Unit) { onDispose { ChatUnread.stopAll() } }
    // the chat that is open counts as read (also the messages that arrive while it is open)
    LaunchedEffect(chat?.channel?.id, chatOpen) {
        ChatUnread.setOpen(if (chatOpen) chat?.channel?.id else null)
        // its push notification (if there is one) is not needed any more
        if (chatOpen) chat?.channel?.id?.let { Push.clear(context, it) }
    }
    // a tap on a push notification opens the chat of that channel (waits until the channel list is loaded)
    val wantedChannel = Push.openChannelId
    LaunchedEffect(wantedChannel, channels.channels) {
        val id = wantedChannel ?: return@LaunchedEffect
        // the support chat is not a channel of the list. For a user it opens from Settings > About; the DEVELOPER gets the
        // support rooms of the users as push notifications, and a tap opens the room here (he is a supervisor there)
        if (SupportChat.isSupport(id)) {
            Push.openChannelId = null
            val me = user?.uid
            if (profile.isDeveloper && me != null && chat == null && SupportChat.ownerOf(id) != me) {
                val ch = SupportChat.channelForDeveloper(context, SupportChat.ownerOf(id), me)
                if (chat == null) {
                    chat = ChatTarget(ch, Rect.Zero) { null }
                    chatOpen = true
                }
            }
            return@LaunchedEffect
        }
        val ch = channels.channels.firstOrNull { it.id == id } ?: return@LaunchedEffect
        if (chat == null) {
            chat = ChatTarget(ch, Rect.Zero) { null }
            chatOpen = true
        }
        Push.openChannelId = null
    }
    // a channel LINK was opened (DeepLink.kt): already inside -> its chat opens; public -> "join this channel?"; else a note
    val linkId = DeepLink.pendingChannelId
    var linkRequest by remember { mutableStateOf<LinkRequest?>(null) }
    LaunchedEffect(linkId) {
        val id = linkId ?: return@LaunchedEffect
        try {
            // NOTE: pendingChannelId is cleared only at the very END. Clearing it first changes this effect's own key,
            // which cancels the effect while the channel is still being read (the read then "failed" every time).
            val startedAt = System.currentTimeMillis()
            val result: Result<com.duties.ui.Channel?> = try {
                Result.success(channels.fetchChannel(id))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }
            val failure = result.exceptionOrNull()
            val ch = result.getOrNull()
            when {
                failure != null -> {
                    // not opened: a .txt file with the reason and the place goes to the Download folder
                    val took = System.currentTimeMillis() - startedAt
                    val savedAs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.duties.ErrorReport.save(
                            context,
                            what = "The channel link could not be opened (the channel could not be read).",
                            error = failure,
                            place = "MainScreen.kt  ->  LaunchedEffect(linkId)  ->  ChannelsState.fetchChannel(id)\n" +
                                "Channels.kt  ->  fetchChannel(): Firestore  channels/<id>  .get()  (3 tries)",
                            details = "Link channel id: $id\n" +
                                "Signed in: " + (FirebaseAuth.getInstance().currentUser != null) + "\n" +
                                "Time spent trying: $took ms"
                        )
                    }
                    val msg = if (savedAs != null) context.getString(R.string.link_failed_saved, savedAs)
                    else context.getString(R.string.link_failed)
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
                ch == null -> linkRequest = LinkRequest(null, LINK_MISSING)
                (user?.uid ?: "") in ch.members || ch.ownerUid == user?.uid -> Push.openChannelId = ch.id    // opens its chat
                ch.bannedMe -> linkRequest = LinkRequest(ch, LINK_BANNED)
                !ch.isPublic -> linkRequest = LinkRequest(ch, LINK_PRIVATE)
                else -> linkRequest = LinkRequest(ch, LINK_JOIN)
            }
        } finally {
            if (DeepLink.pendingChannelId == id) DeepLink.pendingChannelId = null
        }
    }
    // the owner keeps the chat rooms (Realtime Database) in step with the channels (new members, old channels)
    LaunchedEffect(channels.channels) {
        if (user != null) ChatRooms.sync(user.uid, channels.channels)
        // the saved messages of every channel are loaded into memory: a chat opens with its messages already there
        ChatCache.preload(context, channels.channels.map { it.id })
    }
    // the channel was deleted (by its owner, from another phone) while its chat is open: close the chat
    LaunchedEffect(channels.channels, chat) {
        val c = chat
        if (c != null && channels.channels.none { it.id == c.channel.id }) chatOpen = false
    }

    PushStack(
        controller = push,
        // what shows through while the page below dissolves (settings / edit opening): the pages' own black / light
        // base, never the window background (a dark blue in the night theme)
        modifier = Modifier.fillMaxSize().background(if (dark) Color.Black else Color(0xFFF4F5F9)),
        edgeLine = false,
        growFromSource = true,
        detail = { page ->
            if (page == "settings") SettingsScreen(profile, dark, onClose = { push.close() })
            else EditProfileScreen(profile, dark, onClose = { push.close() })
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                TabRevealHost(
                    selectedTab = tab,
                    tabCenter = { centers[it] },
                    modifier = Modifier.fillMaxSize(),
                    firstRevealBase = intro
                ) { index, revealBase ->
                    TabPage(
                        index, revealBase, dark, profile,
                        // the tab that was tapped = where the circle (and the dots wave) starts; 90 = a tab switch
                        waveFrom = if (revealBase == 90) centers[index] else null,
                        onEdit = { from -> push.open("edit", from) },
                        onSettings = { from -> push.open("settings", from, circular = true) },
                        onViewImage = { viewImage = it },
                        channels = channels,
                        onConfirmRequest = { confirm = it },
                        hiddenChannelId = null,
                        onOpenChat = { ch, from, now ->
                            if (chat == null) {
                                chat = ChatTarget(ch, from, now)
                                chatOpen = true
                            }
                        },
                        rulesFolded = rulesFolded,
                        onRulesFolded = {
                            rulesFolded = it
                            // only "read" is saved: opening the rules again to look at them does not make them unread
                            if (it) rulesPrefs.edit().putBoolean(rulesKey, true).apply()
                        }
                    )
                }
            }

            LiquidBottomTabs(
                selectedTabIndex = { tab },
                onTabSelected = { tab = it },
                backdrop = backdrop,
                tabsCount = 3,
                darkTheme = dark,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 14.dp)
                    .offset { IntOffset(0, (barSlide.value * barSlidePx).roundToInt()) }
            ) {
                repeat(3) { i ->
                    LiquidBottomTab(
                        onClick = { tab = i },
                        modifier = Modifier.onGloballyPositioned {
                            centers[i] = it.boundsInRoot().center
                        }
                    ) {
                        Image(
                            painter = painterResource(iosIcon(TAB_ICONS[i])),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            colorFilter = ColorFilter.tint(contentColor)
                        )
                        BasicText(
                            stringResource(TAB_TITLES[i]),
                            style = TextStyle(
                                color = contentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }
            }

            // the chat covers the whole screen, the tab bar included
            ChatMorph(
                target = chat,
                open = chatOpen,
                dark = dark,
                uid = user?.uid ?: "local",
                senderName = profile.name,
                myPhoto = profile.avatar.cropped,
                channels = channels,
                onClose = { chatOpen = false },
                onDismissed = { chat = null },
                onLeaveRequest = { ch -> confirm = ConfirmRequest(ch, ChannelAction.Leave) }
            )

            // outside the box that is recorded into `backdrop` (as the LiquidDialog README says)
            ChannelConfirmDialog(
                request = confirm,
                dark = dark,
                backdrop = backdrop,
                onDismiss = { confirm = null },
                onConfirm = { req ->
                    confirm = null
                    when (req.action) {
                        ChannelAction.Delete -> deleteChannel(req.channel)
                        ChannelAction.Leave ->
                            if (chat?.channel?.id == req.channel.id) {
                                // asked from inside the chat: close it, then leave (see pendingLeave)
                                pendingLeave = req.channel
                                chatOpen = false
                            } else {
                                leaveChannel(req.channel)
                            }
                        else -> Unit
                    }
                }
            )

            ChannelLinkDialog(
                request = linkRequest,
                dark = dark,
                backdrop = backdrop,
                onDismiss = { linkRequest = null },
                onJoin = { ch ->
                    linkRequest = null
                    scope.launch {
                        if (!ch.isPublic) {
                            // a private channel: a request goes to the owner (a card inside the channel's chat)
                            requestToJoinWithToast(context, channels, ch, profile.name, profile.username)
                        } else {
                            runCatching { channels.join(ch) }
                                .onSuccess { Push.openChannelId = ch.id }       // the chat opens as soon as the channel is in my list
                                .onFailure { Toast.makeText(context, channelFailText, Toast.LENGTH_LONG).show() }
                        }
                    }
                }
            )

            // the "new version" sheet (opens from the round update button of Home, see AppUpdate.kt)
            AppUpdateHost(dark)

            ImageViewerHost(viewImage) { viewImage = null }
        }
    }
}

// when Home is shown again: when the title, the search button and the first row start (ms after the slide starts)
private const val HOME_REPLAY_TITLE_MS = 40
private const val HOME_REPLAY_BUTTON_MS = 110
private const val HOME_REPLAY_BASE_MS = 90

@Composable
private fun TabPage(
    index: Int,
    revealBase: Int,
    dark: Boolean,
    profile: ProfileState,
    waveFrom: Offset?,
    onEdit: (Rect) -> Unit,
    onSettings: (Rect) -> Unit,
    onViewImage: (ViewedImage) -> Unit,
    channels: ChannelsState,
    onConfirmRequest: (ConfirmRequest) -> Unit,
    hiddenChannelId: String?,
    onOpenChat: (Channel, Rect, () -> Rect?) -> Unit,
    rulesFolded: Boolean,
    onRulesFolded: (Boolean) -> Unit
) {
    val textColor = if (dark) Color.White else Color(0xFF101114)
    val cascade = remember { Cascade(revealBase) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val saveError = stringResource(R.string.error_save)
    val failToast = { Toast.makeText(context, saveError, Toast.LENGTH_LONG).show() }
    val bannedError = stringResource(R.string.error_banned_join)

    // Account tab = the profile page (no big title, it has its own banner).
    if (index == 2) {
        AccountPage(
            profile, dark, cascade,
            waveFrom = waveFrom,
            onEdit = onEdit,
            onSettings = onSettings,
            onViewImage = onViewImage
        )
        return
    }

    // what the glass buttons of the Create page refract: only the page background (like on the Account page)
    val glassBackdrop = rememberLayerBackdrop()
    // black dotted background; its dots light up under the finger, drift and ripple when the page opens
    val dots = rememberDotsState()
    DotsEntranceWave(dots, delayMs = cascade.base, from = waveFrom)
    // scroll state of the Create form (null while the form is closed): the title rises together with it
    var formScroll by remember { mutableStateOf<ScrollState?>(null) }
    // In the iOS 27 style every tab stays composed (out of sight), so the entrance animations of Home and Create already
    // played while they were hidden. Each time Home / Create becomes the shown tab again, [replay] goes up and its title,
    // buttons, rows (Home) or picture, words and buttons (Create) come in again while the page slides in.
    val tabActive = LocalTabActive.current
    var replay by remember { mutableIntStateOf(0) }
    var wasActive by remember { mutableStateOf(tabActive) }
    LaunchedEffect(tabActive) {
        if (tabActive && !wasActive && (index == 0 || index == 1)) replay++
        wasActive = tabActive
    }
    val homeCascade = remember(replay) { if (replay == 0) cascade else Cascade(HOME_REPLAY_BASE_MS) }
    // Home: the channel search is open (it covers the channel list; back closes it)
    var searching by remember { mutableStateOf(false) }
    // clock of the liquid morph (search button -> search field), shared by the button and the search layer
    val searchMorph = remember { SearchMorph(slowdown = STICKY_MORPH_SLOWDOWN, openSlowdown = FAST_OPEN_SLOWDOWN) }
    BackHandler(enabled = searching && LocalTabActive.current) { searching = false }
    // The title is drawn ABOVE the search layer (the card of the morph stays under "Home"), so it is composed after the
    // layer. It takes its place in the cascade first, and the page leaves room for it with a spacer of its height.
    val titleDelay = remember { cascade.take() }
    var titleH by remember { mutableIntStateOf(0) }
    // Create tab in the iOS 27 style (dark theme): the page qasr.html is the background (QasrBackground.kt)
    val qasr = index == 1 && AppStyle.ios27 && dark
    val qasrState = remember { QasrState() }
    Box(Modifier.fillMaxSize().dotsTouch(dots).then(if (qasr) Modifier.qasrTouch(qasrState) else Modifier)) {
        Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
            DotBackground(dots, dark)
            // the scene fades in over the flat page only while the Create page is empty (qasrState.visibility)
            if (qasr) QasrBackground(qasrState)
        }
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 20.dp)
        ) {
            // room for the title (drawn further down, above the search layer)
            Spacer(Modifier.height(with(LocalDensity.current) { titleH.toDp() }))
            // Create = the swipeable pages that explain how to create a channel (continues the tab's cascade).
            if (index == 1) {
                Spacer(Modifier.height(14.dp))
                CreatePage(
                    dark = dark,
                    cascade = cascade,
                    backdrop = glassBackdrop,
                    modifier = Modifier.weight(1f),
                    replay = replay,
                    startCollapsed = rulesFolded,
                    onCollapsedChange = onRulesFolded,
                    onFormScroll = { formScroll = it },
                    onFreeProgress = { qasrState.visibility = it },
                    onSearchUsers = { q -> channels.searchUsers(q) },
                    onSubmitChannel = { name, username, bio, photo, invitees, isPublic ->
                        channels.create(name, username, bio, photo, invitees, profile.name, profile.username, isPublic)
                    }
                )
            }
            // Home = the channels as a chat list
            if (index == 0) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.weight(1f).onGloballyPositioned { searchMorph.listBounds = it.boundsInRoot() }) {
                    val listAlpha by animateFloatAsState(
                        if (searching) 0f else 1f, tween(240, easing = FastOutSlowInEasing), label = "homeListAlpha"
                    )
                    HomePage(
                        dark = dark,
                        backdrop = glassBackdrop,
                        channels = channels.channels,
                        invites = channels.invites,
                        cascade = homeCascade,
                        replay = replay,
                        onAccept = { inv -> scope.launch { runCatching { channels.accept(inv) }.onFailure { failToast() } } },
                        onDecline = { inv -> scope.launch { runCatching { channels.decline(inv) }.onFailure { failToast() } } },
                        onConfirmRequest = onConfirmRequest,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = listAlpha },
                        hiddenChannelId = hiddenChannelId,
                        onOpenChat = onOpenChat
                    )
                }
            }
        }
        if (index == 0) {
            // the search layer (the field is born from the button like a drop): over the page, UNDER the button
            HomeSearchPanel(
                visible = searching,
                morph = searchMorph,
                dark = dark,
                backdrop = glassBackdrop,
                onSearch = { q -> channels.searchChannels(q) },
                myChannelIds = channels.channels.map { it.id }.toSet(),
                onDismiss = { searching = false },
                onJoin = onJoin@{ ch ->
                    if (!ch.isPublic) {
                        // a private channel: ask the owner (a card appears in the channel's chat); not joined yet
                        requestToJoinWithToast(context, channels, ch, profile.name, profile.username)
                        return@onJoin false
                    }
                    val ok = runCatching { channels.join(ch) }
                        .onFailure {
                            if (it is BannedException) Toast.makeText(context, bannedError, Toast.LENGTH_LONG).show()
                            else failToast()
                        }.isSuccess
                    if (ok) {
                        // wait (max 4 s) until the channel shows up in my list, otherwise the chat would be
                        // closed at once ("the channel is gone"), then close the search and open the chat
                        val mine = withTimeoutOrNull(4000) {
                            snapshotFlow { channels.channels.firstOrNull { it.id == ch.id } }.filterNotNull().first()
                        }
                        if (mine != null) {
                            searching = false
                            onOpenChat(mine, Rect.Zero) { null }
                        }
                    }
                    ok
                }
            )
        }
        // the page title, above the search layer and under the search button
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 20.dp)) {
            SplitTitle(
                text = stringResource(PAGE_TITLES[index]),
                delayMs = if (replay == 0) titleDelay else HOME_REPLAY_TITLE_MS,
                replayKey = replay,
                color = textColor,
                // the two longer titles are smaller so they stay on one line (Home also leaves room for the search button)
                fontSize = if (index == 2) 40.sp else 28.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .onSizeChanged { titleH = it.height }
                    .graphicsLayer {
                        // part of the form: it goes up with it (1:1) and melts away like the rest of the form does
                        val s = (formScroll?.value ?: 0).toFloat()
                        translationY = -s
                        val k = (s / 90.dp.toPx()).coerceIn(0f, 1f)
                        alpha = 1f - k
                        renderEffect = blurEffect(12.dp.toPx() * k)
                    }
            )
        }
        if (index == 0) {
            // the liquid glass search button, always on the RIGHT of the screen (the title is on the left).
            // On a phone in Arabic the layout is mirrored, so "end" would be the left: the side is chosen by hand.
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            HomeSearchButton(
                open = searching,
                dark = dark,
                backdrop = glassBackdrop,
                morph = searchMorph,
                onClick = { searching = !searching },
                delayMs = if (replay == 0) cascade.base + 120 else HOME_REPLAY_BUTTON_MS,
                replayKey = replay,
                modifier = Modifier
                    .align(if (rtl) Alignment.TopStart else Alignment.TopEnd)
                    .statusBarsPadding()
                    // raised 11dp: the middle of the button is now level with the middle of the title ("Home, Your chats")
                    .padding(top = 13.dp)
                    .absolutePadding(right = 20.dp)
            )
            // the round "new version" button, left of the search button: only while a newer version is published in
            // Firebase (appConfig/update, see AppUpdate.kt)
            HomeUpdateButton(
                backdrop = glassBackdrop,
                delayMs = if (replay == 0) cascade.base + 200 else HOME_REPLAY_BUTTON_MS + 60,
                replayKey = replay,
                modifier = Modifier
                    .align(if (rtl) Alignment.TopStart else Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 13.dp)
                    .absolutePadding(right = 78.dp)
            )
        }
    }
}
