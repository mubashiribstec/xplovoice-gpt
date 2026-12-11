package com.xplovoice.app.util

import android.util.Log
import com.google.gson.Gson
import com.xplovoice.app.model.LlmActionResponse
import com.xplovoice.app.model.VoiceAction
import java.net.URI

/** Converts untrusted model output into validated, explicit actions. */
object ActionParser {

    private const val TAG = "ActionParser"

    fun parse(json: String, gson: Gson): VoiceAction {
        val clean = json.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        if (clean.isBlank()) return VoiceAction.Unclear("I received an empty response. Please try again.")

        return try {
            val response = gson.fromJson(clean, LlmActionResponse::class.java)
            if (response == null) VoiceAction.Unclear("I did not receive a valid response. Please try again.")
            else toAction(response)
        } catch (_: Exception) {
            Log.w(TAG, "AI returned an unreadable action response")
            VoiceAction.Unclear("I did not understand that. Could you say it differently?")
        }
    }

    private fun toAction(response: LlmActionResponse): VoiceAction = when (response.action) {
        "call" -> {
            val name = response.contact_name.clean(MAX_FIELD_LENGTH)
            val number = response.phone_number.clean(MAX_FIELD_LENGTH)
            if (name.isBlank() && !number.isValidPhoneNumber()) {
                unclear("Who should I call? Please say a contact name or phone number.")
            } else if (number.isNotBlank() && !number.isValidPhoneNumber()) {
                unclear("I could not verify that phone number. Please say it again.")
            } else VoiceAction.Call(name.ifBlank { "Phone number" }, number)
        }
        "schedule_call" -> {
            val name = response.contact_name.clean(MAX_FIELD_LENGTH)
            val number = response.phone_number.clean(MAX_FIELD_LENGTH)
            val time = response.time_ms
            when {
                name.isBlank() && !number.isValidPhoneNumber() -> unclear("Who should I schedule a call with?")
                number.isNotBlank() && !number.isValidPhoneNumber() -> unclear("I could not verify that phone number. Please say it again.")
                time == null -> unclear("What day and time should I schedule the call?")
                time <= System.currentTimeMillis() -> unclear("That time has already passed. Please choose a future time.")
                else -> VoiceAction.ScheduleCall(
                    contactName = name.ifBlank { "Phone number" },
                    phoneNumber = number,
                    timeMs = time,
                    purpose = response.purpose.clean(MAX_FIELD_LENGTH)
                )
            }
        }
        "open_app" -> {
            val packageName = response.package_name.clean(255)
            val label = response.app_label.clean(MAX_FIELD_LENGTH)
            if (packageName.isBlank() && label.isBlank()) unclear("Which app should I open?")
            else VoiceAction.OpenApp(packageName, label.ifBlank { packageName })
        }
        "open_url" -> {
            val url = response.url.clean(MAX_FIELD_LENGTH)
            if (url.isValidWebUrl()) VoiceAction.OpenUrl(url)
            else unclear("Please say a complete web address starting with https.")
        }
        "search" -> {
            val query = response.query.clean(MAX_FIELD_LENGTH)
            if (query.isBlank()) unclear("What would you like me to search for?")
            else VoiceAction.Search(query)
        }
        "remind" -> {
            val message = response.message.clean(MAX_FIELD_LENGTH)
            val time = response.time_ms
            when {
                message.isBlank() -> unclear("What should I remind you about?")
                time == null -> unclear("What day and time should I set that reminder for?")
                time <= System.currentTimeMillis() -> unclear("That reminder time has passed. Please choose a future time.")
                else -> VoiceAction.Remind(message, time)
            }
        }
        "remember" -> {
            val key = response.memory_key.clean(MAX_MEMORY_FIELD_LENGTH)
            val value = response.memory_value.clean(MAX_MEMORY_FIELD_LENGTH)
            if (key.isBlank() || value.isBlank()) unclear("What would you like me to remember?")
            else VoiceAction.Remember(key, value)
        }
        "learn_correction" -> {
            val incorrect = response.incorrect_phrase.clean(MAX_MEMORY_FIELD_LENGTH)
            val correct = response.correct_phrase.clean(MAX_MEMORY_FIELD_LENGTH)
            if (incorrect.isBlank() || correct.isBlank() || incorrect.equals(correct, ignoreCase = true)) {
                unclear("Please tell me the exact phrase to replace and what to replace it with.")
            } else VoiceAction.LearnCorrection(incorrect, correct)
        }
        "unclear" -> unclear(response.clarifying_question.clean(MAX_FIELD_LENGTH)
            .ifBlank { "Could you say that another way?" })
        else -> unclear("I can open apps and websites, search Google, call contacts, set reminders, and save memories. What would you like me to do?")
    }

    private fun String?.clean(maxLength: Int): String = this.orEmpty().trim().take(maxLength)

    private fun String.isValidPhoneNumber(): Boolean {
        val digits = count(Char::isDigit)
        return digits in 3..18 && matches(Regex("[+()0-9 .-]+"))
    }

    private fun String.isValidWebUrl(): Boolean = try {
        val parsed = URI(this)
        parsed.scheme?.lowercase() in setOf("http", "https") && !parsed.host.isNullOrBlank()
    } catch (_: Exception) {
        false
    }

    private fun unclear(message: String) = VoiceAction.Unclear(message)

    private const val MAX_FIELD_LENGTH = 1_000
    private const val MAX_MEMORY_FIELD_LENGTH = 120
}

