package at.linuxio.pylon

import at.linuxio.pylon.ui.*
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class GraphsTest {
    private val day = 86400L

    @Test fun scalesAreRound() {
        assertEquals(listOf(0.0, 5.0, 10.0), Measure.PERCENT.ticks(7.3))
        assertEquals(listOf("0 %", "50 %", "100 %"), Measure.PERCENT.ticks(100.0).map(Measure.PERCENT::write))
        // in units of 1024
        assertEquals(listOf("0 B", "1 GiB", "2 GiB", "3 GiB"), Measure.BYTES.ticks(2.9 * (1 shl 30)).map(Measure.BYTES::write))
        for (most in listOf(0.0, 0.004, 0.9, 1.0, 17.0, 999.0, 1023.0, 1024.0, 1e6, 7.7e12)) for (measure in Measure.entries) {
            val ticks = measure.ticks(most)
            assertTrue("$measure $most: $ticks", ticks.size in 2..4 && ticks.last() >= most && ticks.last() > 0)
            assertEquals("$measure $most", ticks.size, ticks.map(measure::write).distinct().size.coerceAtLeast(if (most < 0.01) ticks.size else 0))
        }
    }

    @Test fun momentsAreRoundWhereThePhoneIs() {
        val vienna = ZoneId.of("Europe/Vienna")
        val noon = 1798801200L // 2027-01-01 12:00 in Vienna
        assertEquals(listOf("12:00", "12:15", "12:30", "12:45", "13:00").drop(0), timeTicks(noon, noon + 3600, 5, vienna).map { it.second })
        assertEquals(listOf("18:00", "Jan 2", "06:00", "12:00"), timeTicks(noon + 60, noon + day, 4, vienna).map { it.second })
        for (long in listOf(60L, 180, 3600, day, 7 * day, 30 * day, 365 * day)) assertTrue("$long", timeTicks(noon, noon + long, 4, vienna).size in 1..5)
        // also over the day on which the clocks change
        assertEquals(listOf("00:00"), timeTicks(1806183000, 1806274000, 4, vienna).map { it.first }.map { java.time.Instant.ofEpochSecond(it).atZone(vienna).toLocalTime().toString() }.filter { it == "00:00" })
    }

    private fun full(vararg used: Double) = used.mapIndexed { i, v -> Sample(i * day, mapOf("used" to v, "total" to 100.0)) }

    @Test fun whenItIsFull() {
        assertEquals(9 * day + 91 * day, fullAt(full(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0)))
        assertNull("it shrinks", fullAt(full(9.0, 8.0, 7.0, 6.0, 5.0, 4.0, 3.0, 2.0, 1.0, 0.0)))
        assertNull("too little is known", fullAt(full(1.0, 2.0, 3.0)))
        assertNull(fullAt(emptyList()))
    }

    @Test fun nodesAddUp() {
        fun at(time: Long, cpu: Double, cores: Double, used: Double) = Sample(time, mapOf("cpu" to cpu, "maxcpu" to cores, "memused" to used))
        val sum = together(listOf(listOf(at(60, 1.0, 1.0, 10.0), at(120, 1.0, 1.0, 10.0)), listOf(at(60, 0.0, 3.0, 5.0), Sample(120, emptyMap()))))
        assertEquals(0.25, sum[0]["cpu"]!!, 1e-9)
        assertEquals(15.0, sum[0]["memused"]!!, 1e-9)
        // the second says nothing yet about the last moment, and is not gone for that
        assertEquals(15.0, sum[1]["memused"]!!, 1e-9)
    }

    @Test fun whatCannotBeIsLeftOut() {
        val rows = kotlinx.serialization.json.Json.parseToJsonElement("""[{"time":60},{"time":120,"write_bytes":-5e6,"read_bytes":3.0},{"time":180}]""") as kotlinx.serialization.json.JsonArray
        val all = samples(rows.map { it as kotlinx.serialization.json.JsonObject })
        assertEquals("what was before the first is not shown, a gap later is", listOf(120L, 180L), all.map { it.time })
        assertNull(all[0]["write_bytes"])
        assertEquals(3.0, all[0]["read_bytes"]!!, 0.0)
    }

    @Test fun countersBecomeRates() {
        val live = Live(setOf("netin"))
        assertNull(live.add(10_000, mapOf("netin" to 1000.0, "cpu" to 0.5)).last()["netin"])
        assertEquals(500.0, live.add(12_000, mapOf("netin" to 2000.0, "cpu" to 0.5)).last()["netin"]!!, 1e-9)
        // started anew: it counts from 0 again
        assertNull(live.add(14_000, mapOf("netin" to 10.0)).last()["netin"])
        assertEquals("only what is recent", 1, live.add(100_000, mapOf("netin" to 20.0)).size)
    }
}
