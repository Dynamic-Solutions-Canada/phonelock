package home.phonelock.parent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When "Turned on" after "Turning off" counts as a restart, so that notice becomes "Restarted". */
class RestartTest {
    private val off = 1_000_000L

    @Test
    fun onWithinTenMinutesIsARestart() {
        assertTrue(QuietWatch.isRestart(off, off + 60_000))
        assertTrue(QuietWatch.isRestart(off, off + 10 * 60_000))
    }

    @Test
    fun onLaterIsNot() {
        assertFalse(QuietWatch.isRestart(off, off + 10 * 60_000 + 1))
    }

    @Test
    fun onBeforeTheOffNoticeIsNot() {
        // An earlier start can't be the end of this shutdown.
        assertFalse(QuietWatch.isRestart(off, off - 1))
    }

    @Test
    fun noKnownOffIsNot() {
        assertFalse(QuietWatch.isRestart(0, off))
        assertFalse(QuietWatch.isRestart(off, 0))
    }
}
