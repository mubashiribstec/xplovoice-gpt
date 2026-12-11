package com.xplovoice.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.xplovoice.app.data.local.XploDatabase
import com.xplovoice.app.util.AlarmScheduler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Restores scheduled-call alarms after device reboot. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var db: XploDatabase
    @Inject lateinit var scheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        Log.d("BootReceiver", "Boot completed — restoring alarms")

        // Restore pending call alarms — use first() to avoid leaking a Flow subscription
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val calls = db.scheduledCallDao().getCallsNeedingAlarmRestore().first()
                val now = System.currentTimeMillis()
                calls.forEach { call ->
                    if (call.scheduledTimeMs > now) {
                        scheduler.scheduleCall(
                            call.id, call.phoneNumber, call.contactName,
                            call.purpose, call.scheduledTimeMs
                        )
                    } else {
                        // Missed while phone was off
                        db.scheduledCallDao().updateStatus(call.id, "missed")
                        Log.d("BootReceiver", "Marked a past scheduled call as missed")
                    }
                }
            } catch (e: Exception) {
                Log.e("BootReceiver", "Could not restore scheduled call alarms")
            } finally {
                pending.finish()
            }
        }
    }
}
