package com.wbcheckin.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.wbcheckin.app.data.LogStore
import com.wbcheckin.app.databinding.ActivityLogBinding
import com.wbcheckin.app.databinding.ItemLogBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LogActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLogBinding
    private lateinit var logStore: LogStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        logStore = LogStore(this)

        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.btnClear.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.log_clear)
                .setPositiveButton(R.string.delete_ok) { _, _ ->
                    logStore.clear()
                    bind()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        bind()
    }

    private fun bind() {
        val entries = logStore.loadAll()
        binding.tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.recycler.adapter = LogAdapter(entries)
    }

    private class LogAdapter(val items: List<LogStore.Entry>) :
        RecyclerView.Adapter<LogAdapter.VH>() {

        private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

        class VH(val binding: ItemLogBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(ItemLogBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val e = items[position]
            holder.binding.tvTitle.text = e.title
            holder.binding.tvTime.text = fmt.format(Date(e.time))
            holder.binding.tvDetail.text = e.detail
        }
    }
}
