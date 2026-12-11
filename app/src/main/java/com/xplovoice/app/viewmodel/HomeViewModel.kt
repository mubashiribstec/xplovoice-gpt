package com.xplovoice.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplovoice.app.api.LlmBrain
import com.xplovoice.app.data.repository.MemoryRepository
import com.xplovoice.app.data.repository.ScheduleRepository
import com.xplovoice.app.model.VoiceAction
import com.xplovoice.app.util.ContactResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class HomeUiState {
    object Idle : HomeUiState()
    object Listening : HomeUiState()
    data class Processing(val transcript: String? = null) : HomeUiState()
    data class RequestContactsPermission(val command: String) : HomeUiState()
    data class AwaitingConfirmation(val action: VoiceAction, val spokenHint: String) : HomeUiState()
    data class ShowResult(val text: String) : HomeUiState()
    data class Error(val message: String) : HomeUiState()
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val brain: LlmBrain,
    private val contactResolver: ContactResolver,
    private val scheduleRepo: ScheduleRepository,
    private val memoryRepo: MemoryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Idle)
    val uiState: StateFlow<HomeUiState> = _uiState
    private var processingJob: Job? = null

    /** Called when the speech recogniser returns a transcript */
    fun onTranscript(text: String, confidence: Float? = null) {
        processingJob?.cancel()
        if (confidence != null && confidence >= 0f && confidence < MIN_TRANSCRIPT_CONFIDENCE) {
            _uiState.value = HomeUiState.ShowResult(
                "I only partly caught “$text”. Please try again so I don't act on a guess."
            )
            return
        }
        processingJob = viewModelScope.launch {
            if (text.length > MAX_COMMAND_LENGTH) {
                _uiState.value = HomeUiState.Error("That request is too long. Please try a shorter command.")
                return@launch
            }
            _uiState.value = HomeUiState.Processing("I heard: $text")
            try {
                processCommand(text)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.value = HomeUiState.Error("I couldn't complete that request. Please try again.")
            }
        }
    }

    fun cancelProcessing() {
        processingJob?.cancel()
        processingJob = null
        _uiState.value = HomeUiState.Idle
    }

    private suspend fun processCommand(command: String) {
        if (command.isBlank()) {
            _uiState.value = HomeUiState.ShowResult("I didn't catch that. Please try again.")
            return
        }

        val correctedCommand = memoryRepo.applyCorrections(command)
        val transcriptStatus = if (correctedCommand == command) {
            "I heard: $command"
        } else {
            "I heard: $command\nUsing your saved correction: $correctedCommand"
        }
        _uiState.value = HomeUiState.Processing(transcriptStatus)
        val action = brain.understand(correctedCommand)

        when (action) {
            is VoiceAction.Call -> {
                // Resolve contact if phone number is blank
                val resolved = if (action.phoneNumber.isBlank()) {
                    contactResolver.resolve(action.contactName)
                } else null

                when {
                    resolved is com.xplovoice.app.util.ContactResult.PermissionRequired -> {
                        _uiState.value = HomeUiState.RequestContactsPermission(command)
                    }
                    resolved == null -> {
                        // LLM gave us a number — ask to confirm
                        _uiState.value = HomeUiState.AwaitingConfirmation(
                            action,
                            "Call ${action.contactName} at ${action.phoneNumber}?"
                        )
                    }
                    resolved is com.xplovoice.app.util.ContactResult.Found -> {
                        val full = action.copy(phoneNumber = resolved.contact.phoneNumber)
                        _uiState.value = HomeUiState.AwaitingConfirmation(
                            full,
                            "Call ${resolved.contact.name} at ${resolved.contact.phoneNumber}?"
                        )
                    }
                    resolved is com.xplovoice.app.util.ContactResult.Multiple -> {
                        _uiState.value = HomeUiState.Error(
                            "Multiple contacts named \"${action.contactName}\":\n" +
                            resolved.contacts.joinToString("\n") { "• ${it.name} ${it.phoneNumber}" } +
                            "\nSay the full name to pick one."
                        )
                    }
                    resolved is com.xplovoice.app.util.ContactResult.NotFound -> {
                        _uiState.value = HomeUiState.Error("No contact named \"${action.contactName}\" found.")
                        memoryRepo.logFailure(command, "failed:contact_not_found")
                    }
                }
            }
            is VoiceAction.ScheduleCall -> {
                if (action.timeMs <= System.currentTimeMillis()) {
                    _uiState.value = HomeUiState.Error("That time has already passed. Please choose a future time.")
                    return
                }
                val resolved = if (action.phoneNumber.isBlank()) {
                    contactResolver.resolve(action.contactName)
                } else null
                val phoneNumber = when (resolved) {
                    is com.xplovoice.app.util.ContactResult.PermissionRequired -> {
                        _uiState.value = HomeUiState.RequestContactsPermission(command)
                        return
                    }
                    is com.xplovoice.app.util.ContactResult.Found -> resolved.contact.phoneNumber
                    is com.xplovoice.app.util.ContactResult.NotFound -> {
                        _uiState.value = HomeUiState.Error("No contact named \"${action.contactName}\" found.")
                        memoryRepo.logFailure(command, "failed:contact_not_found")
                        return
                    }
                    is com.xplovoice.app.util.ContactResult.Multiple -> {
                        _uiState.value = HomeUiState.Error(
                            "Multiple contacts named \"${action.contactName}\":\n" +
                            resolved.contacts.joinToString("\n") { "• ${it.name} ${it.phoneNumber}" } +
                            "\nSay the full name to pick one."
                        )
                        return
                    }
                    null -> action.phoneNumber
                }
                val full = action.copy(phoneNumber = phoneNumber)
                val timeStr = java.text.SimpleDateFormat("EEE dd MMM 'at' HH:mm",
                    java.util.Locale.getDefault()).format(java.util.Date(action.timeMs))
                _uiState.value = HomeUiState.AwaitingConfirmation(
                    full,
                    "Schedule call to ${action.contactName} on $timeStr for \"${action.purpose}\"?"
                )
            }
            is VoiceAction.Remind -> if (action.timeMs <= System.currentTimeMillis()) {
                _uiState.value = HomeUiState.Error("That reminder time has already passed. Please choose a future time.")
            } else {
                _uiState.value = HomeUiState.AwaitingConfirmation(action, describeAction(action))
            }
            is VoiceAction.Unclear -> {
                _uiState.value = HomeUiState.ShowResult(action.clarifyingQuestion)
            }
            is VoiceAction.MissingKey -> {
                _uiState.value = HomeUiState.Error(action.instructions)
            }
            else -> {
                // Supported app, web, and reminder actions are confirmed in the fragment.
                _uiState.value = HomeUiState.AwaitingConfirmation(action, describeAction(action))
            }
        }
    }

    /** User confirmed the action — execute it */
    fun onConfirmed(action: VoiceAction) {
        _uiState.value = HomeUiState.Processing()
        viewModelScope.launch {
            when (action) {
                is VoiceAction.ScheduleCall -> {
                    try {
                        scheduleRepo.schedule(
                            action.contactName, action.phoneNumber, action.timeMs, action.purpose
                        )
                        val precisionNote = if (scheduleRepo.canScheduleExactAlarms()) "" else
                            " Android may start it late until you enable Exact alarms in Settings."
                        _uiState.value = HomeUiState.ShowResult("Call to ${action.contactName} scheduled.$precisionNote")
                    } catch (_: Exception) {
                        _uiState.value = HomeUiState.Error("I couldn't schedule that call. Check the time and try again.")
                    }
                }
                is VoiceAction.Remember -> {
                    try {
                        memoryRepo.remember(action.key, action.value)
                        _uiState.value = HomeUiState.ShowResult("Saved. I’ll remember ${action.key}.")
                    } catch (_: Exception) {
                        _uiState.value = HomeUiState.Error("I couldn't save that memory. Please try again.")
                    }
                }
                is VoiceAction.LearnCorrection -> {
                    try {
                        memoryRepo.storeCorrection(action.incorrectPhrase, action.correctPhrase)
                        _uiState.value = HomeUiState.ShowResult(
                            "Correction saved. I’ll replace “${action.incorrectPhrase}” with “${action.correctPhrase}” when I hear it."
                        )
                    } catch (_: Exception) {
                        _uiState.value = HomeUiState.Error("I couldn't save that correction. Please try again.")
                    }
                }
                else -> {
                    // The fragment performs these actions and reports failures directly.
                    // Do not claim success before the system confirms the action.
                    _uiState.value = HomeUiState.Idle
                }
            }
        }
    }

    fun onCancelled() {
        _uiState.value = HomeUiState.Idle
    }

    fun reset() { _uiState.value = HomeUiState.Idle }

    /** Called by the fragment when SpeechRecognizer is ready */
    fun setListening() { _uiState.value = HomeUiState.Listening }

    /** Called by the fragment when speech ended and we're waiting for results */
    fun setProcessing() { _uiState.value = HomeUiState.Processing() }

    /** Called by the fragment for inline speech errors */
    fun showError(message: String) { _uiState.value = HomeUiState.Error(message) }

    fun showResult(message: String) { _uiState.value = HomeUiState.ShowResult(message) }

    private fun describeAction(a: VoiceAction): String = when (a) {
        is VoiceAction.OpenApp   -> "Open ${a.appLabel}?"
        is VoiceAction.OpenUrl   -> "Open ${a.url}?"
        is VoiceAction.Search    -> "Search Google for \"${a.query}\"?"
        is VoiceAction.Remind    -> "Set a reminder: \"${a.message}\"?"
        is VoiceAction.Remember  -> "Save memory: ${a.key} → ${a.value}?"
        is VoiceAction.LearnCorrection -> "Learn this correction: “${a.incorrectPhrase}” → “${a.correctPhrase}”?"
        else -> "Do this?"
    }

    private companion object {
        const val MAX_COMMAND_LENGTH = 1_000
        const val MIN_TRANSCRIPT_CONFIDENCE = 0.28f
    }
}

