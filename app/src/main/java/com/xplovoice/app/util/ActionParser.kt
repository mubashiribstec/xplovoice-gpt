package com.xplovoice.app.util

import android.util.Log
import com.google.gson.Gson
import com.xplovoice.app.model.LlmActionResponse
import com.xplovoice.app.model.VoiceAction

object ActionParser {

    private const val TAG = "ActionParser"

    fun parse(json: String, gson: Gson): VoiceAction {
        // Strip markdown fences if the LLM wraps the JSON
        val clean = json.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        if (clean.isBlank()) {
            return VoiceAction.Unclear("I received an empty response. Please try again.")
        }
        return try {
            val r = gson.fromJson(clean, LlmActionResponse::class.java)
            if (r == null) {
                VoiceAction.Unclear("I did not receive a valid response from AI. Please try again.")
            } else {
                toAction(r)
            }
        } catch (_: Exception) {
            Log.w(TAG, "AI returned an unreadable action response")
            VoiceAction.Unclear("I did not understand that. Could you say it differently?")
        }
    }

    private fun toAction(r: LlmActionResponse): VoiceAction = when (r.action) {
        "call" -> VoiceAction.Call(
            contactName = r.contact_name ?: "Unknown",
            phoneNumber = r.phone_number ?: ""
        )
        "schedule_call" -> VoiceAction.ScheduleCall(
            contactName = r.contact_name ?: "Unknown",
            phoneNumber = r.phone_number ?: "",
            timeMs = r.time_ms ?: (System.currentTimeMillis() + 3_600_000L),
            purpose = r.purpose ?: ""
        )
        "open_app" -> VoiceAction.OpenApp(
            packageName = r.package_name ?: "",
            appLabel = r.app_label ?: ""
        )
        "open_url" -> VoiceAction.OpenUrl(url = r.url ?: "")
        "search"   -> VoiceAction.Search(query = r.query ?: "")
        "remind"   -> VoiceAction.Remind(
            message = r.message ?: "Reminder",
            timeMs  = r.time_ms ?: (System.currentTimeMillis() + 3_600_000L)
        )
        "post_video"  -> VoiceAction.PostVideo(appLabel = r.app_label ?: "Facebook")
        "check_email" -> VoiceAction.CheckEmail(appLabel = r.app_label ?: "Gmail")
        "unclear"     -> VoiceAction.Unclear(
            clarifyingQuestion = r.clarifying_question ?: "Could you say that again?"
        )
        else -> VoiceAction.Unclear("I did not understand that command.")
    }
}
