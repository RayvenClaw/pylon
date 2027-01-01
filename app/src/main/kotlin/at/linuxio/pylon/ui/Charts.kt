package at.linuxio.pylon.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** A share of something: red when it is nearly full. */
@Composable
fun Meterline(share: Float) = Box(Modifier.fillMaxWidth().height(5.dp).background(look.surface2, CircleShape)) {
    val part = share.coerceIn(0f, 1f)
    if (part > 0f) Box(
        Modifier.fillMaxWidth(part.coerceAtLeast(0.02f)).height(5.dp)
            .background(if (part >= 0.9f) look.danger else if (part >= 0.75f) look.warn else look.accent, CircleShape),
    )
}

/** How much of a limit is used, with its name. */
@Composable
fun Meter(name: String, text: String, share: Float) =
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Text(name, Modifier.weight(1f), look.muted, style = Type.small.strong())
            Text(text, color = look.text, style = Type.small)
        }
        Meterline(share)
    }

/** What the numbers of a chart are, which says how they are written and where its lines are drawn. */
enum class Measure {
    /** Of 100. */
    PERCENT, BYTES, RATE, NUMBER;

    fun write(v: Double): String = when (this) {
        PERCENT -> percent(v / 100)
        BYTES -> size(v.toLong())
        RATE -> "${size(v.toLong())}/s"
        NUMBER -> if (v >= 100) "${v.toLong()}" else String.format(Locale.ENGLISH, "%.2f", v).trimEnd('0').trimEnd('.')
    }

    /** From 0 in round steps to at least [most], with no more than [count] of them. */
    fun ticks(most: Double, count: Int = 3): List<Double> {
        val top = if (most > 0) most else 1.0
        // bytes are round in their own unit, which goes by 1024
        val unit = if (this == BYTES || this == RATE) 1024.0.pow(floor(log10(top) / log10(1024.0)).coerceAtLeast(0.0)) else 1.0
        // there is no part of a byte
        val rough = (top / unit / count).coerceAtLeast(if (this == BYTES || this == RATE) 1.0 else 0.0)
        val ten = 10.0.pow(floor(log10(rough)))
        val step = listOf(1.0, 2.0, 5.0, 10.0).first { it * ten >= rough * (1 - 1e-9) } * ten * unit
        return (0..ceil(top / step - 1e-9).toInt()).map { it * step }
    }
}

class Series(val name: String, val values: List<Double?>) {
    val known: List<Double> get() = values.filterNotNull()
}

/** What there is at most, e.g. the memory that is built in. */
class Limit(val name: String, val value: Double)

private val zone: ZoneId get() = ZoneId.systemDefault()
private val seconds = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)
private val minutes = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val days = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val months = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

/** Round moments between two others, each with how it is written: no more than [count]. */
fun timeTicks(from: Long, to: Long, count: Int = 4, zone: ZoneId = ZoneId.systemDefault()): List<Pair<Long, String>> {
    val long = (to - from).coerceAtLeast(1)
    val minute = 60L
    val hour = 60 * minute
    val day = 24 * hour
    val step = listOf(10, 30, minute, 2 * minute, 5 * minute, 10 * minute, 15 * minute, 30 * minute, hour, 2 * hour, 3 * hour, 6 * hour, 12 * hour)
        .firstOrNull { long / it < count }
    val start = Instant.ofEpochSecond(from).atZone(zone)
    val end = Instant.ofEpochSecond(to).atZone(zone)
    if (step != null) {
        // counted from midnight, so that they are round on the clock of this place
        val midnight = start.truncatedTo(ChronoUnit.DAYS).toEpochSecond()
        val first = midnight + (from - midnight + step - 1) / step * step
        return generateSequence(first) { it + step }.takeWhile { it <= to }.map {
            val at = Instant.ofEpochSecond(it).atZone(zone)
            it to (if (step < minute) seconds else if (at.hour == 0 && at.minute == 0) days else minutes).format(at)
        }.toList()
    }
    val some = listOf(1L, 2, 7, 14).firstOrNull { long / (it * day) < count }
    if (some != null) return generateSequence(start.truncatedTo(ChronoUnit.DAYS).plusDays(1)) { it.plusDays(some) }.takeWhile { !it.isAfter(end) }.map { it.toEpochSecond() to days.format(it) }.toList()
    val apart = listOf(1L, 2, 3, 6, 12).firstOrNull { long / (it * 30 * day) < count } ?: 12
    return generateSequence(start.truncatedTo(ChronoUnit.DAYS).withDayOfMonth(1).plusMonths(1)) { it.plusMonths(apart) }.takeWhile { !it.isAfter(end) }.map { it.toEpochSecond() to months.format(it) }.toList()
}

/** A moment of a chart, as exact as the chart is. */
fun instant(at: Long, span: Long): String = if (span < 1200) seconds.format(Instant.ofEpochSecond(at).atZone(zone)) else if (span < 100_000) clock(at) else moment(at)

/**
 * Lines over time. A finger on them reads one moment; else the last that is known is written. [onEnlarge] leads to the
 * same with more room.
 */
@Composable
fun Chart(title: String, times: List<Long>, series: List<Series>, measure: Measure, limit: Limit? = null, tall: Dp = 132.dp, onEnlarge: (() -> Unit)? = null) {
    // as a moment and not as a place in the list, which moves on with the time
    var held by remember { mutableStateOf<Long?>(null) }
    val look = look
    val inks = listOf(look.accent, look.second)
    val measurer = rememberTextMeasurer()
    val small = Type.tag.copy(color = look.muted)
    val span = if (times.isEmpty()) 0 else times.last() - times.first()
    val last = times.indices.lastOrNull { i -> series.any { it.values.getOrNull(i) != null } } ?: -1
    val at = held?.takeIf { times.isNotEmpty() && it in times.first()..times.last() }?.let { h -> times.indices.minBy { abs(times[it] - h) } }
    val shown = at ?: last
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = Type.row)
            if (shown >= 0) Text(if (at == null) "Latest" else instant(times[shown], span), color = look.muted, style = Type.small)
            if (onEnlarge != null) IconButton(Icons.Enlarge, "Enlarge $title", tint = look.muted, onClick = onEnlarge)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            series.forEachIndexed { i, one ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (series.size > 1) Box(Modifier.size(10.dp).background(inks[i % inks.size], CircleShape))
                    Text("${one.name} ${one.values.getOrNull(shown)?.let(measure::write) ?: "not measured"}", color = look.text, style = Type.small)
                }
            }
        }
        if (last < 0) return@Column Muted("Nothing was measured in this time.")
        val now by rememberUpdatedState(times)
        val gutter = remember { floatArrayOf(0f) }
        fun hold(x: Float, width: Int) {
            val share = ((x - gutter[0]) / (width - gutter[0]).coerceAtLeast(1f)).coerceIn(0f, 1f)
            held = now.first() + ((now.last() - now.first()) * share).toLong()
        }
        val peak = maxOf(series.flatMap { it.known }.max(), limit?.value ?: 0.0)
        val ticks = measure.ticks(peak)
        Canvas(
            Modifier.fillMaxWidth().height(tall)
                .semantics { contentDescription = "$title. " + series.filter { it.known.isNotEmpty() }.joinToString { s -> "${s.name}: now ${measure.write(s.known.last())}, highest ${measure.write(s.known.max())}" } }
                .pointerInput(Unit) { detectTapGestures { hold(it.x, size.width) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> hold(change.position.x, size.width) } },
        ) {
            val names = ticks.map { measurer.measure(measure.write(it), small) }
            val left = names.maxOf { it.size.width } + 8.dp.toPx()
            gutter[0] = left
            val high = names.first().size.height.toFloat()
            val bottom = size.height - high - 6.dp.toPx()
            val roof = high / 2
            val right = size.width - 5.dp.toPx()
            fun y(v: Double) = (bottom - v / ticks.last() * (bottom - roof)).toFloat()
            fun x(t: Long) = left + (t - times.first()).toFloat() / span.coerceAtLeast(1) * (right - left)
            ticks.forEachIndexed { i, v ->
                drawLine(look.border, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                drawText(names[i], topLeft = Offset(left - 8.dp.toPx() - names[i].size.width, y(v) - high / 2))
            }
            var free = left
            for ((t, name) in timeTicks(times.first(), times.last())) {
                val text = measurer.measure(name, small)
                val from = (x(t) - text.size.width / 2).coerceIn(left, size.width - text.size.width)
                if (from < free) continue
                drawText(text, topLeft = Offset(from, size.height - high))
                free = from + text.size.width + 10.dp.toPx()
            }
            if (limit != null) drawLine(look.muted, Offset(left, y(limit.value)), Offset(size.width, y(limit.value)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
            if (at != null) drawLine(look.borderControl, Offset(x(times[at]), roof), Offset(x(times[at]), bottom), 1.dp.toPx())
            series.forEachIndexed { n, one ->
                val ink = inks[n % inks.size]
                val line = Path()
                val area = Path()
                var begun: Float? = null
                var end = 0f
                fun close() {
                    val from = begun ?: return
                    area.lineTo(end, bottom)
                    area.lineTo(from, bottom)
                    area.close()
                    begun = null
                }
                one.values.forEachIndexed { i, v ->
                    if (v == null) return@forEachIndexed close()
                    val px = x(times[i])
                    if (begun == null) {
                        begun = px
                        line.moveTo(px, y(v))
                        area.moveTo(px, y(v))
                    }
                    // also the first: a moment that stands alone is a dot
                    line.lineTo(px, y(v))
                    area.lineTo(px, y(v))
                    end = px
                }
                close()
                if (series.size == 1) drawPath(area, ink.copy(alpha = 0.1f))
                drawPath(line, ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            series.forEachIndexed { n, one ->
                val v = one.values.getOrNull(shown) ?: return@forEachIndexed
                drawCircle(look.surface, 6.dp.toPx(), Offset(x(times[shown]), y(v)))
                drawCircle(inks[n % inks.size], 4.dp.toPx(), Offset(x(times[shown]), y(v)))
            }
            // its name lies on the line's upper side if there is room, and never on a name of the scale
            if (limit != null) {
                val text = measurer.measure("${measure.write(limit.value)} ${limit.name}", small)
                val above = y(limit.value) - high - 2.dp.toPx()
                val spot = Offset(size.width - text.size.width, if (above >= 0) above else y(limit.value) + 2.dp.toPx())
                drawRect(look.surface.copy(alpha = 0.8f), spot, androidx.compose.ui.geometry.Size(text.size.width.toFloat(), text.size.height.toFloat()))
                drawText(text, topLeft = spot)
            }
        }
    }
}
