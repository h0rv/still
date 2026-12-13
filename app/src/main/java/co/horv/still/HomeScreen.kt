package co.horv.still

import android.content.ContentUris
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Date

private val clockFace = FontFamily(Font(R.font.instrument))
private val full = Modifier.fillMaxWidth()

@Composable
fun HomeScreen(config: Config, wallpaper: ImageBitmap?, installed: Map<String, String>?, active: Boolean,
               options: String?, editApp: (String?) -> Unit, update: (Config) -> Unit, navigate: (Page) -> Unit,
               launch: (String) -> Unit, system: (Intent) -> Unit, showSources: (String) -> Unit, setDefault: (() -> Unit)?) {
    val context = LocalContext.current
    val apps = installed.orEmpty()
    val rows = remember(config.order, config.hidden) { config.order.filterNot(config.hidden::contains) }
    val use24 = config.clockFormat.is24(context)
    val paired = config.compactHeader && CLOCK in rows && rows.getOrNull(rows.indexOf(CLOCK) + 1) == DATE
    val weatherCities = remember(rows, config.sources) {
        rows.mapNotNull { config.sources[it] }.filter { it.icon == RowIcon.Temperature }.map { it.homeTitle() }.toSet()
    }
    val watch = remember(config, apps) {
        if (!config.dotsEnabled) emptySet() else rows.filter { it in config.dots && it in apps }.toSet()
    }
    val access = remember(active, watch, PLAYER in rows, MediaAccess.connection) {
        active && (watch.isNotEmpty() || PLAYER in rows) && context.hasMediaAccess()
    }
    val track = if (access && PLAYER in rows) currentTrack() else null
    DisposableEffect(access, watch) {
        if (access && watch.isNotEmpty()) MediaAccess.watch(watch.map { it.substringBefore('/') }.toSet())
        onDispose { MediaAccess.watch(emptySet()) }
    }
    val scroll = rememberScrollState()
    val swipe by rememberUpdatedState<(Swipe) -> Unit> { direction ->
        when (direction) {
            Swipe.Up -> navigate(Page.Apps)
            Swipe.Down -> if (!ShadeService.expand()) Toast.makeText(context, "Enable swipe down in Edit → Shortcuts", Toast.LENGTH_SHORT).show()
            Swipe.Left -> launch(config.left)
            Swipe.Right -> launch(config.right)
        }
    }
    fun edit() = navigate(Page.Edit)
    fun color(key: String) = Color(android.graphics.Color.parseColor("#${config.colors.getValue(key)}"))
    Box(Modifier.fillMaxSize().background(color("Background"))
        .homeSwipes(scroll) { if (options == null) swipe(it) }
        .combinedClickable(onClick = { editApp(null) }, onLongClick = ::edit, onLongClickLabel = "Edit home")
        .semantics { customActions = listOf(CustomAccessibilityAction("All apps") { navigate(Page.Apps); true }) }) {
        if (wallpaper != null) {
            Image(wallpaper, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.46f)))
        }
        val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(if (options == null) insets else WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp)) {
            Column(full.verticalScroll(scroll).heightIn(min = this@BoxWithConstraints.maxHeight).padding(vertical = 12.dp)) {
                val face = fonts[config.font]
                var now by remember { mutableStateOf(Date()) }
                LaunchedEffect(active, CLOCK in rows, DATE in rows) {
                    while (active && (CLOCK in rows || DATE in rows)) {
                        now = Date()
                        delay(60000L - now.time % 60000L)
                    }
                }
                val compact = paired && this@BoxWithConstraints.maxWidth >= 300.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.5f
                val calendar = Modifier.pressBounds().combinedClickable(onLongClick = ::edit, onClick = {
                    val time = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                    system(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(time, System.currentTimeMillis())))
                }).padding(10.dp)
                for (id in rows) key(id) {
                    when {
                        id == CLOCK -> Row(full, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(DateFormat.format(if (use24) "HH:mm" else "h:mm", now).toString(),
                                modifier = Modifier.weight(1f, fill = false).pressBounds().combinedClickable(onLongClick = ::edit,
                                    onClick = { system(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }).padding(horizontal = 10.dp),
                                color = color(CLOCK), fontFamily = if (config.font == "Instrument") clockFace else face,
                                fontWeight = FontWeight.Bold, letterSpacing = (-4).sp, maxLines = 1,
                                autoSize = TextAutoSize.StepBased(28.sp, if (compact) 74.sp else if (config.font == "Mono") 76.sp else 94.sp))
                            if (compact) Text(config.label(DateFormat.format("EEEE\nMMM d", now).toString()),
                                calendar, color = color(DATE), textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                style = MaterialTheme.typography.bodyLarge)
                        }
                        id == DATE -> if (!compact) Text(config.label(DateFormat.format("EEEE, MMM d", now).toString()),
                            full.then(calendar), color = color(DATE), style = MaterialTheme.typography.bodyLarge)
                        id.isSpace() -> {
                            Spacer(Modifier.height(12.dp))
                            Spacer(Modifier.weight(1f))
                        }
                        id == PLAYER -> PlayerRow(track, color(PLAYER), system, config.coverArt)
                        id in config.sources -> {
                            val source = config.sources.getValue(id)
                            if (source.device == DeviceStat.SCREEN_TIME) {
                                ScreenTimeRow(color(DATE), active, config.lowercase) { showSources(id) }
                            } else {
                                val title = if (source.icon == RowIcon.Sun && weatherCities.size == 1 && source.homeTitle() in weatherCities)
                                    "Daylight" else source.homeTitle()
                                SourceRow(id, source, color(DATE), active, config.label(title), config.hideOffseason, use24,
                                    { system(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }, { showSources(id) })
                            }
                        }
                        else -> apps[id]?.let { label ->
                            val dot = access && id in watch && id.substringBefore('/') in MediaAccess.pending
                            Row(full.pressBounds().combinedClickable(onClick = { if (options == id) editApp(null) else launch(id) },
                                onLongClickLabel = "Edit app", onLongClick = { editApp(id) })
                                .padding(start = 10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(config.label(config.names[id] ?: label), Modifier.weight(1f, fill = false), fontSize = 29.sp, lineHeight = 36.sp,
                                    letterSpacing = if (config.font == "Instrument") (-0.9).sp else 0.sp,
                                    color = color("Apps"), fontFamily = face, fontWeight = FontWeight.Medium)
                                if (dot) Box(Modifier.padding(start = 10.dp).size(7.dp).background(color("Apps"), CircleShape)
                                    .semantics { contentDescription = "Notification" })
                            }
                            if (options == id) AppOptions(id, label, config, { editApp(null) }, update)
                        }
                    }
                }
                if (installed != null && rows.none { it in apps }) {
                    Text("Choose apps", Modifier.clickable { navigate(Page.Pins) }.padding(vertical = 12.dp),
                        color = color("Apps"), style = MaterialTheme.typography.titleLarge)
                    Text("Swipe up to search. Hold to edit.", Modifier.padding(bottom = 16.dp),
                        color = color("Apps"), style = MaterialTheme.typography.bodyMedium)
                    if (Build.VERSION.SDK_INT < 29 && setDefault != null) TextButton(setDefault) { Text("Set as default") }
                }
            }
        }
    }
}

@Composable
fun rememberWallpaper(uri: String?): ImageBitmap? {
    if (uri == null) return null
    val resolver = LocalContext.current.contentResolver
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, Uri.parse(uri))) { decoder, info, _ ->
                    decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 2000).coerceAtLeast(1))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}
