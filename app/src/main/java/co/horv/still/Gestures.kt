package co.horv.still

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// Android only exposes the global notification action to an enabled accessibility service.
class ShadeService : AccessibilityService() {
    companion object {
        private var service: ShadeService? = null
        fun expand() = service?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) == true
    }
    override fun onServiceConnected() { service = this }
    override fun onDestroy() { if (service === this) service = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}

enum class Swipe { Up, Down, Left, Right }

fun Modifier.pullToClose(list: LazyListState, close: () -> Unit) = pointerInput(list) {
    val threshold = 72.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (list.canScrollBackward) return@awaitEachGesture
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
            val delta = change.position - down.position
            if (delta.y < -viewConfiguration.touchSlop || abs(delta.x) > threshold) break
            if (delta.y > threshold) {
                change.consume()
                close()
                break
            }
            if (!change.pressed) break
        }
    }
}

fun Modifier.homeSwipes(scroll: ScrollState, onSwipe: (Swipe) -> Unit) = pointerInput(scroll) {
    val threshold = 56.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val upAllowed = !scroll.canScrollForward
        val downAllowed = !scroll.canScrollBackward
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.singleOrNull() ?: break
            val delta = change.position - down.position
            if (change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) break
            val swipe = when {
                abs(delta.x) > threshold && abs(delta.x) > abs(delta.y) -> if (delta.x > 0) Swipe.Right else Swipe.Left
                upAllowed && delta.y < -threshold -> Swipe.Up
                downAllowed && delta.y > threshold -> Swipe.Down
                else -> null
            }
            if (swipe != null) {
                change.consume()
                onSwipe(swipe)
                break
            }
            if (!change.pressed) break
        }
    }
}
