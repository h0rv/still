package co.horv.still

import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
    val catalog = remember {
        mapOf("Device" to listOf(DeviceStat.BATTERY.source(), DeviceStat.SCREEN_TIME.source())) +
            catalog(context.assets.open("catalog.json").bufferedReader().use { it.readText() })
    }
    var browsing by remember { mutableStateOf(config.sources.isEmpty()) }
    var selected by remember { mutableStateOf(initial) }
    val canAdd = config.sources.size < MAX_SOURCES && config.order.size < MAX_ROWS
    val showCatalog = browsing && canAdd
    BackHandler(showCatalog && config.sources.isNotEmpty()) { browsing = false }
    fun add(source: Source) {
        val next = config.addSource(source).combineScreenTime()
        update(next)
        if (source.device != null && source.device != DeviceStat.BATTERY && !context.hasUsageAccess()) {
            requestUsageAccess(context)
        }
    }
    if (showCatalog) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (config.sources.isNotEmpty()) TextButton({ browsing = false }) { Text("Your sources") }
            SourceCatalog(config, catalog, ::add, update)
        }
    } else RowActions(config, update) { remove ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (canAdd) Button({ browsing = true; selected = null }, Modifier.fillMaxWidth()) { Text("+ Add source") }
            else Text("Remove a source to add another.")
            if (config.sources.isNotEmpty()) Text("Swipe right to remove.", Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall)
            config.order.filter(config.sources::containsKey).forEach { id -> key(id) {
                val source = config.sources.getValue(id)
                val expanded = selected == id
                val hidden = id in config.hidden
                RemovableRow({ remove(id); selected = null }) {
                    Row(Modifier.fillMaxWidth().clickable { selected = if (expanded) null else id }.heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(source.displayTitle(), Modifier.weight(1f))
                        if (hidden) Text("Hidden", style = MaterialTheme.typography.bodySmall)
                        Text(if (expanded) "−" else "›", Modifier.padding(horizontal = 12.dp))
                    }
                }
                if (expanded) {
                    when {
                        source.device == DeviceStat.SCREEN_TIME && !context.hasUsageAccess() ->
                            OutlinedButton({ requestUsageAccess(context) }) { Text("Allow usage access") }
                        source.device != null -> Text(source.device.description, style = MaterialTheme.typography.bodyMedium)
                        source.url == null -> LocalEntry(source) { replacement ->
                            update(config.copy(sources = config.sources + (id to replacement)))
                            selected = null
                        }
                        else -> Text(source.url, style = MaterialTheme.typography.bodySmall)
                    }
                    source.link?.let { Text("Opens $it", style = MaterialTheme.typography.bodySmall) }
                    Row {
                        TextButton({ update(config.copy(hidden = if (hidden) config.hidden - id else config.hidden + id)) }) {
                            Text(if (hidden) "Show" else "Hide")
                        }
                        TextButton({ remove(id); selected = null }) { Text("Remove") }
                    }
                }
            } }
        }
    }
}

@Composable
private fun SourceCatalog(config: Config, catalog: Map<String, List<Source>>, add: (Source) -> Unit, update: (Config) -> Unit) {
    val context = LocalContext.current
    var category by remember { mutableStateOf("Weather") }
    var pasted by remember { mutableStateOf<Source?>(null) }
    var error by remember { mutableStateOf(false) }
    OutlinedButton({
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        pasted = runCatching { Source.pasted(requireNotNull(clip?.getItemAt(0)?.text).toString()) }.getOrNull()
        error = pasted == null
    }, Modifier.fillMaxWidth()) { Text("Paste JSON") }
    if (error) Text("Copy a Still source, then paste again.", style = MaterialTheme.typography.bodyMedium)
    pasted?.let { source ->
        Text(source.displayTitle(), style = MaterialTheme.typography.titleMedium)
        Text(source.device?.description ?: source.url ?: source.render().orEmpty(), style = MaterialTheme.typography.bodyMedium)
        source.link?.let { Text("Opens $it", style = MaterialTheme.typography.bodySmall) }
        if (source.url != null) Text("Every ${source.minutes} min on the home screen", style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton({ add(source); pasted = null }) { Text("Add") }
            TextButton({ pasted = null }) { Text("Cancel") }
        }
    }
    Choices(catalog.keys + listOf("Date", "Text"), category) { category = it }
    key(category) {
        val items = catalog[category]
        when {
            items == null -> LocalEntry(null, category, add)
            category == "Weather" || category == "Sun" -> CitySearch(items, category == "Sun", config, add)
            category == "Sports" -> SportsCatalog(items, config, add, update)
            category == "Transit" -> TransitCatalog(items, config, add)
            else -> items.forEach { CatalogRow(it, config, add) }
        }
    }
}

@Composable
internal fun CatalogRow(source: Source, config: Config, add: (Source) -> Unit,
                        detail: String = source.device?.description ?: source.url!!.toHttpUrl().host,
                        title: String = source.title) {
    val added = config.sources.values.any { it == source || (it.icon == RowIcon.Rail && it.url == source.url) }
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (added) Text("Added", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else OutlinedButton({ add(source) }) { Text("Add") }
    }
}

@Composable
private fun TransitCatalog(items: List<Source>, config: Config, add: (Source) -> Unit) {
    val groups = remember(items) {
        items.groupBy {
            when (it.url!!.toHttpUrl().host) {
                "api.subwaynow.app" -> "New York"
                "api.septa.org" -> "Philadelphia"
                "api-v3.mbta.com" -> "Boston"
                "api.tfl.gov.uk" -> "London"
                else -> "Other"
            }
        }
    }
    var city by remember { mutableStateOf("All") }
    Choices(listOf("All") + groups.keys, city) { city = it }
    groups.filterKeys { city == "All" || city == it }.forEach { (name, routes) ->
        SectionTitle(name)
        routes.forEach { CatalogRow(it, config, add, title = it.displayTitle()) }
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
    OutlinedTextField(title, { title = it.take(48) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Title") })
    OutlinedTextField(value, { value = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(if (date) "YYYY-MM-DD" else "Text") })
    if (date) Choices(listOf("Date", "Countdown"), mode) { mode = it }
    Button({ draft?.let(save) }, enabled = draft != null) { Text(if (source == null) "Add" else "Save") }
}
