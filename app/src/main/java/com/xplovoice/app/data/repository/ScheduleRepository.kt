package com.xplovoice.app.data.repository

import com.xplovoice.app.data.local.ScheduledCallDao
import com.xplovoice.app.model.ScheduledCall
import com.xplovoice.app.util.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScheduleRepository @Inject constructor(
    private val dao: ScheduledCallDao,
    private val alarmScheduler: AlarmScheduler
) {
    fun canScheduleExactAlarms(): Boolean = alarmScheduler.canScheduleExactAlarms()

    fun getPendingCalls(): Flow<List<ScheduledCall>> = dao.getPendingCalls()

    suspend fun schedule(
        contactName: String,
        phoneNumber: String,
        timeMs: Long,
        purpose: String
    ): ScheduledCall {
        require(phoneNumber.isNotBlank()) { "A phone number is required." }
        require(timeMs > System.currentTimeMillis()) { "The scheduled time must be in the future." }
        val placeholder = ScheduledCall(
            contactName = contactName,
            phoneNumber = phoneNumber,
            scheduledTimeMs = timeMs,
            purpose = purpose,
            alarmId = 0,
            confirmed = true
        )
        val id = dao.insert(placeholder)
        try {
            val alarmId = alarmScheduler.scheduleCall(id, phoneNumber, contactName, purpose, timeMs)
            val saved = placeholder.copy(id = id, alarmId = alarmId)
            dao.update(saved)
            return saved
        } catch (e: Exception) {
            alarmScheduler.cancel(id.toInt())
            dao.delete(placeholder.copy(id = id))
            throw e
        }
    }

    suspend fun cancel(call: ScheduledCall) {
        alarmScheduler.cancel(call.alarmId)
        dao.updateStatus(call.id, "cancelled")
    }

    suspend fun markFired(id: Long) = dao.updateStatus(id, "fired")
    suspend fun markMissed(id: Long) = dao.updateStatus(id, "missed")
    suspend fun getById(id: Long): ScheduledCall? = dao.getById(id)
}

