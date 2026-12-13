package co.horv.still

import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.content.ContentUris
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Date

enum class Page(val title: String) { Home("Still"), Apps("All apps"), Edit("Edit Still"), Pins("Choose apps"), Sources("Sources"), Left("Swipe left"), Right("Swipe right") }
private val clockFace = FontFamily(Font(R.font.instrument))
private val full = Modifier.fillMaxWidth()

class MainActivity : ComponentActivity() {
    private var page by mutableStateOf(Page.Home)
    private var active by mutableStateOf(false)
    override fun onResume() { super.onResume(); active = true }
    override fun onPause() { active = false; super.onPause() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); page = Page.Home }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("still", MODE_PRIVATE)
        setContent { Launcher(prefs) }
    }

    @Composable
    private fun Launcher(prefs: SharedPreferences) {
        var config by remember { mutableStateOf(prefs.getString("config", null)?.let { runCatching { Config.decode(it) }.getOrNull() } ?: Config(
            order = prefs.getString("order", null)?.split('|') ?: defaults,
            hidden = prefs.getStringSet("hidden", emptySet()).orEmpty(),
            colors = amoled.mapValues { prefs.getString(it.key, it.value)!! },
            font = prefs.getString("font", "Instrument")!!)) }
        var photo by remember { mutableStateOf(prefs.getString("photo", null)) }
        LaunchedEffect(config, photo) {
            prefs.edit().putString("config", config.encode()).putString("photo", photo).apply()
        }
        StillTheme(config, photo != null) { Screens(config, photo, { config = it }, { photo = it }) }
    }

    @Composable
    private fun Screens(config: Config, photo: String?, update: (Config) -> Unit, updatePhoto: (String?) -> Unit) {
        val (order, hidden, colors, font) = config
        var selectedSource by remember { mutableStateOf<String?>(null) }
        fun showSources(id: String? = null) { selectedSource = id; page = Page.Sources }
        var options by remember(page) { mutableStateOf<String?>(null) }
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        fun editApp(id: String?) {
            focus.clearFocus()
            options = if (options == id) null else id
        }
        var loaded by remember { mutableStateOf(false) }
        val apps by produceState<Map<String, String>>(emptyMap(), active) {
            if (active) value = withContext(Dispatchers.IO) {
                val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                packageManager.queryIntentActivities(query, 0).filter { it.activityInfo.packageName != packageName }
                    .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString() to it.loadLabel(packageManager).toString() }
                    .toMap()
            }
            if (active) loaded = true
        }
        fun system(intent: Intent) {
            runCatching { startActivity(intent) }.onFailure { message("No app available") }
        }
        val pick = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                updatePhoto(uri.toString()); update(config.copy(colors = forest))
            } catch (_: SecurityException) { message("Choose a local image with lasting read access.") }
        }
        fun launch(id: String) {
            if (id.isEmpty()) return
            if (id !in apps) { message("App unavailable"); return }
            val component = ComponentName.unflattenFromString(id) ?: return
            runCatching { startActivity(Intent.makeMainActivity(component)) }
                .onFailure { message("App unavailable") }
            page = Page.Home
        }
        fun back() { page = if (page in listOf(Page.Pins, Page.Left, Page.Right, Page.Sources)) Page.Edit else Page.Home }
        BackHandler(page != Page.Home || intent.hasCategory(Intent.CATEGORY_HOME)) { back() }
        BackHandler(options != null) { editApp(null) }
        if (page == Page.Home) {
            val access = active && hasMediaAccess()
            val track = if (access && PLAYER !in hidden) currentTrack() else null
            DisposableEffect(access, config.dots) {
                if (access) MediaAccess.watch(config.dots.map { it.substringBefore('/') }.toSet())
                onDispose { MediaAccess.watch(emptySet()) }
            }
            val scroll = rememberScrollState()
            val swipe by rememberUpdatedState<(Swipe) -> Unit> { direction ->
                when (direction) {
                    Swipe.Up -> page = Page.Apps
                    Swipe.Down -> if (!ShadeService.expand()) message("Swipe from the top edge")
                    Swipe.Left -> launch(config.left)
                    Swipe.Right -> launch(config.right)
                }
            }
            fun color(key: String) = Color(android.graphics.Color.parseColor("#${colors.getValue(key)}"))
            Box(Modifier.fillMaxSize().background(color("Background"))
                .homeSwipes(scroll) { if (options == null) swipe(it) }
                .combinedClickable(onClick = {}, onLongClick = { page = Page.Edit }, onLongClickLabel = "Edit home")
                .semantics { customActions = listOf(CustomAccessibilityAction("All apps") { page = Page.Apps; true }) }) {
                photo?.let { Wallpaper(it) }
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp)) {
                    Column(full.verticalScroll(scroll).heightIn(min = this@BoxWithConstraints.maxHeight).padding(vertical = 12.dp)) {
                        val face = fonts[font]
                        var now by remember { mutableStateOf(Date()) }
                        LaunchedEffect(active) {
                            while (active) { now = Date(); delay(60000L - now.time % 60000L) }
                        }
                        for (id in order.filterNot { it in hidden }) key(id) {
                            when (id) {
                                CLOCK -> Text(DateFormat.format(if (DateFormat.is24HourFormat(this@MainActivity)) "HH:mm" else "h:mm", now).toString(),
                                    modifier = Modifier.pressBounds().combinedClickable(onLongClick = { page = Page.Edit }, onClick = { system(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }).padding(horizontal = 10.dp),
                                    color = color(CLOCK), fontFamily = if (font == "Instrument") clockFace else face, fontWeight = FontWeight.Bold,
                                    fontSize = if (font == "Mono") 76.sp else 94.sp, letterSpacing = (-5).sp, maxLines = 1,
                                    autoSize = TextAutoSize.StepBased(32.sp, if (font == "Mono") 76.sp else 94.sp))
                                DATE -> Text(DateFormat.format("EEEE, MMM d", now).toString(),
                                    full.pressBounds().combinedClickable(onLongClick = { page = Page.Edit }, onClick = {
                                        val time = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                                        system(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(time, System.currentTimeMillis())))
                                    }).padding(horizontal = 10.dp, vertical = 10.dp), color = color(DATE), style = MaterialTheme.typography.bodyLarge)
                                GAP -> Spacer(Modifier.weight(1f).heightIn(min = 24.dp))
                                PLAYER -> Row(full.heightIn(min = 80.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (track != null) {
                                        Column(Modifier.weight(1f).clickable {
                                            val controller = track.controller
                                            val opened = runCatching { controller.sessionActivity?.send() != null }.getOrDefault(false)
                                            if (!opened) packageManager.getLaunchIntentForPackage(controller.packageName)?.let(::system) ?: message("App unavailable")
                                        }) {
                                            Text(track.title, color = color(PLAYER), fontFamily = face, fontWeight = FontWeight.Bold, fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(track.subtitle, color = color(PLAYER), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        TextButton(onClick = { track.controller.transportControls.apply { if (track.playing) pause() else play() } }) {
                                            Text(if (track.playing) "Pause" else "Play", color = color(PLAYER))
                                        }
                                    }
                                }
                                in config.sources -> SourceRow(id, config.sources.getValue(id), color(DATE), active,
                                    { system(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }, { showSources(id) })
                                else -> apps[id]?.let { label ->
                                    Row(full.pressBounds().combinedClickable(onClick = { if (options == id) editApp(null) else launch(id) },
                                        onLongClickLabel = "Edit app", onLongClick = { editApp(id) })
                                        .padding(start = 10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(config.names[id] ?: label, Modifier.weight(1f), fontSize = 29.sp, lineHeight = 36.sp, letterSpacing = if (font == "Instrument") (-0.9).sp else 0.sp, color = color("Apps"), fontFamily = face, fontWeight = FontWeight.Medium)
                                        if (access && id in config.dots && id.substringBefore('/') in MediaAccess.pending)
                                            Text("•", color = color("Apps"), fontSize = 21.sp)
                                    }
                                    if (options == id) AppOptions(id, label, config, { editApp(null) }, update)
                                }
                            }
                        }
                        if (loaded && order.none { it in apps && it !in hidden }) {
                            Text("Choose apps", Modifier.clickable { page = Page.Pins }.padding(vertical = 12.dp), color = color("Apps"), style = MaterialTheme.typography.titleLarge)
                            Text("Swipe up to search. Hold to edit.", Modifier.padding(bottom = 16.dp), color = color("Apps"), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            return
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 24.dp)) {
                Row(full.padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(page.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    if (page == Page.Apps) TextButton({ page = Page.Edit }) { Text("Edit") }
                    TextButton({ back() }) { Text("Done") }
                }
                if (page == Page.Sources) {
                    Sources(config, update, selectedSource)
                } else if (page != Page.Edit) {
                    AppList(apps, config, page, update, { id ->
                        when (page) {
                            Page.Left -> { update(config.copy(left = id)); back() }
                            Page.Right -> { update(config.copy(right = id)); back() }
                            else -> launch(id)
                        }
                    }, options, ::editApp, ::back)
                } else {
                    val scroll = rememberScrollState()
                    Column(Modifier.verticalScroll(scroll)) {
                    fun label(id: String) = config.names[id] ?: apps[id] ?: id.substringBefore('/').ifEmpty { "None" }
                    Row(full, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Choose apps", Modifier.pressBounds().clickable { page = Page.Pins }.padding(horizontal = 10.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        TextButton({ showSources() }) { Text("Sources") }
                    }
                    HomeRows(config, apps, scroll, options, ::editApp, update)
                    if (loaded && order.any { it !in defaults && it !in apps && it !in config.sources }) {
                        TextButton({ update(config.copy(order = order.filter { it in defaults || it in apps || it in config.sources })) }) { Text("Remove missing apps") }
                    }
                    SectionTitle("Shortcuts")
                    for ((target, id) in listOf(Page.Left to config.left, Page.Right to config.right)) {
                        Row(full.pressBounds().clickable { page = target }.padding(start = 10.dp, top = 12.dp, bottom = 12.dp)) {
                            Text(target.title, Modifier.weight(1f))
                            Text(label(id), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    SectionTitle("Typeface")
                    Choices(fonts.keys, font) { update(config.copy(font = it)) }
                    SectionTitle("Colors")
                    val selected = if (photo != null) "Photo" else palettes.entries.find { it.value == colors }?.key
                    Choices(palettes.keys + "Photo", selected) { choice ->
                        if (choice == "Photo") pick.launch(arrayOf("image/*")) else {
                            update(config.copy(colors = palettes.getValue(choice))); updatePhoto(null)
                        }
                    }
                    colors.forEach { (name, hex) -> key(name) {
                        ColorRow(name, hex) { update(config.copy(colors = colors + (name to it))) }
                    } }
                    SectionTitle("Backup")
                    Backup(config) { restored ->
                        getSharedPreferences("source-cache", MODE_PRIVATE).edit().clear().apply()
                        update(restored.copy(hidden = restored.hidden + restored.sources.filterValues { it.url != null }.keys))
                        updatePhoto(null)
                    }
                    SectionTitle("Permissions")
                    Text("Playback and dots need notification access. This can expose private messages.", style = MaterialTheme.typography.bodyMedium)
                    TextButton({ system(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Notification access") }
                    Text("Enable Still in Accessibility to swipe down for notifications. Still can’t read your screen.", style = MaterialTheme.typography.bodyMedium)
                    TextButton({ system(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Accessibility") }
                    }
                }
            }
        }
    }
    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}

@Composable
private fun Wallpaper(uri: String) {
    val resolver = LocalContext.current.contentResolver
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, Uri.parse(uri))) { decoder, info, _ ->
                    decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 2000).coerceAtLeast(1))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    bitmap?.let {
        Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.46f)))
    }
}
