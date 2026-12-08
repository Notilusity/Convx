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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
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

        when (ev.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (ev.action != KeyEvent.ACTION_DOWN) return true
                // A single tap already moves a clear distance; holding the key speeds it up.
                val step = (width * 0.022f + ev.repeatCount * width * 0.0015f).coerceAtMost(width * 0.055f)
                // Inside this zone the page scrolls along with the pointer, which keeps moving
                // (slower) so the whole screen, including the bottom bar, stays reachable.
                val edge = height * 0.22f
                val scrollAmount = (1.2f + ev.repeatCount * 0.12f).coerceAtMost(4f)
                var dx = 0f
                var dy = 0f
                when (ev.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> dx = -step
                    KeyEvent.KEYCODE_DPAD_RIGHT -> dx = step
                    KeyEvent.KEYCODE_DPAD_UP -> dy = -step
                    else -> dy = step
                }
                if (!pressed) {
                    if (dy < 0f && y <= edge) {
                        scroll(activity, +scrollAmount)
                        dy *= 0.6f
                    } else if (dy > 0f && y >= height - edge) {
                        scroll(activity, -scrollAmount)
                        dy *= 0.6f
                    }
                }
                x = (x + dx).coerceIn(0f, width.toFloat())
                y = (y + dy).coerceIn(0f, height.toFloat())
                if (pressed) send(MotionEvent.ACTION_MOVE, touch)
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
    // Arrow outline in a 0..1 box (height 1); built once and scaled when drawn.
    val arrow = remember {
        Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, 0.86f)
            lineTo(0.22f, 0.67f)
            lineTo(0.39f, 1f)
            lineTo(0.52f, 0.93f)
            lineTo(0.36f, 0.62f)
            lineTo(0.62f, 0.62f)
            close()
        }
    }
    Box(Modifier.fillMaxSize().onSizeChanged { TvCursor.onSize(it.width, it.height) }) {
        if (TvCursor.enabled && TvCursor.x >= 0f) {
            Canvas(Modifier.fillMaxSize()) {
                // Roughly a normal mouse pointer: ~3.2% of the screen height (about 1.5 cm on a TV).
                val h = (size.height * 0.032f).coerceAtLeast(22f) * (if (TvCursor.pressed) 0.9f else 1f)
                translate(TvCursor.x, TvCursor.y) {
                    scale(h, h, pivot = Offset.Zero) {
                        drawPath(arrow, if (TvCursor.pressed) Color(0xFFBDBDBD) else Color.White)
                        drawPath(arrow, Color.Black, style = Stroke(width = 0.09f))
                    }
                }
            }
        }
    }
}
