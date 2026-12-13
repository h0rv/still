package co.horv.still

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

enum class ClockFormat {
    System, Twelve, TwentyFour;

    fun is24(context: Context): Boolean = when (this) {
        System -> DateFormat.is24HourFormat(context)
        Twelve -> false
        TwentyFour -> true
    }
}

private val twelve = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val twentyFour = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val departure = DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h:mm[ ]a")
    .toFormatter(Locale.US).withResolverStyle(ResolverStyle.STRICT)

internal fun formatClock(time: LocalTime, use24: Boolean): String = time.format(if (use24) twentyFour else twelve)

// Only Unix seconds need a zone. ISO and SEPTA times already use the provider's clock.
internal fun formatSourceTime(raw: String, zone: String?, use24: Boolean): String {
    val text = raw.trim()
    val seconds = text.toLongOrNull()
    val time = when {
        seconds != null -> Instant.ofEpochSecond(seconds).atZone(ZoneId.of(zone ?: "UTC")).toLocalTime()
        text.endsWith("M", ignoreCase = true) -> LocalTime.parse(text, departure)
        else -> LocalTime.parse(text.substringAfter('T'), DateTimeFormatter.ISO_TIME)
    }
    return formatClock(time, use24)
}
