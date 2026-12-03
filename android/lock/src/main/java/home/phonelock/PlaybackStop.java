package home.phonelock;

import android.content.Context;
import android.media.AudioManager;
import android.util.Log;
import java.util.Set;

/**
 * Pauses music or video in an app that is blocked (its time limit ran out, the schedule changed).
 *
 * <p>Android already does most of this: when the lock suspends an app, Android takes audio focus from it, which
 * makes a well-behaved player pause, and from Android 17 it also mutes the app. This is the gentle backstop
 * for the rest: it presses the blocked app's own pause button through its media session, so a player that
 * ignores losing focus still stops, and one restarted afterwards (a headset's play button reaches it) is
 * paused again on the next tick ({@link MediaPlayback#sample}). Nothing is force-closed.
 *
 * <p>Needs media session access ({@link MediaPlayback}); without it this does nothing and Android's own
 * handling is all there is.
 */
final class PlaybackStop {
    private PlaybackStop() {}

    /** Pauses whichever of {@code blocked} (packages the lock suspended) are playing. Safe from any thread. */
    static void forBlocked(Context c, Set<String> blocked) {
        if (blocked.isEmpty()) return;
        try {
            AudioManager am = c.getSystemService(AudioManager.class);
            if (am == null || !am.isMusicActive()) return;
            Set<String> paused = MediaPlayback.pause(c, blocked);
            if (paused != null && !paused.isEmpty()) Log.i(Policy.TAG, "paused blocked app " + paused);
        } catch (Exception e) {
            Log.w(Policy.TAG, "playback stop: " + e);
        }
    }
}
