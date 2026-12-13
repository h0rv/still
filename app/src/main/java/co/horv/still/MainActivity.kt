package co.horv.still

import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri

enum class Page(val title: String) {
    Home("Still"), Apps("All apps"), Edit("Edit Still"), Pins("Choose apps"),
    Sources("Sources"), Left("Swipe left"), Right("Swipe right");

    val parent get() = when (this) {
        Pins, Sources, Left, Right -> Edit
        else -> Home
    }
}

private fun AnimatedContentTransitionScope<Page>.pageTransition(from: Page, to: Page, motion: Motion): ContentTransform {
    val ms = motion.millis
    if (ms == 0) return EnterTransition.None togetherWith ExitTransition.None
    // Move only the drawer. Never wait for an animation before launching an app.
    return when {
        from == Page.Home && to == Page.Apps ->
            (slideInVertically(tween(ms)) { it / 12 } + fadeIn(tween(ms))) togetherWith ExitTransition.KeepUntilTransitionsFinished
        from == Page.Apps && to == Page.Home ->
            ContentTransform(EnterTransition.None, slideOutVertically(tween(ms)) { it / 12 } + fadeOut(tween(ms)), -1f)
        else -> EnterTransition.None togetherWith ExitTransition.None
    }
}

class MainActivity : ComponentActivity() {
    private var page by mutableStateOf(Page.Home)
    private var active by mutableStateOf(false)
    private var homeVisit by mutableIntStateOf(0)

    override fun onResume() { super.onResume(); active = true }
    override fun onPause() { active = false; super.onPause() }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        page = Page.Home
        homeVisit++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("still", MODE_PRIVATE)
        setContent { Launcher(prefs) }
    }

    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    private fun system(intent: Intent) {
        try { startActivity(intent) }
        catch (_: android.content.ActivityNotFoundException) { message("No app available") }
        catch (_: SecurityException) { message("Access denied") }
    }

    @Composable
    private fun Launcher(prefs: SharedPreferences) {
        var config by remember { mutableStateOf(prefs.getString("config", null)?.let { runCatching { Config.decode(it).combineScreenTime() }.getOrNull() } ?: Config(
            order = prefs.getString("order", null)?.split('|') ?: defaults,
            hidden = prefs.getStringSet("hidden", emptySet()).orEmpty(),
            colors = amoled.mapValues { prefs.getString(it.key, it.value)!! },
            font = prefs.getString("font", "Instrument")!!)) }
        var photo by remember { mutableStateOf(prefs.getString("photo", null)) }
        fun save(next: Config, wallpaper: String? = photo) {
            val old = photo
            config = next
            photo = wallpaper
            prefs.edit().putString("config", next.encode()).putString("photo", wallpaper).apply()
            if (old != null && wallpaper != old) {
                try { contentResolver.releasePersistableUriPermission(old.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                catch (_: SecurityException) { /* The provider already revoked it. */ }
            }
        }
        val pick = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                save(config.copy(colors = forest), uri.toString())
            } catch (_: SecurityException) { message("Choose a local image with lasting read access.") }
        }
        val installed = installedApps(active)
        val apps = installed.orEmpty()
        val focus = LocalFocusManager.current
        val setDefault = homeChooser(active, intent.action == Intent.ACTION_MAIN && !intent.hasCategory(Intent.CATEGORY_HOME), ::system)
        var selectedSource by remember { mutableStateOf<String?>(null) }
        var options by remember(page, homeVisit) { mutableStateOf<String?>(null) }
        fun navigate(next: Page) {
            focus.clearFocus()
            page = next
        }
        fun editApp(id: String?) {
            focus.clearFocus()
            options = if (options == id) null else id
        }
        fun launch(id: String) {
            if (id.isEmpty()) return
            val component = ComponentName.unflattenFromString(id)
            if (id !in apps || component == null) { message("App unavailable"); return }
            try {
                getSystemService(LauncherApps::class.java).startMainActivity(component, Process.myUserHandle(), null, null)
                navigate(Page.Home)
            } catch (_: android.content.ActivityNotFoundException) { message("App unavailable") }
              catch (_: SecurityException) { message("App unavailable") }
        }
        fun showSources(id: String?) { selectedSource = id; navigate(Page.Sources) }
        BackHandler(page != Page.Home || intent.hasCategory(Intent.CATEGORY_HOME)) { navigate(page.parent) }
        BackHandler(options != null) { editApp(null) }
        val wallpaper = rememberWallpaper(photo)
        StillTheme(config, photo != null) {
            AnimatedContent(targetState = page, label = "App drawer", transitionSpec = {
                pageTransition(initialState, targetState, config.motion).using(null)
            }) { screen ->
                if (screen == Page.Home) {
                    key(homeVisit) {
                        HomeScreen(config, wallpaper, installed, active && page == Page.Home, options, ::editApp,
                            { save(it) }, ::navigate, ::launch, ::system, ::showSources, setDefault)
                    }
                } else Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(horizontal = 24.dp)) {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(screen.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                            if (screen == Page.Apps) TextButton({ navigate(Page.Edit) }) { Text("Edit") }
                            TextButton({ navigate(screen.parent) }) { Text("Done") }
                        }
                        when (screen) {
                            Page.Sources -> Sources(config, { save(it) }, selectedSource)
                            Page.Edit -> EditScreen(config, photo, installed, options, ::editApp, { save(it) },
                                { save(it, null) }, { pick.launch(arrayOf("image/*")) }, ::navigate, { showSources(null) }, ::system, setDefault)
                            else -> AppList(apps, config, screen, { save(it) }, { id ->
                                when (screen) {
                                    Page.Left -> { save(config.copy(left = id)); navigate(Page.Edit) }
                                    Page.Right -> { save(config.copy(right = id)); navigate(Page.Edit) }
                                    else -> launch(id)
                                }
                            }, options, ::editApp, { navigate(screen.parent) }, active && page == screen)
                        }
                    }
                }
            }
        }
    }
}
