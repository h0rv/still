package co.horv.still

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import android.app.Activity
import android.app.Instrumentation
import android.content.IntentFilter
import android.net.Uri
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Test
import java.io.File

/** Drive the real activity on the English Still AVD. Never seed the user's install. */
class ScreenTour {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val width = device.displayWidth
    private val height = device.displayHeight
    private val output = File(context.filesDir, "screens")

    private fun find(text: String) = requireNotNull(device.wait(Until.findObject(By.text(text)), 4000)) {
        "Expected '$text' in ${device.currentPackageName}"
    }

    private fun capture(name: String, expected: String) {
        find(expected)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(350) // settle Android's window and keyboard animations
        check(device.currentPackageName == context.packageName)
        val image = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        if (name == "01-first-run" || name == "02-amoled") {
            check(image.getPixel(width / 2, height / 3) == android.graphics.Color.BLACK) { "Expected true black" }
        }
        if (name == "03-photo") {
            val sky = image.getPixel(width / 2, height / 3)
            check(sky != image.getPixel(width / 2, height / 2)) { "Wallpaper did not render" }
        }
        File(output, "$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        image.recycle()
    }

    private fun launch(settings: Config, photo: Uri? = null): Activity {
        check(context.packageName == "co.horv.still.visual")
        check(context.getSharedPreferences("still", Context.MODE_PRIVATE).edit().clear()
            .putString("config", settings.encode()).putString("photo", photo?.toString()).commit())
        return instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    private fun finish(activity: Activity) {
        instrumentation.runOnMainSync { activity.finishAndRemoveTask() }
        instrumentation.waitForIdleSync()
    }

    private fun playerTour(settings: Config, longForm: Boolean = false) {
        val screen = launch(settings) as MainActivity
        try {
            PlaybackFixture(context, longForm).use { fixture ->
                instrumentation.runOnMainSync {
                    screen.setContent {
                        StillTheme(settings, false) {
                            Surface(Modifier.fillMaxSize()) {
                                Column(Modifier.safeDrawingPadding().padding(28.dp), verticalArrangement = Arrangement.Center) {
                                    PlayerRow(fixture.track, Color.White, {}, true)
                                }
                            }
                        }
                    }
                }
                if (longForm) capture("03-audiobook", "Low Tide") else capture("03-player", "Afterglow")
                device.findObject(By.desc("Pause")).click()
                check(device.wait(Until.hasObject(By.desc("Play")), 3000))
                if (longForm) {
                    val start = fixture.track.state.position
                    device.findObject(By.desc("Back 15 seconds")).click()
                    device.waitForIdle()
                    check(fixture.track.state.position == start - 15_000)
                    device.findObject(By.desc("Forward 30 seconds")).click()
                    device.waitForIdle()
                    check(fixture.track.state.position == start + 15_000)
                } else {
                    device.findObject(By.desc("Next")).click()
                    capture("03-player-next", "Golden Hour")
                    device.findObject(By.desc("Previous")).click()
                    find("Afterglow")
                }
            }
        } finally { finish(screen) }
    }

    @Test fun tour() {
        output.mkdirs()
        val packages = listOf("calendar", "camera2", "deskclock", "messaging", "dialer")
        val ids = packages.map { name ->
            val intent = context.packageManager.getLaunchIntentForPackage("com.android.$name")
            requireNotNull(intent?.component) { "Use the Still AVD: missing $name" }.flattenToString()
        }
        val settings = Config(order = listOf(CLOCK, DATE, GAP) + ids + PLAYER,
            names = ids.zip(listOf("Calendar", "Camera", "Clock", "Messages", "Phone")).toMap())
        finish(launch(Config()).also { capture("01-first-run", "Choose apps") })
        val dark = settings.copy(colors = forest)
        val lake = File(context.dataDir, "lake.jpg")
        check(lake.isFile) { "Missing photo fixture" }
        finish(launch(dark, Uri.fromFile(lake)).also { capture("03-photo", "Messages") })
        finish(launch(dark).also {
            capture("02-forest", "Messages")
            device.swipe(width / 2, height / 2, width / 2, height / 5, 18)
            capture("04-dark-search", "All apps")
            device.swipe(width / 2, height / 4, width / 2, height / 2, 22)
            check(device.wait(Until.gone(By.text("All apps")), 3000))
            find("Messages")
        })
        finish(launch(settings.copy(colors = paper)).also { capture("03-paper", "Messages") })
        playerTour(settings)
        playerTour(settings, longForm = true)
        val spaced = settings.addSpace().let { it.copy(order = it.order.move(3, 2)) }
        finish(launch(spaced).also { capture("03-spaces", "Calendar") })
        val local = settings.copy(lowercase = true).addSource(DeviceStat.BATTERY.source()).addSource(DeviceStat.TODAY.source())
        finish(launch(local).also {
            capture("03-source-row", "battery")
            find("battery").longClick()
            capture("06-saved", "Battery")
            val y = find("Battery").visibleCenter.y
            device.swipe(width / 8, y, width * 9 / 10, y, 40)
            check(device.wait(Until.gone(By.text("Battery")), 3000))
            find("Undo").click()
            find("Battery")
        })
        if (InstrumentationRegistry.getArguments().getString("live") == "true") {
            val feeds = catalog(context.assets.open("catalog.json").bufferedReader().use { it.readText() })
            val live = listOf("Philadelphia", "Sun · Philadelphia", "Eagles", "SEPTA · Suburban → 30th St").fold(settings.copy(hideOffseason = false, clockFormat = ClockFormat.Twelve)) { config, title ->
                config.addSource(feeds.values.flatten().single { it.title == title })
            }
            val activity = launch(live)
            try {
                val cache = context.getSharedPreferences("source-cache", Context.MODE_PRIVATE)
                val until = SystemClock.elapsedRealtime() + 12000
                while (live.sources.keys.any { !cache.contains(it) } && SystemClock.elapsedRealtime() < until) SystemClock.sleep(200)
                capture("03-sources-live", "Eagles")
                check(live.sources.all { cache.contains(it.key) }) { "Failed feeds: ${live.sources.filterKeys { !cache.contains(it) }.values.map { it.title }}" }
            } finally { finish(activity) }
        }
        val home = launch(settings)
        try {
            capture("02-amoled", "Messages")
            find("Messages").longClick()
            capture("03-home-edit", "Hide from search")
            find("Close").click()
            find("Phone")
            device.swipe(width / 2, height / 2, width / 2, height / 5, 18)
            capture("04-apps", "All apps")
            device.findObject(By.clazz("android.widget.EditText")).text = "cam"
            capture("05-search", "Camera")
            device.findObject(By.clazz("android.widget.EditText")).text = "zzzzzz"
            capture("05-unmatched", "No matching apps")
            find("Edit").click()
            find("Sources").click()
            capture("06-sources", "City")
            if (InstrumentationRegistry.getArguments().getString("live") == "true") {
                device.findObject(By.clazz("android.widget.EditText")).text = "Pittsburgh"
                find("Search").click()
                capture("06-city", "Pennsylvania, United States")
            }
            find("Transit").click()
            capture("06-transit", "Times Sq · Uptown")
            find("Device").click()
            capture("06-device", "Battery")
            find("Sports").click()
            capture("06-sports", "Add Philly teams")
            find("Date").click()
            capture("06-date", "Countdown")
            find("Done").click()
            find("+ Space").click()
            capture("06-more-space", "Apps")
            check(device.findObjects(By.desc("Remove space")).size == 2)
            device.findObjects(By.desc("Remove space")).last().click()
            find("Undo")
            find("Date").click()
            capture("06-edit", "Apps")
            val prefs = context.getSharedPreferences("still", Context.MODE_PRIVATE)
            check(DATE in Config.decode(requireNotNull(prefs.getString("config", null))).hidden)
            find("Date").click()
            val grip = device.findObject(By.desc("Move Camera")).visibleCenter
            val target = find("Calendar").visibleCenter
            device.swipe(grip.x, grip.y, grip.x, target.y, 36)
            capture("06-reordered", "Apps")
            val saved = context.getSharedPreferences("still", Context.MODE_PRIVATE).getString("config", null)
            check(Config.decode(requireNotNull(saved)).order == settings.order.move(4, -1)) { "Drag did not reorder apps" }
            for ((number, side) in listOf("07" to "left", "08" to "right")) {
                find("Swipe $side").click()
                capture("$number-$side", "No shortcut")
                find("Done").click()
            }
            find("Apps").click()
            capture("09-pins", "Calendar")
            device.findObjects(By.text("Edit")).first().click()
            capture("10-options", "Notification dot")
            val name = device.findObjects(By.clazz("android.widget.EditText")).last()
            name.click()
            name.text = "Agenda"
            capture("10-rename", "Save")
            find("Save").click()
            find("Agenda")
            find("Done").click()
            find("Apps")
            device.swipe(width / 2, height * 4 / 5, width / 2, height / 4, 55)
            capture("11-preferences", "Quick")
            find("Gentle").click()
            device.swipe(width / 2, height * 4 / 5, width / 2, height / 4, 55)
            capture("11-appearance", "Forest")
            find("Backup").click()
            capture("12-backup", "Import")
            // Return a private fixture instead of navigating Android's document picker.
            val file = File(context.cacheDir, "settings.json").apply { writeText(settings.encode()) }
            val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                addDataType("*/*")
            }
            val result = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
            val monitor = instrumentation.addMonitor(filter, result, true)
            try {
                find("Import").click()
                capture("13-import", "Replace settings?")
            } finally { instrumentation.removeMonitor(monitor) }
        } finally { finish(home) }
    }
}
