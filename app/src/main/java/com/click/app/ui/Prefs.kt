package com.click.app.ui

import android.content.Context

/** Impostazioni ricordate tra un'apertura e l'altra. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("click", Context.MODE_PRIVATE)

    var autoShot: Boolean
        get() = sp.getBoolean("auto_shot", true)
        set(v) = sp.edit().putBoolean("auto_shot", v).apply()

    var grid: Boolean
        get() = sp.getBoolean("grid", true)
        set(v) = sp.edit().putBoolean("grid", v).apply()
}
