package com.wbcheckin.app.prefs

import android.content.Context
import java.util.Calendar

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

    // ---------------- 定时执行的可观测状态（界面用来证明"它真的在跑"） ----------------

    /** 最近一次自动签到跑完的时间戳（0 = 从未） */
    var lastAutoCheckinAt: Long
        get() = prefs.getLong("auto_last_at", 0L)
        set(value) = prefs.edit().putLong("auto_last_at", value).apply()

    /** 最近一次自动签到成功覆盖的日期 yyyyMMdd（用于兜底补签判断） */
    var lastAutoCheckinDate: String?
        get() = prefs.getString("auto_last_date", null)
        set(value) = prefs.edit().putString("auto_last_date", value).apply()

    /** 下一个签到闹钟的触发时刻（0 = 未设置） */
    var nextDailyWakeAt: Long
        get() = prefs.getLong("next_daily_wake", 0L)
        set(value) = prefs.edit().putLong("next_daily_wake", value).apply()

    /** 下一个旅行闹钟的触发时刻（0 = 未设置） */
    var nextTravelWakeAt: Long
        get() = prefs.getLong("next_travel_wake", 0L)
        set(value) = prefs.edit().putLong("next_travel_wake", value).apply()

    /** 最近一次旅行巡检的网络时间戳（15 分钟巡检的内部节流用） */
    var lastTravelSweepAt: Long
        get() = prefs.getLong("travel_sweep_at", 0L)
        set(value) = prefs.edit().putLong("travel_sweep_at", value).apply()

    /** 今天是否已过了设定的签到时刻 */
    fun passedToday(): Boolean {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return now.timeInMillis >= target.timeInMillis
    }
}
