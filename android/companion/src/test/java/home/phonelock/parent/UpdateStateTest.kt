package home.phonelock.parent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the main screen offers this app's update: a newer version, unless put off with Later for three days. */
class UpdateStateTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 3600_000L

    @Test
    fun aNewerVersionIsOffered() {
        assertTrue(UpdateState(installed = 85, latest = 86).offered(now))
        assertFalse(UpdateState(installed = 86, latest = 86).offered(now))
        assertFalse(UpdateState(installed = 86, latest = 0).offered(now))
    }

    @Test
    fun laterHidesThatVersionUntilItRunsOut() {
        val st = UpdateState(installed = 85, latest = 86, laterVersion = 86, laterUntil = now + 3 * day)
        assertFalse(st.offered(now))
        assertFalse(st.offered(now + 3 * day - 1))
        assertTrue(st.offered(now + 3 * day))
    }

    @Test
    fun aNewerVersionThanTheOnePutOffShowsAtOnce() {
        assertTrue(UpdateState(installed = 85, latest = 87, laterVersion = 86, laterUntil = now + 3 * day).offered(now))
    }

    @Test
    fun anUpdateUnderWayAlwaysShowsItsProgress() {
        assertTrue(UpdateState(installed = 85, latest = 86, busy = true, laterVersion = 86, laterUntil = now + day).offered(now))
    }
}
