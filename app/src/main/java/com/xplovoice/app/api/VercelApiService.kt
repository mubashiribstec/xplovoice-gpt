package com.xplovoice.app.api

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Url

/** OpenAI-compatible interface for the Vercel AI Gateway */
interface VercelApiService {

    /**
     * List available models.
     * Always call this before picking a model — the free tier blocks some models with 403.
     * Pass the full URL explicitly; Retrofit ignores Kotlin default parameter values on interfaces.
     */
    @GET
    suspend fun listModels(
        @Url url: String,
        @Header("Authorization") bearer: String
    ): ModelListResponse

    @POST
    suspend fun chatCompletion(
        @Url url: String,
        @Header("Authorization") bearer: String,
        @Body request: ChatRequest
    ): ChatResponse
}

data class ModelListResponse(val data: List<ModelInfo>)
data class ModelInfo(val id: String, val owned_by: String? = null)

data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.1,
    val max_tokens: Int = 512
)

data class ChatMessage(val role: String, val content: String)

data class ChatResponse(val choices: List<Choice>)
data class Choice(val message: ChatMessage)
