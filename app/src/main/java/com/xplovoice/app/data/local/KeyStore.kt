package com.xplovoice.app.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted storage for the AI provider API keys.
 * Keys are NEVER hardcoded, committed to the repo, or printed in logs.
 */
@Singleton
class KeyStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "xplovoice_keys",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var vercelKey: String
        get() = prefs.getString(KEY_VERCEL, "") ?: ""
        set(value) { prefs.edit().putString(KEY_VERCEL, value.trim()).apply() }

    var geminiKey: String
        get() = prefs.getString(KEY_GEMINI, "") ?: ""
        set(value) { prefs.edit().putString(KEY_GEMINI, value.trim()).apply() }

    var deepgramKey: String
        get() = prefs.getString(KEY_DEEPGRAM, "") ?: ""
        set(value) { prefs.edit().putString(KEY_DEEPGRAM, value.trim()).apply() }

    fun hasVercelKey()   = vercelKey.isNotBlank()
    fun hasGeminiKey()   = geminiKey.isNotBlank()
    fun hasDeepgramKey() = deepgramKey.isNotBlank()

    fun clearAll() {
        prefs.edit()
            .remove(KEY_VERCEL)
            .remove(KEY_GEMINI)
            .remove(KEY_DEEPGRAM)
            .apply()
    }

    fun missingKeyNames(): List<String> = buildList {
        if (!hasVercelKey())   add("Vercel AI Gateway")
        if (!hasGeminiKey())   add("Google Gemini")
    }

    companion object {
        private const val KEY_VERCEL   = "vercel_api_key"
        private const val KEY_GEMINI   = "gemini_api_key"
        private const val KEY_DEEPGRAM = "deepgram_api_key"
    }
}

