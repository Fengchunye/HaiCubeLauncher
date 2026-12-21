package top.haicube.hcl.game

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput

/** Camera-look callback shared by the gameplay HUD controls that support look-dragging. */
internal val LocalTouchLookDrag = compositionLocalOf<((Float, Float) -> Unit)?> { null }

/**
 * Cursor movement for the held left/right mouse buttons while the game shows
 * its inventory/crafting GUI. It uses the same touchpad cursor state.
 */
internal val LocalTouchCursorDrag = compositionLocalOf<((Float, Float) -> Unit)?> { null }

/**
 * Adds a non-consuming drag observer around one HUD control. While a finger is
 * down on it, movement past the touch slop is forwarded to the camera callback
 * even though the control's own gesture consumes the pointer. That keeps the
 * control's key/button action working (a held key stays held, a tap still taps
 * unless it became a drag) while the same finger can also turn the camera.
 *
 * When no camera is active (cursor/menu mode or the layout editor) the local is
 * null and no pointerInput is attached, so the controls keep their old behavior.
 */
@Composable
internal fun Modifier.lookDragObserver(): Modifier =
    hudDragObserver(LocalTouchLookDrag.current)

/**
 * The held mouse buttons must also keep dragging while the game GUI is open:
 * holding left/right and sliding the same finger moves the cursor, which is
 * how item stacks are spread across a crafting grid. [LocalTouchCursorDrag]
 * feeds the cursor that GameTouchArea already owns for the MBE touchpad.
 */
@Composable
internal fun Modifier.cursorDragObserver(): Modifier =
    hudDragObserver(LocalTouchCursorDrag.current)

@Composable
private fun Modifier.hudDragObserver(target: ((Float, Float) -> Unit)?): Modifier {
    val currentDrag by rememberUpdatedState(target)
    if (target == null) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val slop = viewConfiguration.touchSlop
            var dragging = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if (!dragging && (change.position - down.position).getDistance() > slop) {
                    dragging = true
                }
                if (dragging) {
                    val delta = change.position - change.previousPosition
                    if (delta != Offset.Zero) currentDrag?.invoke(delta.x, delta.y)
                }
            }
        }
    }
}
