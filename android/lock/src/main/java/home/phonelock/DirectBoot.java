package home.phonelock;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;
import android.provider.Settings;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The time between a restart and the first unlock, when Android keeps the app's ordinary storage encrypted and
 * most other apps stopped ("Direct Boot"). A phone lost then must still be found, so the remote service, the
 * location log and the ring screen run in it ({@code directBootAware} in the manifest); nothing else does.
 *
 * <p>Only what finding the phone needs is answered while locked ({@link #answers}). Every other message waits for
 * the unlock: the phone keeps nothing of it, only the place in the hub's stream where this start began, and asks
 * the hub for everything since then once unlocked. The messages then arrive as they do on a phone that was
 * offline, with the same limits on how late each may be.
 *
 * <p>Code that runs here may use only device-protected storage ({@link Policy#prefs} is). The chat thread and
 * downloaded updates aren't there, and Android's list of apps is incomplete, so {@link Policy#apply}, the chat
 * and the updater do nothing until the unlock. Android itself keeps the restrictions, hidden apps and suspended
 * apps in force across a restart.
 */
final class DirectBoot {
    /** The boot (Settings.Global.BOOT_COUNT) whose start was already handled; see {@link #startedThisBoot}. */
    private static final String KEY_BOOT = "boot_handled";
    /** Where in the hub's stream the first connection of this locked start began. */
    private static final String KEY_SINCE = "locked_since";
    /** Whether any message since then was left waiting for the unlock. */
    private static final String KEY_WAITING = "locked_waiting";

    /** Whether the parents were told in this locked period that their changes wait. */
    private static final String KEY_TOLD = "locked_told";

    /**
     * Messages answered while locked: where the phone is, ringing it, and how it is doing. Not {@code track}: the
     * location log can't be read yet, and an answer holding only the newest readings would make a parent app skip
     * the older ones for good. New readings reach every parent as they are taken.
     */
    private static final Set<String> ANSWERED = new HashSet<>(Arrays.asList("locate", "ring", "status"));
    /** Messages parent apps send by themselves; leaving one waiting isn't worth telling the parents about. */
    private static final Set<String> ROUTINE = new HashSet<>(Arrays.asList("chatread", "chatsync", "icons", "track"));

    /** Set once unlocked: a phone doesn't go back to this state without restarting. */
    private static volatile boolean unlocked;

    private DirectBoot() {}

    /** Whether the phone has restarted and not been unlocked since. False on a phone with no such state. */
    static boolean locked(Context c) {
        if (unlocked) return false;
        unlocked = c.getSystemService(UserManager.class).isUserUnlocked();
        return !unlocked;
    }

    /**
     * Whether somebody has to unlock the phone with a PIN, pattern or password before it leaves this state. A
     * phone without a screen lock passes through it by itself within seconds.
     */
    static boolean needsUnlock(Context c) {
        return locked(c) && c.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    // ---------- once per start ----------

    /** Whether {@link #markStarted} was already called since the phone last started. */
    static boolean startedThisBoot(Context c) {
        int boot = bootCount(c);
        return boot > 0 && Policy.prefs(c).getInt(KEY_BOOT, 0) == boot;
    }

    /** Remembers that this start was handled, so the second boot broadcast (after the unlock) doesn't repeat it. */
    static void markStarted(Context c) {
        Policy.prefs(c).edit().putInt(KEY_BOOT, bootCount(c)).commit();
    }

    /** How many times the phone has started, or 0 if Android doesn't say. */
    private static int bootCount(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    // ---------- messages that wait ----------

    /** Whether a parent's message of {@code type} is answered before the first unlock. */
    static boolean answers(String type) {
        return ANSWERED.contains(type);
    }

    /** Whether a waiting message of {@code type} is something a parent did and expects to see happen. */
    static boolean expected(String type) {
        return !answers(type) && !ROUTINE.contains(type);
    }

    /** Notes that a message is left waiting for the unlock. */
    static void leaveWaiting(Context c) {
        Policy.prefs(c).edit().putBoolean(KEY_WAITING, true).commit();
    }

    /** True the first time it is called in a locked period: the parents should be told that changes wait. */
    static boolean tellWaiting(Context c) {
        SharedPreferences p = Policy.prefs(c);
        if (p.getBoolean(KEY_TOLD, false)) return false;
        p.edit().putBoolean(KEY_TOLD, true).commit();
        return true;
    }

    /**
     * Remembers {@code since}, where the hub's stream is being read from, at the first connection while locked.
     * Kept over another restart without an unlock, since what waited before it is still waiting.
     */
    static void connecting(Context c, String since) {
        SharedPreferences p = Policy.prefs(c);
        if (!p.contains(KEY_SINCE)) p.edit().putString(KEY_SINCE, since).commit();
    }

    /** Whether the phone was unlocked but {@link #finish} hasn't run yet, so the hub connection must be renewed. */
    static boolean finishDue(Context c) {
        return !locked(c) && Policy.prefs(c).contains(KEY_SINCE);
    }

    /**
     * Ends the locked period: if messages were left waiting, winds the stream back so the next connection brings
     * them again (those already answered are dropped as duplicates). Call only on the listener thread, between
     * connections, so a message being handled can't move the stream forward again.
     */
    static void finish(Context c) {
        SharedPreferences p = Policy.prefs(c);
        SharedPreferences.Editor e =
                p.edit().remove(KEY_SINCE).remove(KEY_WAITING).remove(KEY_TOLD);
        if (p.getBoolean(KEY_WAITING, false)) e.putString("ntfy_last_id", p.getString(KEY_SINCE, null));
        e.commit();
    }
}
