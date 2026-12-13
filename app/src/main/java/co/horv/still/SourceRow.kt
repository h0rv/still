package co.horv.still

import android.content.Context
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class Reading(val text: String, val stale: Boolean = false)

@Composable
fun SourceRow(id: String, source: Source, color: Color, active: Boolean, label: String, hideOffseason: Boolean, use24: Boolean, open: (String) -> Unit, edit: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var manual by remember(id, source, active) { mutableIntStateOf(0) }
    var reading by remember(id, source) { mutableStateOf(Reading("…")) }
    LaunchedEffect(id, source, active, manual, lifecycle, hideOffseason, use24) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (source.url == null) {
                while (true) {
                    val text = if (source.device != null) withContext(Dispatchers.IO) {
                        context.deviceReading(source.device)
                    } else source.render(today = LocalDate.now(), use24 = use24).orEmpty()
                    reading = Reading(text)
                    delay(60_000L - System.currentTimeMillis() % 60_000L)
                }
            }
            val cache = context.getSharedPreferences("source-cache", Context.MODE_PRIVATE)
            fun interval(text: String?) = if (source.isTeam && text == "") 6 * 3_600_000L else source.minutes * 60_000L
            val cacheKey = source.json().toString() + ":$use24" + if (source.isTeam) ":schedule:$hideOffseason" else ""
            var last = cache.getString(id, null).takeIf { cache.getString("$id.source", null) == cacheKey }
            val age = System.currentTimeMillis() - cache.getLong("$id.time", 0)
            if (last != null) {
                val ttl = interval(last)
                reading = Reading(last, age !in 0 until ttl)
                if (manual == 0 && age in 0 until ttl) delay(ttl - age)
            }
            while (true) {
                val response = source.fetch(hideOffseason, use24)
                val fresh = response.text
                if (fresh != null) {
                    last = fresh
                    cache.edit().putString(id, fresh).putLong("$id.time", System.currentTimeMillis())
                        .putString("$id.source", cacheKey).apply()
                }
                reading = when {
                    fresh != null -> Reading(fresh)
                    !last.isNullOrEmpty() -> Reading(last, stale = true)
                    else -> Reading("${response.error} · Retry", stale = true)
                }
                delay(if (fresh == null) 60_000L else interval(fresh))
            }
        }
    }
    if (source.isTeam && (reading.text.isEmpty() || reading.text == "…")) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val valueWidth = maxWidth * if (source.icon == RowIcon.Sun) .64f else .55f
        Row(Modifier.fillMaxWidth().pressBounds().combinedClickable(onLongClick = edit,
        onClick = { when {
            source.url != null && reading.stale -> { manual++; reading = Reading("Refreshing…") }
            source.link != null -> open(source.link)
            source.url != null -> manual++
            else -> edit()
        } }).padding(start = 10.dp).heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            source.icon?.let { SourceIcon(it, color) }
            Column(Modifier.weight(1f)) {
                Text(label, color = color, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (source.icon == RowIcon.Rail) Text(source.title.removePrefix("SEPTA · "),
                    color = color.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
            Text(if (reading.stale && !reading.text.endsWith("Retry")) "${reading.text} · stale" else reading.text, Modifier.widthIn(max = valueWidth),
                color = color, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
