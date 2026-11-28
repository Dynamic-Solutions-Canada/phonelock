package home.phonelock.parent

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Which apps count as out of time today, the basis for offering parents more time. */
class AppTimeTest {
    private val music = TimeLimit("m1", "music", List(7) { 60 })
    private val games = TimeLimit("g1", "games", List(7) { 30 })

    /** A device report for [day] in which the limits [out] have run out. */
    private fun report(day: String, vararg out: String) = AppTimeToday(0, day, emptyMap(), emptyMap(), out.toSet(), emptyMap())

    @Test
    fun appsWhoseLimitRanOutTodayAreTimedOut() {
        val today = report(LocalDate.now().toString(), "m1")
        assertEquals(setOf("music"), AppTime.timedOutApps(listOf(music, games), today))
    }

    @Test
    fun aReportFromAnEarlierDayMeansNothingIsTimedOut() {
        val yesterday = report(LocalDate.now().minusDays(1).toString(), "m1", "g1")
        assertEquals(emptySet<String>(), AppTime.timedOutApps(listOf(music, games), yesterday))
    }

    @Test
    fun noReportMeansNothingIsTimedOut() {
        assertEquals(emptySet<String>(), AppTime.timedOutApps(listOf(music), null))
    }

    @Test
    fun anOutIdWithNoMatchingLimitIsIgnored() {
        val today = report(LocalDate.now().toString(), "gone")
        assertEquals(emptySet<String>(), AppTime.timedOutApps(listOf(music), today))
    }
}
