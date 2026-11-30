package com.alejandro.reardoom

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

/**
 * Mando táctil multitáctil.
 * - Cruceta circular a la izquierda (admite diagonales: andar + girar a la vez).
 * - Botones a la derecha: DISPARAR, ABRIR, CORRER (interruptor), STRAFE (mantener), ARMA (cicla 1-7).
 * - Fila superior: MENÚ, OK, MAPA, SÍ.
 * Las posiciones van en fracciones del tamaño de la vista, así sirve en cualquier pantalla.
 * [compact] = versión reducida para superponer en la pantallita trasera.
 */
class GamepadView(context: Context, private val compact: Boolean = false) : View(context) {

    private enum class Kind { HOLD, TAP, TOGGLE, WEAPON }

    private data class Btn(
        val label: String,
        val key: Int,
        val kind: Kind,
        val fx: Float, val fy: Float, val fr: Float, // centro y radio en fracciones (radio sobre el lado corto)
        var down: Boolean = false,
        var latched: Boolean = false,
    ) {
        val rect = RectF()
    }

    private val buttons: List<Btn> = if (!compact) listOf(
        Btn("DISPARAR", DoomKeys.FIRE, Kind.HOLD, 0.86f, 0.70f, 0.16f),
        Btn("ABRIR", DoomKeys.USE, Kind.HOLD, 0.70f, 0.82f, 0.10f),
        Btn("CORRER", DoomKeys.RSHIFT, Kind.TOGGLE, 0.70f, 0.55f, 0.09f),
        Btn("STRAFE", DoomKeys.RALT, Kind.HOLD, 0.86f, 0.38f, 0.09f),
        Btn("ARMA", 0, Kind.WEAPON, 0.58f, 0.70f, 0.08f),
        Btn("MENÚ", DoomKeys.ESCAPE, Kind.TAP, 0.36f, 0.10f, 0.065f),
        Btn("OK", DoomKeys.ENTER, Kind.TAP, 0.46f, 0.10f, 0.065f),
        Btn("MAPA", DoomKeys.TAB, Kind.TAP, 0.56f, 0.10f, 0.065f),
        Btn("SÍ", DoomKeys.YES, Kind.TAP, 0.66f, 0.10f, 0.065f),
    ) else listOf(
        Btn("FUEGO", DoomKeys.FIRE, Kind.HOLD, 0.88f, 0.72f, 0.20f),
        Btn("ABRIR", DoomKeys.USE, Kind.HOLD, 0.68f, 0.82f, 0.13f),
        Btn("ARMA", 0, Kind.WEAPON, 0.88f, 0.30f, 0.12f),
        Btn("MENÚ", DoomKeys.ESCAPE, Kind.TAP, 0.42f, 0.12f, 0.10f),
        Btn("OK", DoomKeys.ENTER, Kind.TAP, 0.58f, 0.12f, 0.10f),
    )

    // Cruceta
    private val padFx = if (compact) 0.15f else 0.17f
    private val padFy = if (compact) 0.65f else 0.62f
    private val padFr = if (compact) 0.30f else 0.30f
    private var padCx = 0f
    private var padCy = 0f
    private var padR = 0f
    private var padPointer = -1
    private var padKnobX = 0f
    private var padKnobY = 0f
    private val padState = BooleanArray(4) // up, down, left, right
    private val padKeys = intArrayOf(DoomKeys.UP, DoomKeys.DOWN, DoomKeys.LEFT, DoomKeys.RIGHT)

    private val pointerToBtn = HashMap<Int, Btn>()
    private var weapon = 1

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.argb(200, 255, 255, 255)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val s = min(w, h).toFloat()
        for (b in buttons) {
            val cx = b.fx * w
            val cy = b.fy * h
            val r = b.fr * s
            b.rect.set(cx - r, cy - r, cx + r, cy + r)
        }
        padCx = padFx * w
        padCy = padFy * h
        padR = padFr * s
        padKnobX = padCx
        padKnobY = padCy
        text.textSize = s * (if (compact) 0.065f else 0.045f)
    }

    override fun onDraw(canvas: Canvas) {
        // Cruceta
        fill.color = Color.argb(70, 255, 255, 255)
        canvas.drawCircle(padCx, padCy, padR, fill)
        canvas.drawCircle(padCx, padCy, padR, stroke)
        fill.color = Color.argb(150, 255, 255, 255)
        canvas.drawCircle(padKnobX, padKnobY, padR * 0.35f, fill)

        for (b in buttons) {
            val active = b.down || b.latched
            fill.color = when {
                active -> Color.argb(200, 220, 40, 30)
                b.key == DoomKeys.FIRE -> Color.argb(110, 200, 30, 20)
                else -> Color.argb(80, 255, 255, 255)
            }
            canvas.drawOval(b.rect, fill)
            canvas.drawOval(b.rect, stroke)
            val label = if (b.kind == Kind.WEAPON) "${b.label} $weapon" else b.label
            canvas.drawText(label, b.rect.centerX(), b.rect.centerY() + text.textSize / 3, text)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                pointerDown(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    if (e.getPointerId(i) == padPointer) updatePad(e.getX(i), e.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                pointerUp(e.getPointerId(e.actionIndex))
            }
            MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until e.pointerCount) pointerUp(e.getPointerId(i))
            }
        }
        invalidate()
        return true
    }

    private fun pointerDown(id: Int, x: Float, y: Float) {
        if (padPointer == -1 && hypot(x - padCx, y - padCy) <= padR * 1.4f) {
            padPointer = id
            updatePad(x, y)
            return
        }
        val b = buttons.firstOrNull { hypot(x - it.rect.centerX(), y - it.rect.centerY()) <= it.rect.width() * 0.6f }
            ?: return
        pointerToBtn[id] = b
        b.down = true
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        when (b.kind) {
            Kind.HOLD -> DoomNative.key(b.key, true)
            Kind.TAP -> DoomNative.tap(b.key)
            Kind.TOGGLE -> {
                b.latched = !b.latched
                DoomNative.key(b.key, b.latched)
            }
            Kind.WEAPON -> {
                weapon = if (weapon >= 7) 1 else weapon + 1
                DoomNative.tap('0'.code + weapon)
            }
        }
    }

    private fun pointerUp(id: Int) {
        if (id == padPointer) {
            padPointer = -1
            padKnobX = padCx
            padKnobY = padCy
            setPad(false, false, false, false)
            return
        }
        val b = pointerToBtn.remove(id) ?: return
        b.down = false
        if (b.kind == Kind.HOLD) DoomNative.key(b.key, false)
    }

    private fun updatePad(x: Float, y: Float) {
        var dx = (x - padCx) / padR
        var dy = (y - padCy) / padR
        val len = hypot(dx, dy)
        if (len > 1f) { dx /= len; dy /= len }
        padKnobX = padCx + dx * padR
        padKnobY = padCy + dy * padR
        val dz = 0.35f
        setPad(dy < -dz, dy > dz, dx < -dz, dx > dz)
    }

    private fun setPad(up: Boolean, down: Boolean, left: Boolean, right: Boolean) {
        val next = booleanArrayOf(up, down, left, right)
        for (i in 0..3) {
            if (next[i] != padState[i]) {
                padState[i] = next[i]
                DoomNative.key(padKeys[i], next[i])
            }
        }
    }

    /** Suelta todo (al cambiar de pantalla o perder el foco), para que no se quede andando solo. */
    fun releaseAll() {
        for (b in buttons) {
            if (b.down && b.kind == Kind.HOLD) DoomNative.key(b.key, false)
            b.down = false
        }
        pointerToBtn.clear()
        padPointer = -1
        padKnobX = padCx
        padKnobY = padCy
        setPad(false, false, false, false)
        invalidate()
    }
}
