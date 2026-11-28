package home.phonelock.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The child phone's icon for [pkg], from [AppIconCache], or a lettered circle until it arrives.
 */
@Composable
internal fun AppIcon(dev: String, pkg: String, label: String, size: Dp = 24.dp) {
    val icons by AppIconCache.icons.collectAsState()
    val icon = icons[dev]?.get(pkg)
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(label.take(1).uppercase(), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * An app's icon and name on one line, for the lists below. [note], if given, is a small second line under
 * the name (for example its daily limit), in the error colour when [noteAlert].
 */
@Composable
internal fun AppName(
    dev: String,
    pkg: String,
    label: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    noteAlert: Boolean = false,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AppIcon(dev, pkg, label, 32.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, fontWeight = FontWeight.Medium)
            if (note != null) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (noteAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A launcher-style grid of the child phone's apps: icon with the name underneath, [columns] across.
 * [badge], if given, is drawn on each icon's corner (e.g. "✕" while editing); [notes] adds a small second
 * line under chosen apps (e.g. "until 7:00 PM"); [dimmed] apps are drawn greyed out. Built from rows rather than a
 * lazy grid because it sits inside the main screen's scrolling column.
 */
@Composable
internal fun AppIconGrid(
    dev: String,
    state: PhoneState,
    pkgs: List<String>,
    onTap: (String) -> Unit,
    badge: String? = null,
    columns: Int = 4,
    notes: Map<String, String> = emptyMap(),
    dimmed: Set<String> = emptySet(),
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        pkgs.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { p ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onTap(p) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Dimmed apps (paused for a while) stay in place, greyed out.
                        Box(Modifier.alpha(if (p in dimmed) 0.35f else 1f)) {
                            AppIcon(dev, p, state.label(p), 48.dp)
                            if (badge != null) {
                                Text(
                                    badge,
                                    Modifier.align(Alignment.TopEnd)
                                        .background(MaterialTheme.colorScheme.errorContainer, CircleShape)
                                        .padding(horizontal = 5.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.label(p),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        notes[p]?.let {
                            // Two lines, so a note like "Paused until / 9:34 PM" fits under a narrow icon.
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Apps the schedule allows in the current situation but whose daily limit has run out today, so the device has
 * taken them off its home screen. A grant brings one back for a while (extra time on top of the limit), so one
 * with a grant running is shown with the other apps allowed for a while, not as scheduled.
 */
@Composable
private fun timedOutNow(dev: String, state: PhoneState): Set<String> {
    val limits by AppTime.limits.collectAsState()
    val today by AppTime.today.collectAsState()
    val bit = modeBit(state.mode)
    return AppTime.timedOutApps(limits[dev].orEmpty(), today[dev])
        .filter { it in state.home && (state.masks[it] ?: (MODE_NORMAL or MODE_LIMITED)) and bit != 0 }
        .toSet()
}

/**
 * "Allowed right now", mirroring the device's home screen: scheduled apps (tap to pause), apps allowed for a
 * while (tap to extend or stop) and apps paused for a while (greyed out; tap to allow again). Apps whose daily
 * limit has run out are under "Not allowed right now" instead.
 */
@Composable
internal fun AllowedNowSection(dev: String, state: PhoneState, now: Long) {
    var blocking by remember(dev) { mutableStateOf<String?>(null) }
    var unpausing by remember(dev) { mutableStateOf<String?>(null) }
    var granted by remember(dev) { mutableStateOf<String?>(null) }
    val bit = modeBit(state.mode)
    // Mirrors the device's home screen: scheduled apps, then apps allowed for a while, then apps paused
    // for a while (only those the schedule would otherwise allow now).
    // Wi-Fi and Bluetooth have their own section (DeviceControlsSection), not app icons.
    val forNow = appsOnly(state.home).filter { (state.masks[it] ?: (MODE_NORMAL or MODE_LIMITED)) and bit != 0 }
    // Out of time today: under "Not allowed right now", or under "allowed for a while" when given more time.
    // A paused one goes there too, since allowing it again wouldn't bring it back before midnight.
    val timedOut = timedOutNow(dev, state)
    val paused = state.blocks.filterValues { it > now }.filterKeys { it in forNow && it !in timedOut }
    val scheduled = phoneFirst(state, forNow - paused.keys - timedOut)
    val live = state.grants.filterValues { it > now }.filterKeys { !DeviceControls.isControl(it) }
    // Wi-Fi and Bluetooth allowed now (by schedule and not paused, or for a while): pills after the icons.
    val controlsNow = DeviceControls.ALL.filter { id ->
        val scheduled = id in state.home && (state.masks[id] ?: (MODE_NORMAL or MODE_LIMITED)) and bit != 0
        (scheduled && (state.blocks[id] ?: 0) <= now) || (state.grants[id] ?: 0) > now
    }

    Section(stringResource(R.string.apps_allowed_now_title)) {
        if (scheduled.isEmpty() && live.isEmpty() && paused.isEmpty() && controlsNow.isEmpty()) {
            EmptyNote(stringResource(R.string.apps_allowed_now_empty))
        }
        if (scheduled.isNotEmpty()) {
            Text(stringResource(R.string.apps_tap_to_pause), style = MaterialTheme.typography.bodySmall)
            AppIconGrid(dev, state, scheduled, onTap = { blocking = it })
        }
        if (live.isNotEmpty()) {
            Text(stringResource(R.string.apps_allowed_for_a_while), style = MaterialTheme.typography.titleSmall)
            AppIconGrid(
                dev,
                state,
                phoneFirst(state, live.keys),
                onTap = { granted = it },
                notes = live.mapValues { stringResource(R.string.apps_until_time, time(it.value)) },
            )
        }
        if (paused.isNotEmpty()) {
            Text(stringResource(R.string.apps_paused_for_a_while), style = MaterialTheme.typography.titleSmall)
            AppIconGrid(
                dev,
                state,
                phoneFirst(state, paused.keys),
                onTap = { unpausing = it },
                notes = paused.mapValues { stringResource(R.string.apps_until_time, time(it.value)) },
                dimmed = paused.keys,
            )
        }
        ControlPills(dev, controlsNow, label = { id ->
            state.grants[id]?.takeIf { it > now }?.let { stringResource(R.string.apps_control_until, DeviceControls.label(id), time(it)) }
                ?: DeviceControls.label(id)
        }, onTap = { id -> if ((state.grants[id] ?: 0) > now) granted = id else blocking = id })
    }

    blocking?.let { p ->
        LengthDialog(
            stringResource(R.string.apps_pause_how_long, state.label(p)),
            onPick = { m ->
                Hub.block(dev, p, m)
                blocking = null
            },
            onDismiss = { blocking = null },
        )
    }
    unpausing?.let { p ->
        LengthDialog(
            stringResource(R.string.apps_allow_how_long, state.label(p)),
            onPick = { m ->
                Hub.grant(dev, p, m)
                unpausing = null
            },
            onDismiss = { unpausing = null },
            extra = stringResource(R.string.apps_allow_again_now) to {
                Hub.unblock(dev, p)
                unpausing = null
            },
        )
    }
    granted?.let { p ->
        val until = state.grants[p] ?: 0

        /** Gives back what was running before a stop, as Undo for "Stop now" and "Stop all". */
        fun regrant(grants: Map<String, Long>) {
            val nowMs = System.currentTimeMillis()
            grants.filterValues { it > nowMs }.forEach { (app, end) -> Hub.grant(dev, app, ((end - nowMs) / 60_000).coerceAtLeast(1)) }
        }
        OptionsDialog(
            stringResource(R.string.apps_app_until, state.label(p), time(until)),
            onDismiss = { granted = null },
            options = listOfNotNull(
                MenuEntry(stringResource(R.string.apps_add_30_minutes)) {
                    Hub.grant(dev, p, (until - System.currentTimeMillis()) / 60_000 + 30)
                    granted = null
                },
                MenuEntry(stringResource(R.string.apps_stop_now)) {
                    val before = mapOf(p to until)
                    Hub.revoke(dev, p)
                    granted = null
                    Undo.offer(Strings.get(R.string.apps_app_stopped, state.label(p))) { regrant(before) }
                },
                if (live.size > 1) {
                    MenuEntry(stringResource(R.string.apps_stop_all)) {
                        val before = live
                        Hub.revoke(dev, "all")
                        granted = null
                        Undo.offer(Strings.get(R.string.apps_all_stopped)) { regrant(before) }
                    }
                } else {
                    null
                },
            ),
        )
    }
}

/**
 * The one order for apps everywhere in this app, matching the device's home screen: Phone first, then
 * alphabetical by name.
 */
internal fun phoneFirst(state: PhoneState, pkgs: Collection<String>): List<String> {
    val dialers = setOf("com.google.android.dialer", "com.android.dialer")
    return pkgs.sortedWith(compareBy<String>({ it !in dialers }, { state.label(it).lowercase() }))
}

/** The schedule bit for a situation name from the device. */
internal fun modeBit(mode: String) = when (mode) {
    "bedtime" -> MODE_BEDTIME
    "limited" -> MODE_LIMITED
    else -> MODE_NORMAL
}

/**
 * "Not allowed right now": apps blocked at the moment (unscheduled, outside their hours, paused, or out of
 * time today); tap one, then pick a length to allow it for a while. For an app out of time, that is extra
 * time on top of its daily limit. Hiding apps lives in the full app list.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotAllowedNowSection(dev: String, state: PhoneState) {
    var pick by remember(dev) { mutableStateOf<String?>(null) }
    // Unscheduled apps, scheduled ones the current situation excludes (e.g. at bedtime), paused ones, and
    // ones whose daily limit has run out.
    val bit = modeBit(state.mode)
    val nowMs = System.currentTimeMillis()
    // Paused apps that the schedule allows now appear greyed out under "Allowed right now" instead; ones the
    // schedule excludes anyway are listed here as usual.
    val outOfHours = appsOnly(state.home).filter { (state.masks[it] ?: (MODE_NORMAL or MODE_LIMITED)) and bit == 0 }
    val paused = state.blocks.filterValues { it > nowMs }.filterKeys { it in outOfHours }
    // Out of time today and not already given more time (those are under "Allowed right now").
    val timedOut = timedOutNow(dev, state).filter { (state.grants[it] ?: 0) <= nowMs }
    val blockedNow = outOfHours + timedOut
    val grantable = phoneFirst(state, appsOnly(blockedNow + state.others).distinct())
    val timesUp = stringResource(R.string.apps_times_up_note)
    // Wi-Fi and Bluetooth not allowed now (out of hours, paused, or never ticked): pills after the icons.
    val controlsOff = if (!state.full || DeviceControls.ALL.none { it in state.home || it in state.others || it in state.notOffered }) {
        emptyList() // not known yet, or a lock app too old to have them
    } else {
        DeviceControls.ALL.filter { id ->
            val scheduled = id in state.home && (state.masks[id] ?: (MODE_NORMAL or MODE_LIMITED)) and bit != 0
            val allowed = (scheduled && (state.blocks[id] ?: 0) <= nowMs) || (state.grants[id] ?: 0) > nowMs
            !allowed && id !in state.notOffered
        }
    }

    Section(stringResource(R.string.apps_not_allowed_now_title)) {
        Text(stringResource(R.string.apps_tap_to_allow), style = MaterialTheme.typography.bodySmall)
        AppIconGrid(
            dev,
            state,
            grantable,
            onTap = { pick = it },
            notes = paused.mapValues { stringResource(R.string.apps_paused_until_note, time(it.value)) } +
                timedOut.associateWith { timesUp },
        )
        ControlPills(dev, controlsOff, label = { id ->
            state.blocks[id]?.takeIf { it > nowMs }?.let { stringResource(R.string.apps_control_paused_until, DeviceControls.label(id), time(it)) }
                ?: DeviceControls.label(id)
        }, onTap = { pick = it })
    }

    pick?.let { p ->
        // A paused app can simply be given back, unless it is out of time today; any app can be allowed for a
        // set time.
        val outOfTime = p in timedOut
        val unpause = if (!outOfTime && (p in paused || (state.blocks[p] ?: 0) > nowMs)) {
            (
                stringResource(R.string.apps_allow_again_now) to {
                    Hub.unblock(dev, p)
                    pick = null
                }
                )
        } else {
            null
        }
        LengthDialog(
            stringResource(if (outOfTime) R.string.apps_more_time_how_long else R.string.apps_allow_how_long, state.label(p)),
            onPick = { m ->
                Hub.grant(dev, p, m)
                pick = null
            },
            onDismiss = { pick = null },
            extra = unpause,
        )
    }
}
