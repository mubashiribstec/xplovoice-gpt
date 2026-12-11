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

    /** Open an installed app by package name or a visible launcher label. */
    fun openApp(packageName: String, appLabel: String = ""): Boolean {
        val pm = context.packageManager
        val normalizedLabel = appLabel.trim()
        val knownPackage = when (normalizedLabel.lowercase(java.util.Locale.ROOT)) {
            "chrome", "google chrome" -> "com.android.chrome"
            "whatsapp" -> "com.whatsapp"
            "youtube" -> "com.google.android.youtube"
            "facebook" -> "com.facebook.katana"
            "gmail" -> "com.google.android.gm"
            "google maps", "maps" -> "com.google.android.apps.maps"
            "settings" -> "com.android.settings"
            "phone" -> "com.google.android.dialer"
            else -> ""
        }
        val requestedPackage = packageName.ifBlank { knownPackage }
        var intent = requestedPackage.takeIf(String::isNotBlank)?.let(pm::getLaunchIntentForPackage)
        if (intent == null && normalizedLabel.isNotBlank()) {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            val matches = pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            val match = matches.firstOrNull {
                it.loadLabel(pm).toString().equals(normalizedLabel, ignoreCase = true)
            }
            if (match != null) {
                intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = android.content.ComponentName(match.activityInfo.packageName, match.activityInfo.name)
                }
            }
        }
        intent ?: return false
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

    /** Open Google search results in the user's default browser. */
    fun openGoogleSearch(query: String) {
        val url = "https://www.google.com/search?q=${Uri.encode(query)}"
        openUrl(url)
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
    fun openDefaultDialerSettings(): Boolean {
        val telecomManager = context.getSystemService(android.telecom.TelecomManager::class.java)
        if (telecomManager == null) return false
        val intent = Intent(android.telecom.TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
            putExtra(android.telecom.TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}

