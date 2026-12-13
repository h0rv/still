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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class DeviceStat(val title: String, val marker: String, val description: String) {
    BATTERY("Battery", "{device:battery}", "Current charge percentage"),
    SCREEN_TIME("Screen time", "{device:screen_time}", "Today and this week"),
    TODAY("Screen time today", "{device:today}", "Since local midnight"),
    WEEK("Screen time this week", "{device:week}", "Since Monday at local midnight");

    fun source() = Source(title, listOf(marker))
}

@Suppress("DEPRECATION")
internal fun Context.hasUsageAccess(): Boolean = try {
    getSystemService(AppOpsManager::class.java).checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
    ) == AppOpsManager.MODE_ALLOWED
} catch (_: SecurityException) { false }

internal suspend fun Context.deviceReading(stat: DeviceStat): String {
    try {
        if (stat == DeviceStat.BATTERY) {
            val charge = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            return if (charge in 0..100) "$charge%" else "Unavailable"
        }
        val week = screenWeek() ?: return "Needs usage access"
        val estimate = if (stat == DeviceStat.WEEK) week.total else week.today
        return estimate?.display() ?: "Unavailable"
    } catch (error: RuntimeException) {
        currentCoroutineContext().ensureActive()
        return "Unavailable"
    }
}

// Home can be recreated on every visit. Keep only this minute's totals, never events.
private val screenLock = Mutex()
private var cachedWeek: Pair<ZonedDateTime, ScreenWeek>? = null

// Null means permission denied. Empty history is distinct from denial and from zero use.
internal suspend fun Context.screenWeek(): ScreenWeek? = screenLock.withLock {
    if (!hasUsageAccess()) {
        cachedWeek = null
        return@withLock null
    }
    val now = ZonedDateTime.now()
    val minute = now.withSecond(0).withNano(0)
    cachedWeek?.let { (time, week) -> if (time == minute) return@withLock week }
    val week = try {
        queryWeek(now)
    } catch (_: SecurityException) {
        cachedWeek = null
        return@withLock null
    } catch (_: RuntimeException) {
        currentCoroutineContext().ensureActive()
        ScreenWeek(emptyList())
    }
    if (!hasUsageAccess()) {
        cachedWeek = null
        return@withLock null
    }
    cachedWeek = minute to week
    week
}

private suspend fun Context.queryWeek(now: ZonedDateTime): ScreenWeek {
    val end = now.toInstant().toEpochMilli()
    val starts = dayStarts(now)
    // Seed both switches from before the boundary, including sessions crossing midnight.
    val from = starts.first() - 86_400_000L
    val boot = end - SystemClock.elapsedRealtime()
    val manager = getSystemService(UsageStatsManager::class.java)
    val history = if (Build.VERSION.SDK_INT >= 35) {
        manager.queryEvents(UsageEventsQuery.Builder(from, end).setEventTypes(
            Event.SCREEN_INTERACTIVE, Event.SCREEN_NON_INTERACTIVE, Event.KEYGUARD_SHOWN,
            Event.KEYGUARD_HIDDEN, Event.DEVICE_SHUTDOWN, Event.DEVICE_STARTUP
        ).build())
    } else manager.queryEvents(from, end)
    if (history == null) return ScreenWeek(emptyList())
    val keyguard = getSystemService(KeyguardManager::class.java)
    val counter = ScreenCounter(starts, end, boot, unsecured = !keyguard.isDeviceSecure)
    val event = Event()
    val job = currentCoroutineContext()
    while (history.hasNextEvent()) {
        job.ensureActive()
        if (!history.getNextEvent(event)) return ScreenWeek(emptyList())
        counter.record(event.timeStamp, event.eventType)
    }
    val unlocked = getSystemService(PowerManager::class.java).isInteractive && !keyguard.isKeyguardLocked
    return counter.finishWeek(unlocked)
}

internal fun dayStarts(now: ZonedDateTime): List<Long> {
    val monday = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return List(now.dayOfWeek.value) { monday.plusDays(it.toLong()).atStartOfDay(now.zone).toInstant().toEpochMilli() }
}

internal data class ScreenWeek(val days: List<ScreenEstimate?>) {
    val today = days.lastOrNull()
    val total = days.filterNotNull().takeIf { it.isNotEmpty() }?.let { known ->
        ScreenEstimate(known.sumOf { it.millis }, known.size != days.size || known.any { it.partial })
    }
    // A missing day is not a day of zero use.
    val average = total?.takeUnless { it.partial }?.let { ScreenEstimate(it.millis / days.size, false) }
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
internal class ScreenCounter(private val starts: List<Long>, private val end: Long, private val boot: Long,
                             private val unsecured: Boolean = false) {
    private var interactive: Boolean? = null
    // Phones with no lock configured may never emit a keyguard event.
    private var unlocked: Boolean? = if (unsecured) true else null
    private var lastWake: Long? = null
    private var since = starts.first()
    private var day = 0
    private val totals = LongArray(starts.size)
    private val partial = BooleanArray(starts.size)
    private var crossedBoot = false
    private var last = Long.MIN_VALUE

    private fun close(at: Long, reliable: Boolean = true) {
        while (since < at) {
            val midnight = starts.getOrNull(day + 1) ?: Long.MAX_VALUE
            val until = minOf(at, midnight)
            when {
                interactive == false || unlocked == false -> Unit
                interactive == true && unlocked == true && reliable -> totals[day] += until - since
                else -> partial[day] = true
            }
            since = until
            if (since == midnight) day++
        }
    }

    private fun restart(at: Long) {
        close(at, reliable = false)
        // Android can report the first screen wake just before DEVICE_STARTUP.
        interactive = if (interactive == true && lastWake?.let { at - it in 0..1000 } == true) true else null
        unlocked = if (unsecured) true else null
    }

    fun record(at: Long, type: Int) {
        if (at > end) return
        if (at < last) { partial.fill(true); return }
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

    fun finishWeek(currentlyUnlocked: Boolean): ScreenWeek {
        if (!crossedBoot) restart(boot)
        val matches = currentlyUnlocked == (interactive == true && unlocked == true)
        if (!matches) partial.fill(true, day)
        close(end, reliable = matches)
        // Missing unlock events, for example, must not look like a day of zero use.
        return ScreenWeek(totals.mapIndexed { i, total ->
            if (partial[i] && total == 0L) null else ScreenEstimate(total, partial[i])
        })
    }
}
