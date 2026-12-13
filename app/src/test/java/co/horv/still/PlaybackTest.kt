package co.horv.still

import android.media.session.PlaybackState.*
import co.horv.still.Transport.*
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackTest {
    private val seek = ACTION_PLAY_PAUSE or ACTION_SEEK_TO

    @Test fun seekOnlySessionGetsTimedSkips() {
        assertEquals(listOf(Back15, Pause, Ahead30), transports(seek, playing = true, positionKnown = true))
        assertEquals(listOf(Back15, Play, Ahead30), transports(seek, playing = false, positionKnown = true))
        assertEquals(listOf(Play), transports(seek, playing = false, positionKnown = false))
        assertEquals(listOf(Pause), transports(ACTION_PAUSE, playing = true, positionKnown = true))
    }

    @Test fun nativeControlsTakePriorityInEachDirection() {
        val music = seek or ACTION_SKIP_TO_PREVIOUS or ACTION_SKIP_TO_NEXT
        assertEquals(listOf(Previous, Pause, Next), transports(music, true, true))
        assertEquals(listOf(Rewind, Pause, Forward), transports(seek or ACTION_REWIND or ACTION_FAST_FORWARD, true, true))
        assertEquals(listOf(Previous, Play, Ahead30), transports(seek or ACTION_SKIP_TO_PREVIOUS, false, true))
        assertEquals(listOf(Back15, Play, Forward), transports(seek or ACTION_FAST_FORWARD, false, true))
    }

    @Test fun timedSkipsUseCurrentPositionAtPlaybackSpeedAndStopAtBounds() {
        val current = playbackPosition(18_000, 60_000, 1.5f, updated = 1000, now = 3000, playing = true)
        assertEquals(21_000L, current)
        assertEquals(6000L, Back15.skipTarget(current, 60_000))
        assertEquals(51_000L, Ahead30.skipTarget(current, 60_000))
        assertEquals(0L, Back15.skipTarget(5000, 60_000))
        assertEquals(60_000L, Ahead30.skipTarget(50_000, 60_000))
        assertEquals(60_000L, playbackPosition(59_000, 60_000, 2f, 1000, 3000, true))
    }

    @Test fun missingDurationDoesNotResetPositionAndInvalidTimestampsDoNotAdvanceIt() {
        assertEquals(9000L, playbackPosition(9000, -1, 1f, 1000, 3000, false))
        assertEquals(9000L, playbackPosition(9000, 0, 1f, 0, 3000, true))
        assertEquals(9000L, playbackPosition(9000, 0, 1f, 4000, 3000, true))
        assertEquals(39_000L, Ahead30.skipTarget(9000, -1))
        assertEquals(Long.MAX_VALUE, Ahead30.skipTarget(Long.MAX_VALUE - 1, 0))
    }
}
