package co.horv.still

import android.content.Intent
import android.media.session.MediaController
import android.media.session.PlaybackState.*
import android.text.format.DateUtils
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun PlayerRow(track: Track?, ink: Color, system: (Intent) -> Unit, showArt: Boolean) {
    val space = Modifier.fillMaxWidth().heightIn(min = if (showArt) 160.dp else 88.dp)
    if (track == null) {
        Spacer(space)
        return
    }
    val pm = LocalContext.current.packageManager
    val description = track.metadata?.description
    val title = description?.title?.toString()?.takeIf { it.isNotBlank() } ?: track.controller.packageName
    val subtitle = description?.subtitle?.toString().orEmpty()
    // MediaMetadata already contains a bitmap. Never resolve iconUri or decode a file.
    val art = if (showArt) description?.iconBitmap?.takeIf {
        !it.isRecycled && it.width <= 2048 && it.height <= 2048 && it.byteCount <= 16 * 1024 * 1024
    } else null
    val buttons = remember(track.state.actions, track.playing) {
        Transport.entries.filter { it.supported(track) }
    }
    BoxWithConstraints(space.padding(vertical = 6.dp).background(ink.copy(alpha = .075f), RoundedCornerShape(14.dp))
        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        val stacked = showArt || maxWidth < (buttons.size * 48 + 94).dp
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open media app") {
                    val controller = track.controller
                    val opened = runCatching { controller.sessionActivity?.send() != null }.getOrDefault(false)
                    if (!opened) pm.getLaunchIntentForPackage(controller.packageName)?.let(system)
                }, verticalAlignment = Alignment.CenterVertically) {
                    if (art != null) {
                        Image(remember(art) { art.asImageBitmap() }, null, Modifier.size(68.dp).clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column {
                        Text(title, color = ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotBlank()) Text(subtitle, color = ink.copy(alpha = .74f), fontSize = 13.sp,
                            lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!stacked) Controls(track.controller, buttons, ink)
            }
            if (stacked) Row(Modifier.align(Alignment.CenterHorizontally)) { Controls(track.controller, buttons, ink) }
            if (track.duration > 0 && track.state.position >= 0) Timeline(track, ink)
        }
    }
}

@Composable
private fun Timeline(track: Track, ink: Color) {
    val duration = track.duration
    var position by remember(track.state, duration) { mutableLongStateOf(track.position()) }
    LaunchedEffect(track.state, duration) {
        while (track.playing && track.state.playbackSpeed > 0 && track.state.lastPositionUpdateTime > 0 && position < duration) {
            delay(1000)
            position = track.position()
        }
    }
    val tint = ink.copy(alpha = .72f)
    Row(Modifier.fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(DateUtils.formatElapsedTime(position / 1000), color = tint, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1)
        Canvas(Modifier.weight(1f).padding(horizontal = 6.dp).height(1.dp)) {
            drawRect(ink.copy(alpha = .2f))
            drawRect(ink, size = Size(size.width * (position.toFloat() / duration), size.height))
        }
        Text(remember(duration) { DateUtils.formatElapsedTime(duration / 1000) }, color = tint,
            fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1)
    }
}

private enum class Transport(val label: String, val action: Long, val send: MediaController.TransportControls.() -> Unit) {
    Previous("Previous", ACTION_SKIP_TO_PREVIOUS, { skipToPrevious() }),
    Rewind("Rewind", ACTION_REWIND, { rewind() }),
    Play("Play", ACTION_PLAY or ACTION_PLAY_PAUSE, { play() }),
    Pause("Pause", ACTION_PAUSE or ACTION_PLAY_PAUSE, { pause() }),
    Forward("Fast forward", ACTION_FAST_FORWARD, { fastForward() }),
    Next("Next", ACTION_SKIP_TO_NEXT, { skipToNext() });

    fun supported(track: Track) = track.state.actions and action != 0L && when (this) {
        Play -> !track.playing
        Pause -> track.playing
        else -> true
    }
}

@Composable
private fun Controls(controller: MediaController, buttons: List<Transport>, ink: Color) {
    for (button in buttons) {
        IconButton(onClick = { button.send(controller.transportControls) }, modifier = Modifier.size(48.dp)
            .semantics { contentDescription = button.label }) {
            val primary = button == Transport.Play || button == Transport.Pause
            val backwards = button == Transport.Previous || button == Transport.Rewind
            Canvas(Modifier.size(if (primary) 32.dp else 24.dp).scale(if (backwards) -1f else 1f, 1f)) {
                scale(size.width / 24, pivot = Offset.Zero) {
                    fun bar(x: Float) = drawRect(ink, Offset(x, 4f), Size(4f, 16f))
                    fun triangle(x: Float, width: Float) = drawPath(Path().apply {
                        moveTo(x, 4f)
                        lineTo(x + width, 12f)
                        lineTo(x, 20f)
                        close()
                    }, ink)
                    when (button) {
                        Transport.Play -> triangle(6f, 14f)
                        Transport.Pause -> { bar(6f); bar(14f) }
                        Transport.Previous, Transport.Next -> { triangle(4f, 11f); bar(16f) }
                        Transport.Rewind, Transport.Forward -> { triangle(1f, 11f); triangle(12f, 11f) }
                    }
                }
            }
        }
    }
}
