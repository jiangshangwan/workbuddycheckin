package com.wbcheckin.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.wbcheckin.app.databinding.ActivityAboutBinding

/**
 * 作者信息页（极简风）：
 *   作者：
 *   微博：李十六的日记本   ← 点击跳转
 *   酷安：江上晚           ← 点击跳转
 *   GitHub：jiangshangwan  ← 点击跳转
 * 样式：灰色平台名 + 暖黄色带下划线的账号链接，跟随系统深浅色。
 */
class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.title = getString(R.string.about_title)
        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener { finish() }

        val linkColor = ContextCompat.getColor(this, R.color.author_link)
        bindRow(binding.rowWeibo, getString(R.string.author_weibo_label),
            getString(R.string.author_weibo_name), URL_WEIBO, linkColor)
        bindRow(binding.rowCoolapk, getString(R.string.author_coolapk_label),
            getString(R.string.author_coolapk_name), URL_COOLAPK, linkColor)
        bindRow(binding.rowGithub, getString(R.string.author_github_label),
            getString(R.string.author_github_name), URL_GITHUB, linkColor)
    }

    /** 组装「平台名：账号名」，账号名部分加下划线、着色并可点击跳转。 */
    private fun bindRow(tv: TextView, label: String, name: String, url: String, linkColor: Int) {
        val full = "$label：$name"
        val start = label.length + 1
        val span = SpannableString(full)
        val click = object : ClickableSpan() {
            override fun onClick(widget: View) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {
                    // 没有可用浏览器时静默忽略
                }
            }
        }
        span.setSpan(click, start, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(UnderlineSpan(), start, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(ForegroundColorSpan(linkColor), start, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        tv.text = span
        tv.movementMethod = LinkMovementMethod.getInstance()
    }

    companion object {
        const val URL_WEIBO = "https://weibo.com/u/3725737792"
        const val URL_COOLAPK = "https://www.coolapk.com/u/3019478"
        const val URL_GITHUB = "https://github.com/jiangshangwan"
    }
}
