package com.xplovoice.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Executes resolved VoiceActions that do not need UI confirmation. */
@Singleton
class CommandExecutor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    enum class CallResult { STARTED, PERMISSION_REQUIRED }

    /** Place a confirmed call. Callers must request the dangerous permission in the UI. */
    fun dial(phoneNumber: String): CallResult {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED
        ) return CallResult.PERMISSION_REQUIRED

        val telecom = context.getSystemService(TelecomManager::class.java)
            ?: return CallResult.PERMISSION_REQUIRED
        return try {
            telecom.placeCall(Uri.fromParts("tel", phoneNumber.trim(), null), android.os.Bundle())
            CallResult.STARTED
        } catch (_: SecurityException) {
            CallResult.PERMISSION_REQUIRED
        }
    }

    /** Open the system dialer when the user must place the call themselves. */
    fun openDialer(phoneNumber: String) {
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phoneNumber.trim(), null)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /** Open an app by package name. */
    fun openApp(packageName: String): Boolean {
        val pm = context.packageManager
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    /** Open a URL in Chrome or the default browser. */
    fun openUrl(url: String) {
        val uri = Uri.parse(url.trim())
        require(uri.scheme.equals("https", ignoreCase = true) ||
            uri.scheme.equals("http", ignoreCase = true)) { "Only web links can be opened." }
        require(!uri.host.isNullOrBlank()) { "The web address is incomplete." }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /** Open a Google search in Chrome; returns search URL for web-fetch answer flow. */
    fun openGoogleSearch(query: String): String {
        val url = "https://www.google.com/search?q=${Uri.encode(query)}"
        openUrl(url)
        return url
    }

    /** Open Android Settings battery optimisation exemption screen for XploVoice. */
    fun openBatteryOptimisationSettings() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /** Open the default-phone-app chooser. */
    fun openDefaultDialerSettings() {
        val telecomManager = context.getSystemService(android.telecom.TelecomManager::class.java)
        telecomManager?.let {
            val intent = Intent(android.telecom.TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(android.telecom.TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
