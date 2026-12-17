package home.phonelock;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Between a restart and the first unlock the phone answers only what finding it needs; the rest waits. */
public class DirectBootTest {
    @Test
    public void aLostPhoneCanBeFoundAndRung() {
        for (String t : new String[] {"locate", "ring", "status"}) assertTrue(t, DirectBoot.answers(t));
    }

    @Test
    public void everythingElseWaitsForTheUnlock() {
        // "big" carries any message too large to send directly, so it can't be answered by its type.
        String[] waiting = {
            "grant",
            "revoke",
            "block",
            "appmode",
            "schedule",
            "pin",
            "parentmode",
            "release",
            "uninstall",
            "files",
            "chat",
            "chatsync",
            "track",
            "screen",
            "big",
            "",
            "something-new"
        };
        for (String t : waiting) assertFalse(t, DirectBoot.answers(t));
    }

    @Test
    public void parentsAreToldOnlyAboutTheirOwnActionsWaiting() {
        assertTrue(DirectBoot.expected("grant"));
        assertTrue(DirectBoot.expected("chat"));
        assertTrue(DirectBoot.expected("big"));
        // Answered at once, so nothing waits.
        assertFalse(DirectBoot.expected("locate"));
        // Sent by parent apps on their own, nobody tapped anything.
        assertFalse(DirectBoot.expected("chatsync"));
        assertFalse(DirectBoot.expected("chatread"));
        assertFalse(DirectBoot.expected("icons"));
        assertFalse(DirectBoot.expected("track"));
    }
}
