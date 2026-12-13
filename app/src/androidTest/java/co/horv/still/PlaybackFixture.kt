package co.horv.still

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.Closeable

/** Local session for ScreenTour. Read fixture.track inside setContent and close after capture. */
class PlaybackFixture(context: Context, private val longForm: Boolean = false) : Closeable {
    private val session = MediaSession(context, "Still playback fixture")
    private val art = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
        val canvas = Canvas(this)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(0xffe6ba85.toInt())
        paint.color = 0xffffe8ba.toInt()
        canvas.drawCircle(98f, 60f, 34f, paint)
        paint.color = 0xff446765.toInt()
        canvas.drawCircle(20f, 200f, 128f, paint)
        paint.color = 0xff1c373b.toInt()
        canvas.drawCircle(163f, 192f, 102f, paint)
    }
    private val metadata = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, if (longForm) "Low Tide" else "Afterglow")
        .putString(MediaMetadata.METADATA_KEY_ARTIST, if (longForm) "Field Notes" else "June Harbor")
        .putLong(MediaMetadata.METADATA_KEY_DURATION, if (longForm) 5_400_000 else 248_000)
        .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
        .build()

    private fun state(playing: Boolean, position: Long) = PlaybackState.Builder()
        .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
            position, if (playing) 1f else 0f)
        .setActions(PlaybackState.ACTION_PLAY_PAUSE or if (longForm) PlaybackState.ACTION_SEEK_TO
            else PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT)
        .build()

    var track by mutableStateOf(Track(session.controller, metadata, state(true, if (longForm) 1_286_000 else 86_000)))
        private set

    init {
        session.setMetadata(metadata)
        session.setPlaybackState(track.state)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = update(true, track.position())
            override fun onPause() = update(false, track.position())
            override fun onSeekTo(pos: Long) = update(track.playing, pos.coerceIn(0, track.duration))
            override fun onSkipToPrevious() = changeTitle("Afterglow")
            override fun onSkipToNext() = changeTitle("Golden Hour")
        }, Handler(Looper.getMainLooper()))
    }

    private fun changeTitle(title: String) {
        val next = MediaMetadata.Builder(metadata).putString(MediaMetadata.METADATA_KEY_TITLE, title).build()
        session.setMetadata(next)
        track = Track(session.controller, next, state(track.playing, 0))
        session.setPlaybackState(track.state)
    }

    private fun update(playing: Boolean, position: Long) {
        track = track.copy(state = state(playing, position))
        session.setPlaybackState(track.state)
    }

    override fun close() = session.release()
}
