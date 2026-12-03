package home.phonelock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * When each app was playing music or video, built from samples taken every few seconds ({@link
 * MediaPlayback#sample}). Android keeps no history of playback, so the lock app keeps its own; {@link AppTime}
 * adds it to the time on screen, so listening in the background counts toward an app's daily limit.
 *
 * <p>Pure bookkeeping with no Android calls, so it is unit tested. Stretches are {@code [start, end]} in ms.
 */
final class PlayedTime {
    /**
     * A sample this soon after the last one continues the same stretch. Longer than the service's 20 s
     * tick, so a late tick doesn't split listening in two; a gap longer than this isn't counted.
     */
    static final long JOIN_GAP_MS = 60_000;

    private final Map<String, List<long[]>> apps = new HashMap<>();

    /**
     * Records that {@code playing} were playing at {@code now}: extends each app's current stretch, or starts
     * a new one. A new stretch counts from this sample, so up to one tick is missed at the start.
     * Returns whether anything changed.
     */
    boolean sample(Set<String> playing, long now) {
        boolean changed = false;
        for (String pkg : playing) {
            List<long[]> list = apps.computeIfAbsent(pkg, k -> new ArrayList<>());
            long[] last = list.isEmpty() ? null : list.get(list.size() - 1);
            if (last != null && now >= last[1] && now - last[1] <= JOIN_GAP_MS) {
                last[1] = now;
            } else if (last == null || now > last[1]) {
                list.add(new long[] {now, now});
            } else {
                continue; // a clock step backwards: ignore the sample rather than count it twice
            }
            changed = true;
        }
        return changed;
    }

    /** Each app's stretches within [{@code from}, {@code to}], clipped to it; empty stretches left out. */
    Map<String, List<long[]>> between(long from, long to) {
        Map<String, List<long[]>> out = new HashMap<>();
        for (Map.Entry<String, List<long[]>> e : apps.entrySet()) {
            for (long[] iv : e.getValue()) {
                long s = Math.max(iv[0], from);
                long t = Math.min(iv[1], to);
                if (t > s)
                    out.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(new long[] {s, t});
            }
        }
        return out;
    }

    /** Forgets stretches that ended before {@code before}. Returns whether anything was dropped. */
    boolean prune(long before) {
        boolean changed = false;
        for (Iterator<Map.Entry<String, List<long[]>>> it = apps.entrySet().iterator(); it.hasNext(); ) {
            List<long[]> list = it.next().getValue();
            changed |= list.removeIf(iv -> iv[1] < before);
            if (list.isEmpty()) it.remove();
        }
        return changed;
    }

    /** Stored form: {@code {package: [[start, end], ...]}}. */
    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, List<long[]>> e : apps.entrySet()) {
            JSONArray a = new JSONArray();
            for (long[] iv : e.getValue()) a.put(new JSONArray().put(iv[0]).put(iv[1]));
            o.put(e.getKey(), a);
        }
        return o;
    }

    /** Reads {@link #toJson}'s form, skipping anything malformed. */
    static PlayedTime fromJson(JSONObject o) {
        PlayedTime p = new PlayedTime();
        if (o == null) return p;
        for (Iterator<String> keys = o.keys(); keys.hasNext(); ) {
            String pkg = keys.next();
            JSONArray a = o.optJSONArray(pkg);
            if (a == null) continue;
            List<long[]> list = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                JSONArray iv = a.optJSONArray(i);
                if (iv == null || iv.length() != 2) continue;
                long s = iv.optLong(0);
                long t = iv.optLong(1);
                if (t >= s && s > 0) list.add(new long[] {s, t});
            }
            if (!list.isEmpty()) p.apps.put(pkg, list);
        }
        return p;
    }
}
