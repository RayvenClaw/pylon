package at.linuxio.pylon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.api.Api
import at.linuxio.pylon.api.child
import at.linuxio.pylon.api.children
import at.linuxio.pylon.api.metrics
import at.linuxio.pylon.api.plugged
import at.linuxio.pylon.api.list
import at.linuxio.pylon.api.long
import at.linuxio.pylon.api.num
import at.linuxio.pylon.api.obj
import at.linuxio.pylon.api.str
import at.linuxio.pylon.api.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

// What was measured over time: where it comes from, and which charts are made of it.

/** What was measured at one moment, by its name. What was not measured is not there. */
class Sample(val time: Long, val values: Map<String, Double>) {
    operator fun get(name: String): Double? = values[name]
}

/** Nothing that is measured can be below 0, but after a restart the Backup Server says so of what it counts. */
fun samples(rows: List<JsonObject>): List<Sample> = rows
    .map { row -> Sample(row.long("time"), row.keys.filter { it != "time" }.mapNotNull { key -> row.num(key)?.takeIf { it.isFinite() && it >= 0 }?.let { key to it } }.toMap()) }
    // a server that is new has nothing of the time before
    .dropWhile { it.values.isEmpty() }

/** One thing whose past is known. [now] measures it at this moment; what only ever grows is named in [counters]. */
class Source(
    val key: String,
    val now: ((Api) -> Map<String, Double?>)? = null,
    val counters: Set<String> = emptySet(),
    /** Whether the server writes down what was. If not, there is only what is measured while somebody looks. */
    val keeps: Boolean = true,
    val past: (api: Api, frame: String, peaks: Boolean) -> List<Sample> = { _, _, _ -> emptyList() },
)

class Graph(val title: String, val measure: Measure, val lines: List<Pair<String, String>>, val limit: Pair<String, String>? = null, val times: Double = 1.0) {
    constructor(title: String, measure: Measure, vararg lines: Pair<String, String>, limit: Pair<String, String>? = null, times: Double = 1.0) : this(title, measure, lines.toList(), limit, times)

    fun series(of: List<Sample>) = lines.map { (key, name) -> Series(name, of.map { s -> s[key]?.let { it * times } }) }
    fun limit(of: List<Sample>) = limit?.let { (key, name) -> of.lastOrNull { it[key] != null }?.get(key)?.takeIf { it > 0 }?.let { Limit(name, it) } }
    fun measured(of: List<Sample>) = of.any { s -> lines.any { s[it.first] != null } }
}

private val frames = listOf("hour", "day", "week", "month", "year")
private val frameNames = listOf("Hour", "Day", "Week", "Month", "Year")

private fun rrd(path: String, rows: String = "rrddata") = { api: Api, frame: String, peaks: Boolean ->
    samples(api.get("$path/$rows", "timeframe" to frame, "cf" to if (peaks) "MAX" else "AVERAGE").list)
}

/** What is measured while somebody looks: the last three minutes. Counters become what came in a second. */
class Live(private val counters: Set<String>) {
    private val all = ArrayDeque<Sample>()
    private var before: Pair<Long, Map<String, Double>>? = null

    @Synchronized
    fun add(millis: Long, measured: Map<String, Double?>): List<Sample> {
        val now = measured.entries.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()
        val last = before
        // after a pause there is no telling what came when
        if (last != null && millis - last.first > 20_000) all.clear()
        val rates = counters.mapNotNull { key ->
            val was = last?.takeIf { millis - it.first in 1..20_000 }?.second?.get(key) ?: return@mapNotNull null
            val has = now[key] ?: return@mapNotNull null
            // it began again from 0, e.g. because the guest was started anew
            if (has < was) null else key to (has - was) * 1000 / (millis - last.first)
        }
        before = millis to now
        val sample = Sample(millis / 1000, now - counters + rates)
        if (all.lastOrNull()?.time == sample.time) all.removeLast()
        all.addLast(sample)
        while (all.first().time < sample.time - 180) all.removeFirst()
        return all.toList()
    }
}

/** Loads what a chosen stretch of time has: [frame] 0 is now, if the source knows it. */
@Composable
private fun measured(source: Source, frame: Int, peaks: Boolean = false): Loaded<List<Sample>> {
    val live = source.now != null && frame == 0
    val past = frames.getOrNull(if (source.now != null) frame - 1 else frame) ?: frames.first()
    val memory = androidx.compose.runtime.remember(source.key) { Live(source.counters) }
    return load("past/${source.key}/${if (live) "now" else past}/$peaks", every = if (live) 2000 else if (past == "hour") 30_000 else 120_000) { api ->
        if (live) memory.add(System.currentTimeMillis(), source.now(api)) else source.past(api, past, peaks)
    }
}

/** The charts of something, for a stretch of time that is chosen above them. Those without anything measured stay away. */
@Composable
fun History(source: Source, graphs: List<Graph>, title: String = "History") {
    val shell = shell
    var frame by rememberSaveable { mutableStateOf(if (source.now != null && source.keeps) 1 else 0) }
    val loaded = measured(source, frame)
    Card(Modifier.padding(horizontal = Sizes.edge), title = title, spacing = 20.dp) {
        if (source.keeps) Segments(if (source.now != null) listOf("Live") + frameNames else frameNames, frame) { frame = it }
        // tells readers of the screen that it loads; to see there is a word below
        if (loaded.busy && loaded.value == null) BusyLine(true)
        val all = loaded.value
        if (all == null) return@Card Muted(loaded.error?.let { it.message ?: "The history cannot be read" } ?: "Loading…")
        val some = graphs.filter { it.measured(all) }
        if (some.isEmpty()) Muted(if (source.now != null && frame == 0) "Measuring…" else "Nothing was measured in this time.")
        for (graph in some) Chart(graph.title, all.map { it.time }, graph.series(all), graph.measure, graph.limit(all)) {
            shell.go("graph/${source.key}/${graph.title}") { GraphPage(source, graph, frame) }
        }
    }
}

/** One chart with all there is to say about it. */
@Composable
fun GraphPage(source: Source, graph: Graph, start: Int) {
    var frame by rememberSaveable { mutableStateOf(start) }
    var peaks by rememberSaveable { mutableStateOf(0) }
    val live = source.now != null && frame == 0
    val loaded = measured(source, frame, peaks == 1 && !live)
    Screen(graph.title, loaded) { all ->
        item {
            Card(Modifier.padding(horizontal = Sizes.edge), spacing = 16.dp) {
                if (source.keeps) Segments(if (source.now != null) listOf("Live") + frameNames else frameNames, frame) { frame = it }
                if (!live) Segments(listOf("Average", "Peaks"), peaks) { peaks = it }
                Chart(if (live) "Now" else if (peaks == 1) "Highest in each step" else "Average of each step", all.map { it.time }, graph.series(all), graph.measure, graph.limit(all), tall = 260.dp)
            }
        }
        val span = if (all.isEmpty()) 0 else all.last().time - all.first().time
        val lines = graph.series(all).filter { it.known.isNotEmpty() }
        if (lines.isNotEmpty()) item {
            Card(Modifier.padding(horizontal = Sizes.edge), title = "In this time", spacing = 8.dp) {
                TableRow("", listOf("Lowest", "Average", "Highest"), true)
                for (line in lines) TableRow(line.name, listOf(line.known.min(), line.known.average(), line.known.max()).map(graph.measure::write))
            }
        }
        // the same as numbers, in steps that can be read
        if (lines.isNotEmpty()) item {
            Card(Modifier.padding(horizontal = Sizes.edge), title = "As a table", spacing = 8.dp) {
                TableRow("", graph.lines.map { it.second }, true)
                for (some in all.chunked((all.size + 23) / 24).asReversed()) {
                    val values = graph.series(some).map { it.known }
                    if (values.all { it.isEmpty() }) continue
                    TableRow(instant(some.first().time, span), values.map { v -> if (v.isEmpty()) "–" else graph.measure.write(if (peaks == 1 && !live) v.max() else v.average()) })
                }
            }
        }
    }
}

@Composable
private fun TableRow(name: String, cells: List<String>, head: Boolean = false) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.spacedBy(8.dp),
) {
    Text(name, Modifier.weight(1.1f), look.muted, style = Type.small)
    for (cell in cells) Text(cell, Modifier.weight(1f), if (head) look.muted else look.text, style = (if (head) Type.small else Type.small.copy(fontFeatureSettings = "tnum")).copy(textAlign = TextAlign.End))
}

// Proxmox VE

private fun JsonObject.load(): Double? = (this["loadavg"] as? JsonArray)?.firstOrNull()?.text?.toDoubleOrNull()

private fun nodeNow(api: Api, path: String): Map<String, Double?> {
    val s = api.get("$path/status").obj
    val memory = s.child("memory")
    val swap = s.child("swap")
    return mapOf(
        "cpu" to s.num("cpu"), "iowait" to s.num("wait"), "loadavg" to s.load(), "maxcpu" to s.child("cpuinfo").num("cpus"),
        "memused" to memory.num("used"), "memtotal" to memory.num("total"), "swapused" to swap.num("used"), "swaptotal" to swap.num("total"),
    )
}

private val processor = Graph("Processor", Measure.PERCENT, "cpu" to "Used", "iowait" to "Waiting for disks", times = 100.0)
private val memory = Graph("Memory", Measure.BYTES, "memused" to "Used", limit = "memtotal" to "built in")
private val network = Graph("Network", Measure.RATE, "netin" to "In", "netout" to "Out")
private val load = Graph("Load", Measure.NUMBER, "loadavg" to "Waiting or running", limit = "maxcpu" to "cores")
private val swap = Graph("Swap", Measure.BYTES, "swapused" to "Used", limit = "swaptotal" to "in all")
/** How much of the time somebody had to wait for it. */
private val pressure = Graph("Held up", Measure.PERCENT, "pressurecpusome" to "By the processor", "pressureiosome" to "By disks")
private val tight = Graph("Held up by memory", Measure.PERCENT, "pressurememorysome" to "Some", "pressurememoryfull" to "All")

fun nodeSource(node: String) = Source("node/$node", now = { nodeNow(it, "nodes/$node") }, past = rrd("nodes/$node"))

val nodeGraphs = listOf(processor, load, memory, network, pressure, tight, swap, Graph("Root file system", Measure.BYTES, "rootused" to "Used", limit = "roottotal" to "in all"))

fun guestSource(guest: Guest) = Source(
    "guest/${guest.vmid}/${guest.node}",
    now = { api ->
        val s = api.get("${guest.path}/status/current").obj
        listOf("cpu", "mem", "maxmem", "memhost", "netin", "netout", "diskread", "diskwrite").associateWith { s.num(it) }
    },
    counters = setOf("netin", "netout", "diskread", "diskwrite"),
    past = rrd(guest.path),
)

fun guestGraphs(guest: Guest) = listOfNotNull(
    Graph("Processor", Measure.PERCENT, "cpu" to "Used", times = 100.0),
    Graph("Memory", Measure.BYTES, "mem" to "Used", limit = "maxmem" to "given"),
    Graph("Memory on the node", Measure.BYTES, "memhost" to "Taken").takeIf { guest.vm },
    network,
    Graph("Disks", Measure.RATE, "diskread" to "Read", "diskwrite" to "Written"),
    Graph("Root disk", Measure.BYTES, "disk" to "Used", limit = "maxdisk" to "in all").takeIf { !guest.vm },
    pressure, tight,
)

/** All nodes that answer as if they were one. */
fun clusterSource(nodes: List<String>) = Source("cluster/${nodes.joinToString(",")}") { api, frame, peaks ->
    together(nodes.mapNotNull { node -> runCatching { rrd("nodes/$node")(api, frame, peaks) }.getOrNull() })
}

val clusterGraphs = listOf(processor, memory, network)

/**
 * Adds up what several nodes measured. The processor counts by its cores. A node that has not said anything yet about
 * the last moments counts with what it said before, or the sum would fall at the end of every chart.
 */
fun together(nodes: List<List<Sample>>): List<Sample> {
    val known = nodes.map { rows -> rows.associateBy { it.time } }
    val times = nodes.flatten().map { it.time }.distinct().sorted()
    val last = arrayOfNulls<Pair<Int, Sample>>(nodes.size)
    return times.mapIndexed { i, time ->
        val now = known.mapIndexedNotNull { n, rows ->
            rows[time]?.takeIf { it.values.isNotEmpty() }?.also { last[n] = i to it } ?: last[n]?.takeIf { i - it.first <= 3 }?.second
        }
        val cores = now.filter { it["cpu"] != null }.sumOf { it["maxcpu"] ?: 1.0 }
        val sums = listOf("memused", "memtotal", "netin", "netout", "maxcpu").mapNotNull { key -> now.mapNotNull { it[key] }.takeIf { it.isNotEmpty() }?.let { key to it.sum() } }
        val shares = listOf("cpu", "iowait").mapNotNull { key -> now.filter { it[key] != null }.takeIf { it.isNotEmpty() && cores > 0 }?.let { some -> key to some.sumOf { it[key]!! * (it["maxcpu"] ?: 1.0) } / cores } }
        Sample(time, (sums + shares).toMap())
    }
}

fun storageSource(node: String, storage: String) = Source("storage/$node/$storage", past = rrd("nodes/$node/storage/$storage"))

private val room = Graph("Space", Measure.BYTES, "used" to "Used", limit = "total" to "in all")
val storageGraphs = listOf(room)

/**
 * When something is full if it goes on growing as it did, in seconds since 1970: a straight line through what was used.
 * null if it does not grow, if less than two days are known, or if it takes longer than ten years.
 */
fun fullAt(past: List<Sample>): Long? {
    val known = past.filter { it["used"] != null }
    val total = known.lastOrNull { it["total"] != null }?.get("total") ?: return null
    if (known.size < 10 || known.last().time - known.first().time < 2 * 86400) return null
    val t0 = known.first().time
    val x = known.map { (it.time - t0).toDouble() }
    val y = known.map { it["used"]!! }
    val mx = x.average()
    val my = y.average()
    val slope = x.indices.sumOf { (x[it] - mx) * (y[it] - my) } / x.sumOf { (it - mx) * (it - mx) }
    if (slope <= 0) return null
    val left = (total - y.last()).coerceAtLeast(0.0) / slope
    return if (left > 10 * 365 * 86400.0) null else known.last().time + left.toLong()
}

/** What a storage held over time, and when it will be full: by its last month, unless the server has an idea of its own. */
fun Shell.spaceHistory(name: String, source: Source, graphs: List<Graph>, full: (Api) -> Long? = { fullAt(source.past(it, "month", false)) }) = go("past/${source.key}") {
    val month = load("full/${source.key}") { api -> listOfNotNull(full(api)) }
    Screen("History of $name", month) { known ->
        item { History(source, graphs, "Space") }
        item {
            Muted(
                known.firstOrNull()?.let { "If it goes on growing as it did, it is full around ${moment(it)}." }
                    ?: "It is not growing, or too little is known to say when it will be full.",
                Modifier.padding(horizontal = Sizes.pad),
            )
        }
    }
}

// Proxmox Backup Server

val backupSource = Source("pbs", now = { nodeNow(it, "nodes/localhost") }, past = rrd("nodes/localhost", "rrd"))

val backupGraphs = listOf(
    processor, Graph("Load", Measure.NUMBER, "loadavg" to "Waiting or running"), memory, network,
    Graph("Root disk", Measure.RATE, "read_bytes" to "Read", "write_bytes" to "Written"), swap, Graph("Root file system", Measure.BYTES, "used" to "Used", limit = "total" to "in all"),
)

fun datastoreSource(store: String) = Source("datastore/$store", past = rrd("admin/datastore/$store", "rrd"))

val datastoreGraphs = listOf(room, Graph("Transfer", Measure.RATE, "read_bytes" to "Read", "write_bytes" to "Written"), Graph("Operations in a second", Measure.NUMBER, "read_ios" to "Read", "write_ios" to "Written"))

// Unraid keeps nothing of what was

val unraidSource = Source(
    "unraid", counters = setOf("netin", "netout"), keeps = false,
    now = { api ->
        val m = api.metrics()
        val memory = m.child("memory")
        val plugs = plugged(m.children("network"))
        mapOf(
            "cpu" to m.child("cpu").num("percentTotal")?.let { it / 100 },
            "memused" to memory.num("total")?.minus(memory.num("available") ?: 0.0), "memtotal" to memory.num("total"),
            "netin" to plugs.sumOf { it.num("bytesReceived") ?: 0.0 }.takeIf { plugs.isNotEmpty() }, "netout" to plugs.sumOf { it.num("bytesSent") ?: 0.0 }.takeIf { plugs.isNotEmpty() },
        )
    },
)

val unraidGraphs = listOf(Graph("Processor", Measure.PERCENT, "cpu" to "Used", times = 100.0), memory, network)
