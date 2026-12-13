package co.horv.still

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
private fun Details(title: String, content: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val bring = remember { BringIntoViewRequester() }
    Column(Modifier.bringIntoViewRequester(bring)) {
        Row(Modifier.fillMaxWidth().pressBounds().clickable { expanded = !expanded }
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .padding(10.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(if (expanded) "−" else "+", style = MaterialTheme.typography.titleMedium)
        }
        if (expanded) {
            content()
            LaunchedEffect(Unit) { bring.bringIntoView() }
        }
    }
}

@Composable
fun EditScreen(config: Config, photo: String?, installed: Map<String, String>?, options: String?,
               editApp: (String?) -> Unit, update: (Config) -> Unit, withoutPhoto: (Config) -> Unit,
               pickPhoto: () -> Unit, navigate: (Page) -> Unit, sources: () -> Unit,
               system: (Intent) -> Unit, setDefault: (() -> Unit)?) {
    val context = LocalContext.current
    val apps = installed.orEmpty()
    val scroll = rememberScrollState()
    val full = Modifier.fillMaxWidth()
    val media = mediaAllowed()
    RowActions(config, update) { remove ->
    Column(Modifier.verticalScroll(scroll)) {
        val actions = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.surface)
        Row(full.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ navigate(Page.Pins) }, Modifier.weight(1f), contentPadding = PaddingValues(8.dp), colors = actions) { Text("Apps") }
            Button(sources, Modifier.weight(1f), contentPadding = PaddingValues(8.dp), colors = actions) { Text("Sources") }
            OutlinedButton({ update(config.addSpace()) }, Modifier.weight(1f), enabled = config.order.size < MAX_ROWS,
                contentPadding = PaddingValues(8.dp)) { Text("+ Space") }
        }
        HomeRows(config, apps, scroll, options, editApp, update, remove)
        val missing = config.order.filter { !it.isSpace() && it !in defaults && it !in apps && it !in config.sources }.toSet()
        if (!installed.isNullOrEmpty() && missing.isNotEmpty()) {
            TextButton({ update(config.copy(order = config.order - missing, hidden = config.hidden - missing)) }) { Text("Remove missing apps") }
        }
        if (setDefault != null) OutlinedButton(setDefault, full) { Text("Set as default") }
        SectionTitle("Shortcuts")
        for ((target, id) in listOf(Page.Left to config.left, Page.Right to config.right)) {
            Row(full.pressBounds().clickable { navigate(target) }.padding(start = 10.dp, top = 12.dp, bottom = 12.dp)) {
                Text(target.title, Modifier.weight(1f))
                Text(config.label(config.names[id] ?: apps[id] ?: id.substringBefore('/').ifEmpty { "None" }), color = MaterialTheme.colorScheme.primary)
            }
        }
        Row(full.pressBounds().clickable { system(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.padding(10.dp)) {
            Text("Swipe down", Modifier.weight(1f))
            Text("Notifications ↗", color = MaterialTheme.colorScheme.primary)
        }
        SectionTitle("Preferences")
        ToggleRow("Lowercase labels", config.lowercase, full) { update(config.copy(lowercase = it)) }
        ToggleRow("Open single search result", config.autoLaunch, full) { update(config.copy(autoLaunch = it)) }
        ToggleRow("Cover art", config.coverArt, full) { enabled ->
            update(config.copy(coverArt = enabled, hidden = if (enabled) config.hidden - PLAYER else config.hidden))
            if (enabled && !media) context.requestMediaAccess()
        }
        ToggleRow("Notification dots", config.dotsEnabled, full) { enabled ->
            update(config.copy(dotsEnabled = enabled))
            if (enabled && !media) context.requestMediaAccess()
        }
        if (config.dotsEnabled && media) Text("Hold an app to choose its dot.", style = MaterialTheme.typography.bodySmall)
        if ((config.dotsEnabled || config.coverArt) && !media) TextButton({ context.requestMediaAccess() }) { Text("Allow notification access") }
        SectionTitle("Clock")
        val formats = mapOf("System" to ClockFormat.System, "12 hour" to ClockFormat.Twelve, "24 hour" to ClockFormat.TwentyFour)
        Choices(formats.keys, formats.entries.first { it.value == config.clockFormat }.key) { update(config.copy(clockFormat = formats.getValue(it))) }
        ToggleRow("Date beside clock", config.compactHeader, full) { update(config.copy(compactHeader = it)) }
        SectionTitle("Motion")
        Choices(Motion.entries.map { it.name }, config.motion.name) { update(config.copy(motion = Motion.valueOf(it))) }
        SectionTitle("Typeface")
        Choices(fonts.keys, config.font) { update(config.copy(font = it)) }
        SectionTitle("Colors")
        val selected = if (photo != null) "Photo" else palettes.entries.find { it.value == config.colors }?.key
        Choices(palettes.keys + "Photo", selected) { choice ->
            if (choice == "Photo") pickPhoto() else withoutPhoto(config.copy(colors = palettes.getValue(choice)))
        }
        config.colors.forEach { (name, hex) -> key(name) {
            ColorRow(name, hex) { update(config.copy(colors = config.colors + (name to it))) }
        } }
        Spacer(Modifier.height(16.dp))
        Details("Backup") {
            Backup(config) { restored ->
                context.getSharedPreferences("source-cache", Context.MODE_PRIVATE).edit().clear().apply()
                withoutPhoto(restored.copy(hidden = restored.hidden + restored.sources.filterValues { it.url != null }.keys).combineScreenTime())
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    }
}
