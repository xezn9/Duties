package com.duties.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duties.R
import com.google.firebase.firestore.FirebaseFirestore
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.tasks.await

/** One account of the app, as the developer sees it (userDirectory/{uid}). */
private class DevUser(val uid: String, val name: String, val username: String, val email: String)

/** One channel that an account created / owns (channels/{id}, ownerUid == the account). */
private class DevChannel(val id: String, val name: String, val username: String, val isPublic: Boolean, val members: Int)

// \u200E (left-to-right mark) keeps "@name" and the e-mail in the right order inside the right-to-left page
private const val LRM = "\u200E"

/**
 * "Users" page: ONLY the developer (the @username "xezn99") can open it, from the settings.
 *
 *  - the number of accounts of the app,
 *  - every account: name, @username and e-mail,
 *  - tap an account to see the channels it created (loaded only then, so the page stays light).
 *
 * The data comes from userDirectory (each phone writes its own e-mail there, see ProfileState.syncDirectory) and from
 * channels. firestore.rules lets ONLY the developer read other people's userDirectory documents, so even if somebody
 * opened this page in a modified app, the server would refuse.
 *
 * An account shows up here after its owner opens the updated app once (the e-mail lives only in Firebase Auth, so the
 * phone has to write it).
 */
@Composable
fun UsersScreen(dark: Boolean, onClose: () -> Unit) {
    val fg = if (dark) Color.White else Color(0xFF101114)
    val ios = AppStyle.ios27
    val accent = AppAccent.pick(Color(0xFF30D158))

    val glassBackdrop = rememberLayerBackdrop()
    val dots = rememberDotsState()
    val origin = LocalPushOrigin.current
    LaunchedEffect(Unit) { dots.playWave(origin) }

    var users by remember { mutableStateOf<List<DevUser>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    // channels of the accounts that were opened (uid -> channels), and the ones that failed to load
    val channelsOf = remember { mutableStateMapOf<String, List<DevChannel>>() }
    val channelsFailed = remember { mutableStateMapOf<String, Boolean>() }
    var expandedUid by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(attempt) {
        loading = true
        failed = false
        try {
            val snap = FirebaseFirestore.getInstance().collection("userDirectory").get().await()
            users = snap.documents.map { d ->
                DevUser(
                    uid = d.id,
                    name = d.getString("name").orEmpty(),
                    username = d.getString("username").orEmpty(),
                    email = d.getString("email").orEmpty()
                )
            }.sortedBy { it.username.lowercase() }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
        loading = false
    }

    LaunchedEffect(expandedUid) {
        val id = expandedUid ?: return@LaunchedEffect
        if (channelsOf.containsKey(id)) return@LaunchedEffect
        channelsFailed.remove(id)
        try {
            val q = FirebaseFirestore.getInstance().collection("channels")
                .whereEqualTo("ownerUid", id).get().await()
            channelsOf[id] = q.documents.map { d ->
                DevChannel(
                    id = d.id,
                    name = d.getString("name").orEmpty(),
                    username = d.getString("username").orEmpty(),
                    isPublic = d.getBoolean("isPublic") ?: true, // old channels have no field = public
                    members = (d.get("members") as? List<*>)?.size ?: 0
                )
            }.sortedBy { it.name.lowercase() }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            channelsFailed[id] = true
        }
    }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().dotsTouch(dots)) {
        Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
            DotBackground(dots, dark)
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 10.dp, bottom = bottom + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- header: close + title + number of users
            item(key = "header") {
                val subtitle = if (loading || failed) null else stringResource(R.string.users_subtitle, users.size)
                Emerge(delayMs = 40, modifier = Modifier.fillMaxWidth()) {
                    if (ios) {
                        IosPageHeader(
                            dark = dark,
                            backdrop = glassBackdrop,
                            title = stringResource(R.string.users_title),
                            subtitle = subtitle,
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
                                    stringResource(R.string.users_title),
                                    style = TextStyle(color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                )
                                if (subtitle != null) BasicText(
                                    subtitle,
                                    style = TextStyle(color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
                                )
                            }
                        }
                    }
                }
            }

            // ---- the big number
            if (!loading && !failed) {
                item(key = "total") {
                    Emerge(delayMs = 110, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .liquidCard(glassBackdrop, RoundedCornerShape(28.dp), dark)
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicText(
                                stringResource(R.string.users_total_label),
                                modifier = Modifier.weight(1f),
                                style = TextStyle(color = fg, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                            )
                            BasicText(
                                users.size.toString(),
                                style = TextStyle(color = accent, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }

            // ---- loading / error
            if (loading) {
                item(key = "loading") {
                    BasicText(
                        stringResource(R.string.users_loading),
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                        style = TextStyle(color = AppStyle.secondaryText(dark), fontSize = 16.sp)
                    )
                }
            }
            if (failed) {
                item(key = "error") {
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        BasicText(
                            stringResource(R.string.users_error),
                            style = TextStyle(color = AppStyle.destructive(dark), fontSize = 15.sp)
                        )
                        Spacer(Modifier.height(12.dp))
                        BasicText(
                            stringResource(R.string.users_retry),
                            modifier = Modifier
                                .bounceClick { attempt++ }
                                .liquidCard(glassBackdrop, CircleShape, dark)
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            style = TextStyle(color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        )
                    }
                }
            }

            // ---- every account
            items(users, key = { it.uid }) { u ->
                UserCard(
                    user = u,
                    expanded = expandedUid == u.uid,
                    channels = channelsOf[u.uid],
                    channelsFailed = channelsFailed[u.uid] == true,
                    bd = glassBackdrop,
                    dark = dark,
                    accent = accent,
                    onClick = { expandedUid = if (expandedUid == u.uid) null else u.uid }
                )
            }
        }
    }
}

@Composable
private fun UserCard(
    user: DevUser,
    expanded: Boolean,
    channels: List<DevChannel>?,
    channelsFailed: Boolean,
    bd: Backdrop,
    dark: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val fg = if (dark) Color.White else Color(0xFF101114)
    val grey = AppStyle.secondaryText(dark)
    val letter = (user.name.firstOrNull() ?: user.username.firstOrNull())?.uppercase() ?: "?"

    Column(
        Modifier
            .fillMaxWidth()
            .bounceClick(onClick = onClick)
            .liquidCard(bd, RoundedCornerShape(26.dp), dark)
            .animateContentSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                BasicText(letter, style = TextStyle(color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    user.name.ifEmpty { user.username },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = fg, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                )
                BasicText(
                    LRM + "@" + user.username,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = grey, fontSize = 14.sp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        // e-mail
        if (user.email.isNotEmpty()) {
            BasicText(
                LRM + user.email,
                style = TextStyle(color = fg.copy(alpha = 0.9f), fontSize = 15.sp)
            )
        } else {
            BasicText(
                stringResource(R.string.users_no_email),
                style = TextStyle(color = grey, fontSize = 14.sp)
            )
        }

        Spacer(Modifier.height(6.dp))
        BasicText(
            if (channels != null) stringResource(R.string.users_channels_count, channels.size)
            else stringResource(R.string.users_tap_channels),
            style = TextStyle(color = accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        )

        // ---- the channels this account created (only while it is open)
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(AppStyle.separator(dark)))
            Spacer(Modifier.height(10.dp))
            when {
                channelsFailed -> BasicText(
                    stringResource(R.string.users_error),
                    style = TextStyle(color = AppStyle.destructive(dark), fontSize = 14.sp)
                )
                channels == null -> BasicText(
                    stringResource(R.string.users_loading),
                    style = TextStyle(color = grey, fontSize = 14.sp)
                )
                channels.isEmpty() -> BasicText(
                    stringResource(R.string.users_no_channels),
                    style = TextStyle(color = grey, fontSize = 14.sp)
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    channels.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                BasicText(
                                    c.name.ifEmpty { c.username },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                )
                                BasicText(
                                    LRM + "@" + c.username,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(color = grey, fontSize = 13.sp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            BasicText(
                                stringResource(if (c.isPublic) R.string.users_channel_public else R.string.users_channel_private) +
                                    " · " + stringResource(R.string.users_channel_members, c.members),
                                style = TextStyle(color = grey, fontSize = 13.sp)
                            )
                        }
                    }
                }
            }
        }
    }
}
