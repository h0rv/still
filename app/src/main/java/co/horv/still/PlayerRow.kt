package co.horv.still

import android.content.Intent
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun PlayerRow(track: Track?, ink: Color, system: (Intent) -> Unit, showArt: Boolean) {
    if (track == null) return
    val pm = LocalContext.current.packageManager
    val description = track.metadata?.description
    val title = description?.title?.toString()?.takeIf { it.isNotBlank() } ?: track.controller.packageName
    val subtitle = description?.subtitle?.toString().orEmpty()
    // MediaMetadata already contains a bitmap. Never resolve iconUri or decode a file.
    val art = if (showArt) description?.iconBitmap?.takeIf {
        !it.isRecycled && it.width <= 2048 && it.height <= 2048 && it.byteCount <= 16 * 1024 * 1024
    } else null
    val positionKnown = track.state.position >= 0
    val buttons = remember(track.state.actions, track.playing, positionKnown) {
        transports(track.state.actions, track.playing, positionKnown)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, bottom = 10.dp)) {
        val artWidth = if (art != null) 66.dp else 0.dp
        val stacked = buttons.isNotEmpty() && maxWidth < artWidth + (buttons.size * 48 + 84).dp
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open media app") {
                    val controller = track.controller
                    val opened = runCatching { controller.sessionActivity?.send() != null }.getOrDefault(false)
                    if (!opened) pm.getLaunchIntentForPackage(controller.packageName)?.let(system)
                }, verticalAlignment = Alignment.CenterVertically) {
                    if (art != null) {
                        Image(remember(art) { art.asImageBitmap() }, null, Modifier.size(if (stacked) 64.dp else 56.dp).clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.padding(end = 4.dp)) {
                        Text(title, color = ink, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotBlank()) Text(subtitle, color = ink.copy(alpha = .74f), fontSize = 14.sp,
                            lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!stacked) Controls(track, buttons, ink)
            }
            if (stacked) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Controls(track, buttons, ink)
            }
            if (track.duration > 0 && positionKnown) Timeline(track, ink)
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
    Row(Modifier.fillMaxWidth().padding(top = 5.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(DateUtils.formatElapsedTime(position / 1000), color = tint, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1)
        Canvas(Modifier.weight(1f).padding(horizontal = 6.dp).height(1.dp)) {
            drawRect(ink.copy(alpha = .2f))
            drawRect(ink, size = Size(size.width * (position.toFloat() / duration), size.height))
        }
        Text(remember(duration) { DateUtils.formatElapsedTime(duration / 1000) }, color = tint,
            fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1)
    }
}

@Composable
private fun Controls(track: Track, buttons: List<Transport>, ink: Color) {
    for (button in buttons) {
        IconButton(onClick = { button.send(track) }, modifier = Modifier.size(48.dp)
            .semantics { contentDescription = button.label }) {
            val primary = button == Transport.Play || button == Transport.Pause
            val timed = button == Transport.Back15 || button == Transport.Ahead30
            val backwards = button == Transport.Previous || button == Transport.Rewind || button == Transport.Back15
            Canvas(Modifier.size(if (primary) 32.dp else if (timed) 28.dp else 24.dp).scale(if (backwards) -1f else 1f, 1f)) {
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
                        Transport.Back15, Transport.Ahead30 -> {
                            drawArc(ink, -48f, 318f, false, Offset(2.5f, 3.5f), Size(19f, 19f), style = Stroke(1.6f))
                            drawPath(Path().apply {
                                moveTo(11f, 0f); lineTo(16f, 3.5f); lineTo(11f, 7f); close()
                            }, ink)
                        }
                    }
                }
            }
            if (timed) Text(if (backwards) "15" else "30", Modifier.clearAndSetSemantics {}.padding(top = 3.dp),
                color = ink, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
