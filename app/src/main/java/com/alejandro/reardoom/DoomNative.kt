package com.alejandro.reardoom

import android.util.Log
import android.view.Surface

/** Puente con el motor nativo (doomgeneric). El motor solo puede arrancar una vez por proceso. */
object DoomNative {
    private const val TAG = "RearDoom"

    init {
        System.loadLibrary("reardoom")
    }

    @Volatile
    var started = false
        private set

    @JvmStatic private external fun nativeRun(wadPath: String, homeDir: String)
    @JvmStatic private external fun nativeSetSurface(surface: Surface?)
    @JvmStatic private external fun nativeKey(key: Int, pressed: Boolean)
    @JvmStatic private external fun nativeSetPaused(paused: Boolean)

    /** Quién es el dueño actual de la superficie (para no soltar la de otro al cambiar de pantalla). */
    private var surfaceOwner: Any? = null

    @Synchronized
    fun start(wadPath: String, homeDir: String) {
        if (started) return
        started = true
        // Doom usa bastante pila en el render: le damos 16 MB a su hilo.
        val t = Thread(null, {
            Log.i(TAG, "Hilo de Doom arrancado")
            nativeRun(wadPath, homeDir)
        }, "doom-main", 16L * 1024 * 1024)
        t.isDaemon = true
        t.start()
    }

    @Synchronized
    fun attachSurface(owner: Any, surface: Surface) {
        surfaceOwner = owner
        nativeSetSurface(surface)
    }

    @Synchronized
    fun detachSurface(owner: Any) {
        if (surfaceOwner === owner) {
            surfaceOwner = null
            nativeSetSurface(null)
        }
    }

    fun key(doomKey: Int, pressed: Boolean) = nativeKey(doomKey, pressed)

    fun tap(doomKey: Int) {
        nativeKey(doomKey, true)
        nativeKey(doomKey, false)
    }

    fun setPaused(paused: Boolean) = nativeSetPaused(paused)
}

/** Códigos de tecla de doomgeneric (doomkeys.h). */
object DoomKeys {
    const val RIGHT = 0xae
    const val LEFT = 0xac
    const val UP = 0xad
    const val DOWN = 0xaf
    const val STRAFE_L = 0xa0
    const val STRAFE_R = 0xa1
    const val USE = 0xa2
    const val FIRE = 0xa3
    const val ESCAPE = 27
    const val ENTER = 13
    const val TAB = 9
    const val RSHIFT = 0x80 + 0x36   // correr
    const val RALT = 0x80 + 0x38     // strafe (mantener)
    const val YES = 'y'.code
    const val NO = 'n'.code
}
