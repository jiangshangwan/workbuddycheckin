package com.wbcheckin.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.databinding.ActivityMainBinding
import com.wbcheckin.app.net.CheckInRunner
import com.wbcheckin.app.ui.AccountAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主页（MIUI/HyperOS 风格）：大标题 + 一键全跑大卡 + 三枚快捷磁贴 + 账号分组列表。
 * 菜单收进磁贴与右上角小圆钮（日志/设置）。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: AccountStore
    private lateinit var adapter: AccountAdapter

    private val editLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }

    private val notifPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = AccountStore(this)

        // 快捷操作磁贴
        binding.heroTile.setOnClickListener { runCheck(travel = true) }
        binding.tileCheckin.setOnClickListener { runCheck(travel = false) }
        binding.tileTravel.setOnClickListener { runTravelOnly() }
        binding.tileLogin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }
        binding.btnLogs.setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        adapter = AccountAdapter(
            onClick = { acc -> openEdit(acc) },
            onToggle = { acc, enabled ->
                acc.enabled = enabled
                store.upsert(acc)
                refresh()
            },
            onLongClick = { acc -> confirmDelete(acc) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter

        setupAuthorBlock()
        requestNotifPermissionIfNeeded()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val list = store.loadAll()
        adapter.submit(list)
        binding.emptyBox.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openEdit(acc: Account?) {
        val intent = Intent(this, AccountEditActivity::class.java)
        if (acc != null) intent.putExtra(AccountEditActivity.EXTRA_ID, acc.id)
        editLauncher.launch(intent)
    }

    private fun confirmDelete(acc: Account) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_msg, acc.label.ifBlank { acc.domain }))
            .setPositiveButton(R.string.delete_ok) { _, _ ->
                store.delete(acc.id)
                refresh()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun runCheck(travel: Boolean) = launchRun {
        CheckInRunner.run(this@MainActivity, travel = travel)
    }

    private fun runTravelOnly() = launchRun {
        CheckInRunner.run(this@MainActivity, travelOnly = true, travel = true)
    }

    private fun launchRun(block: suspend () -> String) {
        Toast.makeText(this, R.string.running, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val summary = withContext(Dispatchers.IO) { block() }
            refresh()
            Toast.makeText(
                this@MainActivity,
                getString(R.string.run_done, summary),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /** 左下角作者信息：作者：/微博/酷安/GitHub，账号名可点击跳转。 */
    private fun setupAuthorBlock() {
        val linkColor = ContextCompat.getColor(this, R.color.author_link)
        val sb = SpannableStringBuilder()
        sb.append(getString(R.string.author_header)).append("\n")
        val rows = listOf(
            Triple(getString(R.string.author_weibo_label), getString(R.string.author_weibo_name), URL_WEIBO),
            Triple(getString(R.string.author_coolapk_label), getString(R.string.author_coolapk_name), URL_COOLAPK),
            Triple(getString(R.string.author_github_label), getString(R.string.author_github_name), URL_GITHUB)
        )
        rows.forEach { (label, name, url) ->
            sb.append("$label：")
            val start = sb.length
            sb.append(name)
            val end = sb.length
            sb.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {
                    }
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(linkColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append("\n")
        }
        binding.tvAuthor.text = sb
        binding.tvAuthor.movementMethod = LinkMovementMethod.getInstance()
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        const val URL_WEIBO = "https://weibo.com/u/3725737792"
        const val URL_COOLAPK = "https://www.coolapk.com/u/3019478"
        const val URL_GITHUB = "https://github.com/jiangshangwan"
    }
}
