package com.alejandro.reardoom

import android.content.Context
import java.io.File

/**
 * Elige el IWAD a usar.
 * 1) Si el usuario ha copiado un WAD original en
 *    Android/data/com.alejandro.reardoom/files/ (doom.wad, doom1.wad, doom2.wad...), se usa ese.
 * 2) Si no, se usa Freedoom Phase 1 (libre, viene dentro del APK).
 */
object WadInstaller {
    private const val BUNDLED = "freedoom1.wad"

    private val PREFERRED = listOf(
        "doom2.wad", "plutonia.wad", "tnt.wad", "doom.wad", "doom1.wad",
        "freedoom2.wad", "freedoom1.wad"
    )

    data class Result(val path: String, val label: String)

    /** Puede tardar (copia ~28 MB la primera vez): llamar fuera del hilo principal. */
    fun resolve(context: Context): Result {
        context.getExternalFilesDir(null)?.let { dir ->
            val files = dir.listFiles().orEmpty()
            for (name in PREFERRED) {
                val f = files.firstOrNull { it.isFile && it.name.equals(name, ignoreCase = true) }
                if (f != null && f.length() > 0) return Result(f.absolutePath, "${f.name} (tuyo)")
            }
        }
        val out = File(context.filesDir, BUNDLED)
        val expected = context.assets.openFd(BUNDLED).use { it.length }
        if (!out.exists() || out.length() != expected) {
            val tmp = File(context.filesDir, "$BUNDLED.tmp")
            context.assets.open(BUNDLED).use { input ->
                tmp.outputStream().use { input.copyTo(it, 1 shl 16) }
            }
            tmp.renameTo(out)
        }
        return Result(out.absolutePath, "Freedoom Phase 1")
    }
}

/** Arranca el motor una sola vez, venga de la Activity que venga. */
object DoomBoot {
    @Volatile var wadLabel: String = "…"
        private set

    /** [onReady] se llama en el hilo principal; [onError] también. */
    fun ensureStarted(context: Context, onReady: () -> Unit, onError: (Throwable) -> Unit) {
        val app = context.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        if (DoomNative.started) {
            main.post(onReady)
            return
        }
        Thread {
            try {
                val wad = WadInstaller.resolve(app)
                main.post {
                    wadLabel = wad.label
                    DoomNative.start(wad.path, app.filesDir.absolutePath)
                    onReady()
                }
            } catch (t: Throwable) {
                main.post { onError(t) }
            }
        }.start()
    }
}
