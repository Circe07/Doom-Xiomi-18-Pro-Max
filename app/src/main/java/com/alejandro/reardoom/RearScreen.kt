package com.alejandro.reardoom

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

/** Ajustes compartidos entre la pantalla principal y la trasera. */
object RearSettings {
    @Volatile var stretch = false
    @Volatile var padOnRear = false
}

/** Contenido de la pantalla trasera: el juego + (opcional) mando compacto encima. */
class RearContent(context: Context) : FrameLayout(context) {
    val surface = GameSurfaceView(context)
    val pad = GamepadView(context, compact = true)

    init {
        setBackgroundColor(Color.BLACK)
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
        addView(pad, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        applySettings()
    }

    fun applySettings() {
        surface.stretch = RearSettings.stretch
        if (!RearSettings.padOnRear) pad.releaseAll()
        pad.visibility = if (RearSettings.padOnRear) View.VISIBLE else View.GONE
    }
}

/**
 * Estrategia A: Presentation de Android. Es la forma oficial de pintar en una pantalla
 * secundaria mientras la app sigue en la principal (que hace de mando).
 */
class DoomPresentation(outer: Context, display: Display) : Presentation(outer, display) {
    lateinit var content: RearContent
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        content = RearContent(context)
        setContentView(content)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        InputMapper.onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean =
        InputMapper.onMotion(ev) || super.dispatchGenericMotionEvent(ev)
}

/**
 * Estrategia B: lanzar una Activity directamente en la pantalla trasera
 * (ActivityOptions.setLaunchDisplayId). Si el sistema la abre en la principal,
 * se cierra sola y avisa para pasar al modo "pantalla principal".
 */
class RearGameActivity : Activity() {
    private var content: RearContent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val displayId = display?.displayId ?: Display.DEFAULT_DISPLAY
        if (displayId == Display.DEFAULT_DISPLAY) {
            RearStatus.activityLandedOnMain = true
            finish()
            return
        }
        RearStatus.activityRunningOn = displayId
        // Lanzada a mano (adb am start --display N): no hay mando en la principal, así que lo ponemos aquí.
        if (!intent.getBooleanExtra(EXTRA_FROM_MAIN, false)) RearSettings.padOnRear = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        content = RearContent(this).also { setContentView(it) }
        current = this
        DoomBoot.ensureStarted(this, onReady = { DoomNative.setPaused(false) }, onError = { finish() })
    }

    fun applySettings() = content?.applySettings()

    override fun onDestroy() {
        if (current === this) current = null
        RearStatus.activityRunningOn = -1
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        InputMapper.onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean =
        InputMapper.onMotion(ev) || super.dispatchGenericMotionEvent(ev)

    companion object {
        const val EXTRA_FROM_MAIN = "from_main"
        @Volatile var current: RearGameActivity? = null
    }
}

object RearStatus {
    @Volatile var activityLandedOnMain = false
    @Volatile var activityRunningOn = -1
}

/** Utilidad para cerrar la Activity trasera desde la principal. */
fun Activity.closeRearActivity() {
    RearGameActivity.current?.finish()
}
