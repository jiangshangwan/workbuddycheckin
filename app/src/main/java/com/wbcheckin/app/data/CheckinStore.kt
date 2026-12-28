package com.wbcheckin.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 签到日历（本地记账）：每次签到成功就把当天记下来，
 * 供主页日历与连续天数统计使用。最多保留 400 天。
 */
class CheckinStore(context: Context) {

    private val prefs = context.getSharedPreferences("wb_checkin_calendar", Context.MODE_PRIVATE)

    /** 记录某账号某天（yyyyMMdd）签到成功。 */
    fun markChecked(date: String, accountId: String) {
        val all = load()
        val ids = all[date]?.toMutableSet() ?: mutableSetOf()
        ids.add(accountId)
        all[date] = ids
        save(all)
    }

    /** 所有签到过的日期（yyyyMMdd）。 */
    fun checkedDates(): Set<String> = load().keys

    /** 连续签到天数：从今天（或昨天，今天还没签时）往前数。 */
    fun consecutiveDays(): Int {
        val dates = load().keys
        if (dates.isEmpty()) return 0
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        val cal = Calendar.getInstance()
        var count = 0
        // 今天没签不打断连续记录（当天还没到/正在路上）
        if (!dates.contains(fmt.format(cal.time))) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        while (dates.contains(fmt.format(cal.time))) {
            count++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return count
    }

    /** 累计签到天数。 */
    fun totalDays(): Int = load().size

    private fun load(): MutableMap<String, Set<String>> {
        val out = LinkedHashMap<String, Set<String>>()
        try {
            val raw = prefs.getString(KEY, "{}") ?: "{}"
            val obj = JSONObject(raw)
            for (k in obj.keys()) {
                val arr = obj.optJSONArray(k) ?: JSONArray()
                val ids = mutableSetOf<String>()
                for (i in 0 until arr.length()) ids.add(arr.getString(i))
                out[k] = ids
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun save(all: Map<String, Set<String>>) {
        // 只保留最近 400 天，防止无限膨胀
        val trimmed = all.toSortedMap().entries.toList().takeLast(MAX_DAYS)
        val obj = JSONObject()
        trimmed.forEach { (date, ids) ->
            val arr = JSONArray()
            ids.forEach { arr.put(it) }
            obj.put(date, arr)
        }
        prefs.edit().putString(KEY, obj.toString()).apply()
    }

    companion object {
        private const val KEY = "days"
        private const val MAX_DAYS = 400

        fun today(): String =
            SimpleDateFormat("yyyyMMdd", Locale.US).format(Calendar.getInstance().time)
    }
}
