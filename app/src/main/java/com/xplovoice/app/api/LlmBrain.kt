package com.xplovoice.app.api

import android.util.Log
import com.google.gson.Gson
import com.xplovoice.app.data.local.KeyStore
import com.xplovoice.app.model.VoiceAction
import com.xplovoice.app.util.ActionParser
import com.xplovoice.app.util.OfflineCommandParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The phone-control brain.
 * Sends the owner's transcribed command to Vercel (primary) or Gemini (fallback)
 * and returns a typed VoiceAction.  NEVER lets the LLM free-write an action.
 */
@Singleton
class LlmBrain @Inject constructor(
    private val vercel: VercelApiService,
    private val gemini: GeminiApiService,
    private val keyStore: KeyStore,
    private val gson: Gson
) {
    companion object {
        private const val TAG = "LlmBrain"
        private const val DEFAULT_MODEL = "openai/gpt-oss-120b"
        private const val GEMINI_MODEL  = "gemini-3.5-flash-lite"
        // Cache TTL: re-fetch model list every 30 minutes
        private const val MODEL_CACHE_TTL_MS = 30 * 60 * 1000L
        private const val MAX_MODEL_ATTEMPTS = 5

        private val SYSTEM_PROMPT = """
You are XploVoice, a phone assistant. The owner speaks a command. You must respond with ONLY valid JSON matching this schema — no explanation, no markdown, no extra text:

{
  "action": "<one of: call | schedule_call | open_app | open_url | search | remind | remember | learn_correction | unclear>",
  "contact_name": "<string or null>",
  "phone_number": "<string or null>",
  "time_ms": <unix epoch ms or null>,
  "purpose": "<string or null>",
  "package_name": "<Android package name or null>",
  "app_label": "<display name or null>",
  "url": "<full URL or null>",
  "query": "<search query or null>",
  "message": "<reminder message or null>",
  "memory_key": "<short name for a fact to remember or null>",
  "memory_value": "<fact to remember or null>",
  "incorrect_phrase": "<exact phrase to replace or null>",
  "correct_phrase": "<phrase to use instead or null>",
  "clarifying_question": "<ask the owner this if unclear, or null>"
}

Rules:
- Never invent a contact or phone number. Leave phone_number null if you don't know it; the app resolves it from contacts.
- A spoken transcript may contain recognition errors. Correct ordinary wording using context, but never guess a contact, phone number, time, or irreversible intent. If the correction could change who, when, or what action the owner meant, ask a short clarifying question.
- For 'search', set query to the search terms only.
- For 'open_url', include the full URL including scheme.
- For common apps: Chrome = com.android.chrome, WhatsApp = com.whatsapp, YouTube = com.google.android.youtube, Facebook = com.facebook.katana, Gmail = com.google.android.gm, Settings = com.android.settings.
- Use 'remember' only when the owner explicitly asks you to remember a fact or preference. Keep the key short and the value faithful to the owner's words; never infer personal facts.
- Use 'learn_correction' only for an explicit correction such as "when I say X, I mean Y". Put the exact phrase in incorrect_phrase and the intended phrase in correct_phrase.
- The app cannot read email contents or post videos inside other apps. For those requests, return 'unclear' and plainly say that it can open the requested app but cannot read or post within it.
- If an action needs a time and the owner did not give a clear future time, ask instead of inventing one.
- If the command is ambiguous, use action="unclear" and ask a short clarifying question.
- Never output anything outside the JSON object.
        """.trimIndent()
    }

    // Cached model id to avoid an extra HTTP call on every command
    @Volatile private var cachedModels: List<String>? = null
    @Volatile private var cacheTimestampMs: Long = 0L

    suspend fun understand(command: String): VoiceAction = withContext(Dispatchers.IO) {
        OfflineCommandParser.parse(command)?.let { return@withContext it }
        if (!keyStore.hasVercelKey() && !keyStore.hasGeminiKey()) {
            val missing = keyStore.missingKeyNames().joinToString(" or ")
            return@withContext VoiceAction.MissingKey(
                missing,
                "I can open familiar apps and websites, search Google, call a saved contact, and set a relative reminder without a key. For other commands, add $missing in Settings → API Keys."
            )
        }

        // Try Vercel first
        if (keyStore.hasVercelKey()) {
            for (model in resolveModels()) {
                try {
                    val response = vercel.chatCompletion(
                        url = "https://ai-gateway.vercel.sh/v1/chat/completions",
                        bearer = "Bearer ${keyStore.vercelKey}",
                        request = ChatRequest(
                            model = model,
                            messages = listOf(
                                ChatMessage("system", SYSTEM_PROMPT),
                                ChatMessage("user", command)
                            )
                        )
                    )
                    val json = response.choices.firstOrNull()?.message?.content ?: ""
                    return@withContext ActionParser.parse(json, gson)
                } catch (e: retrofit2.HttpException) {
                    if (e.code() == 403) {
                        Log.w(TAG, "Vercel model is restricted; trying another listed model")
                        continue
                    }
                    Log.w(TAG, "Vercel request failed with HTTP ${e.code()}")
                    break
                } catch (_: Exception) {
                    Log.w(TAG, "Vercel request failed; trying fallback")
                    break
                }
            }
        }

        // Fallback: Gemini
        if (keyStore.hasGeminiKey()) {
            try {
                val response = gemini.generateContent(
                    model = GEMINI_MODEL,
                    apiKey = keyStore.geminiKey,
                    request = GeminiRequest(
                        contents = listOf(
                            GeminiContent(listOf(GeminiPart("$SYSTEM_PROMPT\n\nOwner command: $command")))
                        )
                    )
                )
                val json = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: ""
                return@withContext ActionParser.parse(json, gson)
            } catch (e: Exception) {
                Log.w(TAG, "Gemini request failed")
            }
        }

        VoiceAction.Unclear("I could not reach my AI service. Please check your connection.")
    }

    /** Fetch the live model catalog and cache a short list of likely open-weight models. */
    private suspend fun resolveModels(): List<String> {
        val now = System.currentTimeMillis()
        cachedModels?.let { if (now - cacheTimestampMs < MODEL_CACHE_TTL_MS) return it }
        return try {
            val models = vercel.listModels(
                url    = "https://ai-gateway.vercel.sh/v1/models",
                bearer = "Bearer ${keyStore.vercelKey}"
            )
            val ids = models.data.map { it.id }
            val openWeightHints = listOf(
                "gpt-oss", "llama", "qwen", "deepseek", "gemma", "mistral",
                "phi", "nemotron", "olmo", "granite"
            )
            val candidates = buildList {
                if (DEFAULT_MODEL in ids) add(DEFAULT_MODEL)
                addAll(ids.filter { id ->
                    id.contains('/') && openWeightHints.any { hint ->
                        id.substringAfter('/').contains(hint, ignoreCase = true)
                    }
                })
                if (isEmpty()) addAll(ids.filter { it.contains('/') }.take(5))
            }
            val chosen = candidates.distinct().take(MAX_MODEL_ATTEMPTS)
            cachedModels = chosen
            cacheTimestampMs = now
            chosen
        } catch (e: Exception) {
            Log.w(TAG, "Could not fetch Vercel model catalog")
            cachedModels ?: listOf(DEFAULT_MODEL)
        }
    }
}

