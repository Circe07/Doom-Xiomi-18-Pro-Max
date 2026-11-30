package com.alejandro.reardoom

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Mandos físicos / Bluetooth (incluida la funda-mando de Xiaomi si se presenta como gamepad)
 * y teclados. Devuelve true si el evento se ha consumido.
 */
object InputMapper {
    private var weapon = 1
    private val axisState = BooleanArray(4) // up, down, left, right
    private val axisKeys = intArrayOf(DoomKeys.UP, DoomKeys.DOWN, DoomKeys.LEFT, DoomKeys.RIGHT)

    fun onKey(e: KeyEvent): Boolean {
        val pressed = when (e.action) {
            KeyEvent.ACTION_DOWN -> true
            KeyEvent.ACTION_UP -> false
            else -> return false
        }
        if (pressed && e.repeatCount > 0) return true

        val doomKey = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> DoomKeys.UP
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> DoomKeys.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> DoomKeys.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> DoomKeys.RIGHT
            KeyEvent.KEYCODE_A -> DoomKeys.STRAFE_L
            KeyEvent.KEYCODE_D -> DoomKeys.STRAFE_R
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_R2,
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> DoomKeys.FIRE
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_E -> DoomKeys.USE
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> DoomKeys.RSHIFT
            KeyEvent.KEYCODE_BUTTON_L1 -> DoomKeys.STRAFE_L
            KeyEvent.KEYCODE_BUTTON_R1 -> DoomKeys.STRAFE_R
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> DoomKeys.ESCAPE
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_TAB -> DoomKeys.TAB
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> DoomKeys.ENTER
            KeyEvent.KEYCODE_BUTTON_Y -> {
                if (pressed) {
                    weapon = if (weapon >= 7) 1 else weapon + 1
                    DoomNative.tap('0'.code + weapon)
                }
                return true
            }
            else -> {
                // Letras y números de teclado tal cual (y/n en menús, 1-7 armas, trucos...)
                val c = e.getUnicodeChar(0)
                if (c in 'a'.code..'z'.code || c in '0'.code..'9'.code) c else return false
            }
        }
        DoomNative.key(doomKey, pressed)
        return true
    }

    fun onMotion(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK ||
            e.action != MotionEvent.ACTION_MOVE
        ) return false
        val x = e.getAxisValue(MotionEvent.AXIS_X) + e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val y = e.getAxisValue(MotionEvent.AXIS_Y) + e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val dz = 0.4f
        val next = booleanArrayOf(y < -dz, y > dz, x < -dz, x > dz)
        for (i in 0..3) {
            if (next[i] != axisState[i]) {
                axisState[i] = next[i]
                DoomNative.key(axisKeys[i], next[i])
            }
        }
        return true
    }
}
