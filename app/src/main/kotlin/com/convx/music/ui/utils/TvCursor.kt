/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.utils

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import com.convx.music.utils.TvMode

/**
 * On-screen pointer for Fire TV / Android TV remotes.
 *
 * - Arrow keys move the pointer (it speeds up while a key is held).
 * - OK acts as a finger: press = touch down, release = touch up. Holding OK keeps the
 *   "finger" down, so long-press, dragging and sliders work while moving the pointer.
 * - Pushing the pointer against the top or bottom edge scrolls the page.
 * - MENU turns the pointer on or off (off = normal focus navigation with the arrows).
 *
 * The pointer injects ordinary touch events into the activity, so every screen works without
 * needing its own remote support. Dialogs and bottom sheets live in their own window and
 * therefore only receive the normal focus navigation.
 */
object TvCursor {
    var enabled by mutableStateOf(true)
    var x by mutableFloatStateOf(-1f)
    var y by mutableFloatStateOf(-1f)
    var pressed by mutableStateOf(false)

    private var width = 0
    private var height = 0
    private var downTime = 0L

    fun onSize(w: Int, h: Int) {
        width = w
        height = h
        if (x < 0f || y < 0f) {
            x = w / 2f
            y = h / 2f
        }
        x = x.coerceIn(0f, w.toFloat())
        y = y.coerceIn(0f, h.toFloat())
    }

    /** Returns true when the key was consumed. [touch] delivers a synthetic touch event to the activity. */
    fun handleKey(activity: Activity, ev: KeyEvent, touch: (MotionEvent) -> Unit): Boolean {
        if (!TvMode.enabled) return false

        if (ev.keyCode == KeyEvent.KEYCODE_MENU) {
            if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                if (pressed) release(touch)
                enabled = !enabled
            }
            return true
        }
        if (!enabled || width == 0 || height == 0) return false

        val density = activity.resources.displayMetrics.density
        when (ev.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (ev.action != KeyEvent.ACTION_DOWN) return true
                val step = (10f + ev.repeatCount * 3f).coerceAtMost(70f) * density
                val edge = 56f * density
                var dx = 0f
                var dy = 0f
                when (ev.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> dx = -step
                    KeyEvent.KEYCODE_DPAD_RIGHT -> dx = step
                    KeyEvent.KEYCODE_DPAD_UP -> dy = -step
                    else -> dy = step
                }
                // Against the top/bottom edge the arrow scrolls the page instead of moving the pointer.
                if (!pressed && dy < 0f && y <= edge) {
                    scroll(activity, +1.5f)
                } else if (!pressed && dy > 0f && y >= height - edge) {
                    scroll(activity, -1.5f)
                } else {
                    x = (x + dx).coerceIn(0f, width.toFloat())
                    y = (y + dy).coerceIn(0f, height.toFloat())
                    if (pressed) send(MotionEvent.ACTION_MOVE, touch)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (ev.action == KeyEvent.ACTION_DOWN) {
                    if (ev.repeatCount == 0 && !pressed) {
                        downTime = SystemClock.uptimeMillis()
                        pressed = true
                        send(MotionEvent.ACTION_DOWN, touch)
                    }
                } else if (ev.action == KeyEvent.ACTION_UP) {
                    release(touch)
                }
                return true
            }
        }
        return false
    }

    private fun release(touch: (MotionEvent) -> Unit) {
        if (!pressed) return
        pressed = false
        send(MotionEvent.ACTION_UP, touch)
    }

    private fun send(action: Int, touch: (MotionEvent) -> Unit) {
        val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        ev.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            touch(ev)
        } finally {
            ev.recycle()
        }
    }

    private fun scroll(activity: Activity, amount: Float) {
        val now = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            x = this@TvCursor.x
            y = this@TvCursor.y
            setAxisValue(MotionEvent.AXIS_VSCROLL, amount)
        })
        val ev = MotionEvent.obtain(
            now, now, MotionEvent.ACTION_SCROLL, 1, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0,
        )
        try {
            activity.window.decorView.dispatchGenericMotionEvent(ev)
        } finally {
            ev.recycle()
        }
    }
}

/** Draws the pointer above the whole app. Never takes touch input itself. */
@Composable
fun TvCursorOverlay() {
    if (!TvMode.enabled) return
    Box(Modifier.fillMaxSize().onSizeChanged { TvCursor.onSize(it.width, it.height) }) {
        if (TvCursor.enabled && TvCursor.x >= 0f) {
            Canvas(Modifier.fillMaxSize()) {
                val s = size.minDimension / 38f * (if (TvCursor.pressed) 0.9f else 1f)
                val tip = Offset(TvCursor.x, TvCursor.y)
                val arrow = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(tip.x, tip.y + 20f * s)
                    lineTo(tip.x + 5f * s, tip.y + 15.5f * s)
                    lineTo(tip.x + 9f * s, tip.y + 23f * s)
                    lineTo(tip.x + 12f * s, tip.y + 21.5f * s)
                    lineTo(tip.x + 8f * s, tip.y + 14.5f * s)
                    lineTo(tip.x + 14f * s, tip.y + 14.5f * s)
                    close()
                }
                drawPath(arrow, if (TvCursor.pressed) Color(0xFFBDBDBD) else Color.White)
                drawPath(arrow, Color.Black, style = Stroke(width = 2.2f * s))
            }
        }
    }
}
