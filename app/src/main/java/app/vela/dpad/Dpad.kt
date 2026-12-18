/*
 * Shomer D-pad layer: a few shared key rules so the flip phone's keys behave the same on every
 * Vela screen: one OK key, a held OK for the second action, Left/Right as tab keys, and reading
 * blocks that step by a fixed distance. The upstream helpers in app.vela.ui.DpadFocus (focus
 * rings, auto-focus, field escapes) stay as they are; this sits beside them.
 */
package app.vela.dpad

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Centre, Enter and keypad Enter are all the OK key. */
fun isOk(key: Key): Boolean = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/**
 * Follows one OK press from down to up. A press only counts if its down arrived here, so the
 * release of a key that opened this screen (or this dialog) never clicks it. The first key repeat
 * marks the press as held.
 */
class OkPress {
    private var armed = false
    private var held = false

    /** OK went down. True exactly once per press, on its first repeat, when [canHold]. */
    fun down(repeatCount: Int, canHold: Boolean): Boolean {
        if (repeatCount == 0) {
            armed = true
            held = false
            return false
        }
        if (!armed || held || !canHold) return false
        held = true
        return true
    }

    /** OK came up. True when the release is a click: pressed here, not held, not cancelled. */
    fun up(canceled: Boolean): Boolean {
        val click = armed && !held && !canceled
        armed = false
        held = false
        return click
    }
}

/** The physical key event stream, not just one of the three aliases of OK. */
private data class OkKeyId(val keyCode: Int, val deviceId: Int, val downTime: Long)

private class OwnedOkPress {
    var id: OkKeyId? = null
    val press = OkPress()

    fun clear() {
        id = null
        press.up(canceled = true)
    }
}

/**
 * OK on the focused element: [onClick] on release, or [onHold] once when OK is held (the
 * release after a hold does nothing). Every OK event is consumed, so a parent or the platform
 * never acts on the same press a second time.
 */
fun Modifier.okKeys(onClick: () -> Unit, onHold: (() -> Unit)? = null): Modifier = composed {
    val click = rememberUpdatedState(onClick)
    val hold = rememberUpdatedState(onHold)
    val owned = remember { OwnedOkPress() }
    this
        .onFocusChanged { if (!it.hasFocus) owned.clear() }
        .onPreviewKeyEvent { ev ->
            if (!isOk(ev.key)) return@onPreviewKeyEvent false
            val native = ev.nativeKeyEvent
            val id = OkKeyId(native.keyCode, native.deviceId, native.downTime)
            when (ev.type) {
                KeyEventType.KeyDown -> {
                    if (native.isCanceled) {
                        if (owned.id == id) owned.clear()
                        return@onPreviewKeyEvent true
                    }
                    if (native.repeatCount == 0) owned.id = id
                    if (owned.id == id && owned.press.down(native.repeatCount, hold.value != null)) {
                        hold.value?.invoke()
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    if (owned.id == id) {
                        owned.id = null
                        if (owned.press.up(native.isCanceled)) click.value()
                    }
                    true
                }
                else -> false
            }
        }
}

/** Left/Right as a tab step: -1, +1, or 0. Only the first down of a press counts, so a held key never races through tabs. */
fun tabStep(ev: KeyEvent): Int {
    if (ev.type != KeyEventType.KeyDown || ev.nativeKeyEvent.repeatCount != 0) return 0
    return when (ev.key) {
        Key.DirectionLeft -> -1
        Key.DirectionRight -> 1
        else -> 0
    }
}

/** True for Left and Right, any action: the keys a tab row takes over. */
fun isSideKey(ev: KeyEvent): Boolean = ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight

/** The index one [step] from [current], wrapping round both ends. */
fun wrapTab(current: Int, step: Int, count: Int): Int =
    if (count <= 0) 0 else ((current + step) % count + count) % count

/** How far one Up/Down press moves a reading block. */
val PAGE_STEP: Dp = 60.dp

/**
 * A scrolling block of plain text that keys can read. While it has more than fits it is a focus
 * stop of its own; Up/Down then move it by [PAGE_STEP] and, once it is at that end, let focus go
 * on to the next control. Focus stays on the block itself, so it is always on screen, and the
 * block has no OK action. Replaces `verticalScroll(state)` on blocks with nothing focusable inside.
 */
fun Modifier.readingScroll(state: ScrollState): Modifier = composed {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { PAGE_STEP.toPx() }
    this
        .focusProperties { canFocus = state.maxValue > 0 }
        .onKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
            val dir = when (ev.key) {
                Key.DirectionUp -> -1
                Key.DirectionDown -> 1
                else -> return@onKeyEvent false
            }
            val room = if (dir < 0) state.value > 0 else state.value < state.maxValue
            if (!room) return@onKeyEvent false
            scope.launch { state.scrollBy(dir * step) }
            true
        }
        .focusable()
        .verticalScroll(state)
}
