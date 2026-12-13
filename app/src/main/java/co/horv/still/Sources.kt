package co.horv.still

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

fun catalog(text: String): Map<String, List<Source>> {
    val json = JSONObject(text)
    return json.keys().asSequence().associateWith { category ->
        val items = json.getJSONArray(category)
        List(items.length()) { Source.parse(items.getJSONObject(it)) }
    }
}

@Composable
fun Sources(config: Config, update: (Config) -> Unit, initial: String?) {
    val context = LocalContext.current
    val catalog = remember { catalog(context.assets.open("catalog.json").bufferedReader().use { it.readText() }) }
    val scroll = rememberScrollState()
    var category by remember { mutableStateOf("Weather") }
    var selected by remember { mutableStateOf(initial) }
    var pasted by remember { mutableStateOf<Source?>(null) }
    var error by remember { mutableStateOf(false) }
    val canAdd = config.sources.size < MAX_SOURCES && config.order.size < 512
    fun add(source: Source) {
        update(config.addSource(source))
        pasted = null
        selected = null
        error = false
    }
    Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
        if (canAdd) {
            TextButton({
                val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                pasted = runCatching {
                    Source.pasted(requireNotNull(clip?.getItemAt(0)?.text).toString())
                }.getOrNull()
                error = pasted == null
            }) { Text("Paste JSON") }
            if (error) Text("Copy a Still source, then paste again.", style = MaterialTheme.typography.bodyMedium)
            pasted?.let { source ->
                Text(source.title, style = MaterialTheme.typography.titleMedium)
                Text(source.url ?: source.render().orEmpty(), style = MaterialTheme.typography.bodyMedium)
                source.link?.let { Text("Opens $it", style = MaterialTheme.typography.bodySmall) }
                if (source.url != null) Text("Every ${source.minutes} min on the home screen", style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton({ add(source) }) { Text("Add") }
                    TextButton({ pasted = null }) { Text("Cancel") }
                }
            }
        } else Text("Remove a source to add another.")
        if (config.sources.isNotEmpty()) SectionTitle("On device")
        config.sources.forEach { (id, source) -> key(id) {
            val expanded = selected == id
            Text(source.title, Modifier.fillMaxWidth().clickable { selected = if (expanded) null else id }.padding(vertical = 12.dp))
            if (expanded || id in config.hidden) {
                Text(source.url ?: source.render().orEmpty(), style = MaterialTheme.typography.bodyMedium)
                source.link?.let { Text("Opens $it", style = MaterialTheme.typography.bodySmall) }
                if (source.url == null && expanded) LocalEntry(source) { replacement ->
                    update(config.copy(sources = config.sources + (id to replacement)))
                    selected = null
                }
                Row {
                    val hidden = id in config.hidden
                    TextButton({ update(config.copy(hidden = if (hidden) config.hidden - id else config.hidden + id)) }) {
                        Text(if (hidden) "Show" else "Hide")
                    }
                    TextButton({
                        context.getSharedPreferences("source-cache", Context.MODE_PRIVATE).edit().remove(id).remove("$id.time").apply()
                        update(config.removeSource(id)); selected = null
                    }) { Text("Remove") }
                }
            }
        } }
        if (canAdd) {
            SectionTitle("Add a source")
            Choices(catalog.keys + listOf("Date", "Reading", "Text"), category) { category = it }
            key(category) {
                val items = catalog[category]
                if (items == null) LocalEntry(null, category, ::add)
                else items.forEach { source ->
                    val added = source in config.sources.values
                    Row(Modifier.fillMaxWidth().clickable(enabled = !added) { add(source) }.heightIn(min = 64.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(source.title)
                            Text(source.url!!.toHttpUrl().host, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (added) "Added" else "Add", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalEntry(source: Source?, kind: String = if (source?.date != null) "Date" else "Text", save: (Source) -> Unit) {
    val date = kind == "Date"
    var title by remember { mutableStateOf(source?.title.orEmpty()) }
    var value by remember { mutableStateOf(source?.date ?: source?.values?.first().orEmpty()) }
    var mode by remember { mutableStateOf(if (source?.values?.first() == "{date|date}") "Date" else "Countdown") }
    val draft = runCatching {
        if (date) Source(title.trim(), listOf(if (mode == "Date") "{date|date}" else "{date|days}"), date = value.trim(), link = source?.link)
        else Source(title.trim(), listOf(value.trim()), link = source?.link)
    }.getOrNull()
    OutlinedTextField(title, { title = it.take(48) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(if (kind == "Reading") "Book" else "Title") })
    OutlinedTextField(value, { value = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(when (kind) { "Date" -> "YYYY-MM-DD"; "Reading" -> "Page or progress"; else -> "Text" }) })
    if (date) Choices(listOf("Date", "Countdown"), mode) { mode = it }
    TextButton({ draft?.let(save) }, enabled = draft != null) { Text(if (source == null) "Add" else "Save") }
}
