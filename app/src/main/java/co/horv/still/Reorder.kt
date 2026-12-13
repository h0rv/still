package co.horv.still

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

@Composable
fun HomeRows(config: Config, apps: Map<String, String>, scroll: ScrollState, editing: String?,
             edit: (String?) -> Unit, update: (Config) -> Unit, remove: (String) -> Unit) {
    val context = LocalContext.current
    val media = mediaAllowed()
    val rows = config.order
    val height = 52.dp
    val step = with(LocalDensity.current) { height.roundToPx().toFloat() }
    val haptics = LocalHapticFeedback.current
    var top by remember { mutableFloatStateOf(0f) }
    var from by remember(rows) { mutableIntStateOf(-1) }
    var startScroll by remember { mutableIntStateOf(0) }
    var distance by remember { mutableFloatStateOf(0f) }
    val offset = if (from < 0) 0f else (distance + scroll.value - startScroll)
        .coerceIn(-from * step, (rows.lastIndex - from) * step)
    val to = from + (offset / step).roundToInt()
    val save by rememberUpdatedState(update)
    val current by rememberUpdatedState(config)

    // Move the surrounding rows while dragging. Commit the order only on drop.
    LaunchedEffect(from) {
        if (from < 0) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val y = top + (from + .5f) * step + distance - startScroll
            val speed = when {
                y < step -> y - step
                y > scroll.viewportSize - step -> y - scroll.viewportSize + step
                else -> 0f
            }
            if (speed != 0f) scroll.scrollBy(speed.coerceIn(-step, step) * .12f)
        }
    }
    Column(Modifier.onPlaced { top = it.positionInParent().y }) {
        rows.forEachIndexed { i, id -> key(id, i) {
            val label = config.label(when {
                id.isSpace() -> GAP
                id in config.sources -> config.sources.getValue(id).displayTitle()
                else -> config.names[id] ?: apps[id] ?: id.substringBefore('/')
            })
            val shift by animateFloatAsState(when {
                from < 0 -> 0f
                i > from && i <= to -> -step
                i < from && i >= to -> step
                else -> 0f
            }, animationSpec = androidx.compose.animation.core.tween(config.motion.millis), label = "Row position")
            val dragging = i == from
            val surface = MaterialTheme.colorScheme
            Row(Modifier.fillMaxWidth().height(height).zIndex(if (dragging) 1f else 0f)
                .graphicsLayer { translationY = if (dragging) offset else shift }
                .background(if (dragging) surface.surfaceContainerHigh else surface.surface, RoundedCornerShape(10.dp)),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    when {
                        id.isSpace() -> RemovableRow({ remove(id) }) {
                            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                if (id in config.hidden) {
                                    TextButton({ update(config.copy(hidden = config.hidden - id)) }, Modifier.weight(1f)) { Text("Show space") }
                                } else Text(label, Modifier.weight(1f), color = surface.onSurfaceVariant)
                                IconButton({ remove(id) }, Modifier.semantics { contentDescription = "Remove space" }) { Text("−") }
                            }
                        }
                        id == PLAYER && !media -> Row(Modifier.fillMaxSize().clickable {
                            update(config.copy(hidden = config.hidden - PLAYER))
                            context.requestMediaAccess()
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f))
                            Text("Allow access", color = surface.primary, style = MaterialTheme.typography.labelLarge)
                        }
                        else -> {
                            val toggle: @Composable () -> Unit = {
                                ToggleRow(label, id !in config.hidden, Modifier.fillMaxSize(),
                                    edit = if (id in apps) ({ edit(id) }) else null) { visible ->
                                    update(config.copy(hidden = if (visible) config.hidden - id else config.hidden + id))
                                }
                            }
                            if (id in config.sources) RemovableRow({ remove(id) }, toggle) else toggle()
                        }
                    }
                }
                val ink = surface.onSurfaceVariant
                Canvas(Modifier.size(48.dp).semantics {
                    contentDescription = "Move $label"
                    customActions = buildList {
                        if (i > 0) add(CustomAccessibilityAction("Move up") { update(config.copy(order = rows.move(i, -1))); true })
                        if (i < rows.lastIndex) add(CustomAccessibilityAction("Move down") { update(config.copy(order = rows.move(i, 1))); true })
                    }
                }.pointerInput(rows, step) {
                    detectDragGestures(
                        onDragStart = {
                            edit(null)
                            startScroll = scroll.value
                            distance = 0f
                            from = i
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragCancel = { from = -1 },
                        onDragEnd = {
                            val target = (i + ((distance + scroll.value - startScroll) / step).roundToInt()).coerceIn(rows.indices)
                            from = -1
                            if (target != i) save(current.copy(order = rows.move(i, target - i)))
                        }
                    ) { change, amount -> change.consume(); distance += amount.y }
                }) {
                    for (dy in listOf(-3.dp, 3.dp)) {
                        val y = center.y + dy.toPx()
                        drawLine(ink, Offset(center.x - 9.dp.toPx(), y), Offset(center.x + 9.dp.toPx(), y), 1.6.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
            if (editing == id) apps[id]?.let { AppOptions(id, it, config, { edit(null) }, update) }
        } }
    }
}
