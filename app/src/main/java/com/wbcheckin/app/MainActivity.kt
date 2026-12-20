package com.wbcheckin.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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

        binding.toolbar.title = getString(R.string.app_name)
        binding.toolbar.inflateMenu(R.menu.menu_main)
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_login -> {
                    startActivity(Intent(this, LoginActivity::class.java)); true
                }
                R.id.action_full_run -> {
                    runCheck(travel = true); true
                }
                R.id.action_checkin -> {
                    runCheck(travel = false); true
                }
                R.id.action_travel -> {
                    runTravelOnly(); true
                }
                R.id.action_logs -> {
                    startActivity(Intent(this, LogActivity::class.java)); true
                }
                R.id.action_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java)); true
                }
                R.id.action_about -> {
                    startActivity(Intent(this, AboutActivity::class.java)); true
                }
                else -> false
            }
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

        binding.fabAdd.setOnClickListener { openEdit(null) }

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
        binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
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
        binding.toolbar.subtitle = getString(R.string.running)
        lifecycleScope.launch {
            val summary = withContext(Dispatchers.IO) { block() }
            binding.toolbar.subtitle = null
            refresh()
            Toast.makeText(
                this@MainActivity,
                getString(R.string.run_done, summary),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
