package com.xplovoice.app.util

import com.xplovoice.app.model.VoiceAction
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/** A small deterministic command set that works without an AI key or internet. */
object OfflineCommandParser {

    private val knownApps = mapOf(
        "chrome" to ("com.android.chrome" to "Chrome"),
        "google chrome" to ("com.android.chrome" to "Chrome"),
        "whatsapp" to ("com.whatsapp" to "WhatsApp"),
        "youtube" to ("com.google.android.youtube" to "YouTube"),
        "facebook" to ("com.facebook.katana" to "Facebook"),
        "gmail" to ("com.google.android.gm" to "Gmail"),
        "google maps" to ("com.google.android.apps.maps" to "Google Maps"),
        "maps" to ("com.google.android.apps.maps" to "Google Maps"),
        "settings" to ("com.android.settings" to "Settings"),
        "phone" to ("com.google.android.dialer" to "Phone")
    )

    private val searchPattern = Regex(
        "^(?:please\\s+)?(?:(?:open\\s+(?:chrome|google)\\s+and\\s+)?)?(?:search(?:\\s+google)?\\s+(?:for\\s+)?|google\\s+search\\s+for\\s+)(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val remindInPattern = Regex(
        "^(?:please\\s+)?remind\\s+me\\s+to\\s+(.+)\\s+in\\s+(\\d{1,4})\\s*(minutes?|mins?|hours?|hrs?|days?)$",
        RegexOption.IGNORE_CASE
    )
    private val correctionPattern = Regex(
        "^(?:please\\s+)?(?:remember\\s+)?when\\s+i\\s+say\\s+(.+?)[, ]+i\\s+mean\\s+(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val rememberPairPattern = Regex(
        "^(?:please\\s+)?remember\\s+(?:that\\s+)?(.+?)\\s+(?:is|are|equals?)\\s+(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val phonePattern = Regex("[+()0-9 .-]+")

    fun parse(command: String, nowMs: Long = System.currentTimeMillis()): VoiceAction? {
        val text = command.trim().replace(Regex("\\s+"), " ")
        if (text.isBlank()) return null

        correctionPattern.matchEntire(text)?.let { match ->
            val incorrect = match.groupValues[1].trim().trim('"', '\'', ' ', '.', ',')
            val correct = match.groupValues[2].trim().trim('"', '\'', ' ', '.', ',')
            if (incorrect.isNotBlank() && correct.isNotBlank() && !incorrect.equals(correct, true)) {
                return VoiceAction.LearnCorrection(incorrect.take(120), correct.take(120))
            }
        }

        if (Regex("^(?:please\\s+)?remember\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            val pair = rememberPairPattern.matchEntire(text)
            val key = pair?.groupValues?.get(1)?.trim()?.trim('"', '\'', ' ', '.', ',')
            val value = pair?.groupValues?.get(2)?.trim()?.trim('"', '\'', ' ', '.', ',')
            val fact = if (key.isNullOrBlank() || value.isNullOrBlank()) {
                text.replace(Regex("^(?:please\\s+)?remember\\s+(?:that\\s+)?", RegexOption.IGNORE_CASE), "").trim()
            } else value
            if (fact.isNotBlank()) {
                return VoiceAction.Remember(
                    key = key?.takeIf(String::isNotBlank)?.take(120) ?: "owner preference",
                    value = fact.take(120)
                )
            }
        }

        searchPattern.matchEntire(text)?.groupValues?.get(1)?.trim()?.takeIf(String::isNotBlank)?.let {
            return VoiceAction.Search(it)
        }

        remindInPattern.matchEntire(text)?.let { match ->
            val message = match.groupValues[1].trim()
            val amount = match.groupValues[2].toLongOrNull() ?: return null
            if (message.isBlank() || amount <= 0) return null
            val unit = match.groupValues[3].lowercase(Locale.ROOT)
            val duration = when {
                unit.startsWith("min") -> TimeUnit.MINUTES.toMillis(amount)
                unit.startsWith("h") -> TimeUnit.HOURS.toMillis(amount)
                else -> TimeUnit.DAYS.toMillis(amount)
            }
            return VoiceAction.Remind(message.take(1_000), nowMs + duration)
        }

        val openMatch = Regex("^(?:please\\s+)?open\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(text)
        if (openMatch != null) {
            val target = openMatch.groupValues[1].trim().trimEnd('.', ',', '!')
            val app = knownApps[target.lowercase(Locale.ROOT)]
            if (app != null) return VoiceAction.OpenApp(app.first, app.second)
            val url = when {
                target.startsWith("www.", true) -> "https://$target"
                target.startsWith("http://", true) || target.startsWith("https://", true) -> target
                target.contains('.') && !target.any(Char::isWhitespace) -> "https://$target"
                else -> target
            }
            if (url.looksLikeWebUrl()) return VoiceAction.OpenUrl(url)
            return null
        }

        val callMatch = Regex("^(?:please\\s+)?call\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(text)
        if (callMatch != null) {
            val target = callMatch.groupValues[1].trim().trimEnd('.', ',', '!')
            if (target.isBlank() || Regex("\\b(today|tomorrow|tonight|at|on|next)\\b", RegexOption.IGNORE_CASE).containsMatchIn(target)) {
                return null
            }
            val digits = target.count(Char::isDigit)
            if (digits in 3..18 && phonePattern.matches(target)) return VoiceAction.Call("Phone number", target)
            if (target.length <= 100) return VoiceAction.Call(target, "")
        }
        return null
    }

    private fun String.looksLikeWebUrl(): Boolean = try {
        val parsed = URI(this)
        parsed.scheme?.lowercase() in setOf("http", "https") && !parsed.host.isNullOrBlank()
    } catch (_: Exception) {
        false
    }
}

