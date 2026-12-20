package com.wbcheckin.app.prefs

import android.content.Context

/** 普通设置项（不含凭据），用明文 SharedPreferences。 */
class Settings(context: Context) {

    private val prefs = context.getSharedPreferences("wb_settings", Context.MODE_PRIVATE)

    var autoEnabled: Boolean
        get() = prefs.getBoolean("auto", true)
        set(value) = prefs.edit().putBoolean("auto", value).apply()

    var hour: Int
        get() = prefs.getInt("hour", 9)
        set(value) = prefs.edit().putInt("hour", value).apply()

    var minute: Int
        get() = prefs.getInt("minute", 0)
        set(value) = prefs.edit().putInt("minute", value).apply()

    var travelEnabled: Boolean
        get() = prefs.getBoolean("travel", true)
        set(value) = prefs.edit().putBoolean("travel", value).apply()

    var notifyEnabled: Boolean
        get() = prefs.getBoolean("notify", true)
        set(value) = prefs.edit().putBoolean("notify", value).apply()
}
