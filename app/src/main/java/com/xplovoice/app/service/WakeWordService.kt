package com.xplovoice.app.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.xplovoice.app.R
import com.xplovoice.app.XploVoiceApp
import com.xplovoice.app.ui.MainActivity
import java.util.Locale

/**
 * Optional, visible wake-word mode. It uses Android's on-device recognizer only.
 * Android does not expose the system low-power hotword engine to ordinary apps.
 */
class WakeWordService : Service() {

    private var recognizer: SpeechRecognizer? = null
    private var started = false
    private var paused = false
    private var wakeDetected = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putBoolean(PREF_WAKE_ACTIVE, false)
                    .apply()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                if (started) pauseWakeListening() else stopSelf()
            }
            ACTION_START -> startWakeListening()
            ACTION_RESUME -> startWakeListening()
            null -> {
                val enabled = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .getBoolean(PREF_WAKE_ACTIVE, false)
                if (enabled) startWakeListening() else stopSelf()
            }
            else -> stopSelf()
        }
        return if (getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getBoolean(PREF_WAKE_ACTIVE, false)
        ) START_STICKY else START_NOT_STICKY
    }

    private fun startWakeListening() {
        if (started) {
            if (paused) {
                paused = false
                wakeDetected = false
                startRecognition()
                getSystemService(android.app.NotificationManager::class.java)
                    ?.notify(NOTIFICATION_ID, buildNotification(active = true))
            }
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        ) {
            disableWakePreference()
            stopSelf()
            return
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            disableWakePreference()
            stopSelf()
            return
        }

        try {
            startForeground(NOTIFICATION_ID, buildNotification(active = true))
            started = true
            paused = false
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this).apply {
                setRecognitionListener(listener)
            }
            startRecognition()
        } catch (_: Exception) {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putBoolean(PREF_WAKE_ACTIVE, false)
                .apply()
            stopSelf()
        }
    }

    private fun pauseWakeListening() {
        if (!started || paused) return
        paused = true
        mainThreadHandler.removeCallbacksAndMessages(null)
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
            // Teardown can race with an Android speech callback.
        }
        recognizer = null
        getSystemService(android.app.NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(active = false, paused = true))
    }

    private fun disableWakePreference() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putBoolean(PREF_WAKE_ACTIVE, false)
            .apply()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (partialResults.hasWakePhrase()) onWakeDetected()
        }

        override fun onResults(results: Bundle?) {
            if (results.hasWakePhrase()) onWakeDetected() else scheduleRecognitionRestart()
        }

        override fun onError(error: Int) {
            if (paused) return
            if (!wakeDetected && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                scheduleRecognitionRestart()
            } else {
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                        .putBoolean(PREF_WAKE_ACTIVE, false)
                        .apply()
                }
                stopSelf()
            }
        }
    }

    private fun Bundle?.hasWakePhrase(): Boolean {
        val phrases = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        return phrases.any { text ->
            val normalized = text.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9 ]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            normalized.split(' ').any { it in WAKE_WORD_VARIANTS } ||
                normalized.contains("x plow") ||
                normalized.contains("ex plow") ||
                normalized.contains("x flow")
        }
    }

    private fun startRecognition() {
        if (wakeDetected || paused || !started) return
        try {
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer?.startListening(request)
        } catch (_: Exception) {
            scheduleRecognitionRestart()
        }
    }

    private fun scheduleRecognitionRestart() {
        if (!wakeDetected && !paused) {
            mainThreadHandler.postDelayed({ startRecognition() }, RESTART_DELAY_MS)
        }
    }

    private fun onWakeDetected() {
        if (wakeDetected) return
        wakeDetected = true
        pauseWakeListening()
        sendBroadcast(Intent(ACTION_WAKE_DETECTED).setPackage(packageName))

        val notificationManager = getSystemService(android.app.NotificationManager::class.java)
        notificationManager?.notify(NOTIFICATION_ID, buildNotification(active = false, paused = true))

        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (power?.isInteractive == true && keyguard?.isKeyguardLocked != true) {
            try {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(EXTRA_WAKE_DETECTED, true)
                    }
                )
            } catch (_: Exception) {
                // The notification remains available if Android blocks background launches.
            }
        }
    }

    private fun buildNotification(active: Boolean, paused: Boolean = false): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (wakeDetected) putExtra(EXTRA_WAKE_DETECTED, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, XploVoiceApp.CHANNEL_WAKE_WORD)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(
                getString(
                    when {
                        active -> R.string.wake_word_notification_active
                        paused -> R.string.wake_word_notification_paused
                        else -> R.string.wake_word_notification_detected
                    }
                )
            )
            .setContentIntent(openApp)
            .setOnlyAlertOnce(true)
            .setOngoing(active || paused)
            .setAutoCancel(!active && !paused)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (active || paused) {
            val stop = PendingIntent.getService(
                this,
                1,
                Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_close, getString(R.string.wake_word_stop), stop)
        }
        return builder.build()
    }

    override fun onDestroy() {
        mainThreadHandler.removeCallbacksAndMessages(null)
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
            // Service teardown should always complete.
        }
        recognizer = null
        started = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private val mainThreadHandler by lazy { android.os.Handler(mainLooper) }

    companion object {
        const val ACTION_START = "com.xplovoice.app.action.START_WAKE_WORD"
        const val ACTION_STOP = "com.xplovoice.app.action.STOP_WAKE_WORD"
        const val ACTION_PAUSE = "com.xplovoice.app.action.PAUSE_WAKE_WORD"
        const val ACTION_RESUME = "com.xplovoice.app.action.RESUME_WAKE_WORD"
        const val ACTION_WAKE_DETECTED = "com.xplovoice.app.action.WAKE_DETECTED"
        const val EXTRA_WAKE_DETECTED = "wake_detected"
        const val PREFS_NAME = "xplovoice_prefs"
        const val PREF_WAKE_ACTIVE = "wake_word_enabled"
        private const val NOTIFICATION_ID = 2101
        private const val RESTART_DELAY_MS = 350L
        private val WAKE_WORD_VARIANTS = setOf("xplo", "explo")
    }
}
