package co.horv.still

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
fun AppList(apps: Map<String, String>, config: Config, page: Page, update: (Config) -> Unit,
            open: (String) -> Unit, editing: String?, edit: (String?) -> Unit, dismiss: () -> Unit, active: Boolean) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val results = remember(apps, config, page, query) { config.matches(apps, query, page == Page.Pins) }
    var pending by remember { mutableStateOf<String?>(null) }
    fun select(id: String) {
        pending = null
        if (page == Page.Pins) update(config.copy(order = config.order.toggleApp(id), hidden = config.hidden - id))
        else if (editing == id) edit(null)
        else open(id)
    }
    // Only typing can start a launch. Returning from another app or uninstalling a
    // second match must not launch the remaining result.
    LaunchedEffect(query, pending, active, editing, results) {
        val target = pending ?: return@LaunchedEffect
        if (active && editing == null && target == config.autoTarget(query, results)) {
            kotlinx.coroutines.delay(300)
            if (pending == target) select(target)
        }
        pending = null
    }
    TextField(query, { input ->
        query = input
        if (editing != null) edit(null)
        pending = if (active && page == Page.Apps && config.autoLaunch)
            config.autoTarget(input, config.matches(apps, input, false)) else null
    }, Modifier.fillMaxWidth().focusRequester(focus),
        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
        placeholder = { Text("Search apps") }, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { results.firstOrNull()?.let { select(it) } }))
    if (page == Page.Apps) LaunchedEffect(Unit) { focus.requestFocus() }
    if (page == Page.Left || page == Page.Right) TextButton({ open("") }) { Text("No shortcut") }
    if (query.isNotBlank() && results.isEmpty()) Text("No matching apps", Modifier.padding(vertical = 20.dp))
    val list = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress && editing == null) keyboard?.hide()
    }
    val gesture = if (page == Page.Apps && editing == null) Modifier.pullToClose(list, dismiss) else Modifier
    LazyColumn(gesture.fillMaxSize(), state = list) {
        items(results, key = { it }) { id ->
            val expanded = editing == id
            val label = apps.getValue(id)
            Column {
                if (page == Page.Pins) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ToggleRow(config.label(config.names[id] ?: label), id in config.order, Modifier.weight(1f), { edit(id) }) { select(id) }
                        if (!expanded) TextButton({ edit(id) }) { Text("Edit") }
                    }
                } else Row(Modifier.fillMaxWidth().combinedClickable(onClick = { select(id) },
                    onLongClickLabel = "Edit app", onLongClick = { edit(id) })
                    .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(config.label(config.names[id] ?: label), Modifier.weight(1f).padding(horizontal = 8.dp),
                        style = if (page == Page.Apps) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge)
                }
                if (expanded) AppOptions(id, label, config, { edit(null) }, update, page != Page.Pins)
            }
        }
    }
}

@Composable
fun AppOptions(id: String, label: String, config: Config, close: () -> Unit, update: (Config) -> Unit,
               disappearsWhenHidden: Boolean = false) {
    var name by remember(id) { mutableStateOf(config.names[id].orEmpty()) }
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(id) { bring.bringIntoView() }
    val alias = name.trim()
    val names = when (alias) {
        config.names[id] -> config.names
        "", label -> config.names - id
        else -> config.names + (id to alias)
    }
    fun finish() {
        update(config.copy(names = names))
        close()
    }
    fun Set<String>.set(enabled: Boolean) = if (enabled) this + id else this - id
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(bring).padding(bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(name, { name = it.filterNot(Char::isISOControl).take(64) }, Modifier.weight(1f),
                label = { Text("Rename") }, placeholder = { Text(label) }, singleLine = true,
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { finish() }))
            TextButton(::finish) { Text(if (names == config.names) "Close" else "Save") }
        }
        Option("Hide from search", id in config.excluded) {
            val hideRow = it && disappearsWhenHidden
            update(config.copy(excluded = config.excluded.set(it), names = if (hideRow) names else config.names))
            if (hideRow) close()
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        val allowed = mediaAllowed()
        Option("Notification dot", id in config.dots) { enabled ->
            update(config.copy(dots = config.dots.set(enabled), dotsEnabled = config.dotsEnabled || enabled))
            if (enabled && !allowed) context.requestMediaAccess()
        }
        if (id in config.dots) {
            when {
                !config.dotsEnabled -> Text("Dots are off in Edit Still.", style = MaterialTheme.typography.bodySmall)
                !allowed -> TextButton({ context.requestMediaAccess() }) { Text("Allow notification access") }
            }
        }
    }
}

@Composable
private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    ToggleRow(label, checked, Modifier.fillMaxWidth(), toggle = change)
}
