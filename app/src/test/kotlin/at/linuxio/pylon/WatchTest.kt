package at.linuxio.pylon

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchTest {
    /** One miss is nothing, the second is told once, and so is the return. */
    @Test fun aServerThatIsGoneIsToldOnce() {
        var misses = 0
        val told = listOf(true, false, true, false, false, false, false, true, true).map { reached -> absence(misses, reached).also { misses = it.first }.second }
        assertEquals(listOf(null, null, null, null, "It cannot be reached", null, null, "It answers again", null), told)
    }
}
