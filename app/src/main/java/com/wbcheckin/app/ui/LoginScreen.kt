package com.wbcheckin.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.wbcheckin.app.R
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.net.WorkBuddyClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 扫码登录页（Compose + 内置 WebView）：登录后自动抓凭证，逻辑与旧 LoginActivity 一致。
 *
 * 抓取策略（三保险）：
 *   1. JS 扫 localStorage / sessionStorage / IndexedDB 找 JWT；
 *   2. 合并多个域名的会话 Cookie；
 *   3. 页面内同源 fetch 实测会话有效性（ground truth）。
 * 并发防护：抓取任务合并 + verifying 互斥 + 凭证去重，杜绝一次登录冒出两个账号。
 */
@Composable
fun LoginScreen(
    scope: CoroutineScope,
    onDone: () -> Unit,
    onBack: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val engine = remember {
        LoginEngine(context, scope, onDone)
    }
    val webView = remember {
        WebView(context).also { engine.attach(it) }
    }
    DisposableEffect(Unit) {
        onDispose { engine.destroy() }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = context.getString(R.string.login_title), onBack = onBack)
        Text13(
            text = engine.status,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        )
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { webView }
        )
    }
}

/** 登录抓凭证引擎（与视图无关，方便 Compose / Activity 两处复用）。 */
class LoginEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onDone: () -> Unit
) {
    var status: String by mutableStateOf(context.getString(R.string.login_status_loading))
    private val store = AccountStore(context)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var done = false
    private var attempts = 0
    private var loggedIn = false
    /** 凭证验证互斥：同一时间只允许一条抓取/验证流程，防止并发造成重复账号 */
    private var verifying = false

    /** 页面内同源探测结果：code=HTTP 状态码（-1=异常），body=响应片段 */
    private var webProbeCode: Int? = null
    private var webProbeBody: String = ""

    private lateinit var webview: WebView
    private val captureRunnable = Runnable { captureCredential() }

    @SuppressLint("SetJavaScriptEnabled")
    fun attach(wv: WebView) {
        webview = wv
        val ws = wv.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.databaseEnabled = true
        ws.userAgentString = DESKTOP_UA

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.addJavascriptInterface(JsBridge(), "AndroidBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean = false

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url?.contains("login") == false && !done) {
                    loggedIn = true
                    status = context.getString(R.string.login_status_capturing)
                    // 合并短时间内的多次页面回调：先清掉排队中的旧抓取，避免并发
                    mainHandler.removeCallbacks(captureRunnable)
                    mainHandler.postDelayed(captureRunnable, 2000)
                }
            }
        }
        // 每次添加账号都从干净会话开始：否则 WebView 会带着上一个账号的 Cookie
        // 直接进工作台，永远只能抓到第一个账号
        cleanSessionThenLoad()
    }

    fun destroy() {
        mainHandler.removeCallbacks(captureRunnable)
        if (::webview.isInitialized) webview.destroy()
    }

    private fun cleanSessionThenLoad() {
        status = context.getString(R.string.login_status_loading)
        try {
            WebStorage.getInstance().deleteAllData()
            webview.clearCache(true)
            webview.clearFormData()
            webview.clearHistory()
        } catch (_: Exception) {
        }
        CookieManager.getInstance().removeAllCookies {
            mainHandler.post {
                if (!done) webview.loadUrl(LOGIN_URL)
            }
        }
    }

    inner class JsBridge {
        @JavascriptInterface
        fun onToken(token: String?) {
            mainHandler.post { handleCredential(token) }
        }

        @JavascriptInterface
        fun onWebProbe(code: Int, body: String?) {
            mainHandler.post {
                webProbeCode = code
                webProbeBody = body?.take(120) ?: ""
            }
        }
    }

    private fun captureCredential() {
        if (done || verifying) return
        // 先跑页面内同源探测（会话有效性 ground truth），再抓本地凭证
        webview.evaluateJavascript(WEB_PROBE_JS, null)
        webview.postDelayed({
            webview.evaluateJavascript(EXTRACT_JS, null)
        }, 1200)
    }

    private fun handleCredential(token: String?) {
        if (done || verifying) return
        val jwt = token?.trim()?.takeIf { it.isNotBlank() }
        val cookie = collectCookies()
        if (jwt == null && cookie == null) {
            retryOrFail("未抓到凭证（浏览器内探测：${probeText()}）")
            return
        }
        val acc = Account(
            label = nextLabel(),
            token = jwt ?: "",
            domain = "www.workbuddy.cn",
            sessionCookie = cookie
        )
        verifyAsync(acc)
    }

    /** 双通道验证：App 侧接口实测；失败时结合浏览器内探测结果给结论。 */
    private fun verifyAsync(acc: Account) {
        verifying = true
        status = context.getString(R.string.login_status_verifying)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                WorkBuddyClient.checkIn(acc, checkOnly = true)
            }
            val appOk = result.state == WorkBuddyClient.CheckState.CHECK_ONLY
            val webOk = webProbeCode == 200 || webProbeCode == 400

            if (appOk) {
                done = true
                mainHandler.removeCallbacks(captureRunnable)
                acc.lastResult = result.message
                acc.lastRunAt = System.currentTimeMillis()
                persistCredential(acc)
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.login_ok,
                        credentialType(acc),
                        acc.label,
                        result.message
                    ),
                    Toast.LENGTH_LONG
                ).show()
                onDone()
            } else if (webOk) {
                // 浏览器里会话有效、App 侧不通：如实保存并说明，便于排查
                done = true
                mainHandler.removeCallbacks(captureRunnable)
                acc.lastResult = "浏览器会话有效；App 侧验证未通过（${result.message}）"
                acc.lastRunAt = System.currentTimeMillis()
                persistCredential(acc)
                Toast.makeText(
                    context,
                    context.getString(R.string.login_web_only, result.message),
                    Toast.LENGTH_LONG
                ).show()
                onDone()
            } else {
                acc.lastResult = result.message
                retryOrFail("${result.message}｜浏览器内探测：${probeText()}")
            }
        }
    }

    private fun probeText(): String = when (val c = webProbeCode) {
        null -> "未返回"
        -1 -> "请求异常"
        else -> "HTTP $c ${webProbeBody.take(60)}"
    }

    private fun retryOrFail(reason: String) {
        verifying = false
        attempts++
        if (loggedIn && attempts < MAX_ATTEMPTS) {
            status = context.getString(R.string.login_status_retry, attempts, reason)
            mainHandler.postDelayed(captureRunnable, 6000)
        } else {
            done = true
            mainHandler.removeCallbacks(captureRunnable)
            Toast.makeText(
                context,
                context.getString(R.string.login_verify_fail, reason),
                Toast.LENGTH_LONG
            ).show()
            onDone()
        }
    }

    /**
     * 凭证去重落库：同 token 或同会话 Cookie 视为同一账号，
     * 已存在则只更新凭证，绝不新增重复行。
     */
    private fun persistCredential(acc: Account) {
        val existing = store.loadAll().firstOrNull {
            (it.token.isNotBlank() && it.token == acc.token) ||
                (!it.sessionCookie.isNullOrBlank() && it.sessionCookie == acc.sessionCookie)
        }
        if (existing == null) {
            store.upsert(acc)
            return
        }
        store.upsert(
            existing.copy(
                token = acc.token.ifBlank { existing.token },
                sessionCookie = if (acc.sessionCookie.isNullOrBlank()) existing.sessionCookie
                else acc.sessionCookie,
                lastResult = acc.lastResult,
                lastRunAt = acc.lastRunAt,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /** 新账号自动命名（可重名避让），稍后可在列表里点击修改备注。 */
    private fun nextLabel(): String {
        val base = context.getString(R.string.login_default_label)
        val used = store.loadAll().map { it.label }.toSet()
        var n = 1
        var name = "$base$n"
        while (name in used) {
            n++
            name = "$base$n"
        }
        return name
    }

    private fun credentialType(acc: Account): String = when {
        acc.token.isNotBlank() && !acc.sessionCookie.isNullOrBlank() -> "JWT + Cookie"
        acc.token.isNotBlank() -> "JWT Token"
        else -> "会话 Cookie"
    }

    /** 从多个域名合并 Cookie（登录态可能落在 .workbuddy.cn / .codebuddy.cn），同名取较长值。 */
    private fun collectCookies(): String? {
        val cm = CookieManager.getInstance()
        val map = LinkedHashMap<String, String>()
        for (host in COOKIE_HOSTS) {
            val raw = cm.getCookie(host) ?: continue
            raw.split(";").forEach { part ->
                val p = part.trim()
                val eq = p.indexOf('=')
                if (eq > 0) {
                    val name = p.substring(0, eq).trim()
                    val value = p.substring(eq + 1).trim()
                    if (name.isNotEmpty() && value.isNotEmpty()) {
                        val old = map[name]
                        if (old == null || old.length < value.length) map[name] = value
                    }
                }
            }
        }
        return if (map.isEmpty()) null
        else map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    companion object {
        private const val LOGIN_URL = "https://www.workbuddy.cn/login"
        private const val MAX_ATTEMPTS = 6

        private val COOKIE_HOSTS = listOf(
            "https://www.workbuddy.cn",
            "https://www.codebuddy.cn",
            "https://copilot.tencent.com"
        )

        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"

        /** 页面内同源 fetch：带 cookie 实测会话是否有效（浏览器标准行为）。 */
        private val WEB_PROBE_JS = """
            (function() {
              try {
                fetch('/billing/meter/checkin-activity-status', {
                  method: 'POST',
                  headers: { 'Content-Type': 'application/json', 'Accept': 'application/json' },
                  body: '{}',
                  credentials: 'include'
                }).then(function(r) {
                  return r.text().then(function(t) {
                    try { AndroidBridge.onWebProbe(r.status, t.slice(0, 120)); }
                    catch (e) {}
                  });
                }).catch(function(e) {
                  try { AndroidBridge.onWebProbe(-1, String(e)); } catch (e2) {}
                });
              } catch (e) {
                try { AndroidBridge.onWebProbe(-1, String(e)); } catch (e2) {}
              }
            })();
        """.trimIndent()

        /** 在 WebView 内提取 JWT：localStorage → sessionStorage → IndexedDB，取最后一个（最新的）。 */
        private val EXTRACT_JS = """
            (function() {
              var re = /eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{5,}/;
              var hits = [];
              function scan(obj) {
                try {
                  for (var k in obj) {
                    var m = String(obj[k]).match(re);
                    if (m) hits.push(m[0]);
                  }
                } catch (e) {}
              }
              scan(window.localStorage);
              scan(window.sessionStorage);
              function done() {
                try {
                  AndroidBridge.onToken(hits.length ? hits[hits.length - 1] : "");
                } catch (e) {}
              }
              try {
                var req = (window.indexedDB && indexedDB.databases) ? indexedDB.databases() : null;
                if (req && req.then) {
                  req.then(function(dbs) {
                    var pending = dbs.length;
                    if (!pending) { done(); return; }
                    dbs.forEach(function(db) {
                      if (!db.name) { if (--pending === 0) done(); return; }
                      var open = indexedDB.open(db.name);
                      open.onsuccess = function() {
                        var db = open.result;
                        var names = Array.prototype.slice.call(db.objectStoreNames);
                        if (!names.length) { db.close(); if (--pending === 0) done(); return; }
                        var tx = db.transaction(names, 'readonly');
                        names.forEach(function(name) {
                          var r = tx.objectStore(name).getAll();
                          r.onsuccess = function() {
                            (r.result || []).forEach(function(val) {
                              var m = JSON.stringify(val).match(re);
                              if (m) hits.push(m[0]);
                            });
                          };
                        });
                        tx.oncomplete = function() { db.close(); if (--pending === 0) done(); };
                        tx.onerror = function() { db.close(); if (--pending === 0) done(); };
                      };
                      open.onerror = function() { if (--pending === 0) done(); };
                    });
                  }).catch(done);
                } else { done(); }
              } catch (e) { done(); }
            })();
        """.trimIndent()
    }
}
