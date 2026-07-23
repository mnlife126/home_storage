package com.mnlife.homestorage.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists [Account]s (including passwords) in an [EncryptedSharedPreferences] file backed by the
 * Android Keystore. The accounts list is exposed as an observable [StateFlow].
 */
class AccountStore private constructor(private val prefs: SharedPreferences) {

    private val _accounts = MutableStateFlow(load())
    val accounts: StateFlow<List<Account>> = _accounts

    fun get(id: String): Account? = _accounts.value.firstOrNull { it.id == id }

    /** Insert or update an account, then persist. */
    fun upsert(account: Account) {
        val current = _accounts.value.toMutableList()
        val index = current.indexOfFirst { it.id == account.id }
        if (index >= 0) current[index] = account else current.add(account)
        persist(current)
    }

    fun remove(id: String) {
        persist(_accounts.value.filterNot { it.id == id })
    }

    private fun persist(list: List<Account>) {
        val array = JSONArray()
        for (a in list) {
            array.put(
                JSONObject()
                    .put(KEY_ID, a.id)
                    .put(KEY_LABEL, a.label)
                    .put(KEY_URL, a.baseUrl)
                    .put(KEY_USER, a.username)
                    .put(KEY_PASS, a.password)
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
        _accounts.value = list
    }

    private fun load(): List<Account> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        Account(
                            id = obj.getString(KEY_ID),
                            label = obj.optString(KEY_LABEL),
                            baseUrl = obj.optString(KEY_URL),
                            username = obj.optString(KEY_USER),
                            password = obj.optString(KEY_PASS),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val PREFS_NAME = "home_storage_secure"
        private const val KEY_ACCOUNTS = "accounts"
        private const val KEY_ID = "id"
        private const val KEY_LABEL = "label"
        private const val KEY_URL = "url"
        private const val KEY_USER = "user"
        private const val KEY_PASS = "pass"

        @Volatile
        private var instance: AccountStore? = null

        fun get(context: Context): AccountStore {
            return instance ?: synchronized(this) {
                instance ?: create(context.applicationContext).also { instance = it }
            }
        }

        private fun create(context: Context): AccountStore {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val prefs = EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            return AccountStore(prefs)
        }
    }
}
