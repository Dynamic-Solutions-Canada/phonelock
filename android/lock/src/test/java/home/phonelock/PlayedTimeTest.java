package home.phonelock;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/** The record of when each app was playing, built from the service's samples. */
public class PlayedTimeTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long TICK = 20_000L;
    private static final Set<String> MUSIC = Collections.singleton("music");

    @Test
    public void samplesATickApartMakeOneStretch() {
        PlayedTime p = new PlayedTime();
        for (int i = 0; i <= 3; i++) p.sample(MUSIC, NOW + i * TICK);
        List<long[]> s = p.between(0, Long.MAX_VALUE).get("music");
        assertEquals(1, s.size());
        assertArrayEquals(new long[] {NOW, NOW + 3 * TICK}, s.get(0));
    }

    @Test
    public void aLongGapStartsANewStretchAndIsNotCounted() {
        PlayedTime p = new PlayedTime();
        p.sample(MUSIC, NOW);
        p.sample(MUSIC, NOW + TICK);
        p.sample(MUSIC, NOW + TICK + PlayedTime.JOIN_GAP_MS + 1);
        p.sample(MUSIC, NOW + 2 * TICK + PlayedTime.JOIN_GAP_MS + 1);
        List<long[]> s = p.between(0, Long.MAX_VALUE).get("music");
        assertEquals(2, s.size());
        assertEquals(TICK, s.get(0)[1] - s.get(0)[0]);
        assertEquals(TICK, s.get(1)[1] - s.get(1)[0]);
    }

    @Test
    public void aSingleSampleCountsNothing() {
        PlayedTime p = new PlayedTime();
        p.sample(MUSIC, NOW);
        assertTrue(p.between(0, Long.MAX_VALUE).isEmpty());
    }

    @Test
    public void stretchesAreClippedToTheWindow() {
        PlayedTime p = new PlayedTime();
        for (int i = 0; i <= 6; i++) p.sample(MUSIC, NOW + i * TICK);
        Map<String, List<long[]>> m = p.between(NOW + TICK, NOW + 4 * TICK);
        assertArrayEquals(
                new long[] {NOW + TICK, NOW + 4 * TICK}, m.get("music").get(0));
    }

    @Test
    public void aClockStepBackwardsIsIgnored() {
        PlayedTime p = new PlayedTime();
        p.sample(MUSIC, NOW);
        p.sample(MUSIC, NOW + TICK);
        assertFalse(p.sample(MUSIC, NOW - TICK));
        assertEquals(1, p.between(0, Long.MAX_VALUE).get("music").size());
    }

    @Test
    public void pruneDropsOnlyStretchesThatEndedBefore() {
        PlayedTime p = new PlayedTime();
        p.sample(MUSIC, NOW);
        p.sample(MUSIC, NOW + TICK);
        assertFalse(p.prune(NOW));
        assertTrue(p.prune(NOW + TICK + 1));
        assertTrue(p.between(0, Long.MAX_VALUE).isEmpty());
    }
}
