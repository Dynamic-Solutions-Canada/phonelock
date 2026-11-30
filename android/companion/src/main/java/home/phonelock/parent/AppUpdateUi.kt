package home.phonelock.parent

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString

/**
 * This app's own update, as [AppUpdate] reports it. Each build flavor has its own [AppUpdate]: the GitHub
 * build checks the public releases and installs with the parent's confirmation; the Play build leaves updates
 * to the Play Store and reports nothing.
 *
 * [installed] and [latest] are version codes ([latest] is 0 until a newer release is known), [size] is the
 * newer APK's size in bytes, [busy] is true while it downloads or installs, and [progress] (0..1) is how far
 * the download is. [laterVersion] and [laterUntil] (ms) are the parent's last Later on the main screen's card.
 */
data class UpdateState(
    val installed: Int = 0,
    val latest: Int = 0,
    val size: Long = 0,
    val busy: Boolean = false,
    val progress: Float? = null,
    val laterVersion: Int = 0,
    val laterUntil: Long = 0,
) {
    val available: Boolean get() = latest > installed

    /**
     * Whether the main screen offers the update at [now]: a newer version is out and the parent hasn't put this
     * one off with Later in the last three days (a newer version than the one put off shows at once). Always
     * while it downloads or installs, so its progress shows.
     */
    fun offered(now: Long): Boolean = busy || (available && !(laterVersion == latest && now < laterUntil))
}

/**
 * The main screen's card for a newer version of this app: Later (hidden for three days) and Update, or the
 * download's progress once started. [now] is the main screen's ticking clock, so the card comes back by itself
 * when Later runs out. Only in builds that update themselves; the Play build shows nothing.
 */
@Composable
internal fun AppUpdateHint(now: Long) {
    if (!AppUpdate.SUPPORTED) return
    val st by AppUpdate.state.collectAsState()
    if (!st.offered(now)) return

    if (st.busy) {
        HintCard(
            st.progress?.let { stringResource(R.string.device_app_downloading, st.latest, (it * 100).toInt()) }
                ?: stringResource(R.string.device_app_installing, st.latest),
        ) { ProgressTrack(true) }
        return
    }
    HintCard(stringResource(R.string.device_app_available, st.latest)) {
        // At the start like the other cards' buttons, with Update after Later, as a dialog orders its buttons.
        Row {
            TextButton(onClick = { AppUpdate.later() }) { Text(stringResource(R.string.device_app_later)) }
            TextButton(onClick = { AppUpdate.install() }) { Text(stringResource(R.string.device_app_update)) }
        }
    }
}

/**
 * The About screen's "Updates" section: either "Update to …" or "Check for updates", with progress while an
 * update downloads and installs. Shown only in builds that update themselves (the GitHub build); the Play
 * Store build leaves updates to Play and omits the section (BRAND-8).
 */
@Composable
internal fun AppUpdateSection() {
    if (!AppUpdate.SUPPORTED) return
    val st by AppUpdate.state.collectAsState()

    Section(stringResource(R.string.about_updates)) {
        ProgressTrack(st.busy)
        when {
            st.busy -> Text(
                st.progress?.let { stringResource(R.string.device_app_downloading, st.latest, (it * 100).toInt()) }
                    ?: stringResource(R.string.device_app_installing, st.latest),
                style = MaterialTheme.typography.bodyMedium,
            )

            st.available -> ListRow(
                stringResource(R.string.device_app_update_to, st.latest),
                AnnotatedString(stringResource(R.string.device_app_update_detail, st.size / (1024 * 1024))),
                leading = { SymbolBadge("⬇") },
                onClick = { AppUpdate.install() },
                titleLines = 2,
            )

            else -> ListRow(
                stringResource(R.string.about_check_for_updates),
                AnnotatedString(stringResource(R.string.device_app_check_detail)),
                leading = { SymbolBadge("⬆") },
                onClick = { AppUpdate.check(asked = true) },
                titleLines = 2,
            )
        }
    }
}
