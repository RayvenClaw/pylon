package at.linuxio.pylon.ui

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// Numbers and times as they are read.

private val one = DecimalFormat("0.#", DecimalFormatSymbols(Locale.ENGLISH))

fun size(bytes: Long): String {
    var value = bytes.toDouble()
    var unit = 0
    val units = listOf("B", "KiB", "MiB", "GiB", "TiB", "PiB")
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return "${if (value >= 100) value.roundToInt().toString() else one.format(value)} ${units[unit]}"
}

fun percent(share: Double): String = "${one.format(share * 100)} %"

fun share(used: Long, of: Long): Float = if (of > 0) (used.toDouble() / of).toFloat() else 0f

fun usage(used: Long, of: Long): String = "${size(used)} of ${size(of)}"

/** The two largest parts: "3 d 4 h", "5 min 2 s". */
fun span(seconds: Long): String = when {
    seconds >= 86400 -> "${seconds / 86400} d ${seconds % 86400 / 3600} h"
    seconds >= 3600 -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
    seconds >= 60 -> "${seconds / 60} min ${seconds % 60} s"
    else -> "$seconds s"
}

private val day = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)
private val year = DateTimeFormatter.ofPattern("MMM d yyyy, HH:mm", Locale.ENGLISH)
private val hour = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

/** A moment given in seconds since 1970, in the phone's own time. */
fun moment(seconds: Long): String {
    if (seconds <= 0) return "never"
    val at = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault())
    return (if (at.year == java.time.LocalDate.now().year) day else year).format(at)
}

fun clock(seconds: Long): String = hour.format(Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()))

fun words(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")

fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"
