package com.example.loisirs

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.pow

// A marker still owns its clickable semantics. Only a physical tap needs to
// wait for the system's double-tap window before opening its sheet.
internal class MapTaps(private val scope: CoroutineScope) {
    private var pending: Job? = null
    var timeout = 0L

    fun cancel() {
        pending?.cancel()
        pending = null
        timeout = 0L
    }

    fun activate(action: () -> Unit) {
        val wait = timeout
        cancel()
        if (wait == 0L) action() else pending = scope.launch {
            delay(wait)
            action()
        }
    }
}

// Observe the initial pass so a second finger or a double tap on a marker
// wins over the marker's click. Distances passed to the camera are in dp.
internal fun Modifier.mapGestures(
    taps: MapTaps, tick: () -> Unit,
    onBackgroundTap: (Double, Double) -> Unit,
    transform: (Double, Double, Double, Double, Double) -> Unit,
) = pointerInput(taps) {
    val slop = viewConfiguration.touchSlop
    val timeout = viewConfiguration.doubleTapTimeoutMillis
    val maxTap = viewConfiguration.longPressTimeoutMillis
    val doubleRadius = 40.dp.toPx()
    val pixels = density.toDouble()
    var previous: Offset? = null
    var lastUp = 0L
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val doubleTap = down.uptimeMillis - lastUp in viewConfiguration.doubleTapMinTimeMillis..timeout &&
            previous?.let { (it - down.position).getDistance() <= doubleRadius } == true
        previous = null
        taps.cancel()
        if (doubleTap) down.consume()
        val starts = mutableMapOf<PointerId, Offset>(down.id to down.position)
        var moved = false
        var claimed = doubleTap
        fun update(focus: Offset, scale: Double, pan: Offset = Offset.Zero) {
            transform(pan.x / pixels, pan.y / pixels, scale,
                (focus.x - size.width / 2f) / pixels, (focus.y - size.height / 2f) / pixels)
        }
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val changes = event.changes
            for (change in changes) {
                val origin = starts.getOrPut(change.id) { change.position }
                if ((change.position - origin).getDistance() > slop) moved = true
            }
            val multiple = starts.size > 1
            if (multiple || moved) claimed = true
            if (claimed) changes.forEach { it.consume() }
            if (moved) {
                if (doubleTap && !multiple) {
                    val change = changes.first()
                    val dy = change.position.y - change.previousPosition.y
                    if (dy != 0f) update(down.position, 2.0.pow(dy / (pixels * 140.0)))
                } else {
                    val focus = event.calculateCentroid(useCurrent = false)
                    val scale = event.calculateZoom()
                    val pan = event.calculatePan()
                    if (focus != Offset.Unspecified && scale.isFinite() && scale > 0f &&
                        (scale != 1f || pan != Offset.Zero)) update(focus, scale.toDouble(), pan)
                }
            }
            if (changes.none { it.pressed }) {
                val up = changes.first()
                if (!moved && up.uptimeMillis - down.uptimeMillis < maxTap) {
                    when {
                        starts.size == 2 -> {
                            tick()
                            update((starts.values.first() + starts.values.last()) / 2f, 0.5)
                        }
                        multiple -> Unit
                        doubleTap -> {
                            tick()
                            update(down.position, 2.0)
                        }
                        else -> {
                            previous = up.position
                            lastUp = up.uptimeMillis
                            taps.timeout = timeout
                            // Let markers and controls finish their own tap first. A second
                            // recognizer on the viewport would also compete with pinch gestures.
                            val final = awaitPointerEvent(PointerEventPass.Final)
                            if (final.changes.none { it.isConsumed }) {
                                onBackgroundTap((up.position.x - size.width / 2f) / pixels,
                                    (up.position.y - size.height / 2f) / pixels)
                            }
                        }
                    }
                }
                break
            }
        } while (true)
    }
}
