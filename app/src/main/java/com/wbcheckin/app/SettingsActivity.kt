package com.wbcheckin.app

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.wbcheckin.app.databinding.ActivitySettingsBinding
import com.wbcheckin.app.prefs.Settings
import com.wbcheckin.app.work.Scheduler

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var settings: Settings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settings = Settings(this)

        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.swAuto.isChecked = settings.autoEnabled
        binding.etHour.setText(settings.hour.toString())
        binding.etMinute.setText(settings.minute.toString())
        binding.swTravel.isChecked = settings.travelEnabled
        binding.swNotify.isChecked = settings.notifyEnabled

        binding.btnSave.setOnClickListener { save() }
    }

    private fun save() {
        val hour = binding.etHour.text?.toString()?.trim()?.toIntOrNull()
        val minute = binding.etMinute.text?.toString()?.trim()?.toIntOrNull()
        if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
            Toast.makeText(this, R.string.invalid_time, Toast.LENGTH_SHORT).show()
            return
        }

        settings.autoEnabled = binding.swAuto.isChecked
        settings.hour = hour
        settings.minute = minute
        settings.travelEnabled = binding.swTravel.isChecked
        settings.notifyEnabled = binding.swNotify.isChecked

        Scheduler.schedule(this)
        if (settings.travelEnabled) {
            // 开着旅行自动化：立即跑一次领奖+派遣，把链续上
            com.wbcheckin.app.work.Scheduler.scheduleTravelClaim(this, 60_000L)
        } else {
            com.wbcheckin.app.work.Scheduler.cancelTravelChain(this)
        }

        val msg = if (settings.autoEnabled) {
            getString(R.string.settings_saved, hour, minute)
        } else {
            getString(R.string.settings_auto_off)
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        finish()
    }
}
