package com.alejandro.reardoom

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View

/**
 * Superficie donde el motor pinta. Mantiene la proporción 4:3 original de Doom
 * (320x200 con píxeles no cuadrados) o, si [stretch] es true, ocupa todo el hueco.
 */
class GameSurfaceView(context: Context) : SurfaceView(context), SurfaceHolder.Callback {

    var stretch = false
        set(value) {
            field = value
            requestLayout()
        }

    init {
        holder.addCallback(this)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        val h = View.MeasureSpec.getSize(heightMeasureSpec)
        if (stretch || w == 0 || h == 0) {
            setMeasuredDimension(w, h)
            return
        }
        val target = 4f / 3f
        if (w.toFloat() / h > target) {
            setMeasuredDimension((h * target).toInt(), h)
        } else {
            setMeasuredDimension(w, (w / target).toInt())
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        DoomNative.attachSurface(this, holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        DoomNative.attachSurface(this, holder.surface)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        DoomNative.detachSurface(this)
    }
}
