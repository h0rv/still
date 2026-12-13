package co.horv.still

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class DeviceStat(val title: String, val marker: String, val description: String) {
    BATTERY("Battery", "{device:battery}", "Current charge percentage"),
    TODAY("Screen time today", "{device:today}", "Since local midnight"),
    WEEK("Screen time this week", "{device:week}", "Since Monday at local midnight");

    fun source() = Source(title, listOf(marker))
}

@Suppress("DEPRECATION")
private fun Context.hasUsageAccess() = getSystemService(AppOpsManager::class.java).checkOpNoThrow(
    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
) == AppOpsManager.MODE_ALLOWED

internal suspend fun Context.deviceReading(stat: DeviceStat): String {
    try {
        if (stat == DeviceStat.BATTERY) {
            val charge = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            return if (charge in 0..100) "$charge%" else "Unavailable"
        }
        if (!hasUsageAccess()) return "Needs usage access"
        val now = ZonedDateTime.now()
        val end = now.toInstant().toEpochMilli()
        val start = screenStart(now, stat == DeviceStat.WEEK)
        // Seed both switches from before the boundary, including sessions crossing midnight.
        val from = start - 86_400_000L
        val boot = end - SystemClock.elapsedRealtime()
        val manager = getSystemService(UsageStatsManager::class.java)
        val history = if (Build.VERSION.SDK_INT >= 35) {
            manager.queryEvents(UsageEventsQuery.Builder(from, end).setEventTypes(
                Event.SCREEN_INTERACTIVE, Event.SCREEN_NON_INTERACTIVE, Event.KEYGUARD_SHOWN,
                Event.KEYGUARD_HIDDEN, Event.DEVICE_SHUTDOWN, Event.DEVICE_STARTUP
            ).build())
        } else manager.queryEvents(from, end)
        if (history == null) return "Unavailable"
        val keyguard = getSystemService(KeyguardManager::class.java)
        val counter = ScreenCounter(start, end, boot, unsecured = !keyguard.isDeviceSecure)
        val event = Event()
        val job = currentCoroutineContext()
        while (history.hasNextEvent()) {
            job.ensureActive()
            if (!history.getNextEvent(event)) return "Unavailable"
            counter.record(event.timeStamp, event.eventType)
        }
        val unlocked = getSystemService(PowerManager::class.java).isInteractive &&
            !keyguard.isKeyguardLocked
        return counter.finish(unlocked)?.display() ?: "Unavailable"
    } catch (_: SecurityException) {
        return if (stat == DeviceStat.BATTERY) "Unavailable" else "Needs usage access"
    } catch (error: RuntimeException) {
        currentCoroutineContext().ensureActive()
        return "Unavailable"
    }
}

internal fun screenStart(now: ZonedDateTime, week: Boolean): Long {
    val today = now.toLocalDate()
    val first = if (week) today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else today
    return first.atStartOfDay(now.zone).toInstant().toEpochMilli()
}

internal data class ScreenEstimate(val millis: Long, val partial: Boolean) {
    fun display(): String {
        val minutes = millis / 60_000
        val time = when {
            millis in 1..59_999 -> "<1 min"
            minutes < 60 -> "$minutes min"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
        return if (partial) "$time · partial" else "≈ $time"
    }
}

// Count only intervals known to be both interactive and unlocked. A startup without a
// shutdown cannot close an open session: the device may have been off for hours.
internal class ScreenCounter(private val start: Long, private val end: Long, private val boot: Long,
                             private val unsecured: Boolean = false) {
    private var interactive: Boolean? = null
    // Phones with no lock configured may never emit a keyguard event.
    private var unlocked: Boolean? = if (unsecured) true else null
    private var lastWake: Long? = null
    private var since = start
    private var total = 0L
    private var partial = false
    private var crossedBoot = false
    private var last = Long.MIN_VALUE

    private fun close(at: Long, reliable: Boolean = true) {
        if (at <= since) return
        when {
            interactive == false || unlocked == false -> Unit
            interactive == true && unlocked == true && reliable -> total += at - since
            else -> partial = true
        }
        since = at
    }

    private fun restart(at: Long) {
        close(at, reliable = false)
        // Android can report the first screen wake just before DEVICE_STARTUP.
        interactive = if (interactive == true && lastWake?.let { at - it in 0..1000 } == true) true else null
        unlocked = if (unsecured) true else null
    }

    fun record(at: Long, type: Int) {
        if (at > end) return
        if (at < last) { partial = true; return }
        last = at
        // Also covers Android 9, where startup events aren't available.
        if (!crossedBoot && at >= boot) {
            restart(boot)
            crossedBoot = true
        }
        when (type) {
            Event.DEVICE_STARTUP -> restart(at)
            Event.DEVICE_SHUTDOWN -> { close(at); interactive = false; unlocked = null }
            Event.SCREEN_INTERACTIVE -> if (interactive != true) { close(at); interactive = true; lastWake = at }
            Event.SCREEN_NON_INTERACTIVE -> if (interactive != false) { close(at); interactive = false }
            Event.KEYGUARD_HIDDEN -> if (unlocked != true) { close(at); unlocked = true }
            Event.KEYGUARD_SHOWN -> if (unlocked != false) { close(at); unlocked = false }
        }
    }

    fun finish(currentlyUnlocked: Boolean): ScreenEstimate? {
        if (!crossedBoot) restart(boot)
        val matches = currentlyUnlocked == (interactive == true && unlocked == true)
        if (!matches) partial = true
        close(end, reliable = matches)
        // Missing unlock events, for example, must not look like a day of zero use.
        return if (partial && total == 0L) null else ScreenEstimate(total, partial)
    }
}
