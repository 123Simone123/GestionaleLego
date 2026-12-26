package com.click.app.ui

import android.content.Context

/** Impostazioni ricordate tra un'apertura e l'altra. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("click", Context.MODE_PRIVATE)

    private fun bool(key: String, def: Boolean) = sp.getBoolean(key, def)
    private fun setBool(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()

    var autoShot: Boolean
        get() = bool("auto_shot", true)
        set(v) = setBool("auto_shot", v)

    var grid: Boolean
        get() = bool("grid", true)
        set(v) = setBool("grid", v)

    /** Guida ✦ attiva. */
    var coach: Boolean
        get() = bool("coach", true)
        set(v) = setBool("coach", v)

    var dateStamp: Boolean
        get() = bool("date_stamp", false)
        set(v) = setBool("date_stamp", v)

    var format: String
        get() = sp.getString("format", "3:4") ?: "3:4"
        set(v) = sp.edit().putString("format", v).apply()

    var preset: String
        get() = sp.getString("preset", "none") ?: "none"
        set(v) = sp.edit().putString("preset", v).apply()
}
