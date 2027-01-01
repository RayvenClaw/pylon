package at.linuxio.pylon.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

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

class Series(val name: String, val values: List<Double?>)

/** Lines over time. A finger on it reads one moment. [most] fixes the top, e.g. at 100 for percent. */
@Composable
fun Chart(title: String, times: List<String>, series: List<Series>, most: Double? = null, format: (Double) -> String) {
    var at by remember(times.size) { mutableStateOf<Int?>(null) }
    val look = look
    val inks = listOf(look.accent, if (look.dark) Color(0xffe0925a) else Color(0xffc4622d))
    val measurer = rememberTextMeasurer()
    val small = Type.tag.copy(color = look.muted)
    val top = (most ?: series.flatMap { it.values }.filterNotNull().maxOrNull()?.times(1.15) ?: 1.0).coerceAtLeast(0.001)
    val shown = at?.takeIf { it in times.indices } ?: times.lastIndex
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = Type.row)
            Text(times.getOrNull(shown).orEmpty(), color = look.muted, style = Type.small)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            series.forEachIndexed { i, one ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(inks[i % inks.size], CircleShape))
                    Text("${one.name} ${one.values.getOrNull(shown)?.let(format) ?: "no data"}", color = look.muted, style = Type.small)
                }
            }
        }
        if (times.isEmpty()) return@Column Muted("There is nothing to draw yet.")
        fun place(x: Float, width: Int) = (x / width * (times.size - 1) + 0.5f).toInt().coerceIn(0, times.lastIndex)
        Canvas(
            Modifier.fillMaxWidth().height(120.dp)
                .semantics { contentDescription = "$title. ${series.joinToString { s -> "${s.name} ${s.values.lastOrNull { it != null }?.let(format) ?: "no data"}" }}" }
                .pointerInput(times.size) { detectTapGestures { at = place(it.x, size.width) } }
                .pointerInput(times.size) { detectHorizontalDragGestures { change, _ -> at = place(change.position.x, size.width) } },
        ) {
            val step = size.width / (times.size - 1).coerceAtLeast(1)
            val bottom = size.height - 2.dp.toPx()
            fun y(v: Double) = (bottom - v / top * (bottom - 16.dp.toPx())).toFloat()
            for (v in listOf(0.0, top / 2, top)) drawLine(look.border, Offset(0f, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            drawText(measurer.measure(format(top), small), topLeft = Offset(0f, 0f))
            at?.let { drawLine(look.borderControl, Offset(it * step, 16.dp.toPx()), Offset(it * step, bottom), 1.dp.toPx()) }
            series.forEachIndexed { n, one ->
                val path = Path()
                var open = false
                one.values.forEachIndexed { i, v ->
                    if (v == null) open = false else {
                        if (open) path.lineTo(i * step, y(v)) else path.moveTo(i * step, y(v))
                        open = true
                    }
                }
                drawPath(path, inks[n % inks.size], style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
