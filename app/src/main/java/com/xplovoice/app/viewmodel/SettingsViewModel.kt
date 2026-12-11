package com.xplovoice.app.viewmodel

import androidx.lifecycle.ViewModel
import com.xplovoice.app.data.local.KeyStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val keyStore: KeyStore
) : ViewModel() {
    fun saveVercelKey(key: String)   { keyStore.vercelKey   = key }
    fun saveGeminiKey(key: String)   { keyStore.geminiKey   = key }
    fun saveDeepgramKey(key: String) { keyStore.deepgramKey = key }
    fun clearKeys() = keyStore.clearAll()

    fun hasVercelKey()   = keyStore.hasVercelKey()
    fun hasGeminiKey()   = keyStore.hasGeminiKey()
    fun hasDeepgramKey() = keyStore.hasDeepgramKey()
}

