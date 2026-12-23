package com.jonaykb.kbteeth

import android.app.Application
import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** Guarda el contexto de la app para leer los textos traducidos desde cualquier sitio. */
class KbApp : Application() {
    override fun onCreate() {
        super.onCreate()
        app = this
    }

    companion object {
        lateinit var app: Context
            private set
    }
}

/**
 * Texto en el idioma del móvil (o el elegido para la app en los ajustes de Android).
 * Sin [args] no se formatea: un `%` suelto en el texto haría fallar a `getString`.
 */
fun str(@StringRes id: Int, vararg args: Any): String =
    if (args.isEmpty()) KbApp.app.getString(id) else KbApp.app.getString(id, *args)

/** Texto con singular y plural según [n]. */
fun plural(@PluralsRes id: Int, n: Int, vararg args: Any): String =
    KbApp.app.resources.getQuantityString(id, n, *(if (args.isEmpty()) arrayOf<Any>(n) else args))
