package com.xplovoice.app.receiver

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.xplovoice.app.R
import com.xplovoice.app.XploVoiceApp
import com.xplovoice.app.ui.MainActivity

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return

        val message = intent.getStringExtra("message") ?: "Reminder"
        val id      = intent.getLongExtra("reminder_id", System.currentTimeMillis()).toInt()

        val tapIntent = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, XploVoiceApp.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_schedule)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(message)
            .setContentIntent(tapIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val nm = context.getSystemService(NotificationManager::class.java)
        try {
            nm.notify(id, notification)
        } catch (_: SecurityException) {
            // The user may revoke notification access after creating the reminder.
        }
    }
}
