package com.wbcheckin.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.wbcheckin.app.R
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.databinding.ItemAccountBinding
import com.wbcheckin.app.util.JwtUtil
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AccountAdapter(
    private val onClick: (Account) -> Unit,
    private val onToggle: (Account, Boolean) -> Unit,
    private val onLongClick: (Account) -> Unit
) : RecyclerView.Adapter<AccountAdapter.VH>() {

    private val items = mutableListOf<Account>()

    fun submit(list: List<Account>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(val binding: ItemAccountBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAccountBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val acc = items[position]
        val b = holder.binding

        val name = acc.label.ifBlank { "账号 ${position + 1}" }
        b.tvLabel.text = name
        b.tvAvatar.text = name.take(1).uppercase()

        val exp = JwtUtil.expMillis(acc.token)
        val expText = when {
            acc.token.isBlank() && !acc.sessionCookie.isNullOrBlank() -> "会话 Cookie 登录"
            exp == null -> "有效期未知"
            exp < System.currentTimeMillis() -> "⚠ Token 已过期"
            else -> "有效期至 " + SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(exp))
        }
        b.tvMeta.text = "${acc.domain} · ${JwtUtil.mask(acc.token)} · $expText"
        b.tvStatus.text = acc.lastResult.ifBlank { "尚未运行" }
        // 状态着色：成功绿 / 失效红 / 其余正文色
        b.tvStatus.setTextColor(ContextCompat.getColor(b.root.context, when {
            acc.lastResult.contains("失败") || acc.lastResult.contains("异常") -> R.color.error
            acc.lastResult.contains("失效") || acc.lastResult.contains("过期") -> R.color.warn
            acc.lastResult.contains("成功") || acc.lastResult.contains("已签") -> R.color.success
            else -> R.color.text_primary
        }))

        b.swEnabled.setOnCheckedChangeListener(null)
        b.swEnabled.isChecked = acc.enabled
        b.swEnabled.setOnCheckedChangeListener { _, checked -> onToggle(acc, checked) }

        b.root.setOnClickListener { onClick(acc) }
        b.root.setOnLongClickListener {
            onLongClick(acc)
            true
        }
    }
}
