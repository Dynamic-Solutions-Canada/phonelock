package home.phonelock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Brings the lock app back after the phone starts or the app is updated. Android reports a start twice: as soon
 * as the system is up (LOCKED_BOOT_COMPLETED, possibly before anyone unlocks the phone, see {@link DirectBoot})
 * and again once it is unlocked (BOOT_COMPLETED).
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        boolean updated = Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction());
        // Before anything sends text: a phone paired by the English-only lock app stays English. Best effort,
        // as nothing here may stop the lock coming back after an update.
        if (updated) {
            try {
                Language.keepEnglishAfterUpdate(c);
            } catch (RuntimeException e) {
                android.util.Log.w(Policy.TAG, "language after update: " + e);
            }
        }
        Language.restoreWhileLocked(c);
        // In the app's language, which Android may not have applied to c yet.
        if (!updated && !DirectBoot.startedThisBoot(c)) onStarted(Language.localized(c));
        // Does nothing until the first unlock; the second broadcast applies it then.
        Policy.apply(c);
        RemoteService.start(c);
        // Bring our home screen (and the kiosk) straight back: while this app was being updated, Android
        // fell back to the system launcher, which would otherwise stay in front until Home is pressed.
        if (updated) {
            // In the app's language, which Android may not have applied to c yet if it was only just set.
            Updater.reportIfUpdated(Language.localized(c));
            try {
                c.startActivity(new Intent(c, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                android.util.Log.w(Policy.TAG, "home after update: " + e);
            }
        }
    }

    /** What a restart means, done once for each: at the first broadcast, unless the pairing isn't readable yet. */
    private static void onStarted(Context c) {
        // A reboot always ends parent mode.
        Policy.storeParentUntil(c, 0);
        // Android forgot the location log's alarm; without this it would be thought still set.
        LocationLog.forgetAlarm(c);
        // The note needs the pairing. If the keystore isn't ready yet, the broadcast after the unlock sends it.
        if (DirectBoot.locked(c) && !Remote.paired(c)) return;
        DirectBoot.markStarted(c);
        // Pairs with "Turning off": parents see when it came back, even if it starts without signal.
        int level = Battery.level(c);
        // When it started, which may be well before this runs (the pairing may be readable only after the unlock).
        long bootAt = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
        Outbox.turnedOn(c, turnedOn(c, level, DirectBoot.needsUnlock(c)), bootAt, level);
    }

    /** "Turned on", with the battery {@code level} unless it is unknown (-1), and whether it still waits for an unlock. */
    private static String turnedOn(Context c, int level, boolean needsUnlock) {
        if (level < 0) {
            return c.getString(needsUnlock ? R.string.home_event_turned_on_locked : R.string.home_event_turned_on);
        }
        return c.getString(
                needsUnlock ? R.string.home_event_turned_on_locked_battery : R.string.home_event_turned_on_battery,
                level);
    }
}
