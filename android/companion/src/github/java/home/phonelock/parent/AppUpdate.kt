package home.phonelock.parent

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Updates this app (GitHub build) from the public PhoneLock releases, the same place the lock app updates
 * from. A small version file (parent-app-version.json: {versionCode, sha256, size}) is checked at most every
 * few hours, when the app comes to the front and from an hourly alarm ([Tick]), so a parent who doesn't open
 * the app still hears of it, whether or not the background connection runs. A newer version is announced once
 * by notification (not while the app is in front, where the main screen's card already shows it), and offered
 * on the main screen until the parent updates or taps Later, and in Settings. Nothing is downloaded until the parent taps Update (the APK is large), and the
 * download and install always start from the app in front, since Android won't show its install confirmation
 * for an app in the background.
 *
 * The download must match the advertised checksum, be this app, be the advertised newer version, and be
 * signed with the same key as the installed app; otherwise it is deleted and never installed.
 */
object AppUpdate {
    const val SUPPORTED = true

    private const val TAG = "AppUpdate"

    private const val VERSION_FILE = "parent-app-version.json"
    private const val APK_FILE = "PhoneLock-parent-app.apk"

    private const val CHECK_EVERY_MS = 6 * 3600_000L

    /** How soon a check that failed (no connection to GitHub) is tried again. */
    private const val RETRY_MS = 30 * 60_000L

    /** How long Later hides the main screen's update card. */
    private const val LATER_MS = 3 * 24 * 3600_000L

    /** The notification channel for this app's own updates, and the one notification it shows. */
    private const val CHANNEL = "updates"
    private const val NOTIFICATION_ID = 0x5550

    /**
     * The extra on MainActivity's intent from the notification's Update button: a one-time token, so the update
     * starts once open. MainActivity is exported, so a plain flag would let any app start the download.
     */
    const val EXTRA_UPDATE = "update"

    /** How often the alarm looks; [checkIfDue] decides whether a check is actually due. */
    private const val TICK_MS = AlarmManager.INTERVAL_HOUR

    /** Far above the real size (about 55 MB), only to stop a runaway download. */
    private const val MAX_APK = 200L * 1024 * 1024

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { AppUpdatePrefs(app) }

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Whether the main screen is in front (set by MainActivity): then a new version needs no notification. */
    @Volatile var inFront = false

    /** True while a check runs, so the alarm and the app coming to the front never check at once. */
    private val checking = AtomicBoolean(false)

    /** Called once at app start; shows a newer version found by an earlier check straight away. */
    fun init(c: Context) {
        app = c.applicationContext
        _state.value = UpdateState(
            installed = installedVersion(),
            latest = prefs.latest,
            size = prefs.size,
            laterVersion = prefs.laterVersion,
            laterUntil = prefs.laterUntil,
        )
        // Updated (or the release withdrawn): an old announcement no longer applies.
        if (!_state.value.available) cancelNotification()
        scheduleTicks()
    }

    /**
     * The hourly alarm that keeps checking while the app isn't open. Inexact and not waking the phone: Android
     * runs it alongside other work, and a check every few hours is all it needs. Set again at each app start
     * (alarms don't survive a restart of the phone; the app starts again at boot).
     */
    private fun scheduleTicks() {
        val pi = PendingIntent.getBroadcast(app, 0, Intent(app, Tick::class.java), PendingIntent.FLAG_IMMUTABLE)
        app.getSystemService(AlarmManager::class.java)
            .setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + TICK_MS, TICK_MS, pi)
    }

    /** The alarm: checks if one is due, off the main thread, keeping the app alive until it's done. */
    class Tick : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pending = goAsync()
            thread(name = "update-check") {
                try {
                    if (due()) runCheck(asked = false)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    /** Whether the last check (or failed attempt) was long enough ago. */
    private fun due(): Boolean = System.currentTimeMillis() - prefs.checkedAt >= CHECK_EVERY_MS

    /** Checks for a newer release if one is due (the app came to the front). */
    fun checkIfDue() {
        if (due()) check(asked = false)
    }

    /** Later on the main screen's card: hides it for three days, or until a newer version than this one. */
    fun later() {
        val st = _state.value
        val until = System.currentTimeMillis() + LATER_MS
        prefs.later(st.latest, until)
        // Put off on purpose: no notification for this version afterwards either.
        prefs.announced = st.latest
        _state.update { it.copy(laterVersion = st.latest, laterUntil = until) }
        cancelNotification()
    }

    /**
     * Fetches the newest release's version file, in the background. [asked] is true when the parent tapped "Check
     * for update", so the result is always said.
     */
    fun check(asked: Boolean) {
        scope.launch { runCheck(asked) }
    }

    /**
     * The check itself, blocking; skipped when another is running. A background check speaks only to announce a
     * new version once, by notification, and only while the app isn't in front (the main screen's card shows it
     * there, and the notification waits for a later check once the parent has left without acting on it).
     */
    private fun runCheck(asked: Boolean) {
        if (!checking.compareAndSet(false, true)) return
        try {
            val v = fetchVersion()
            prefs.checkedAt = System.currentTimeMillis()
            if (v == null) {
                // Releases from before this updater have no version file for this app.
                if (asked) Undo.notify(Strings.get(R.string.device_app_none_published))
                return
            }
            remember(v)
            val st = _state.value
            when {
                !st.available -> if (asked) Undo.notify(Strings.get(R.string.device_app_up_to_date, st.installed))
                asked -> offer(st.latest)
                prefs.announced != st.latest && !inFront && notifyAvailable(st.latest) -> prefs.announced = st.latest
            }
        } catch (e: Exception) {
            Log.w(TAG, "check: $e")
            // Not checked: try again in half an hour rather than in six.
            prefs.checkedAt = System.currentTimeMillis() - CHECK_EVERY_MS + RETRY_MS
            if (asked) Undo.notify(Strings.get(R.string.device_app_check_failed, e.message ?: Strings.get(R.string.device_app_no_connection)))
        } finally {
            checking.set(false)
        }
    }

    /**
     * The notification's Update button opened the app with [token]: starts the update if it is the token that
     * notification carried (each works once), since an app's intent can come from any other app.
     */
    fun startFromNotification(token: String?) {
        val expected = prefs.notifyToken
        if (token.isNullOrEmpty() || token != expected) return
        prefs.notifyToken = ""
        install()
    }

    /** Downloads the newer version, verifies it, and hands it to Android to install (which asks the parent). */
    fun install() {
        if (_state.value.busy || !_state.value.available) return
        cancelNotification()
        prefs.announced = _state.value.latest
        _state.update { it.copy(busy = true, progress = 0f) }
        scope.launch {
            try {
                val apk = downloadVerified()
                _state.update { it.copy(progress = null) }
                commit(apk)
                // Android now shows its confirmation; the result comes to [Result].
            } catch (e: Exception) {
                Log.w(TAG, "install: $e")
                failed(e.message ?: Strings.get(R.string.device_app_download_failed))
            }
        }
    }

    // ---------- steps ----------

    /** The newest release's version file, or null when that release has none (HTTP 404). */
    private fun fetchVersion(): JSONObject? {
        val f = File(app.cacheDir, VERSION_FILE)
        return try {
            Releases.download(Releases.LATEST + VERSION_FILE, f, maxBytes = 64 * 1024)
            JSONObject(f.readText())
        } catch (e: FileNotFoundException) {
            null
        } finally {
            f.delete()
        }
    }

    /** Stores what [v] advertises, so Settings shows it now and after a restart. */
    private fun remember(v: JSONObject) {
        val latest = v.getInt("versionCode")
        prefs.remember(latest, v.getString("sha256"), v.optLong("size"))
        _state.update { it.copy(installed = installedVersion(), latest = latest, size = v.optLong("size")) }
    }

    /** Announces version [latest] with an Update button. */
    private fun offer(latest: Int) = Undo.action(Strings.get(R.string.device_app_available, latest), Strings.get(R.string.device_app_update)) { install() }

    /**
     * Posts the notification that version [latest] is out: tapping it opens the app (whose main screen offers the
     * update), and its Update button opens the app and starts the update there, since the download's progress and
     * Android's install confirmation need the app in front. False when notifications are off for this app, so
     * the version is announced once they are back on.
     */
    private fun notifyAvailable(latest: Int): Boolean {
        val nm = app.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return false
        // Created here rather than with the others in Hub.channels: only this build has the updater.
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, Strings.get(R.string.device_app_update_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val token = Crypto.randomId()
        prefs.notifyToken = token
        fun open(code: Int, extra: String?) = PendingIntent.getActivity(
            app,
            code,
            Intent(app, MainActivity::class.java).apply { if (extra != null) putExtra(EXTRA_UPDATE, extra) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(Strings.get(R.string.device_app_update_title))
            .setContentText(Strings.get(R.string.device_app_available, latest))
            .setContentIntent(open(NOTIFICATION_ID, extra = null))
            .addAction(Notification.Action.Builder(null, Strings.get(R.string.device_app_update), open(NOTIFICATION_ID + 1, token)).build())
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID, n)
        return true
    }

    private fun cancelNotification() {
        app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    /** Downloads the advertised APK and returns it only if every check passes; otherwise deletes it and throws. */
    private fun downloadVerified(): File {
        val latest = _state.value.latest
        val apk = File(app.cacheDir, "parent-update.apk")
        val sha = Releases.download(Releases.LATEST + APK_FILE, apk, MAX_APK) { p ->
            _state.update { it.copy(progress = p) }
        }

        val info = Releases.inspect(app.packageManager, apk)
        val ownSigner = Releases.installedSigner(app.packageManager, app.packageName)
        val problem = when {
            !sha.equals(prefs.sha256, ignoreCase = true) ->
                Strings.get(R.string.device_app_bad_checksum)

            info == null -> Strings.get(R.string.device_app_not_an_app)

            info.packageName != app.packageName -> Strings.get(R.string.device_app_different_app)

            info.versionCode.toInt() != latest || latest <= installedVersion() -> Strings.get(R.string.device_app_different_version)

            ownSigner == null || info.signer != ownSigner -> Strings.get(R.string.device_app_bad_signature)

            else -> null
        }
        if (problem != null) {
            apk.delete()
            // Forget the check, so the next one fetches the version file again.
            prefs.forgetCheck()
            throw IllegalStateException(problem)
        }
        return apk
    }

    /** Writes [apk] into an install session and commits it; Android replies through [Result]. */
    private fun commit(apk: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(apk.length())
            // Lets Android skip its prompt once this app is the one that installed itself last time; the first
            // update (over a build installed some other way) is always confirmed.
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val reply = Intent(app, Result::class.java)
            // Mutable: the installer adds its status (and the confirmation screen) to this intent.
            val pending = PendingIntent.getBroadcast(
                app,
                id,
                reply,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
        apk.delete()
    }

    /** Ends a failed or cancelled update and says why. */
    private fun failed(why: String) {
        _state.update { it.copy(busy = false, progress = null) }
        Undo.notify(Strings.get(R.string.device_app_update_failed, why))
    }

    private fun installedVersion(): Int = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode.toInt()

    /**
     * Android's answers about an install session: it needs the parent's confirmation (shown now, since they
     * just tapped Update in the app), it failed, or the parent cancelled. A successful update replaces this
     * app, so there's nothing to do for that (the app restarts; BootReceiver restarts the service).
     */
    class Result : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return failed(Strings.get(R.string.device_app_no_confirmation))
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }

                PackageInstaller.STATUS_SUCCESS -> {}

                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    _state.update { it.copy(busy = false, progress = null) }
                    Undo.notify(Strings.get(R.string.device_app_update_cancelled))
                }

                else -> failed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: Strings.get(R.string.device_app_install_failed))
            }
        }
    }
}
