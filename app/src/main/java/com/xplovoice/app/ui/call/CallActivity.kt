package com.xplovoice.app.ui.call

import android.os.Bundle
import android.telecom.Call
import android.telecom.VideoProfile
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.xplovoice.app.R
import com.xplovoice.app.data.local.CallRecordDao
import com.xplovoice.app.databinding.ActivityCallBinding
import com.xplovoice.app.model.CallRecord
import com.xplovoice.app.service.XploInCallService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

@AndroidEntryPoint
class CallActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCallBinding
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Inject lateinit var callRecordDao: CallRecordDao

    private val transcript = StringBuilder()
    private var callStartMs = 0L
    private var callFinished = false   // prevent double-finish
    private var contactName = ""
    private var phoneNumber = ""
    private var purpose = ""
    private var isOutgoing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep screen on and show over lock screen
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityCallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        contactName = intent.getStringExtra("contact_name") ?: "Unknown"
        phoneNumber = intent.getStringExtra("phone_number") ?: ""
        purpose     = intent.getStringExtra("purpose") ?: ""
        isOutgoing  = intent.getBooleanExtra("is_outgoing", false)
        callStartMs = System.currentTimeMillis()

        binding.tvCallName.text = contactName
        binding.tvCallStatus.setText(R.string.call_connecting)
        binding.tvAgentActivity.text = "AI agent unavailable for cellular calls"
        binding.tvTranscript.text = "Cellular call audio is restricted to Android system components. XploVoice does not record or send this call to an AI service."

        binding.btnEndCall.setOnClickListener { endCallCleanly() }

        if (!isOutgoing) {
            // An incoming call is never answered until the owner taps this control.
            binding.btnTakeOver.text = "Answer call"
            binding.btnTakeOver.setOnClickListener {
                XploInCallService.currentCall?.answer(VideoProfile.STATE_AUDIO_ONLY)
                binding.btnTakeOver.text = "AI agent unavailable"
                binding.btnTakeOver.setOnClickListener { showAgentLimitation() }
            }
        } else {
            binding.btnTakeOver.text = "AI agent unavailable"
            binding.btnTakeOver.setOnClickListener { showAgentLimitation() }
        }

        monitorCallState()
    }

    private fun showAgentLimitation() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("AI call agent unavailable")
            .setMessage(
                "Android reserves cellular call audio access for system components. " +
                    "XploVoice can place and manage calls, but it cannot send both sides " +
                    "of a carrier call to an AI agent. Your call remains a normal phone call."
            )
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun endCallCleanly() {
        XploInCallService.currentCall?.disconnect()
        finishCall("completed")
    }

    private fun finishCall(outcome: String) {
        if (callFinished) return   // prevent double-save
        callFinished = true

        binding.tvCallStatus.setText(R.string.call_ended)
        val durationSecs = ((System.currentTimeMillis() - callStartMs) / 1000).toInt()

        scope.launch {
            withContext(Dispatchers.IO) {
                callRecordDao.insert(
                    CallRecord(
                        contactName     = contactName,
                        phoneNumber     = phoneNumber,
                        startTimeMs     = callStartMs,
                        durationSeconds = durationSecs,
                        outcome         = outcome,
                        transcript      = transcript.toString(),
                        purpose         = purpose,
                        agentCall       = false
                    )
                )
            }
            binding.tvAgentActivity.text = getString(R.string.call_record_saved)
            delay(1500)   // let the user read the status before closing
            finish()
        }
    }

    private fun monitorCallState() {
        scope.launch {
            while (!callFinished) {
                val state = XploInCallService.currentCall?.state
                when (state) {
                    Call.STATE_ACTIVE       -> binding.tvCallStatus.setText(R.string.call_active)
                    Call.STATE_DISCONNECTED -> finishCall("completed")
                    null -> { /* waiting for call to connect */ }
                }
                delay(1000)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
