package com.wbcheckin.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray

/**
 * 账号仓库：Token 全部走 EncryptedSharedPreferences（AES-256 加密落盘），
 * 明文不出本机、不进日志、不进备份（allowBackup=false）。
 */
class AccountStore(context: Context) {

    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        prefs = EncryptedSharedPreferences.create(
            context,
            "wb_accounts_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun loadAll(): MutableList<Account> {
        val raw = prefs.getString(KEY, "[]") ?: "[]"
        val list = mutableListOf<Account>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                list.add(Account.fromJson(arr.getJSONObject(i)))
            }
        } catch (_: Exception) {
            // 配置损坏时返回空列表，不崩溃
        }
        return list
    }

    fun saveAll(list: List<Account>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun upsert(acc: Account) {
        val list = loadAll()
        list.removeAll { it.id == acc.id }
        list.add(acc)
        saveAll(list)
    }

    fun delete(id: String) {
        saveAll(loadAll().filterNot { it.id == id })
    }

    fun findById(id: String): Account? = loadAll().firstOrNull { it.id == id }

    /** 批量回写运行结果（顺序执行，避免并发写丢数据） */
    fun saveResults(results: List<Account>) {
        val map = results.associateBy { it.id }
        val list = loadAll().map { map[it.id] ?: it }
        saveAll(list)
    }

    companion object {
        private const val KEY = "accounts"
    }
}
