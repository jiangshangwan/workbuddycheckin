package com.wbcheckin.app

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.databinding.ActivityAccountEditBinding
import com.wbcheckin.app.util.JwtUtil

class AccountEditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccountEditBinding
    private lateinit var store: AccountStore
    private var editing: Account? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAccountEditBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = AccountStore(this)

        val id = intent.getStringExtra(EXTRA_ID)
        editing = id?.let { store.findById(it) }

        binding.toolbar.title = getString(
            if (editing == null) R.string.edit_title_add else R.string.edit_title_edit
        )
        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener { finish() }

        editing?.let { acc ->
            binding.etLabel.setText(acc.label)
            binding.etToken.setText(acc.token)
            binding.etDomain.setText(acc.domain)
            binding.etLocation.setText(acc.locationId?.toString() ?: "")
            binding.swEnabled.isChecked = acc.enabled
            // Cookie 会话账号：Token 可留空，给个说明避免困惑
            if (!acc.sessionCookie.isNullOrBlank() && acc.token.isBlank()) {
                binding.tilToken.helperText = getString(R.string.token_helper_cookie)
            }
        }
        if (binding.etDomain.text.isNullOrBlank()) {
            binding.etDomain.setText("www.workbuddy.cn")
        }

        binding.btnSave.setOnClickListener { save() }
    }

    private fun save() {
        val label = binding.etLabel.text?.toString()?.trim().orEmpty()
        val token = JwtUtil.clean(binding.etToken.text?.toString().orEmpty())
        val domain = binding.etDomain.text?.toString()?.trim()
            ?.removePrefix("https://")?.removePrefix("http://")?.trimEnd('/')
            ?.ifBlank { "www.workbuddy.cn" } ?: "www.workbuddy.cn"
        val location = binding.etLocation.text?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }?.toIntOrNull()

        val hasCookie = editing?.sessionCookie?.isNullOrBlank() == false
        if (label.isEmpty()) {
            Toast.makeText(this, R.string.need_label, Toast.LENGTH_SHORT).show()
            return
        }
        if (token.isEmpty() && !hasCookie) {
            Toast.makeText(this, R.string.need_token, Toast.LENGTH_SHORT).show()
            return
        }

        val base = editing
        val acc = if (base != null) {
            Account(
                id = base.id,
                label = label,
                token = token,
                domain = domain,
                enabled = binding.swEnabled.isChecked,
                locationId = location,
                updatedAt = System.currentTimeMillis(),
                lastResult = base.lastResult,
                lastRunAt = base.lastRunAt,
                sessionCookie = base.sessionCookie,
                apiBase = base.apiBase
            )
        } else {
            Account(
                label = label,
                token = token,
                domain = domain,
                enabled = binding.swEnabled.isChecked,
                locationId = location
            )
        }
        store.upsert(acc)
        finish()
    }

    companion object {
        const val EXTRA_ID = "account_id"
    }
}
