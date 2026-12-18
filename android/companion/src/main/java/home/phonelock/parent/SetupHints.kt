package home.phonelock.parent

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The main screen's setup prompts: one card for each permission this phone still needs. */
@SuppressLint("BatteryLife")
@Composable
internal fun SetupHints() {
    // Only a build with a background connection needs (or may ask for) the battery-saving exemption.
    if (BackgroundConnection.SUPPORTED) {
        PermissionHint(
            stringResource(R.string.setup_hint_background),
            granted = { it.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(it.packageName) },
            settings = { Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${it.packageName}")) },
        )
    }
    // Android 14 and later ask for this separately: without it an emergency alert is only a notification,
    // not a screen that wakes the phone (the alarm still sounds).
    // Only the GitHub build asks for it (Play restricts full-screen alerts to calling and alarm apps).
    if (Build.VERSION.SDK_INT >= 34 && BuildConfig.FLAVOR == "github") {
        PermissionHint(
            stringResource(R.string.setup_hint_full_screen),
            granted = { it.getSystemService(NotificationManager::class.java).canUseFullScreenIntent() },
            settings = { Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${it.packageName}")) },
        )
    }
}

/**
 * A setup prompt: [text] and an Allow button opening [settings], shown while [granted] is false. Re-checked
 * whenever the app comes back to the front, e.g. after the system screen.
 */
@Composable
private fun PermissionHint(text: String, granted: (Context) -> Boolean, settings: (Context) -> Intent) {
    val ctx = LocalContext.current
    var ok by remember { mutableStateOf(granted(ctx)) }
    LifecycleResumeEffect(Unit) {
        ok = granted(ctx)
        onPauseOrDispose {}
    }
    if (ok) return
    HintCard(text) {
        HintButton(stringResource(R.string.allow)) { runCatching { ctx.startActivity(settings(ctx)) } }
    }
}

/**
 * The warning for [device] when its messages don't arrive while the app is closed: in the Play build, a
 * phone push doesn't reach (yet). Nothing in the GitHub build, whose background connection reaches any phone.
 * Re-checked whenever the app comes back to the front.
 */
@Composable
internal fun PushWarning(device: Device) {
    var reached by remember(device.id) { mutableStateOf(BackgroundConnection.reaches(device)) }
    LifecycleResumeEffect(device.id) {
        reached = BackgroundConnection.reaches(device)
        onPauseOrDispose {}
    }
    if (!reached) HintCard(stringResource(R.string.main_push_not_reaching))
}

/**
 * Names the devices whose pairing key this phone can no longer read (its keystore key is gone, or the app's data
 * came from another phone), with how to get them back and a way to forget them. Shown on the main screen and on
 * the first screen of adding a device, since it may be the only device there was.
 */
@Composable
internal fun LostDevicesHint() {
    val lost by Hub.lostDevices.collectAsState()
    if (lost.isEmpty()) return
    HintCard(stringResource(R.string.main_lost_devices, lost.joinToString(", "))) {
        HintButton(stringResource(R.string.main_lost_devices_forget)) { Hub.forgetLostDevices() }
    }
}

/**
 * The shape every setup prompt and warning on the main screen shares: [text] and an optional [action], whose
 * buttons are [HintButton]s.
 */
@Composable
internal fun HintCard(text: String, action: (@Composable () -> Unit)? = null) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text)
            action?.invoke()
        }
    }
}

/**
 * A button on a [HintCard]. It takes the card's own text colour: a plain text button uses the theme's primary
 * colour, which some wallpapers' dark palettes make nearly the same as the card behind it.
 */
@Composable
internal fun HintButton(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
    ) { Text(label) }
}
