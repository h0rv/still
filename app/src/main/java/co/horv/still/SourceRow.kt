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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class Reading(val text: String, val stale: Boolean = false)

@Composable
fun SourceRow(id: String, source: Source, color: Color, active: Boolean, open: (String) -> Unit, edit: () -> Unit) {
    val cache = LocalContext.current.getSharedPreferences("source-cache", Context.MODE_PRIVATE)
    var manual by remember(id) { mutableIntStateOf(0) }
    val reading by produceState(Reading("…"), source, active, manual) {
        if (!active) return@produceState
        if (source.url == null) {
            while (true) {
                value = Reading(source.render(today = LocalDate.now()).orEmpty())
                delay(60_000)
            }
        }
        val interval = source.minutes * 60_000L
        var last = cache.getString(id, null)
        val age = System.currentTimeMillis() - cache.getLong("$id.time", 0)
        if (last != null) {
            value = Reading(last, age !in 0 until interval)
            if (manual == 0 && age in 0 until interval) delay(interval - age)
        }
        while (true) {
            val fresh = withContext(Dispatchers.IO) { runCatching { source.fetch() }.getOrNull() }
            if (fresh != null) {
                last = fresh
                cache.edit().putString(id, fresh).putLong("$id.time", System.currentTimeMillis()).apply()
            }
            value = Reading(last ?: "Unavailable", fresh == null && last != null)
            delay(interval)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val valueWidth = maxWidth * .57f
        Row(Modifier.fillMaxWidth().pressBounds().combinedClickable(onLongClick = edit,
        onClick = { when {
            source.link != null -> open(source.link)
            source.url != null -> manual++
            else -> edit()
        } }).padding(start = 10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(source.title, Modifier.weight(1f), color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (reading.stale) "${reading.text} · stale" else reading.text, Modifier.widthIn(max = valueWidth),
                color = color, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
