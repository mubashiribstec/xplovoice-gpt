package com.xplovoice.app.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.xplovoice.app.receiver.ScheduledCallReceiver
import com.xplovoice.app.receiver.ReminderReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)!!

    fun canScheduleExactAlarms(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        alarmManager.canScheduleExactAlarms()

    fun scheduleCall(callId: Long, phoneNumber: String, name: String, purpose: String, timeMs: Long): Int {
        val requestCode = callId.toInt()
        val intent = Intent(context, ScheduledCallReceiver::class.java).apply {
            putExtra("call_id", callId)
            putExtra("phone_number", phoneNumber)
            putExtra("contact_name", name)
            putExtra("purpose", purpose)
        }
        val pending = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setExact(timeMs, pending)
        return requestCode
    }

    fun scheduleReminder(id: Long, message: String, timeMs: Long) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("reminder_id", id)
            putExtra("message", message)
        }
        val pending = PendingIntent.getBroadcast(
            context, id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setExact(timeMs, pending)
    }

    fun cancel(requestCode: Int) {
        val intent = Intent(context, ScheduledCallReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pending)
    }

    private fun setExact(timeMs: Long, pending: PendingIntent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !alarmManager.canScheduleExactAlarms()
        ) {
            // Fall back to inexact — the UI should have prompted the user already
            alarmManager.set(AlarmManager.RTC_WAKEUP, timeMs, pending)
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeMs, pending)
        }
    }
}

