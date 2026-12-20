package com.wbcheckin.app

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.databinding.ActivityLoginBinding
import com.wbcheckin.app.net.WorkBuddyClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 内置网页登录：WebView 打开 WorkBuddy 登录页（微信扫码等），登录后自动抓凭证。
 *
 * 抓取策略（三保险）：
 *   1. JS 扫 localStorage / sessionStorage / IndexedDB 找 JWT；
 *   2. 合并多个域名的会话 Cookie；
 *   3. 页面内同源 fetch 实测会话有效性（ground truth）。
 * 验证采用「浏览器内实测 + App 侧接口实测」双通道对照，结果如实展示。
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var store: AccountStore

    private val mainHandler = Handler(Looper.getMainLooper())
    private var done = false
    private var attempts = 0
    private var loggedIn = false

    /** 页面内同源探测结果：code=HTTP 状态码（-1=异常），body=响应片段 */
    private var webProbeCode: Int? = null
    private var webProbeBody: String = ""

    private val captureRunnable = Runnable { captureCredential() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = AccountStore(this)

        binding.toolbar.title = getString(R.string.login_title)
        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.tvStatus.text = getString(R.string.login_status_loading)

        setupWebView()
        // 每次添加账号都从干净会话开始：否则 WebView 会带着上一个账号的 Cookie
        // 直接进工作台，永远只能抓到第一个账号
        cleanSessionThenLoad()
    }

    private fun cleanSessionThenLoad() {
        binding.tvStatus.text = getString(R.string.login_status_loading)
        try {
            WebStorage.getInstance().deleteAllData()
            binding.webview.clearCache(true)
            binding.webview.clearFormData()
            binding.webview.clearHistory()
        } catch (_: Exception) {
        }
        CookieManager.getInstance().removeAllCookies {
            runOnUiThread {
                if (!done && !isFinishing) binding.webview.loadUrl(LOGIN_URL)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val ws = binding.webview.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.databaseEnabled = true
        ws.userAgentString = DESKTOP_UA

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(binding.webview, true)

        binding.webview.addJavascriptInterface(JsBridge(), "AndroidBridge")
        binding.webview.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean = false

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url?.contains("login") == false && !done) {
                    loggedIn = true
                    binding.tvStatus.text = getString(R.string.login_status_capturing)
                    mainHandler.postDelayed(captureRunnable, 2000)
                }
            }
        }
    }

    inner class JsBridge {
        @JavascriptInterface
        fun onToken(token: String?) {
            runOnUiThread { handleCredential(token) }
        }

        @JavascriptInterface
        fun onWebProbe(code: Int, body: String?) {
            runOnUiThread {
                webProbeCode = code
                webProbeBody = body?.take(120) ?: ""
            }
        }
    }

    private fun captureCredential() {
        if (done) return
        // 先跑页面内同源探测（会话有效性 ground truth），再抓本地凭证
        binding.webview.evaluateJavascript(WEB_PROBE_JS, null)
        binding.webview.postDelayed({
            binding.webview.evaluateJavascript(EXTRACT_JS, null)
        }, 1200)
    }

    private fun handleCredential(token: String?) {
        if (done) return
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
        binding.tvStatus.text = getString(R.string.login_status_verifying)
        lifecycleScope.launch {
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
                store.upsert(acc)
                Toast.makeText(
                    this@LoginActivity,
                    getString(R.string.login_ok, credentialType(acc), acc.label, result.message),
                    Toast.LENGTH_LONG
                ).show()
                finish()
            } else if (webOk) {
                // 浏览器里会话有效、App 侧不通：如实保存并说明，便于排查
                done = true
                mainHandler.removeCallbacks(captureRunnable)
                acc.lastResult = "浏览器会话有效；App 侧验证未通过（${result.message}）"
                acc.lastRunAt = System.currentTimeMillis()
                store.upsert(acc)
                Toast.makeText(
                    this@LoginActivity,
                    getString(R.string.login_web_only, result.message),
                    Toast.LENGTH_LONG
                ).show()
                finish()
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
        attempts++
        if (loggedIn && attempts < MAX_ATTEMPTS) {
            binding.tvStatus.text = getString(R.string.login_status_retry, attempts, reason)
            mainHandler.postDelayed(captureRunnable, 6000)
        } else {
            done = true
            mainHandler.removeCallbacks(captureRunnable)
            Toast.makeText(
                this@LoginActivity,
                getString(R.string.login_verify_fail, reason),
                Toast.LENGTH_LONG
            ).show()
            finish()
        }
    }

    /** 新账号自动命名（可重名避让），稍后可在列表里点击修改备注。 */
    private fun nextLabel(): String {
        val base = getString(R.string.login_default_label)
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

    override fun onDestroy() {
        mainHandler.removeCallbacks(captureRunnable)
        binding.webview.destroy()
        super.onDestroy()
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
                        var d = open.result;
                        var names = Array.prototype.slice.call(d.objectStoreNames);
                        if (!names.length) { d.close(); if (--pending === 0) done(); return; }
                        var tx = d.transaction(names, 'readonly');
                        names.forEach(function(n) {
                          var r = tx.objectStore(n).getAll();
                          r.onsuccess = function() {
                            (r.result || []).forEach(function(val) {
                              var m = JSON.stringify(val).match(re);
                              if (m) hits.push(m[0]);
                            });
                          };
                        });
                        tx.oncomplete = function() { d.close(); if (--pending === 0) done(); };
                        tx.onerror = function() { d.close(); if (--pending === 0) done(); };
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
