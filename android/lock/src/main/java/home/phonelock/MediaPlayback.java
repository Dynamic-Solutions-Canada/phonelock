package home.phonelock;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.util.Log;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

/**
 * Which apps are playing music or video, read from Android's media sessions. Used to count listening in the
 * background toward daily limits ({@link PlayedTime}, {@link AppTime}) and to pause a blocked app's player
 * ({@link PlaybackStop}).
 *
 * <p>Needs notification listener access for {@link MediaWatch}, granted once over adb at setup. Without it
 * every call here reports "can't tell" (null) or does nothing, and only time on screen counts.
 */
final class MediaPlayback {
    private static final String KEY = "played_time";

    /** The stored record, loaded once; guarded by the class lock. */
    private static PlayedTime played;

    private MediaPlayback() {}

    private static ComponentName listener(Context c) {
        return new ComponentName(c, MediaWatch.class);
    }

    /** Whether the media sessions are visible to this app (notification listener access granted). */
    static boolean permitted(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return nm != null && nm.isNotificationListenerAccessGranted(listener(c));
    }

    /** The active sessions that are playing now, or null when access is missing. */
    private static List<MediaController> sessions(Context c) {
        if (!permitted(c)) return null;
        try {
            return c.getSystemService(MediaSessionManager.class).getActiveSessions(listener(c));
        } catch (Exception e) {
            Log.w(Policy.TAG, "media sessions: " + e);
            return null;
        }
    }

    private static boolean isPlaying(MediaController mc) {
        PlaybackState s = mc.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    /** Packages playing music or video now, or null when there's no telling (access missing). */
    static Set<String> playingApps(Context c) {
        List<MediaController> list = sessions(c);
        if (list == null) return null;
        Set<String> out = new HashSet<>();
        for (MediaController mc : list) if (isPlaying(mc)) out.add(mc.getPackageName());
        return out;
    }

    /**
     * Asks every playing session of {@code pkgs} to pause, as its own pause button would. Returns the packages
     * asked, or null when access is missing.
     */
    static Set<String> pause(Context c, Set<String> pkgs) {
        List<MediaController> list = sessions(c);
        if (list == null) return null;
        Set<String> asked = new HashSet<>();
        for (MediaController mc : list) {
            if (!pkgs.contains(mc.getPackageName()) || !isPlaying(mc)) continue;
            try {
                mc.getTransportControls().pause();
                asked.add(mc.getPackageName());
            } catch (Exception e) {
                Log.w(Policy.TAG, "pause " + mc.getPackageName() + ": " + e);
            }
        }
        return asked;
    }

    // ---------- the record of playing ----------

    /**
     * Notes which apps are playing now, on the service's timer. Also pauses a blocked app that started
     * playing again (a headset's play button can reach its player after it was paused).
     */
    static void sample(Context c) {
        // Runs on the service's timer: never let a media session quirk take the service down.
        try {
            Set<String> playing = playingApps(c);
            if (playing == null) return;
            long now = System.currentTimeMillis();
            synchronized (MediaPlayback.class) {
                PlayedTime p = load(c);
                boolean changed = p.sample(playing, now);
                // Keep yesterday as well: the day's record is finished just after midnight.
                changed |= p.prune(startOfYesterday(now));
                if (changed) save(c, p);
            }

            Set<String> blocked = new HashSet<>(playing);
            blocked.retainAll(Policy.suspendedApps(c));
            PlaybackStop.forBlocked(c, blocked);
        } catch (Exception e) {
            Log.w(Policy.TAG, "media sample: " + e);
        }
    }

    /** Each app's playing stretches within [{@code from}, {@code to}]; empty when nothing was recorded. */
    static synchronized Map<String, List<long[]>> intervals(Context c, long from, long to) {
        return load(c).between(from, to);
    }

    private static PlayedTime load(Context c) {
        if (played == null) {
            JSONObject o = null;
            try {
                o = new JSONObject(Policy.prefs(c).getString(KEY, "{}"));
            } catch (Exception e) {
                Log.w(Policy.TAG, "played time: " + e);
            }
            played = PlayedTime.fromJson(o);
        }
        return played;
    }

    private static void save(Context c, PlayedTime p) {
        try {
            Policy.prefs(c).edit().putString(KEY, p.toJson().toString()).apply();
        } catch (Exception e) {
            Log.w(Policy.TAG, "save played time: " + e);
        }
    }

    private static long startOfYesterday(long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_YEAR, -1);
        return cal.getTimeInMillis();
    }
}
