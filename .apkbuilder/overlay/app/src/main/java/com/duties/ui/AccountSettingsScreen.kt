package com.duties.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.duties.R
import com.duties.deleteAccount
import com.duties.disableAccount
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private val DisableTintDark = Color(0xFFFFB340)
private val DisableTintLight = Color(0xFFFF9500)
private val DeleteRedDark = Color(0xFFFF453A)
private val DeleteRedLight = Color(0xFFE5342B)

/**
 * Settings > Account. Two options, each asks for a confirmation (liquid glass dialog) before it does anything:
 *
 *  - Disable account: the account is hidden from the app and from everybody else (users/{uid}.disabled = true) and
 *    this phone signs out. Signing in again activates it again (see reactivateAccountIfDisabled in Auth.kt).
 *  - Delete account: removes the account for good, also from Firebase (see deleteAccount in Auth.kt).
 *
 * It is the DETAIL page of the settings PushStack (it grows out of its row), like the theme and the About pages.
 */
@Composable
fun AccountSettingsScreen(dark: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    // NOT tied to this page: signing out / deleting the account removes this page from the screen in the middle of the work
    val workScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    val fg = if (dark) Color.White else Color(0xFF101114)
    val disableTint = if (dark) DisableTintDark else DisableTintLight
    val red = if (dark) DeleteRedDark else DeleteRedLight
    val ios = AppStyle.ios27

    val screenBackdrop = rememberLayerBackdrop()
    val glassBackdrop = rememberLayerBackdrop()
    val dots = rememberDotsState()
    val origin = LocalPushOrigin.current
    LaunchedEffect(Unit) { dots.playWave(origin) }

    var confirmDisable by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // while the work runs, back does nothing (a half finished deletion must not be interrupted)
    BackHandler(enabled = busy) { }

    val msgError = stringResource(R.string.account_error)
    val msgCancelled = stringResource(R.string.account_cancelled)

    fun launchWork(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        workScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                error = msgCancelled
            } catch (e: Exception) {
                error = msgError
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(screenBackdrop).dotsTouch(dots)) {
            Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
                DotBackground(dots, dark)
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                // ---- top bar: close + title
                Emerge(delayMs = 40, modifier = Modifier.fillMaxWidth()) {
                    if (ios) IosPageHeader(
                        dark = dark,
                        backdrop = glassBackdrop,
                        title = stringResource(R.string.account_title),
                        subtitle = stringResource(R.string.account_subtitle),
                        onClose = { if (!busy) onClose() }
                    ) else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        MenuGlassButton(
                            backdrop = glassBackdrop,
                            dark = dark,
                            modifier = Modifier.size(48.dp),
                            horizontalPadding = 0.dp,
                            onClick = { if (!busy) onClose() }
                        ) { GlyphIcon(R.drawable.ic_close, menuInk(dark), 22.dp) }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            BasicText(
                                stringResource(R.string.account_title),
                                style = TextStyle(color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            )
                            BasicText(
                                stringResource(R.string.account_subtitle),
                                style = TextStyle(color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                // ---- Disable account
                Emerge(delayMs = 110, modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        bd = glassBackdrop,
                        dark = dark,
                        icon = R.drawable.ic_pause,
                        tint = disableTint,
                        title = stringResource(R.string.account_disable),
                        subtitle = if (ios) null else stringResource(R.string.account_disable_hint),
                        titleColor = fg,
                        subtitleColor = fg.copy(alpha = 0.6f),
                        chevron = false
                    ) { if (!busy) confirmDisable = true }
                }
                if (ios) {
                    Spacer(Modifier.height(8.dp))
                    Emerge(delayMs = 135, modifier = Modifier.fillMaxWidth()) {
                        IosFooter(stringResource(R.string.account_disable_hint), dark)
                    }
                }
                Spacer(Modifier.height(12.dp))

                // ---- Delete account
                Emerge(delayMs = 155, modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        bd = glassBackdrop,
                        dark = dark,
                        icon = R.drawable.ic_delete,
                        tint = red,
                        title = stringResource(R.string.account_delete),
                        subtitle = if (ios) null else stringResource(R.string.account_delete_hint),
                        titleColor = red,
                        subtitleColor = fg.copy(alpha = 0.6f),
                        chevron = false
                    ) { if (!busy) confirmDelete = true }
                }
                if (ios) {
                    Spacer(Modifier.height(8.dp))
                    Emerge(delayMs = 180, modifier = Modifier.fillMaxWidth()) {
                        IosFooter(stringResource(R.string.account_delete_hint), dark)
                    }
                }

                // ---- progress / error line
                val line = if (busy) stringResource(R.string.account_working) else error
                if (line != null) {
                    Spacer(Modifier.height(18.dp))
                    BasicText(
                        line,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        style = TextStyle(
                            color = if (busy) fg.copy(alpha = 0.6f) else red,
                            fontSize = 14.sp
                        )
                    )
                }
            }
        }

        // The dialogs are OUTSIDE the box that is recorded (as the LiquidDialog README says).
        LiquidDialog(
            visible = confirmDisable,
            onDismiss = { confirmDisable = false },
            backdrop = screenBackdrop,
            dark = dark,
            title = stringResource(R.string.account_disable_title),
            message = stringResource(R.string.account_disable_message),
            confirmText = stringResource(R.string.account_disable),
            dismissText = stringResource(R.string.cancel),
            confirmTint = Color(0xFFFF9500),
            onConfirm = {
                confirmDisable = false
                launchWork { disableAccount(context.applicationContext) }
            }
        )
        LiquidDialog(
            visible = confirmDelete,
            onDismiss = { confirmDelete = false },
            backdrop = screenBackdrop,
            dark = dark,
            title = stringResource(R.string.account_delete_title),
            message = stringResource(R.string.account_delete_message),
            confirmText = stringResource(R.string.account_delete),
            dismissText = stringResource(R.string.cancel),
            confirmTint = Color(0xFFFF3B30),
            onConfirm = {
                confirmDelete = false
                launchWork { deleteAccount(context) }
            }
        )
    }
}
