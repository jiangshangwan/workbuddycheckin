package com.wbcheckin.app.net

import com.wbcheckin.app.data.Account
import com.wbcheckin.app.util.JwtUtil
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.TimeUnit

/**
 * WorkBuddy 接口封装（接口约定与开源 workbuddy-multi-checkin 一致）：
 *
 * 签到（base 通常为 https://<domain>/v2，网页会话可能是不带 /v2 的变体，自动探测）：
 *   POST /billing/meter/checkin-activity-status   状态查询（data.today_checked_in / streak_days / total_credits）
 *   POST /billing/meter/daily-checkin             领取每日签到（code=0 成功；code=10001 或 msg 含「已签到」为幂等）
 *
 * 积分余额（口径 = 官网「套餐与积分」页「剩余可用积分」）：
 *   POST /billing/meter/get-user-resource-summary   data.TotalCredits（网页域名下不带 /v2）
 *   POST /billing/meter/get-user-resource           data.Response.Data.Accounts[].CycleCapacityRemainPrecise
 *   注意：checkin-activity-status 里的 total_credits 是活动累计口径，不是余额。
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
        val streakDays: String? = null,
        /** 服务端确认今日是否已签（仅状态查询/幂等回查时非空） */
        val todayCheckedIn: Boolean? = null
    )

    data class TravelResult(
        val message: String,
        val state: String? = null,
        /** 距到达还有多少毫秒（traveling 时非空，用于定时自动领奖） */
        val nextArriveMs: Long? = null,
        /** 当前/目标地点名称（旅行中为目的地，到达后为所在地） */
        val location: String? = null,
        /** 预计到达的本地毫秒时间戳（traveling 时非空，给看板倒计时用） */
        val etaAt: Long? = null,
        /** 今日派遣次数是否已达上限（state=idle 时用来区分「可派」和「已派满」） */
        val dailyLimited: Boolean = false,
        /** 本次是否真的领到了到站奖励（用于触发余额刷新和通知文案） */
        val claimed: Boolean = false
    )

    private data class ApiResponse(val httpCode: Int, val json: JSONObject?)

    private data class Probe(val ok: Boolean, val httpCode: Int, val body: JSONObject?, val todaySigned: Boolean)

    const val STATUS_PATH = "/billing/meter/checkin-activity-status"
    const val CHECKIN_PATH = "/billing/meter/daily-checkin"

    /**
     * 积分余额接口（口径 = 官网「套餐与积分」页的「剩余可用积分」）。
     * 网页域名（www.workbuddy.cn）下这两条路径【不带】/v2，带了会 404/401；
     * 客户端域名（copilot.tencent.com）则走 /v2。两种前缀都会试。
     */
    const val RESOURCE_SUMMARY_PATH = "/billing/meter/get-user-resource-summary"
    const val RESOURCE_DETAIL_PATH = "/billing/meter/get-user-resource"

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

    /** 最近一次余额查询的探测摘要（取不到余额时用于报错文案）。 */
    @Volatile
    var lastBalanceProbe: String = ""

    /**
     * 账号「剩余可用积分」——只统计未过期、未用完的积分，口径与官网「套餐与积分」页一致：
     *   POST /billing/meter/get-user-resource-summary → data.TotalCredits（字符串，可能几十位小数）
     * 取不到 TotalCredits 时退回逐笔明细求和：
     *   POST /billing/meter/get-user-resource → data.Response.Data.Accounts[].CycleCapacityRemainPrecise
     *
     * 注意：签到状态接口里的 total_credits 是「活动累计」口径，不是余额，这里绝不拿它冒充。
     * 全部失败返回 null（界面显示「—」），不会保留旧值。
     */
    fun queryResourceBalance(account: Account): String? {
        val bases = balanceBases(account)
        val codes = mutableListOf<String>()
        for (path in listOf(RESOURCE_SUMMARY_PATH, RESOURCE_DETAIL_PATH)) {
            for (base in bases) {
                val r = try {
                    call(base, path, account.token, cookie = account.sessionCookie)
                } catch (_: Exception) {
                    codes.add("$base$path=-1")
                    continue
                }
                codes.add("$base$path=${r.httpCode}")
                if (r.httpCode !in 200..299 || r.json == null) continue
                val v = if (path == RESOURCE_SUMMARY_PATH) {
                    totalCreditsOf(r.json)
                } else {
                    remainingOfDetail(r.json)
                }
                if (v != null) {
                    lastBalanceProbe = "命中 $base$path"
                    return formatAmount(v)
                }
            }
        }
        lastBalanceProbe = "均未取到余额：${codes.joinToString(",")}"
        return null
    }

    /** 余额接口的 base 候选：先网页域名（不带 /v2），再 /v2 变体。 */
    private fun balanceBases(account: Account): List<String> {
        val ordered = LinkedHashSet<String>()
        account.apiBase?.removeSuffix("/v2")?.takeIf { it.isNotBlank() }?.let { ordered.add(it) }
        val hosts = (listOf(account.domain) + FALLBACK_DOMAINS)
            .map { it.trim().removePrefix("https://").removePrefix("http://").trimEnd('/') }
            .filter { it.isNotBlank() }
            .distinct()
        for (h in hosts) {
            ordered.add("https://$h")
            ordered.add("https://$h/v2")
        }
        return ordered.toList()
    }

    /** 汇总节点：body / data / data.data / data.result / data.Response.Data / result。 */
    private fun jsonNodes(body: JSONObject?): List<JSONObject> {
        if (body == null) return emptyList()
        val nodes = mutableListOf<JSONObject>()
        nodes.add(body)
        body.optJSONObject("data")?.let { data ->
            nodes.add(data)
            data.optJSONObject("data")?.let { nodes.add(it) }
            data.optJSONObject("result")?.let { nodes.add(it) }
            data.optJSONObject("Response")?.optJSONObject("Data")?.let { nodes.add(it) }
        }
        body.optJSONObject("result")?.let { nodes.add(it) }
        return nodes
    }

    /** 金额字段既可能是数字也可能是字符串（官方返回是带长小数的字符串）。 */
    private fun decimal(v: Any?): BigDecimal? = when (v) {
        is Number -> v.toString().toBigDecimalOrNull()
        is String -> v.trim().toBigDecimalOrNull()
        else -> null
    }

    /** data.TotalCredits = 剩余可用积分；缺失时用 CreditGroups[] 各类剩余求和兜底。 */
    private fun totalCreditsOf(body: JSONObject?): BigDecimal? {
        val nodes = jsonNodes(body)
        for (node in nodes) {
            for (k in listOf("TotalCredits", "totalCredits")) {
                decimal(node.opt(k))?.let { return it }
            }
        }
        for (node in nodes) {
            val groups = node.optJSONArray("CreditGroups") ?: continue
            var sum = BigDecimal.ZERO
            var found = false
            for (i in 0 until groups.length()) {
                val o = groups.optJSONObject(i) ?: continue
                val v = GROUP_REMAIN_KEYS.firstNotNullOfOrNull { decimal(o.opt(it)) } ?: continue
                sum += v
                found = true
            }
            if (found) return sum
        }
        return null
    }

    /** 逐笔明细 Accounts[] 剩余量求和（CycleCapacityRemainPrecise，回退 CycleCapacityRemain）。 */
    private fun remainingOfDetail(body: JSONObject?): BigDecimal? {
        for (node in jsonNodes(body)) {
            val accounts = node.optJSONArray("Accounts") ?: continue
            var sum = BigDecimal.ZERO
            var found = false
            for (i in 0 until accounts.length()) {
                val o = accounts.optJSONObject(i) ?: continue
                val v = decimal(o.opt("CycleCapacityRemainPrecise"))
                    ?: decimal(o.opt("CycleCapacityRemain"))
                    ?: continue
                sum += v
                found = true
            }
            if (found) return sum
        }
        return null
    }

    /** 保留两位小数并去掉末尾 0：1810.2299999999 → 1810.23，1810.00 → 1810。 */
    private fun formatAmount(v: BigDecimal): String =
        v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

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
        val streak = firstField(body?.optJSONObject("data"), keys = listOf("streak_days"))

        if (checkOnly) {
            val txt = if (probe.todaySigned) "今日已签" else "今日未签"
            return CheckinResult(
                CheckState.CHECK_ONLY,
                "状态查询成功（$txt）",
                streakDays = streak,
                todayCheckedIn = probe.todaySigned
            )
        }
        if (probe.todaySigned) {
            return CheckinResult(
                CheckState.ALREADY,
                "今日已签到，跳过领取",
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
            val text = buildString {
                append("签到成功")
                if (credit != null) append("，+$credit 积分")
                if (streak2 != null) append("，连续第 $streak2 天")
            }
            return CheckinResult(
                CheckState.SIGNED,
                text,
                points = credit,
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
        var claimed = false

        var status = travelStatus(account)
            ?: return TravelResult("查询旅行状态失败，请检查网络或凭证")

        if (!readOnly && status.optString("state") == "arrived") {
            val (msg, ok) = travelClaim(account)
            claimed = ok
            logs.add(msg)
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
        val dailyLimited = status.optBoolean("daily_limit_reached", false)
        val stateText = when (state) {
            "idle" -> if (dailyLimited) "空闲(今日已派满)" else "空闲(可派遣)"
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
        return TravelResult(
            message = (logs + tail).joinToString("；"),
            state = state,
            nextArriveMs = nextArriveMs,
            location = locName.ifBlank { null },
            etaAt = nextArriveMs?.let { System.currentTimeMillis() + it },
            dailyLimited = dailyLimited,
            claimed = claimed
        )
    }

    /** 领取到站奖励，返回（文案, 是否真的领到）。 */
    private fun travelClaim(account: Account): Pair<String, Boolean> {
        return try {
            val r = call(TRAVEL_BASE, TRAVEL_CLAIM_PATH, account.token, cookie = account.sessionCookie)
            val b = r.json
            if (r.httpCode == 200 && b?.optInt("code", -1) == 0) {
                val credit = b.optJSONObject("data")?.opt("reward_credit")
                "已领取旅行奖励 +${credit ?: "?"} 积分" to true
            } else {
                "领取旅行奖励失败：${b?.optString("msg") ?: "HTTP ${r.httpCode}"}" to false
            }
        } catch (e: Exception) {
            "领取旅行奖励异常：${e.message ?: "未知错误"}" to false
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

    /**
     * 余额分组里表示「剩余」的字段名（summary 的 CreditGroups[]：
     * plan_base / plan_bonus / addon / benefit 四类，各类取值字段版本间不统一）。
     * 只认语义为剩余的键，绝不能落到组里的「总量 / 累计」字段。
     */
    private val GROUP_REMAIN_KEYS = listOf(
        "RemainCredits", "RemainCredit", "RemainCreditsPrecise",
        "CycleCapacityRemainPrecise", "CycleCapacityRemain",
        "remain_credits", "remain_credit", "remain", "remaining"
    )
}
