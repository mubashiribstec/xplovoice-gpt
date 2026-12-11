package com.xplovoice.app.service

import android.content.Intent
import android.telecom.Call
import android.telecom.InCallService
import android.util.Log

/**
 * Required to be the default phone/dialer app.
 * Tracks the active carrier call and opens XploVoice's in-call controls.
 *
 * Incoming calls are never answered automatically.
 */
class XploInCallService : InCallService() {

    companion object {
        private const val TAG = "XploInCallService"
        var currentCall: Call? = null
            private set
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        currentCall = call
        Log.d(TAG, "Call added: ${call.state}")

        // Show our in-call UI
        val intent = Intent(this, com.xplovoice.app.ui.call.CallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("call_state", call.state)
            val number = call.details?.handle?.schemeSpecificPart.orEmpty()
            putExtra("phone_number", number)
            putExtra("contact_name", number.ifBlank { "Phone call" })
            // Outgoing direction = owner initiated it
            putExtra("is_outgoing", call.state == Call.STATE_DIALING || call.state == Call.STATE_CONNECTING)
        }
        startActivity(intent)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        if (currentCall == call) currentCall = null
        Log.d(TAG, "Call removed")
    }
}
