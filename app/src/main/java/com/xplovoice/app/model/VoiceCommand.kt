package com.xplovoice.app.model

/**
 * The structured action the LLM returns for a spoken command.
 * Never let the LLM free-write an action — it must match this sealed hierarchy.
 */
sealed class VoiceAction {
    data class Call(val contactName: String, val phoneNumber: String) : VoiceAction()
    data class ScheduleCall(
        val contactName: String,
        val phoneNumber: String,
        val timeMs: Long,
        val purpose: String
    ) : VoiceAction()
    data class OpenApp(val packageName: String, val appLabel: String) : VoiceAction()
    data class OpenUrl(val url: String) : VoiceAction()
    data class Search(val query: String) : VoiceAction()
    data class Remind(val message: String, val timeMs: Long) : VoiceAction()
    data class PostVideo(val appLabel: String) : VoiceAction()       // Phase 2
    data class CheckEmail(val appLabel: String) : VoiceAction()      // Phase 2
    data class Unclear(val clarifyingQuestion: String) : VoiceAction()
    data class MissingKey(val keyName: String, val instructions: String) : VoiceAction()
}

/** Raw JSON shape from the LLM — mapped to VoiceAction by ActionParser */
data class LlmActionResponse(
    val action: String,
    val contact_name: String? = null,
    val phone_number: String? = null,
    val time_ms: Long? = null,
    val purpose: String? = null,
    val package_name: String? = null,
    val app_label: String? = null,
    val url: String? = null,
    val query: String? = null,
    val message: String? = null,
    val clarifying_question: String? = null
)
