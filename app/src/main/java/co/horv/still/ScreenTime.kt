package co.horv.still

import android.app.AppOpsManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun ScreenTimeRow(ink: Color, active: Boolean, lowercase: Boolean, edit: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var expanded by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var reading by remember(active) { mutableStateOf<ScreenWeek?>(null) }
    LaunchedEffect(context, lifecycle, active) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val changes = Channel<Unit>(Channel.CONFLATED)
            val listener = AppOpsManager.OnOpChangedListener { _, _ -> changes.trySend(Unit) }
            val watching = try {
                ops.startWatchingMode(AppOpsManager.OPSTR_GET_USAGE_STATS, context.packageName, listener)
                true
            } catch (_: SecurityException) { false }
            try {
                while (true) {
                    val week = withContext(Dispatchers.IO) { context.screenWeek() }
                    denied = week == null
                    if (denied) expanded = false
                    reading = week
                    withTimeoutOrNull(60_000L - System.currentTimeMillis() % 60_000L) { changes.receive() }
                }
            } finally {
                reading = null
                if (watching) ops.stopWatchingMode(listener)
            }
        }
    }

    fun label(text: String) = if (lowercase) text.lowercase() else text
    val week = reading
    Column(Modifier.fillMaxWidth().pressBounds().combinedClickable(
        onLongClick = edit, onLongClickLabel = "Edit screen time",
        onClickLabel = when { denied -> "Allow usage access"; expanded -> "Collapse"; else -> "Expand" },
        onClick = { if (denied) requestUsageAccess(context) else expanded = !expanded }
    ).padding(start = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label("Screen time"), Modifier.weight(1f),
                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (denied) {
                Text(label("Allow access ↗"), color = ink, style = MaterialTheme.typography.bodyMedium)
            } else {
                val value = if (week == null) "…" else week.today?.compact() ?: label("Unavailable")
                Text(value, color = ink, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                if (!expanded && week?.total != null) ScreenBars(week, ink, Modifier.size(52.dp, 20.dp))
            }
        }
        if (expanded && week != null && week.total != null) {
            val style = MaterialTheme.typography.bodySmall
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${label("This week")}  ${week.total.compact()}", color = ink, style = style)
                Text("${label("Daily avg")}  ${week.average?.compact() ?: "—"}", color = ink, style = style)
            }
            ScreenBars(week, ink, Modifier.padding(top = 14.dp).fillMaxWidth().height(54.dp), detailed = true)
            Row(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 10.dp)) {
                weekdays.forEachIndexed { i, name ->
                    val value = week.days.getOrNull(i)
                    val text = when {
                        i >= week.days.size -> name
                        value == null -> "$name, unavailable"
                        else -> "$name, ${value.display()}"
                    }
                    Box(Modifier.weight(1f).clearAndSetSemantics { contentDescription = text }, contentAlignment = Alignment.Center) {
                        Text(label(name), color = ink.copy(alpha = if (i < week.days.size) ink.alpha else ink.alpha * .45f),
                            style = style, maxLines = 1)
                    }
                }
            }
        }
    }
}

private val weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

private fun ScreenEstimate.compact(): String {
    val minutes = millis / 60_000
    val duration = when {
        millis in 1..59_999 -> "<1m"
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0L -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
    return if (partial) "$duration · partial" else "≈$duration"
}

@Composable
private fun ScreenBars(week: ScreenWeek, ink: Color, modifier: Modifier, detailed: Boolean = false) {
    Canvas(modifier) {
        val peak = week.days.maxOf { it?.millis ?: 0L }.coerceAtLeast(1L)
        val step = size.width / 7
        val width = if (detailed) 9.dp.toPx() else 3.dp.toPx()
        val bottom = size.height - width / 2
        repeat(7) { i ->
            val x = step * (i + .5f)
            val day = week.days.getOrNull(i)
            if (day == null) {
                if (i < week.days.size) drawLine(ink, Offset(x - width / 2, bottom), Offset(x + width / 2, bottom), 1.dp.toPx())
                else drawCircle(ink, width / 4, Offset(x, bottom), alpha = .25f)
            } else {
                val height = (size.height - width) * day.millis.toFloat() / peak
                val alpha = when { day.partial -> .4f; i == week.days.lastIndex -> 1f; else -> .7f }
                drawLine(ink, Offset(x, bottom), Offset(x, bottom - height), width, StrokeCap.Round, alpha = alpha)
            }
        }
    }
}
