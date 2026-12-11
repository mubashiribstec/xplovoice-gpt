package com.xplovoice.app.api

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * A foreground-screen, full-duplex Deepgram Voice Agent session.
 * This provides live voice conversation in XploVoice; it does not attach to
 * cellular call audio, which Android does not expose to ordinary applications.
 */
class DeepgramAgentSession(
    context: Context,
    private val apiKey: String,
    private val onEvent: (Event) -> Unit
) {
    data class Event(
        val status: String,
        val role: String? = null,
        val text: String? = null,
        val terminal: Boolean = false
    )

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val active = AtomicBoolean(false)
    private val audioReady = AtomicBoolean(false)
    private val userSpeaking = AtomicBoolean(false)
    private val playbackQueue = ArrayBlockingQueue<ByteArray>(24)
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    @Volatile private var socket: WebSocket? = null
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var player: AudioTrack? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    @Volatile private var previousSpeakerphoneOn = false
    @Volatile private var audioModeChanged = false

    fun start() {
        if (apiKey.isBlank() || !active.compareAndSet(false, true)) return
        emit(Event("Connecting to Deepgram…"))
        val request = Request.Builder()
            .url(AGENT_URL)
            .header("Authorization", "Token $apiKey")
            .build()
        socket = client.newWebSocket(request, listener)
    }

    fun stop() {
        stopWith(Event("Live voice chat ended"))
    }

    private fun stopWith(finalEvent: Event) {
        if (!active.getAndSet(false)) return
        audioReady.set(false)
        socket?.close(1000, "User ended voice chat")
        socket = null
        releaseAudio()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
        emitTerminal(finalEvent.copy(terminal = true))
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            emit(Event("Connected. Waiting for the agent…"))
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val message = JSONObject(text)
                when (message.optString("type")) {
                    "Welcome" -> webSocket.send(settingsMessage())
                    "SettingsApplied" -> {
                        emit(Event("Listening. You can interrupt me while I speak."))
                        beginAudio()
                    }
                    "UserStartedSpeaking" -> {
                        userSpeaking.set(true)
                        interruptPlayback()
                    }
                    "AgentThinking" -> {
                        userSpeaking.set(false)
                        emit(Event("Thinking…"))
                    }
                    "AgentStartedSpeaking" -> emit(Event("Speaking…"))
                    "AgentAudioDone" -> emit(Event("Listening…"))
                    "ConversationText" -> {
                        val content = message.optString("content").trim()
                        if (content.isNotEmpty()) {
                            emit(Event("Live voice chat", message.optString("role"), content))
                        }
                    }
                    "Error" -> emit(Event("Deepgram error: ${message.optString("description", "please try again")}"))
                    "Warning" -> emit(Event("Deepgram notice: ${message.optString("description", "check your voice settings")}"))
                }
            } catch (_: Exception) {
                emit(Event("Couldn't read the response from Deepgram."))
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (active.get() && audioReady.get() && !userSpeaking.get()) {
                val frame = bytes.toByteArray()
                if (!playbackQueue.offer(frame)) {
                    playbackQueue.poll()
                    playbackQueue.offer(frame)
                }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (active.get()) {
                stopWith(Event(response?.let { "Deepgram connection failed (HTTP ${it.code})." }
                    ?: "Deepgram connection failed. Check your internet and API key."))
            }
        }
    }

    private fun settingsMessage(): String = JSONObject().apply {
        put("type", "Settings")
        put("audio", JSONObject().apply {
            put("input", JSONObject().apply {
                put("encoding", "linear16")
                put("sample_rate", INPUT_SAMPLE_RATE)
            })
            put("output", JSONObject().apply {
                put("encoding", "linear16")
                put("sample_rate", OUTPUT_SAMPLE_RATE)
                put("container", "none")
            })
        })
        put("agent", JSONObject().apply {
            put("language", "en")
            put("listen", JSONObject().put("provider", JSONObject()
                .put("type", "deepgram").put("model", "nova-3")))
            put("think", JSONObject().put("provider", JSONObject()
                .put("type", "open_ai")
                .put("model", "gpt-4o-mini"))
                .put("prompt", AGENT_INSTRUCTIONS))
            put("speak", JSONObject().put("provider", JSONObject()
                .put("type", "deepgram")
                .put("version", "v2")
                .put("model", "aura-2-thalia-en")))
        })
    }.toString()

    private fun beginAudio() {
        if (!active.get() || !audioReady.compareAndSet(false, true)) return
        thread(name = "xplo-agent-audio") {
            try {
                prepareAudio()
                captureMicrophone()
            } catch (_: SecurityException) {
                stopWith(Event("Microphone access was removed. Voice chat stopped."))
            } catch (_: Exception) {
                if (active.get()) {
                    stopWith(Event("Audio could not start on this device."))
                }
            }
        }
        thread(name = "xplo-agent-playback") { playAgentAudio() }
    }

    private fun prepareAudio() {
        val inputMin = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val outputMin = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        require(inputMin > 0 && outputMin > 0) { "Audio format unavailable" }

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(INPUT_SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val audioRecord = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(maxOf(inputMin * 2, INPUT_BUFFER_BYTES))
            .build()
        recorder = audioRecord
        val playbackFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(OUTPUT_SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val audioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build())
                .setAudioFormat(playbackFormat)
                .setBufferSizeInBytes(maxOf(outputMin * 2, OUTPUT_BUFFER_BYTES))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (error: Exception) {
            try { audioRecord.release() } catch (_: Exception) { }
            recorder = null
            throw error
        }

        previousAudioMode = audioManager.mode
        @Suppress("DEPRECATION")
        run { previousSpeakerphoneOn = audioManager.isSpeakerphoneOn }
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioModeChanged = true
        @Suppress("DEPRECATION")
        run { audioManager.isSpeakerphoneOn = true }
        player = audioTrack
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(audioRecord.audioSessionId)?.apply { enabled = true }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(audioRecord.audioSessionId)?.apply { enabled = true }
        }
        audioRecord.startRecording()
        audioTrack.play()
    }

    private fun captureMicrophone() {
        val buffer = ByteArray(INPUT_BUFFER_BYTES)
        while (active.get() && audioReady.get()) {
            val count = recorder?.read(buffer, 0, buffer.size) ?: break
            if (count > 0) {
                val frame = buffer.copyOf(count)
                if (socket?.send(ByteString.of(*frame)) != true) break
            }
        }
    }

    private fun playAgentAudio() {
        while (active.get() && audioReady.get()) {
            val frame = playbackQueue.poll(250, TimeUnit.MILLISECONDS) ?: continue
            val track = player ?: break
            track.write(frame, 0, frame.size, AudioTrack.WRITE_BLOCKING)
        }
    }

    private fun interruptPlayback() {
        playbackQueue.clear()
        try {
            player?.pause()
            player?.flush()
            player?.play()
        } catch (_: IllegalStateException) {
            // A barge-in can race audio teardown.
        }
    }

    private fun releaseAudio() {
        audioReady.set(false)
        playbackQueue.clear()
        try { recorder?.stop() } catch (_: Exception) { }
        try { recorder?.release() } catch (_: Exception) { }
        try { player?.pause() } catch (_: Exception) { }
        try { player?.flush() } catch (_: Exception) { }
        try { player?.release() } catch (_: Exception) { }
        try { echoCanceler?.release() } catch (_: Exception) { }
        try { noiseSuppressor?.release() } catch (_: Exception) { }
        recorder = null
        player = null
        echoCanceler = null
        noiseSuppressor = null
        if (audioModeChanged) {
            @Suppress("DEPRECATION")
            run { audioManager.isSpeakerphoneOn = previousSpeakerphoneOn }
            audioManager.mode = previousAudioMode
            audioModeChanged = false
        }
    }

    private fun emit(event: Event) {
        main.post { if (active.get()) onEvent(event) }
    }

    private fun emitTerminal(event: Event) {
        main.post { onEvent(event) }
    }

    companion object {
        private const val AGENT_URL = "wss://agent.deepgram.com/v1/agent/converse"
        private const val INPUT_SAMPLE_RATE = 16_000
        private const val OUTPUT_SAMPLE_RATE = 24_000
        private const val INPUT_BUFFER_BYTES = 3_200
        private const val OUTPUT_BUFFER_BYTES = 4_800
        private const val AGENT_INSTRUCTIONS = """You are XploVoice, Mubashir's personal voice assistant. Speak in short, clear replies and ask one question at a time. Never invent facts or claim you completed an action on the phone. If asked to place a call or control the phone, explain that the user can end this conversation and use XploVoice's confirmed command mode. Do not ask for passwords or API keys. This is a private voice conversation with an AI assistant."""
    }
}

