package com.xplovoice.app.ui.home

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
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
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.xplovoice.app.R
import com.xplovoice.app.databinding.FragmentHomeBinding
import com.xplovoice.app.model.VoiceAction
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

    private var recognizer: SpeechRecognizer? = null
    private var rippleAnimator: ObjectAnimator? = null
    private var confirmSheetShowing = false
    private var pendingCallNumber: String? = null
    private var pendingContactsCommand: String? = null
    private var contactsRequestInFlight = false
    private var pendingReminder: VoiceAction.Remind? = null

    // Modern permission request — no deprecated onRequestPermissionsResult
    private val requestAudioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening()
        else showError("Microphone permission is needed for voice commands.")
    }

    private val requestCallPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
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
                tts.speak(state.text)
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
        when (viewModel.uiState.value) {
            is HomeUiState.Listening -> stopListening()
            is HomeUiState.Processing -> { /* ignore tap during processing */ }
            else -> startListening()
        }
    }

    private fun startListening() {
        if (!hasAudioPermission()) {
            requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(requireContext())) {
            showError("Speech recognition service is not available on this device.")
            return
        }
        confirmSheetShowing = false
        viewModel.setListening()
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
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                viewModel.onTranscript(text)
            }
            override fun onPartialResults(partial: Bundle?) {}
            override fun onEvent(type: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        recognizer?.startListening(intent)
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
                val ok = executor.openApp(action.packageName)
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
            CommandExecutor.CallResult.STARTED -> Unit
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
            if (!notificationsAllowed) {
                showError("Reminder saved, but alerts are blocked. Turn on XploVoice notifications in Settings.")
            }
        } catch (_: Exception) {
            showError("I couldn't save that reminder. Check exact alarm access and try again.")
        }
    }

    private fun openDialerForConfirmedCall(number: String) {
        try {
            executor.openDialer(number)
            showError("The number is ready in your dialer. Tap Call to place it.")
        } catch (_: Exception) {
            showError("Could not open the phone app. Check that a dialer is installed.")
        }
    }

    private fun showError(message: String) {
        binding.cardResult.visibility = View.VISIBLE
        binding.tvResultText.text = message
        tts.speak(message)
        binding.tvMicStatus.setText(R.string.tap_to_speak)
    }

    private fun confirmTitle(action: VoiceAction): String = when (action) {
        is VoiceAction.Call         -> getString(R.string.confirm_call_title, action.contactName)
        is VoiceAction.ScheduleCall -> getString(R.string.confirm_schedule_title, action.contactName)
        is VoiceAction.OpenApp      -> "Open ${action.appLabel}?"
        is VoiceAction.OpenUrl      -> "Open URL?"
        is VoiceAction.Search       -> "Search Google for \"${action.query}\"?"
        is VoiceAction.Remind       -> "Set reminder: \"${action.message}\"?"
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

    override fun onPause() {
        super.onPause()
        // Stop listening if the fragment goes to background
        if (viewModel.uiState.value is HomeUiState.Listening) stopListening()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        recognizer?.destroy()
        recognizer = null
        stopRipple()
        _binding = null
    }
}
