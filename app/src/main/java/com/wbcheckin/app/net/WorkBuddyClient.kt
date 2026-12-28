package com.wbcheckin.app.net

import com.wbcheckin.app.data.Account
import com.wbcheckin.app.util.JwtUtil
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * WorkBuddy 接口封装（接口约定与开源 workbuddy-multi-checkin 一致）：
 *
 * 签到（base 通常为 https://<domain>/v2，网页会话可能是不带 /v2 的变体，自动探测）：
 *   POST /billing/meter/checkin-activity-status   状态查询（data.today_checked_in / streak_days / total_credits）
 *   POST /billing/meter/daily-checkin             领取每日签到（code=0 成功；code=10001 或 msg 含「已签到」为幂等）
 *
 * 派小猫旅行（base 固定 https://www.workbuddy.cn，路径【不带】/v2，带了必 404）：
 *   GET  /activity/growth/buddy/travel/status
 *   GET  /activity/growth/buddy/travel/config
 *   POST /activity/growth/buddy/travel/claim      body {}，data.reward_credit
 *   POST /activity/growth/buddy/travel/depart     body {"location_id": id}
 *
 * 鉴权：优先 Authorization: Bearer <JWT>；网页登录抓到的是会话 Cookie 时走 Cookie 头。
 * 本类全部为阻塞调用，只能在 IO 线程执行。
 */
object WorkBuddyClient {

    enum class CheckState { SIGNED, ALREADY, CHECK_ONLY, TOKEN_INVALID, FAILED }

    data class CheckinResult(
        val state: CheckState,
        val message: String,
        val points: String? = null,
        val balance: String? = null,
        val streakDays: String? = null,
        /** 服务端确认今日是否已签（仅状态查询/幂等回查时非空） */
        val todayCheckedIn: Boolean? = null
    )

    data class TravelResult(
        val message: String,
        val state: String? = null,
        /** 距到达还有多少毫秒（traveling 时非空，用于定时自动领奖） */
        val nextArriveMs: Long? = null
    )

    private data class ApiResponse(val httpCode: Int, val json: JSONObject?)

    private data class Probe(val ok: Boolean, val httpCode: Int, val body: JSONObject?, val todaySigned: Boolean)

    const val STATUS_PATH = "/billing/meter/checkin-activity-status"
    const val CHECKIN_PATH = "/billing/meter/daily-checkin"

    /** 真实可用余额接口（多资源包剩余量求和） */
    val RESOURCE_PATHS = listOf(
        "/billing/meter/get-user-resource-summary",
        "/billing/meter/get-user-resource"
    )

    const val TRAVEL_BASE = "https://www.workbuddy.cn"
    const val TRAVEL_STATUS_PATH = "/activity/growth/buddy/travel/status"
    const val TRAVEL_CONFIG_PATH = "/activity/growth/buddy/travel/config"
    const val TRAVEL_CLAIM_PATH = "/activity/growth/buddy/travel/claim"
    const val TRAVEL_DEPART_PATH = "/activity/growth/buddy/travel/depart"

    /** 域名候选：配置里的 domain 优先，失败时按此顺序回退。 */
    private val FALLBACK_DOMAINS = listOf("www.workbuddy.cn", "www.codebuddy.cn", "copilot.tencent.com")

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // ---------------- 基础请求 ----------------

    private fun call(
        base: String,
        path: String,
        token: String,
        post: Boolean = true,
        body: JSONObject? = JSONObject(),
        cookie: String? = null
    ): ApiResponse {
        val builder = Request.Builder()
            .url(base + path)
            .header("Accept", "application/json")
            .header("User-Agent", BROWSER_UA)
            // 对齐浏览器请求头：网页版接口可能校验 Origin/Referer
            .header("Origin", "https://www.workbuddy.cn")
            .header("Referer", "https://www.workbuddy.cn/")
            .header("X-Client-Platform", "web")
            .header("Sec-Fetch-Dest", "empty")
            .header("Sec-Fetch-Mode", "cors")
            .header("Sec-Fetch-Site", "same-origin")
        val t = JwtUtil.clean(token)
        if (t.isNotBlank()) {
            builder.header("Authorization", "Bearer $t")
        }
        if (!cookie.isNullOrBlank()) {
            builder.header("Cookie", cookie)
        }
        if (post) {
            builder.post((body?.toString() ?: "{}").toRequestBody(JSON_MEDIA))
        } else {
            builder.get()
        }
        client.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val json = try {
                JSONObject(text)
            } catch (_: Exception) {
                null
            }
            return ApiResponse(resp.code, json)
        }
    }

    /**
     * 确定该账号可用的签到 base。依次尝试：配置域名 → 候选域名；每个域名先 /v2 再不带 /v2
     * （网页会话走的是不带 /v2 的变体）。状态接口 200/400 且返回 JSON 视为命中，命中后缓存到 account.apiBase。
     */
    fun resolveBase(account: Account): String? {
        account.apiBase?.let { return it }
        val domains = (listOf(account.domain) + FALLBACK_DOMAINS)
            .map { it.trim().removePrefix("https://").removePrefix("http://").trimEnd('/') }
            .filter { it.isNotBlank() }
            .distinct()
        val codes = mutableListOf<Int>()
        for (dom in domains) {
            for (prefix in listOf("/v2", "")) {
                val base = "https://$dom$prefix"
                try {
                    val r = call(base, STATUS_PATH, account.token, cookie = account.sessionCookie)
                    codes.add(r.httpCode)
                    if ((r.httpCode == 200 || r.httpCode == 400) && r.json != null &&
                        (r.json.has("code") || r.json.has("data"))
                    ) {
                        account.apiBase = base
                        return base
                    }
                } catch (_: Exception) {
                    codes.add(-1)
                }
            }
        }
        lastProbeSummary = "探测 ${codes.size} 个地址，HTTP: ${codes.joinToString(",")}"
        return null
    }

    /** 最近一次 resolveBase 失败的探测摘要，供报错文案展示。 */
    @Volatile
    var lastProbeSummary: String = ""

    private fun probeStatus(base: String, account: Account): Probe {
        return try {
            val r = call(base, STATUS_PATH, account.token, cookie = account.sessionCookie)
            val b = r.json
            val today = when {
                b == null -> false
                b.optBoolean("today_checked_in", false) -> true
                b.optJSONObject("data")?.optBoolean("today_checked_in", false) == true -> true
                b.optString("code") == "10001" -> true
                else -> false
            }
            Probe(true, r.httpCode, b, today)
        } catch (_: Exception) {
            Probe(false, -1, null, false)
        }
    }

    /** 尽力提取积分余额（不同版本字段名不统一）。 */
    private fun extractBalance(body: JSONObject?): String? {
        if (body == null) return null
        val nodes = mutableListOf<JSONObject>()
        nodes.add(body)
        body.optJSONObject("data")?.let { nodes.add(it) }
        body.optJSONObject("result")?.let { nodes.add(it) }
        body.optJSONObject("data")?.optJSONObject("result")?.let { nodes.add(it) }
        for (node in nodes) {
            for (k in BALANCE_KEYS) {
                val v = node.opt(k)
                if (v is Number) return v.toString()
            }
        }
        return null
    }

    /**
     * 账户真实可用余额 = 各资源包剩余量求和（get-user-resource-summary / get-user-resource）。
     * 口径与官方「套餐与用量」页一致；拿不到时返回 null（不拿活动累计冒充）。
     */
    fun queryResourceBalance(account: Account): String? {
        val base = resolveBase(account) ?: return null
        for (path in RESOURCE_PATHS) {
            val r = try {
                call(base, path, account.token, cookie = account.sessionCookie)
            } catch (_: Exception) {
                continue
            }
            if (r.httpCode !in 200..299) continue
            val sum = sumRemaining(r.json) ?: continue
            return formatAmount(sum)
        }
        return null
    }

    /** 汇总节点里 resources[] / Packages[] 的剩余量；兼容 data / data.data / result 嵌套。 */
    private fun sumRemaining(body: JSONObject?): Double? {
        if (body == null) return null
        val nodes = mutableListOf<JSONObject>()
        nodes.add(body)
        body.optJSONObject("data")?.let { nodes.add(it) }
        body.optJSONObject("result")?.let { nodes.add(it) }
        body.optJSONObject("data")?.optJSONObject("data")?.let { nodes.add(it) }
        body.optJSONObject("data")?.optJSONObject("result")?.let { nodes.add(it) }
        for (node in nodes) {
            for (arrKey in listOf("resources", "Packages", "packages")) {
                val arr = node.optJSONArray(arrKey) ?: continue
                var sum = 0.0
                var found = false
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val v = o.opt("remaining") ?: o.opt("CycleRemainCapacity")
                        ?: o.opt("RemainCapacity") ?: o.opt("remain_capacity")
                    if (v is Number) {
                        sum += v.toDouble()
                        found = true
                    }
                }
                if (found) return sum
            }
            for (k in listOf("TotalCredits", "total_remaining", "remaining", "remain_capacity")) {
                val v = node.opt(k)
                if (v is Number) return v.toDouble()
            }
        }
        return null
    }

    private fun formatAmount(v: Double): String =
        if (v % 1.0 == 0.0 && !v.isInfinite() && !v.isNaN()) v.toLong().toString()
        else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    private fun firstField(vararg objs: JSONObject?, keys: List<String>): String? {
        for (o in objs) {
            if (o == null) continue
            for (k in keys) {
                val v = o.opt(k)
                if (v is Number) return v.toString()
                if (v is String && v.isNotBlank()) return v
            }
        }
        return null
    }

    // ---------------- 签到 ----------------

    /**
     * 单账号签到。流程：
     *   1. 状态查询 → 今日已签则直接幂等返回；
     *   2. 领取 daily-checkin；
     *   3. 服务端返回「已签到」（code=10001）时回查状态复核，防止日边界竞态的“假已签到”。
     */
    fun checkIn(account: Account, checkOnly: Boolean = false): CheckinResult {
        val base = resolveBase(account)
            ?: return CheckinResult(
                CheckState.FAILED,
                "无法连接签到接口（$lastProbeSummary；均为 401/403 时说明凭证未通过鉴权）"
            )

        val probe = probeStatus(base, account)
        if (!probe.ok) {
            return CheckinResult(CheckState.FAILED, "状态查询失败（网络异常），请检查网络后重试")
        }
        if (probe.httpCode == 401 || probe.httpCode == 403) {
            return CheckinResult(
                CheckState.TOKEN_INVALID,
                "凭证已失效或被拒绝（HTTP ${probe.httpCode}），请重新登录或更新 Token"
            )
        }

        val body = probe.body
        val balance = extractBalance(body)
        val streak = firstField(body?.optJSONObject("data"), keys = listOf("streak_days"))

        if (checkOnly) {
            val txt = if (probe.todaySigned) "今日已签" else "今日未签"
            return CheckinResult(
                CheckState.CHECK_ONLY,
                "状态查询成功（$txt）",
                balance = balance,
                streakDays = streak,
                todayCheckedIn = probe.todaySigned
            )
        }
        if (probe.todaySigned) {
            return CheckinResult(
                CheckState.ALREADY,
                "今日已签到，跳过领取",
                balance = balance,
                streakDays = streak,
                todayCheckedIn = true
            )
        }

        val r = try {
            call(base, CHECKIN_PATH, account.token, cookie = account.sessionCookie)
        } catch (e: Exception) {
            return CheckinResult(CheckState.FAILED, "领取请求异常：${e.message ?: "未知错误"}")
        }
        val b = r.json
            ?: return CheckinResult(CheckState.FAILED, "领取接口返回非 JSON（HTTP ${r.httpCode}）")

        val code = b.optString("code")
        val msg = b.optString("msg").ifBlank { b.optString("message") }

        if (code == "10001" || msg.contains("已签到")) {
            // 不当成功：回查状态接口复核
            Thread.sleep(2000)
            val v = probeStatus(base, account)
            return if (v.ok && v.todaySigned) {
                CheckinResult(
                    CheckState.ALREADY,
                    "今日已签到（服务端幂等返回，已回查确认）",
                    balance = extractBalance(v.body),
                    todayCheckedIn = true
                )
            } else {
                CheckinResult(
                    CheckState.FAILED,
                    "服务端返回「已签到」但回查未确认，可能是日边界竞态，请稍后手动补签"
                )
            }
        }

        if (r.httpCode in 200..299 && (code.isBlank() || code == "0" || code == "200")) {
            val data = b.optJSONObject("data")
            val credit = firstField(b, data, keys = listOf("credit", "daily_credit", "today_credit"))
            val streak2 = firstField(b, data, keys = listOf("streak_days"))
            val bal = extractBalance(b) ?: balance
            val text = buildString {
                append("签到成功")
                if (credit != null) append("，+$credit 积分")
                if (streak2 != null) append("，连续第 $streak2 天")
            }
            return CheckinResult(
                CheckState.SIGNED,
                text,
                points = credit,
                balance = bal,
                streakDays = streak2,
                todayCheckedIn = true
            )
        }

        if (r.httpCode == 401 || r.httpCode == 403) {
            return CheckinResult(
                CheckState.TOKEN_INVALID,
                "凭证已失效或被拒绝（HTTP ${r.httpCode}），请重新登录或更新 Token"
            )
        }
        return CheckinResult(
            CheckState.FAILED,
            msg.ifBlank { "HTTP ${r.httpCode}（业务码 ${code.ifBlank { "-" }}）" }
        )
    }

    // ---------------- 派小猫旅行 ----------------

    private fun travelStatus(account: Account): JSONObject? {
        return try {
            val r = call(TRAVEL_BASE, TRAVEL_STATUS_PATH, account.token, post = false, cookie = account.sessionCookie)
            val j = r.json
            if (j != null && j.optInt("code", -1) == 0) j.optJSONObject("data") else null
        } catch (_: Exception) {
            null
        }
    }

    /** 派小猫闭环：先领奖、后派遣。派遣前必查 daily_limit_reached，达上限一个写请求都不发。 */
    fun travelAuto(account: Account, readOnly: Boolean = false): TravelResult {
        val logs = mutableListOf<String>()

        var status = travelStatus(account)
            ?: return TravelResult("查询旅行状态失败，请检查网络或凭证")

        if (!readOnly && status.optString("state") == "arrived") {
            logs.add(travelClaim(account))
            val fresh = travelStatus(account)
            if (fresh != null) status = fresh
        }

        if (!readOnly) {
            when {
                status.optBoolean("daily_limit_reached", false) ->
                    logs.add("今日派遣次数已用完，跳过派遣")

                status.optString("state").isEmpty() || status.optString("state") == "idle" -> {
                    val chosen = account.locationId?.takeIf { it > 0 } ?: randomLocationId(account)
                    if (chosen == null) {
                        logs.add("未取到可选地点，已跳过派遣")
                    } else {
                        logs.add(travelDepart(account, chosen))
                        val fresh = travelStatus(account)
                        if (fresh != null) status = fresh
                    }
                }

                else -> logs.add("Buddy 正在旅行中，无需派遣")
            }
        }

        val state = status.optString("state")
        val stateText = when (state) {
            "idle" -> "空闲(可派遣)"
            "traveling" -> "旅行中"
            "arrived" -> "已到达待领取"
            else -> state.ifBlank { "未知" }
        }
        val locName = status.optJSONObject("location")?.optString("name").orEmpty()
        val arrive = status.optLong("arrive_at", 0L)
        val serverNow = status.optLong("server_now", 0L)
        val nextArriveMs = if (state == "traveling" && arrive > 0 && serverNow > 0 && arrive > serverNow) {
            (arrive - serverNow) * 1000L
        } else null
        val remain = if (nextArriveMs != null) {
            "，到达剩余 ${fmtDuration(nextArriveMs)}"
        } else ""
        val tail = "旅行状态：$stateText${if (locName.isNotBlank()) " @ $locName" else ""}$remain"
        return TravelResult((logs + tail).joinToString("；"), state, nextArriveMs)
    }

    private fun travelClaim(account: Account): String {
        return try {
            val r = call(TRAVEL_BASE, TRAVEL_CLAIM_PATH, account.token, cookie = account.sessionCookie)
            val b = r.json
            if (r.httpCode == 200 && b?.optInt("code", -1) == 0) {
                val credit = b.optJSONObject("data")?.opt("reward_credit")
                "已领取旅行奖励 +${credit ?: "?"} 积分"
            } else {
                "领取旅行奖励失败：${b?.optString("msg") ?: "HTTP ${r.httpCode}"}"
            }
        } catch (e: Exception) {
            "领取旅行奖励异常：${e.message ?: "未知错误"}"
        }
    }

    private fun travelDepart(account: Account, locationId: Int): String {
        return try {
            val r = call(
                TRAVEL_BASE, TRAVEL_DEPART_PATH, account.token,
                body = JSONObject().put("location_id", locationId),
                cookie = account.sessionCookie
            )
            val b = r.json
            if (r.httpCode == 200 && b?.optInt("code", -1) == 0) {
                val name = b.optJSONObject("data")?.optJSONObject("location")?.optString("name")
                "已派出 Buddy 前往【${name ?: "地点 $locationId"}】"
            } else {
                "派遣失败：${b?.optString("msg") ?: "HTTP ${r.httpCode}"}"
            }
        } catch (e: Exception) {
            "派遣异常：${e.message ?: "未知错误"}"
        }
    }

    private fun randomLocationId(account: Account): Int? {
        return try {
            val r = call(TRAVEL_BASE, TRAVEL_CONFIG_PATH, account.token, post = false, cookie = account.sessionCookie)
            val locs = r.json?.optJSONObject("data")?.optJSONArray("locations")
            if (locs == null) {
                null
            } else {
                val ids = mutableListOf<Int>()
                for (i in 0 until locs.length()) {
                    val id = locs.getJSONObject(i).optInt("id", -1)
                    if (id > 0) ids.add(id)
                }
                ids.randomOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fmtDuration(ms: Long): String {
        val totalMin = ms / 60000
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h} 小时 ${m} 分" else "${m} 分钟"
    }

    private val BALANCE_KEYS = listOf(
        "total_credits", "total_credit", "total_credit_balance", "credits",
        "total_points", "points_balance", "credit_balance", "balance",
        "remain_credit", "remain_credits", "remain", "score",
        "integral", "totalCredits", "totalCredit", "pointsBalance"
    )
}
