package com.xplovoice.app.receiver

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.xplovoice.app.R
import com.xplovoice.app.XploVoiceApp
import com.xplovoice.app.data.local.XploDatabase
import com.xplovoice.app.ui.MainActivity
import com.xplovoice.app.util.CommandExecutor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

/** Fires when a scheduled call alarm triggers. Dials the number. */
@AndroidEntryPoint
class ScheduledCallReceiver : BroadcastReceiver() {

    @Inject lateinit var executor: CommandExecutor
    @Inject lateinit var db: XploDatabase

    override fun onReceive(context: Context, intent: Intent) {
        val callId      = intent.getLongExtra("call_id", -1)
        val phoneNumber = intent.getStringExtra("phone_number") ?: return
        val contactName = intent.getStringExtra("contact_name") ?: "Unknown"
        val purpose     = intent.getStringExtra("purpose") ?: ""

        Log.d(TAG, "Scheduled call alarm fired")

        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                if (phoneNumber.isBlank()) {
                    Log.e(TAG, "Scheduled call has no phone number")
                    if (callId != -1L) db.scheduledCallDao().updateStatus(callId, "missed")
                    notifyMissed(context, contactName, "No phone number found")
                    return@launch
                }
                // Place the call only when Android has granted the call permission.
                when (executor.dial(phoneNumber)) {
                    CommandExecutor.CallResult.STARTED -> {
                        if (callId != -1L) db.scheduledCallDao().updateStatus(callId, "fired")
                    }
                    CommandExecutor.CallResult.PERMISSION_REQUIRED -> {
                        if (callId != -1L) db.scheduledCallDao().updateStatus(callId, "needs_action")
                        notifyMissed(context, contactName, "Tap to place this call", phoneNumber)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Could not place scheduled call")
                if (callId != -1L) db.scheduledCallDao().updateStatus(callId, "needs_action")
                notifyMissed(context, contactName, "Could not place this call. Tap to try again.", phoneNumber)
            } finally {
                pending.finish()
            }
        }
    }

    /** Show a notification when a scheduled call could not be placed */
    private fun notifyMissed(
        context: Context,
        contactName: String,
        reason: String,
        phoneNumber: String? = null
    ) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val destination = if (phoneNumber.isNullOrBlank()) {
            Intent(context, MainActivity::class.java)
        } else {
            Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", phoneNumber, null))
        }
        val tapIntent = PendingIntent.getActivity(
            context, 0,
            destination,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, XploVoiceApp.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle("Missed scheduled call to $contactName")
            .setContentText(reason)
            .setContentIntent(tapIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(R.drawable.ic_call, "Open dialer", tapIntent)
            .build()
        val nm = context.getSystemService(NotificationManager::class.java)
        try {
            nm.notify(contactName.hashCode(), notification)
        } catch (_: SecurityException) {
            // The user may revoke notification access after the alarm was scheduled.
        }
    }

    companion object { private const val TAG = "ScheduledCallReceiver" }
}
