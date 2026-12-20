package com.wbcheckin.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 运行日志（不含 Token），最多保留 200 条。 */
class LogStore(context: Context) {

    data class Entry(val time: Long, val title: String, val detail: String)

    private val prefs = context.getSharedPreferences("wb_logs", Context.MODE_PRIVATE)

    fun append(title: String, detail: String) {
        val old = try {
            JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val fresh = JSONArray()
        fresh.put(JSONObject().apply {
            put("time", System.currentTimeMillis())
            put("title", title)
            put("detail", detail)
        })
        for (i in 0 until minOf(old.length(), MAX - 1)) {
            fresh.put(old.getJSONObject(i))
        }
        prefs.edit().putString(KEY, fresh.toString()).apply()
    }

    fun loadAll(): List<Entry> {
        val out = mutableListOf<Entry>()
        try {
            val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Entry(o.optLong("time"), o.optString("title"), o.optString("detail")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    companion object {
        private const val KEY = "logs"
        private const val MAX = 200
    }
}
