package co.horv.still

import android.app.usage.UsageEvents.Event.*
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DeviceStatsTest {
    @Test fun deviceRowsUseExistingLayoutAndBackupWithoutSavingReadings() {
        val config = Config().addSource(DeviceStat.BATTERY.source()).addSource(DeviceStat.SCREEN_TIME.source())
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
        assertEquals(11 * 3_600_000L, end - dayStarts(sunday).last())
        assertEquals((6 * 24 + 11) * 3_600_000L, end - dayStarts(sunday).first())
        val monday = sunday.plusDays(1)
        assertEquals(1, dayStarts(monday).size)
        val tokyo = monday.withZoneSameInstant(java.time.ZoneId.of("Asia/Tokyo"))
        assertNotEquals(dayStarts(monday).first(), dayStarts(tokyo).first())
    }

    @Test fun sessionCrossingMidnightUsesElapsedTimeThroughBothClockChanges() {
        for ((date, hours) in listOf("2026-03-08" to 11L, "2026-11-01" to 13L)) {
            val now = java.time.LocalDate.parse(date).atTime(12, 0).atZone(java.time.ZoneId.of("America/New_York"))
            val starts = dayStarts(now)
            val hour = 3_600_000L
            val counter = ScreenCounter(starts, now.toInstant().toEpochMilli(), 0L, unsecured = true)
            counter.record(starts.first() - 1, SCREEN_NON_INTERACTIVE)
            counter.record(starts.last() - hour, SCREEN_INTERACTIVE)
            val week = counter.finishWeek(true)
            assertEquals(List(5) { ScreenEstimate(0, false) } + listOf(ScreenEstimate(hour, false),
                ScreenEstimate(hours * hour, false)), week.days)
            assertEquals(ScreenEstimate((hours + 1) * hour, false), week.total)
            assertEquals(ScreenEstimate((hours + 1) * hour / 7, false), week.average)
        }
    }

    @Test fun missingDaysAreNotZerosOrIncludedInAnAverage() {
        val counter = ScreenCounter(listOf(100L, 200L, 300L), 400, 0)
        counter.record(220, SCREEN_INTERACTIVE)
        counter.record(230, KEYGUARD_HIDDEN)
        counter.record(320, KEYGUARD_SHOWN)
        val week = counter.finishWeek(false)
        assertEquals(listOf(null, ScreenEstimate(70, true), ScreenEstimate(20, false)), week.days)
        assertEquals(ScreenEstimate(90, true), week.total)
        assertNull(week.average)
    }

    @Test fun unconfirmedSessionAcrossMidnightDoesNotEraseEarlierConfirmedTime() {
        val counter = ScreenCounter(listOf(100L, 200L, 300L), 400, 0, unsecured = true)
        counter.record(80, SCREEN_INTERACTIVE)
        counter.record(210, SCREEN_NON_INTERACTIVE)
        counter.record(250, SCREEN_INTERACTIVE)
        val week = counter.finishWeek(false)
        assertEquals(listOf(ScreenEstimate(100, false), ScreenEstimate(10, true), null), week.days)
        assertEquals(ScreenEstimate(110, true), week.total)
    }

    @Test fun averageIncludesTodayAndKnownZerosButNotFutureDays() {
        val counter = ScreenCounter(listOf(100L, 200L), 240, 0, unsecured = true)
        counter.record(80, SCREEN_NON_INTERACTIVE)
        counter.record(200, SCREEN_INTERACTIVE)
        val week = counter.finishWeek(true)
        assertEquals(ScreenEstimate(40, false), week.today)
        assertEquals(ScreenEstimate(20, false), week.average)
    }

    @Test fun countsOnlyUnlockedInteractiveTimeAndClipsToPeriod() {
        val counter = ScreenCounter(listOf(100L), 200, 0)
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
        assertEquals(ScreenEstimate(45, false), counter.finishWeek(true).today)
    }

    @Test fun absentOrIncompleteHistoryIsNotShownAsAFullPeriod() {
        assertNull(ScreenCounter(listOf(0L), 100, -1).finishWeek(true).total)
        val counter = ScreenCounter(listOf(0L), 100, -1)
        counter.record(50, SCREEN_INTERACTIVE)
        counter.record(60, KEYGUARD_HIDDEN)
        assertEquals(ScreenEstimate(40, true), counter.finishWeek(true).today)
        val noLocks = ScreenCounter(listOf(0L), 100, -1)
        noLocks.record(0, SCREEN_NON_INTERACTIVE)
        noLocks.record(10, SCREEN_INTERACTIVE)
        assertNull(noLocks.finishWeek(true).today)
    }

    @Test fun noLockConfiguredCountsWakeEvenWhenStartupIsRecordedSecond() {
        val counter = ScreenCounter(listOf(0L), 120_000, 100, unsecured = true)
        counter.record(110, SCREEN_INTERACTIVE)
        counter.record(115, DEVICE_STARTUP)
        assertEquals(ScreenEstimate(119_885, true), counter.finishWeek(true).today)
    }

    @Test fun knownLockedIntervalCanBeZero() {
        val counter = ScreenCounter(listOf(100L), 200, 0)
        counter.record(60, KEYGUARD_SHOWN)
        assertEquals(ScreenEstimate(0, false), counter.finishWeek(false).today)
    }

    @Test fun anUnconfirmedOpenSessionIsNotExtendedToNow() {
        val counter = ScreenCounter(listOf(100L), 200, 0)
        counter.record(50, SCREEN_INTERACTIVE)
        counter.record(55, KEYGUARD_HIDDEN)
        assertNull(counter.finishWeek(false).today)
    }

    @Test fun startupDropsInterruptedSessionEvenWithoutStartupEvent() {
        for (boot in listOf(160L, 0L)) {
            val counter = ScreenCounter(listOf(100L), 200, boot)
            counter.record(50, SCREEN_INTERACTIVE)
            counter.record(55, KEYGUARD_HIDDEN)
            if (boot == 0L) counter.record(160, DEVICE_STARTUP)
            counter.record(170, SCREEN_INTERACTIVE)
            counter.record(180, KEYGUARD_HIDDEN)
            assertEquals(ScreenEstimate(20, true), counter.finishWeek(true).today)
        }
    }

    @Test fun shutdownStopsCountingBeforeNextStartup() {
        val counter = ScreenCounter(listOf(100L), 200, 160)
        counter.record(50, SCREEN_INTERACTIVE)
        counter.record(55, KEYGUARD_HIDDEN)
        counter.record(110, DEVICE_SHUTDOWN)
        counter.record(160, DEVICE_STARTUP)
        counter.record(160, KEYGUARD_SHOWN)
        counter.record(170, SCREEN_INTERACTIVE)
        counter.record(180, KEYGUARD_HIDDEN)
        assertEquals(ScreenEstimate(30, false), counter.finishWeek(true).today)
    }
}
