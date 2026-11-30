package com.alejandro.reardoom

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla principal = mando.
 * Doom se pinta en la pantalla trasera si el sistema la expone como Display;
 * si no, se pinta aquí mismo (modo respaldo) para que al menos se pueda jugar.
 */
class MainActivity : Activity(), DisplayManager.DisplayListener {

    private enum class Mode { REAR, FRONT }

    private lateinit var displayManager: DisplayManager
    private lateinit var frontSurface: GameSurfaceView
    private lateinit var gamepad: GamepadView
    private lateinit var infoText: TextView
    private lateinit var btnScreen: Button
    private lateinit var btnStretch: Button
    private lateinit var btnRearPad: Button

    private var wantedMode = Mode.REAR
    private var activeMode = Mode.FRONT
    private var activeStrategy = "—"
    private var presentation: DoomPresentation? = null
    private var wadLabel = "…"
    private var ready = false
    private var showInfo = true
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        displayManager = getSystemService(DisplayManager::class.java)
        buildUi()
        hideSystemBars()

        infoText.text = "Preparando WAD…"
        DoomBoot.ensureStarted(this, onReady = {
            wadLabel = DoomBoot.wadLabel
            ready = true
            applyMode()
        }, onError = { t ->
            Log.e(TAG, "Error preparando WAD", t)
            infoText.text = "Error preparando el WAD: ${t.message}"
        })
    }

    // ------------------------------------------------------------------ UI

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        frontSurface = GameSurfaceView(this)
        root.addView(frontSurface, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))

        infoText = TextView(this).apply {
            setTextColor(Color.argb(220, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            setBackgroundColor(Color.argb(140, 0, 0, 0))
        }
        root.addView(infoText, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        gamepad = GamepadView(this)
        root.addView(gamepad, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun mk(onClick: () -> Unit) = Button(this).apply {
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            minHeight = 0; minimumHeight = 0
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            setOnClickListener { onClick() }
            bar.addView(this, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4f) })
        }
        btnScreen = mk {
            wantedMode = if (wantedMode == Mode.REAR) Mode.FRONT else Mode.REAR
            applyMode()
        }
        btnStretch = mk {
            RearSettings.stretch = !RearSettings.stretch
            frontSurface.stretch = RearSettings.stretch
            refreshRearSettings()
            refreshUi()
        }
        btnRearPad = mk {
            RearSettings.padOnRear = !RearSettings.padOnRear
            refreshRearSettings()
            refreshUi()
        }
        mk {
            showInfo = !showInfo
            refreshUi()
        }.text = "Info"
        root.addView(bar, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(4f) })

        setContentView(root)
    }

    private fun refreshUi() {
        btnScreen.text = if (wantedMode == Mode.REAR) "Pantalla: trasera" else "Pantalla: principal"
        btnStretch.text = if (RearSettings.stretch) "Imagen: estirada" else "Imagen: 4:3"
        btnRearPad.text = if (RearSettings.padOnRear) "Mando atrás: sí" else "Mando atrás: no"
        frontSurface.visibility = if (activeMode == Mode.FRONT) View.VISIBLE else View.GONE
        infoText.visibility = if (showInfo || activeMode == Mode.REAR) View.VISIBLE else View.GONE
        infoText.text = buildString {
            if (activeMode == Mode.REAR) append("▶ Doom está en la PANTALLA TRASERA ($activeStrategy)\n")
            else append("▶ Doom en la pantalla principal\n")
            append("WAD: $wadLabel\n")
            if (showInfo) {
                append("\nPantallas detectadas:\n")
                append(describeDisplays())
            }
        }
    }

    private fun refreshRearSettings() {
        presentation?.takeIf { it.isShowing }?.content?.applySettings()
        RearGameActivity.current?.applySettings()
    }

    private fun describeDisplays(): String = buildString {
        val presentationIds = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { it.displayId }.toSet()
        for (d in displayManager.displays) {
            val m = d.mode
            val state = when (d.state) {
                Display.STATE_ON -> "ON"; Display.STATE_OFF -> "OFF"; Display.STATE_DOZE -> "DOZE"
                Display.STATE_DOZE_SUSPEND -> "DOZE_SUSP"; else -> d.state.toString()
            }
            append("#${d.displayId} \"${d.name}\" ${m.physicalWidth}x${m.physicalHeight} ")
            append("${"%.0f".format(m.refreshRate)}Hz $state flags=0x${Integer.toHexString(d.flags)}")
            if (d.displayId in presentationIds) append(" [presentación]")
            if (d.displayId == Display.DEFAULT_DISPLAY) append(" [principal]")
            append('\n')
        }
    }

    private fun hideSystemBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // ------------------------------------------------------------- Pantallas

    /** Pantalla secundaria candidata: primero las de "presentación", luego cualquiera que no sea la principal. */
    private fun findRearDisplay(): Display? {
        val pres = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        return pres ?: displayManager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    private fun teardownRear() {
        presentation?.let {
            it.content.pad.releaseAll()
            runCatching { it.dismiss() }
        }
        presentation = null
        closeRearActivity()
    }

    private fun applyMode() {
        if (!ready) return
        gamepad.releaseAll()
        teardownRear()
        activeMode = Mode.FRONT
        activeStrategy = "—"

        if (wantedMode == Mode.REAR) {
            val d = findRearDisplay()
            if (d == null) {
                toast("No veo ninguna pantalla secundaria. Juego en la principal. Pulsa Info para ver detalles.")
            } else if (tryPresentation(d)) {
                activeMode = Mode.REAR
                activeStrategy = "Presentation en #${d.displayId}"
            } else if (tryActivityOn(d)) {
                activeMode = Mode.REAR
                activeStrategy = "Activity en #${d.displayId}"
            } else {
                toast("La pantalla #${d.displayId} no deja abrir apps. Juego en la principal.")
            }
        }
        refreshUi()
    }

    private fun tryPresentation(d: Display): Boolean = try {
        val p = DoomPresentation(this, d)
        p.setOnDismissListener {
            if (presentation === p) {
                presentation = null
                if (activeMode == Mode.REAR && activeStrategy.startsWith("Presentation")) {
                    ui.post { applyMode() }
                }
            }
        }
        p.show()
        presentation = p
        Log.i(TAG, "Presentation OK en display ${d.displayId}")
        true
    } catch (t: Throwable) {
        Log.w(TAG, "Presentation falló en display ${d.displayId}", t)
        false
    }

    private fun tryActivityOn(d: Display): Boolean = try {
        RearStatus.activityLandedOnMain = false
        val opts = ActivityOptions.makeBasic().setLaunchDisplayId(d.displayId)
        val i = Intent(this, RearGameActivity::class.java)
            .putExtra(RearGameActivity.EXTRA_FROM_MAIN, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        startActivity(i, opts.toBundle())
        Log.i(TAG, "Activity lanzada en display ${d.displayId}")
        true
    } catch (t: Throwable) {
        Log.w(TAG, "No se pudo lanzar Activity en display ${d.displayId}", t)
        false
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ----------------------------------------------------------- Ciclo de vida

    override fun onStart() {
        super.onStart()
        displayManager.registerDisplayListener(this, ui)
        if (ready) {
            DoomNative.setPaused(false)
            if (activeMode == Mode.REAR && presentation == null && RearGameActivity.current == null) applyMode()
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        if (RearStatus.activityLandedOnMain) {
            RearStatus.activityLandedOnMain = false
            activeMode = Mode.FRONT
            activeStrategy = "—"
            toast("El sistema abrió el juego en la pantalla principal: la trasera no admite apps.")
            refreshUi()
        }
    }

    override fun onStop() {
        displayManager.unregisterDisplayListener(this)
        gamepad.releaseAll()
        // Si usamos Presentation, va ligada a esta Activity: la cerramos y la reabrimos en onStart.
        presentation?.let {
            it.setOnDismissListener(null)
            runCatching { it.dismiss() }
        }
        presentation = null
        if (ready && RearGameActivity.current == null) DoomNative.setPaused(true)
        super.onStop()
    }

    override fun onDisplayAdded(displayId: Int) {
        if (wantedMode == Mode.REAR && activeMode == Mode.FRONT) applyMode() else refreshUi()
    }

    override fun onDisplayRemoved(displayId: Int) {
        if (activeMode == Mode.REAR) applyMode() else refreshUi()
    }

    override fun onDisplayChanged(displayId: Int) {
        if (showInfo) refreshUi()
    }

    // ------------------------------------------------------------- Entrada

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        InputMapper.onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean =
        InputMapper.onMotion(ev) || super.dispatchGenericMotionEvent(ev)

    companion object {
        private const val TAG = "RearDoom"
    }
}
