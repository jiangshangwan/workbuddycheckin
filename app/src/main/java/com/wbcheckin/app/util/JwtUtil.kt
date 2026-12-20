package com.wbcheckin.app.util

import android.util.Base64
import org.json.JSONObject

/** JWT 辅助：离线解析 exp（不验签、不联网）与 Token 脱敏。 */
object JwtUtil {

    /** 返回 Token 的过期时间（毫秒）；解析失败返回 null。 */
    fun expMillis(token: String): Long? {
        return try {
            val clean = token.trim().removePrefix("Bearer ").trim()
            val parts = clean.split(".")
            if (parts.size < 2) return null
            var payload = parts[1]
            payload += "=".repeat((4 - payload.length % 4) % 4)
            val decoded = Base64.decode(payload, Base64.URL_SAFE)
            val exp = JSONObject(String(decoded, Charsets.UTF_8)).optLong("exp", 0L)
            if (exp > 0) exp * 1000L else null
        } catch (_: Exception) {
            null
        }
    }

    /** Token 脱敏：绝不输出完整值。 */
    fun mask(token: String): String {
        val t = token.trim()
        if (t.isEmpty()) return "<空>"
        return if (t.length <= 12) t.take(2) + "***"
        else t.take(8) + "..." + t.takeLast(4)
    }

    /** 规范化：去空白 / 去 Bearer 前缀 / 去引号。 */
    fun clean(token: String): String {
        return token.trim().trim('"', '\'')
            .removePrefix("Bearer ").removePrefix("bearer ")
            .trim()
    }
}
