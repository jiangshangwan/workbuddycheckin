package com.wbcheckin.app.data

import org.json.JSONObject
import java.util.UUID

/**
 * 一个 WorkBuddy 账号。token 为 JWT（Access Token），只存本机加密存储。
 */
data class Account(
    val id: String = UUID.randomUUID().toString(),
    var label: String = "",
    var token: String = "",
    var domain: String = "www.workbuddy.cn",
    var enabled: Boolean = true,
    /** 派小猫旅行固定地点 ID（1-4），null = 随机 */
    var locationId: Int? = null,
    /** 网页登录抓到的会话 Cookie（token 为空时作为鉴权） */
    var sessionCookie: String? = null,
    /** 探测成功的签到 API base，避免每次重试 */
    var apiBase: String? = null,
    var updatedAt: Long = System.currentTimeMillis(),
    var lastResult: String = "",
    var lastRunAt: Long = 0L,
    /** 剩余可用积分（所有未过期积分之和，与官网「套餐与积分」页一致；随签到/刷新回写，取不到为 null） */
    var balance: String? = null,
    /** 连续签到天数（streak_days） */
    var streakDays: String? = null,
    /** 最近一次确认已签到的日期 yyyyMMdd */
    var lastCheckinDate: String? = null,
    /** 派小猫最近一次状态：idle / traveling / arrived */
    var travelState: String? = null,
    /** 派小猫当前所在地点名称 */
    var travelLocation: String? = null,
    /** 预计到达时间（本地毫秒时间戳，traveling 时有效） */
    var travelEtaAt: Long? = null,
    /** 派小猫状态更新时间 */
    var travelUpdatedAt: Long = 0L,
    /** 当日派遣次数是否已用完 */
    var travelDailyLimited: Boolean = false
) {

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("token", token)
        put("domain", domain)
        put("enabled", enabled)
        put("locationId", locationId ?: JSONObject.NULL)
        put("sessionCookie", sessionCookie ?: JSONObject.NULL)
        put("apiBase", apiBase ?: JSONObject.NULL)
        put("updatedAt", updatedAt)
        put("lastResult", lastResult)
        put("lastRunAt", lastRunAt)
        put("balance", balance ?: JSONObject.NULL)
        put("streakDays", streakDays ?: JSONObject.NULL)
        put("lastCheckinDate", lastCheckinDate ?: JSONObject.NULL)
        put("travelState", travelState ?: JSONObject.NULL)
        put("travelLocation", travelLocation ?: JSONObject.NULL)
        put("travelEtaAt", travelEtaAt ?: JSONObject.NULL)
        put("travelUpdatedAt", travelUpdatedAt)
        put("travelDailyLimited", travelDailyLimited)
    }

    companion object {
        fun fromJson(o: JSONObject): Account = Account(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            label = o.optString("label"),
            token = o.optString("token"),
            domain = o.optString("domain").ifBlank { "www.workbuddy.cn" },
            enabled = o.optBoolean("enabled", true),
            locationId = if (o.isNull("locationId")) null else o.optInt("locationId"),
            sessionCookie = if (o.isNull("sessionCookie")) null else o.optString("sessionCookie"),
            apiBase = if (o.isNull("apiBase")) null else o.optString("apiBase"),
            updatedAt = o.optLong("updatedAt"),
            lastResult = o.optString("lastResult"),
            lastRunAt = o.optLong("lastRunAt"),
            balance = if (o.isNull("balance")) null else o.optString("balance"),
            streakDays = if (o.isNull("streakDays")) null else o.optString("streakDays"),
            lastCheckinDate = if (o.isNull("lastCheckinDate")) null else o.optString("lastCheckinDate"),
            travelState = if (o.isNull("travelState")) null else o.optString("travelState"),
            travelLocation = if (o.isNull("travelLocation")) null else o.optString("travelLocation"),
            travelEtaAt = if (o.isNull("travelEtaAt")) null else o.optLong("travelEtaAt"),
            travelUpdatedAt = o.optLong("travelUpdatedAt"),
            travelDailyLimited = o.optBoolean("travelDailyLimited", false)
        )
    }
}
