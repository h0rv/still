package co.horv.still

import android.app.usage.UsageEvents.Event.*
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DeviceStatsTest {
    @Test fun deviceRowsUseExistingLayoutAndBackupWithoutSavingReadings() {
        val config = DeviceStat.entries.fold(Config()) { layout, stat -> layout.addSource(stat.source()) }
        assertEquals(config, Config.decode(config.encode()))
        for ((id, source) in config.sources) {
            assertTrue(id in config.order)
            assertNull(source.url)
            assertNull(source.render("""{"device":"secret"}"""))
            assertEquals(source, Source.pasted(source.json().toString()))
            assertFalse(id in config.removeSource(id).order)
        }
    }

    @Test fun deviceValuesAreNeverTemplateFieldsOrLinks() {
        val url = "https://example.org"
        for (stat in DeviceStat.entries) {
            assertThrows(IllegalArgumentException::class.java) { stat.source().copy(url = url) }
            assertThrows(IllegalArgumentException::class.java) { stat.source().copy(link = url) }
            assertThrows(IllegalArgumentException::class.java) { Source("Other", listOf("${stat.marker} min"), url) }
            assertThrows(IllegalArgumentException::class.java) { Source("Other", listOf("{score}", stat.marker), url) }
        }
        assertEquals("42", Source("Remote", listOf("{device.today}"), url).render("""{"device":{"today":42}}"""))
    }

    @Test fun boundariesUseLocalCalendarEvenAcrossDaylightSaving() {
        val sunday = ZonedDateTime.parse("2026-03-08T12:00:00-04:00[America/New_York]")
        val end = sunday.toInstant().toEpochMilli()
        assertEquals(11 * 3_600_000L, end - screenStart(sunday, false))
        assertEquals((6 * 24 + 11) * 3_600_000L, end - screenStart(sunday, true))
        val monday = sunday.plusDays(1)
        assertEquals(screenStart(monday, false), screenStart(monday, true))
        val tokyo = monday.withZoneSameInstant(java.time.ZoneId.of("Asia/Tokyo"))
        assertNotEquals(screenStart(monday, true), screenStart(tokyo, true))
    }

    @Test fun countsOnlyUnlockedInteractiveTimeAndClipsToPeriod() {
        val counter = ScreenCounter(100, 200, 0)
        counter.record(60, KEYGUARD_HIDDEN)
        counter.record(80, SCREEN_INTERACTIVE)
        counter.record(105, SCREEN_INTERACTIVE)
        counter.record(120, KEYGUARD_SHOWN)
        counter.record(130, SCREEN_NON_INTERACTIVE)
        counter.record(140, SCREEN_INTERACTIVE)
        counter.record(160, KEYGUARD_HIDDEN)
        counter.record(175, SCREEN_NON_INTERACTIVE)
        counter.record(190, SCREEN_INTERACTIVE)
        counter.record(205, KEYGUARD_SHOWN)
        assertEquals(ScreenEstimate(45, false), counter.finish(true))
    }

    @Test fun absentOrIncompleteHistoryIsNotShownAsAFullPeriod() {
        assertNull(ScreenCounter(0, 100, -1).finish(true))
        val counter = ScreenCounter(0, 100, -1)
        counter.record(50, SCREEN_INTERACTIVE)
        counter.record(60, KEYGUARD_HIDDEN)
        assertEquals(ScreenEstimate(40, true), counter.finish(true))
        val noLocks = ScreenCounter(0, 100, -1)
        noLocks.record(0, SCREEN_NON_INTERACTIVE)
        noLocks.record(10, SCREEN_INTERACTIVE)
        assertNull(noLocks.finish(true))
    }

    @Test fun noLockConfiguredCountsWakeEvenWhenStartupIsRecordedSecond() {
        val counter = ScreenCounter(0, 120_000, 100, unsecured = true)
        counter.record(110, SCREEN_INTERACTIVE)
        counter.record(115, DEVICE_STARTUP)
        assertEquals(ScreenEstimate(119_885, true), counter.finish(true))
    }

    @Test fun knownLockedIntervalCanBeZero() {
        val counter = ScreenCounter(100, 200, 0)
        counter.record(60, KEYGUARD_SHOWN)
        assertEquals(ScreenEstimate(0, false), counter.finish(false))
    }

    @Test fun anUnconfirmedOpenSessionIsNotExtendedToNow() {
        val counter = ScreenCounter(100, 200, 0)
        counter.record(50, SCREEN_INTERACTIVE)
        counter.record(55, KEYGUARD_HIDDEN)
        assertNull(counter.finish(false))
    }

    @Test fun startupDropsInterruptedSessionEvenWithoutStartupEvent() {
        for (boot in listOf(160L, 0L)) {
            val counter = ScreenCounter(100, 200, boot)
            counter.record(50, SCREEN_INTERACTIVE)
            counter.record(55, KEYGUARD_HIDDEN)
            if (boot == 0L) counter.record(160, DEVICE_STARTUP)
            counter.record(170, SCREEN_INTERACTIVE)
            counter.record(180, KEYGUARD_HIDDEN)
            assertEquals(ScreenEstimate(20, true), counter.finish(true))
        }
    }

    @Test fun shutdownStopsCountingBeforeNextStartup() {
        val counter = ScreenCounter(100, 200, 160)
        counter.record(50, SCREEN_INTERACTIVE)
        counter.record(55, KEYGUARD_HIDDEN)
        counter.record(110, DEVICE_SHUTDOWN)
        counter.record(160, DEVICE_STARTUP)
        counter.record(160, KEYGUARD_SHOWN)
        counter.record(170, SCREEN_INTERACTIVE)
        counter.record(180, KEYGUARD_HIDDEN)
        assertEquals(ScreenEstimate(30, false), counter.finish(true))
    }
}
