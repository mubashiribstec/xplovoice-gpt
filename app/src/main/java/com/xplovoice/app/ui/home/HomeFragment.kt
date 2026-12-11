package com.xplovoice.app.ui.home

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.xplovoice.app.R
import com.xplovoice.app.api.DeepgramAgentSession
import com.xplovoice.app.data.local.KeyStore
import com.xplovoice.app.databinding.FragmentHomeBinding
import com.xplovoice.app.model.VoiceAction
import com.xplovoice.app.service.WakeWordService
import com.xplovoice.app.util.AlarmScheduler
import com.xplovoice.app.util.CommandExecutor
import com.xplovoice.app.util.TtsHelper
import com.xplovoice.app.viewmodel.HomeUiState
import com.xplovoice.app.viewmodel.HomeViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.*
import javax.inject.Inject

@AndroidEntryPoint
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HomeViewModel by viewModels()

    @Inject lateinit var tts: TtsHelper
    @Inject lateinit var executor: CommandExecutor
    @Inject lateinit var alarmScheduler: AlarmScheduler
    @Inject lateinit var keyStore: KeyStore

    private var recognizer: SpeechRecognizer? = null
    private var rippleAnimator: ObjectAnimator? = null
    private var confirmSheetShowing = false
    private var pendingCallNumber: String? = null
    private var pendingScheduledCall: VoiceAction.ScheduleCall? = null
    private var pendingContactsCommand: String? = null
    private var contactsRequestInFlight = false
    private var pendingReminder: VoiceAction.Remind? = null
    private var pendingDeepgramPermission = false
    private var deepgramAgent: DeepgramAgentSession? = null
    private var wakeReceiverRegistered = false

    private val wakeWordReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WakeWordService.ACTION_WAKE_DETECTED) {
                binding.root.post { startListening() }
            }
        }
    }

    // Modern permission request — no deprecated onRequestPermissionsResult
    private val requestAudioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingDeepgramPermission) {
            pendingDeepgramPermission = false
            startDeepgramAgent()
        } else if (granted) startListening()
        else showError("Microphone permission is needed for voice commands.")
    }

    private val requestCallPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val scheduledCall = pendingScheduledCall
        pendingScheduledCall = null
        if (scheduledCall != null) {
            if (granted) viewModel.onConfirmed(scheduledCall)
            else showError("I did not schedule the call. Allow Phone permission if you want XploVoice to place it automatically.")
            return@registerForActivityResult
        }
        val number = pendingCallNumber ?: return@registerForActivityResult
        pendingCallNumber = null
        if (granted) placeConfirmedCall(number) else openDialerForConfirmedCall(number)
    }

    private val requestContactsPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val command = pendingContactsCommand
        pendingContactsCommand = null
        contactsRequestInFlight = false
        if (command == null) return@registerForActivityResult
        if (granted) viewModel.onTranscript(command)
        else showError("Contacts access was declined. You can try again or say a phone number.")
    }

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val reminder = pendingReminder ?: return@registerForActivityResult
        pendingReminder = null
        scheduleReminder(reminder, notificationsAllowed = granted)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setGreeting()

        binding.btnMic.setOnClickListener { handleMicTap() }
        binding.btnAgent.setOnClickListener { handleDeepgramTap() }
        binding.btnSettings.setOnClickListener {
            findNavController().navigate(R.id.settingsFragment)
        }

        childFragmentManager.setFragmentResultListener(
            ConfirmBottomSheet.RESULT_KEY,
            viewLifecycleOwner
        ) { _, result ->
            confirmSheetShowing = false
            val pending = viewModel.uiState.value as? HomeUiState.AwaitingConfirmation
                ?: return@setFragmentResultListener
            if (result.getBoolean(ConfirmBottomSheet.RESULT_CONFIRMED)) {
                if (pending.action is VoiceAction.ScheduleCall &&
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CALL_PHONE) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    pendingScheduledCall = pending.action
                    requestCallPermission.launch(Manifest.permission.CALL_PHONE)
                    return@setFragmentResultListener
                }
                viewModel.onConfirmed(pending.action)
                executeConfirmedAction(pending.action)
            } else {
                viewModel.onCancelled()
            }
        }

        // Tap the result card to dismiss it
        binding.cardResult.setOnClickListener {
            binding.cardResult.visibility = View.GONE
            viewModel.reset()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> render(state) }
            }
        }
    }

    private fun render(state: HomeUiState) {
        when (state) {
            is HomeUiState.Idle -> {
                stopRipple()
                setMicIdle()
                binding.cardWelcome.visibility = View.VISIBLE
                binding.tvMicStatus.setText(R.string.tap_to_speak)
                binding.cardResult.visibility = View.GONE
                resumeWakeWordIfEnabled()
            }
            is HomeUiState.Listening -> {
                binding.cardWelcome.visibility = View.GONE
                setMicListening()
                binding.tvMicStatus.setText(R.string.listening)
                startRipple()
            }
            is HomeUiState.Processing -> {
                binding.cardWelcome.visibility = View.GONE
                stopRipple()
                setMicProcessing()
                binding.tvMicStatus.setText(R.string.processing)
                state.transcript?.let { binding.tvSubtitle.text = it }
            }
            is HomeUiState.RequestContactsPermission -> {
                binding.cardWelcome.visibility = View.GONE
                if (!contactsRequestInFlight) {
                    contactsRequestInFlight = true
                    pendingContactsCommand = state.command
                    androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle("Allow contact matching?")
                        .setMessage("XploVoice uses Contacts to find the number you named. It will read the name and number back and wait for your confirmation before calling.")
                        .setNegativeButton("Not now") { _, _ ->
                            val command = pendingContactsCommand
                            pendingContactsCommand = null
                            contactsRequestInFlight = false
                            if (command != null) showError("Contacts access is needed to call someone by name. You can say a phone number instead.")
                        }
                        .setPositiveButton("Continue") { _, _ ->
                            requestContactsPermission.launch(Manifest.permission.READ_CONTACTS)
                        }
                        .setOnCancelListener {
                            pendingContactsCommand = null
                            contactsRequestInFlight = false
                            viewModel.onCancelled()
                        }
                        .show()
                }
            }
            is HomeUiState.AwaitingConfirmation -> {
                binding.cardWelcome.visibility = View.GONE
                stopRipple()
                setMicIdle()
                // Guard against double-showing the sheet (state can replay on recompose)
                if (!confirmSheetShowing) {
                    confirmSheetShowing = true
                    tts.speak(state.spokenHint)
                    showConfirmSheet(state.action, state.spokenHint)
                }
            }
            is HomeUiState.ShowResult -> {
                binding.cardWelcome.visibility = View.GONE
                setMicIdle()
                binding.cardResult.visibility = View.VISIBLE
                binding.tvResultText.text = state.text
                tts.speak(state.text) { resumeWakeWordIfEnabled() }
                binding.tvMicStatus.setText(R.string.tap_to_speak)
            }
            is HomeUiState.Error -> {
                binding.cardWelcome.visibility = View.GONE
                stopRipple()
                setMicIdle()
                showError(state.message)
            }
        }
    }

    private fun handleMicTap() {
        if (deepgramAgent != null) {
            stopDeepgramAgent()
            return
        }
        when (viewModel.uiState.value) {
            is HomeUiState.Listening -> stopListening()
            is HomeUiState.Processing -> {
                tts.stop()
                viewModel.cancelProcessing()
            }
            else -> startListening()
        }
    }

    private fun handleDeepgramTap() {
        if (deepgramAgent != null) {
            stopDeepgramAgent()
            return
        }
        if (!keyStore.hasDeepgramKey()) {
            androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle("Connect Deepgram")
                .setMessage("Add your Deepgram API key in Settings to start a live voice chat. This chat is not connected to a cellular phone call.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open Settings") { _, _ ->
                    findNavController().navigate(R.id.settingsFragment)
                }
                .show()
            return
        }
        if (!hasAudioPermission()) {
            pendingDeepgramPermission = true
            requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startDeepgramAgent()
    }

    private fun startDeepgramAgent() {
        if (deepgramAgent != null) return
        pauseWakeWordForCommand()
        tts.stop()
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        viewModel.cancelProcessing()
        binding.cardWelcome.visibility = View.GONE
        binding.cardResult.visibility = View.VISIBLE
        binding.tvResultLabel.text = "LIVE VOICE CHAT"
        binding.tvResultText.text = "Connecting securely to Deepgram…"
        binding.btnAgent.setText(R.string.end_live_voice_chat)
        deepgramAgent = DeepgramAgentSession(
            requireContext(),
            keyStore.deepgramKey
        ) { event ->
            if (_binding != null) {
                binding.tvMicStatus.text = event.status
                if (event.text != null) {
                    val speaker = if (event.role.equals("user", ignoreCase = true)) "You" else "XploVoice"
                    binding.cardResult.visibility = View.VISIBLE
                    binding.tvResultLabel.text = "LIVE VOICE CHAT · $speaker"
                    binding.tvResultText.text = event.text
                }
                if (event.terminal) finishDeepgramUi()
            }
        }.also { it.start() }
    }

    private fun stopDeepgramAgent() {
        deepgramAgent?.stop()
        deepgramAgent = null
        finishDeepgramUi()
    }

    private fun finishDeepgramUi() {
        deepgramAgent = null
        binding.btnAgent.setText(R.string.live_voice_chat)
        binding.tvMicStatus.setText(R.string.tap_to_speak)
        if (binding.tvResultLabel.text.startsWith("LIVE VOICE CHAT")) {
            binding.tvResultLabel.text = "Result"
        }
        resumeWakeWordIfEnabled()
    }

    private fun startListening() {
        if (deepgramAgent != null) return
        if (viewModel.uiState.value is HomeUiState.Listening) return
        val wakeWordEnabled = isWakeWordEnabled()
        if (wakeWordEnabled) pauseWakeWordForCommand()
        tts.stop()
        binding.tvSubtitle.text = "Speak now. I’ll show what I hear here."
        if (!hasAudioPermission()) {
            requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(requireContext())) {
            showError("Speech recognition service is not available on this device.")
            return
        }
        confirmSheetShowing = false
        if (viewModel.uiState.value is HomeUiState.Processing) viewModel.cancelProcessing()
        viewModel.setListening()
        if (wakeWordEnabled) {
            binding.root.postDelayed({
                if (viewModel.uiState.value is HomeUiState.Listening) createAndStartSpeechRecognizer()
            }, WAKE_WORD_PAUSE_DELAY_MS)
        } else {
            createAndStartSpeechRecognizer()
        }
    }

    private fun createAndStartSpeechRecognizer() {
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(requireContext())
            recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { /* listening already shown */ }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float)  {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                // Show processing while we wait for results
                viewModel.setProcessing()
            }
            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH        -> "Didn't catch that — please try again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT  -> "No speech detected."
                    SpeechRecognizer.ERROR_NETWORK         -> "No internet connection."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed."
                    else -> "Speech error ($error). Please try again."
                }
                viewModel.showError(msg)
            }
            override fun onResults(results: Bundle?) {
                val candidates = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    .orEmpty()
                val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                val bestIndex = candidates.indices.maxByOrNull { index ->
                    scores?.getOrNull(index)?.takeIf { it >= 0f } ?: if (index == 0) 0.5f else 0f
                } ?: 0
                val text = candidates.getOrNull(bestIndex).orEmpty()
                val confidence = scores?.getOrNull(bestIndex)?.takeIf { it >= 0f }
                viewModel.onTranscript(text, confidence)
            }
            override fun onPartialResults(partial: Bundle?) {
                val transcript = partial
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (transcript.isNotBlank()) binding.tvSubtitle.text = transcript
            }
            override fun onEvent(type: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, true)
            }
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            recognizer?.destroy()
            recognizer = null
            viewModel.showError("Speech recognition could not start. Check microphone access and try again.")
        }
    }

    private fun stopListening() {
        recognizer?.stopListening()
        viewModel.reset()
    }

    private fun showConfirmSheet(action: VoiceAction, hint: String) {
        val icon = when (action) {
            is VoiceAction.ScheduleCall -> "schedule"
            is VoiceAction.Search       -> "search"
            is VoiceAction.OpenApp,
            is VoiceAction.OpenUrl      -> "open"
            is VoiceAction.Remind       -> "remind"
            is VoiceAction.Remember,
            is VoiceAction.LearnCorrection -> "remember"
            else                        -> "call"
        }
        ConfirmBottomSheet.show(
            fragmentManager = childFragmentManager,
            title = confirmTitle(action),
            body  = hint,
            icon  = icon
        )
    }

    private fun executeConfirmedAction(action: VoiceAction) {
        try {
            when (action) {
            is VoiceAction.Call -> {
                if (ContextCompat.checkSelfPermission(
                        requireContext(), Manifest.permission.CALL_PHONE
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    placeConfirmedCall(action.phoneNumber)
                } else {
                    pendingCallNumber = action.phoneNumber
                    requestCallPermission.launch(Manifest.permission.CALL_PHONE)
                }
            }
            is VoiceAction.OpenApp -> {
                val ok = executor.openApp(action.packageName, action.appLabel)
                if (!ok) showError("${action.appLabel} is not installed on this phone.")
            }
            is VoiceAction.OpenUrl  -> executor.openUrl(action.url)
            is VoiceAction.Search   -> executor.openGoogleSearch(action.query)
            is VoiceAction.Remind   -> {
                if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                        requireContext(), Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingReminder = action
                    requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    scheduleReminder(action, notificationsAllowed = true)
                }
            }
                else -> {}
            }
        } catch (_: Exception) {
            showError("I couldn't complete that action. Check the app or system settings and try again.")
        }
    }

    private fun placeConfirmedCall(number: String) {
        when (executor.dial(number)) {
            CommandExecutor.CallResult.STARTED -> viewModel.showResult("Calling now.")
            CommandExecutor.CallResult.PERMISSION_REQUIRED -> openDialerForConfirmedCall(number)
        }
    }

    private fun scheduleReminder(reminder: VoiceAction.Remind, notificationsAllowed: Boolean) {
        try {
            alarmScheduler.scheduleReminder(
                id = System.currentTimeMillis(),
                message = reminder.message,
                timeMs = reminder.timeMs
            )
            val notificationsEnabled = notificationsAllowed &&
                NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()
            val notes = buildList {
                if (!alarmScheduler.canScheduleExactAlarms()) {
                    add("Android may deliver it late until Exact alarms is enabled in Settings.")
                }
                if (!notificationsEnabled) add("Turn on XploVoice notifications in Settings to see the alert.")
            }
            val suffix = if (notes.isEmpty()) "" else "\n${notes.joinToString("\n")}"
            val time = java.text.DateFormat.getDateTimeInstance()
                .format(java.util.Date(reminder.timeMs))
            viewModel.showResult("Reminder saved for $time.$suffix")
        } catch (_: Exception) {
            showError("I couldn't save that reminder. Check exact alarm access and try again.")
        }
    }

    private fun openDialerForConfirmedCall(number: String) {
        try {
            executor.openDialer(number)
            viewModel.showResult("The number is ready in your dialer. Tap Call to place it.")
        } catch (_: Exception) {
            showError("Could not open the phone app. Check that a dialer is installed.")
        }
    }

    private fun showError(message: String) {
        binding.cardResult.visibility = View.VISIBLE
        binding.tvResultText.text = message
        tts.speak(message) { resumeWakeWordIfEnabled() }
        binding.tvMicStatus.setText(R.string.tap_to_speak)
    }

    private fun confirmTitle(action: VoiceAction): String = when (action) {
        is VoiceAction.Call         -> getString(R.string.confirm_call_title, action.contactName)
        is VoiceAction.ScheduleCall -> getString(R.string.confirm_schedule_title, action.contactName)
        is VoiceAction.OpenApp      -> "Open ${action.appLabel}?"
        is VoiceAction.OpenUrl      -> "Open URL?"
        is VoiceAction.Search       -> "Search Google for \"${action.query}\"?"
        is VoiceAction.Remind       -> "Set reminder: \"${action.message}\"?"
        is VoiceAction.Remember     -> "Remember ${action.key}?"
        is VoiceAction.LearnCorrection -> "Save this correction?"
        else                        -> "Do this?"
    }

    // ── Mic button visual states ──────────────────────────────────────────────

    private fun setMicIdle() {
        binding.btnMic.setBackgroundResource(R.drawable.bg_mic_button)
        binding.btnMic.setImageResource(R.drawable.ic_mic)
    }

    private fun setMicListening() {
        binding.btnMic.setBackgroundResource(R.drawable.bg_mic_listening)
        binding.btnMic.setImageResource(R.drawable.ic_mic)
    }

    private fun setMicProcessing() {
        binding.btnMic.setBackgroundResource(R.drawable.bg_mic_button)
        binding.btnMic.setImageResource(R.drawable.ic_mic)
    }

    // ── Ripple animation ─────────────────────────────────────────────────────

    private fun startRipple() {
        binding.micRipple.visibility = View.VISIBLE
        rippleAnimator?.cancel()
        rippleAnimator = ObjectAnimator.ofPropertyValuesHolder(
            binding.micRipple,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.5f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.5f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.7f, 0f)
        ).apply {
            duration = 1000
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun stopRipple() {
        rippleAnimator?.cancel()
        rippleAnimator = null
        binding.micRipple.visibility = View.GONE
        binding.micRipple.alpha = 0f
        binding.micRipple.scaleX = 1f
        binding.micRipple.scaleY = 1f
    }

    // ── Greeting ─────────────────────────────────────────────────────────────

    private fun setGreeting() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        binding.tvGreeting.text = when {
            hour < 12 -> getString(R.string.greeting_morning)
            hour < 18 -> getString(R.string.greeting_afternoon)
            else       -> getString(R.string.greeting_evening)
        }
        // Set subtitle as a hint
        binding.tvSubtitle.text = "Tap the mic and speak a command"
    }

    private fun hasAudioPermission() = ContextCompat.checkSelfPermission(
        requireContext(), Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    private fun pauseWakeWordForCommand() {
        val context = context ?: return
        if (isWakeWordEnabled()) {
            try {
                context.startService(
                    Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE)
                )
            } catch (_: Exception) {
                // The normal mic button remains available if Android has already stopped the service.
            }
        }
    }

    private fun isWakeWordEnabled(): Boolean = context
        ?.getSharedPreferences(WakeWordService.PREFS_NAME, Context.MODE_PRIVATE)
        ?.getBoolean(WakeWordService.PREF_WAKE_ACTIVE, false) == true

    private fun resumeWakeWordIfEnabled() {
        val context = context ?: return
        if (!isAdded || !hasAudioPermission()) return
        val enabled = context.getSharedPreferences(WakeWordService.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(WakeWordService.PREF_WAKE_ACTIVE, false)
        if (enabled) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME)
                )
            } catch (_: Exception) {
                // Keep the user's preference; Android can block wake listening under system restrictions.
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (deepgramAgent != null) stopDeepgramAgent()
        // Stop listening if the fragment goes to background
        if (viewModel.uiState.value is HomeUiState.Listening) stopListening()
    }

    override fun onStart() {
        super.onStart()
        if (!wakeReceiverRegistered) {
            androidx.core.content.ContextCompat.registerReceiver(
                requireContext(),
                wakeWordReceiver,
                IntentFilter(WakeWordService.ACTION_WAKE_DETECTED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            wakeReceiverRegistered = true
        }
    }

    override fun onResume() {
        super.onResume()
        if (requireActivity().intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_DETECTED, false)) {
            requireActivity().intent.removeExtra(WakeWordService.EXTRA_WAKE_DETECTED)
            binding.root.post { startListening() }
        } else {
            resumeWakeWordIfEnabled()
        }
    }

    override fun onStop() {
        if (wakeReceiverRegistered) {
            requireContext().unregisterReceiver(wakeWordReceiver)
            wakeReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        deepgramAgent?.stop()
        deepgramAgent = null
        recognizer?.destroy()
        recognizer = null
        stopRipple()
        _binding = null
    }

    private companion object {
        const val WAKE_WORD_PAUSE_DELAY_MS = 250L
    }
}

