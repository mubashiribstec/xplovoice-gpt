package com.xplovoice.app.ui.settings

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.xplovoice.app.R
import com.xplovoice.app.service.WakeWordService
import com.xplovoice.app.databinding.FragmentSettingsBinding
import com.xplovoice.app.util.CommandExecutor
import com.xplovoice.app.viewmodel.SettingsViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: SettingsViewModel by viewModels()

    @Inject lateinit var executor: CommandExecutor
    private var updatingWakeSwitch = false

    private val wakeWordPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) startWakeWordService() else disableWakeWord()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { findNavController().popBackStack() }
        binding.switchWakeWord.isChecked = requireContext()
            .getSharedPreferences(WakeWordService.PREFS_NAME, 0)
            .getBoolean(WakeWordService.PREF_WAKE_ACTIVE, false)
        binding.switchWakeWord.setOnCheckedChangeListener { _, checked ->
            if (updatingWakeSwitch) return@setOnCheckedChangeListener
            if (checked) enableWakeWord() else disableWakeWord()
        }

        binding.btnManagePermissions.setOnClickListener {
            openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", requireContext().packageName, null)
            })
        }
        binding.btnNotificationSettings.setOnClickListener {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(
                    Settings.EXTRA_APP_PACKAGE, requireContext().packageName
                )
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", requireContext().packageName, null)
                }
            }
            openSettings(intent)
        }
        binding.btnExactAlarmSettings.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                openSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.fromParts("package", requireContext().packageName, null)
                })
            } else {
                Toast.makeText(requireContext(), "Exact alarms are available on this Android version.", Toast.LENGTH_SHORT).show()
            }
        }

        // Load existing keys (shown as empty — the UI only shows *** via password toggle)
        // Keys are write-only display for security; user pastes new value to update
        binding.btnSaveKeys.setOnClickListener {
            val vercel   = binding.etVercel.text?.toString()?.trim() ?: ""
            val gemini   = binding.etGemini.text?.toString()?.trim() ?: ""
            val deepgram = binding.etDeepgram.text?.toString()?.trim() ?: ""

            try {
                var saved = false
                if (vercel.isNotBlank())   { viewModel.saveVercelKey(vercel); saved = true }
                if (gemini.isNotBlank())   { viewModel.saveGeminiKey(gemini); saved = true }
                if (deepgram.isNotBlank()) { viewModel.saveDeepgramKey(deepgram); saved = true }

                if (saved) {
                    Toast.makeText(requireContext(), getString(R.string.settings_key_saved), Toast.LENGTH_SHORT).show()
                    binding.etVercel.text?.clear()
                    binding.etGemini.text?.clear()
                    binding.etDeepgram.text?.clear()
                    refreshApiKeyStatus()
                } else {
                    Toast.makeText(requireContext(), "Paste a key first.", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(requireContext(), getString(R.string.settings_key_save_failed), Toast.LENGTH_LONG).show()
            }
        }
        binding.btnClearKeys.setOnClickListener {
            androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle("Remove saved API keys?")
                .setMessage("Voice commands that need AI and Deepgram voice chat will stop working until you add keys again.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove keys") { _, _ ->
                    try {
                        viewModel.clearKeys()
                        refreshApiKeyStatus()
                        Toast.makeText(requireContext(), "Saved keys removed.", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        Toast.makeText(requireContext(), "Could not remove saved keys. Please try again.", Toast.LENGTH_LONG).show()
                    }
                }
                .show()
        }

        // Default dialer
        binding.btnSetDefaultDialer.setOnClickListener {
            try {
                if (!executor.openDefaultDialerSettings()) {
                    Toast.makeText(requireContext(), "Default phone app settings are not available on this device.", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(requireContext(), "Could not open the default phone app setting.", Toast.LENGTH_SHORT).show()
            }
        }

        // Theme
        val prefs = requireContext().getSharedPreferences("xplovoice_prefs", 0)
        when (prefs.getString("theme", "system")) {
            "light"  -> binding.rbThemeLight.isChecked = true
            "dark"   -> binding.rbThemeDark.isChecked  = true
            else     -> binding.rbThemeSystem.isChecked = true
        }
        binding.rgTheme.setOnCheckedChangeListener { _, checkedId ->
            val theme = when (checkedId) {
                R.id.rb_theme_light  -> "light"
                R.id.rb_theme_dark   -> "dark"
                else                 -> "system"
            }
            prefs.edit().putString("theme", theme).apply()
            when (theme) {
                "light"  -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                "dark"   -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                else     -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
        }

        // Battery optimisation
        binding.btnBatteryOpt.setOnClickListener {
            try {
                executor.openBatteryOptimisationSettings()
            } catch (_: Exception) {
                Toast.makeText(requireContext(), "Could not open battery settings.", Toast.LENGTH_SHORT).show()
            }
        }

        // Memory & Corrections navigation
        binding.btnViewMemory.setOnClickListener {
            findNavController().navigate(R.id.learnFragment, Bundle().apply {
                putInt(com.xplovoice.app.ui.learn.LearnFragment.ARG_INITIAL_TAB, 0)
            })
        }
        binding.btnViewCorrections.setOnClickListener {
            findNavController().navigate(R.id.learnFragment, Bundle().apply {
                putInt(com.xplovoice.app.ui.learn.LearnFragment.ARG_INITIAL_TAB, 1)
            })
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            refreshAccessSummary()
            refreshApiKeyStatus()
            setWakeSwitch(requireContext().getSharedPreferences(WakeWordService.PREFS_NAME, 0)
                .getBoolean(WakeWordService.PREF_WAKE_ACTIVE, false))
        }
    }

    private fun refreshApiKeyStatus() {
        binding.tvApiKeyStatus.text = "Vercel AI Gateway · ${if (viewModel.hasVercelKey()) "Ready" else "Not set"}\nGoogle Gemini · ${if (viewModel.hasGeminiKey()) "Ready" else "Not set"}\nDeepgram voice chat · ${if (viewModel.hasDeepgramKey()) "Ready" else "Not set"}"
    }

    private fun refreshAccessSummary() {
        val context = requireContext()
        fun granted(permission: String) = ContextCompat.checkSelfPermission(
            context, permission
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val telecom = context.getSystemService(android.telecom.TelecomManager::class.java)
        val dialer = telecom?.defaultDialerPackage == context.packageName
        val exactAlarms = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() == true
        val status = { allowed: Boolean -> if (allowed) "On" else "Off" }
        binding.tvAccessSummary.text = listOf(
            "Microphone · ${status(granted(android.Manifest.permission.RECORD_AUDIO))}",
            "Contacts · ${status(granted(android.Manifest.permission.READ_CONTACTS))}",
            "Phone calls · ${status(granted(android.Manifest.permission.CALL_PHONE))}",
            "Notifications · ${status(NotificationManagerCompat.from(context).areNotificationsEnabled())}",
            "Exact alarms · ${status(exactAlarms)}",
            "Default phone app · ${status(dialer)}",
            "Wake word · ${status(context.getSharedPreferences(WakeWordService.PREFS_NAME, 0)
                .getBoolean(WakeWordService.PREF_WAKE_ACTIVE, false))}"
        ).joinToString("\n")
    }

    private fun enableWakeWord() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(requireContext())
        ) {
            setWakeSwitch(false)
            Toast.makeText(
                requireContext(),
                "Wake word needs Android 12 or later with on-device speech recognition. Tap the mic for regular voice commands.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val context = requireContext()
        val permissions = buildList {
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) add(android.Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissions.isNotEmpty()) {
            wakeWordPermissions.launch(permissions.toTypedArray())
        } else {
            startWakeWordService()
        }
    }

    private fun startWakeWordService() {
        val context = requireContext()
        context.getSharedPreferences(WakeWordService.PREFS_NAME, 0).edit()
            .putBoolean(WakeWordService.PREF_WAKE_ACTIVE, true)
            .apply()
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_START)
            )
            Toast.makeText(context, "Wake word listening is on. Say “Xplo”.", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            disableWakeWord()
            Toast.makeText(context, "Android could not start wake word listening.", Toast.LENGTH_LONG).show()
        }
    }

    private fun disableWakeWord() {
        val context = context ?: return
        context.getSharedPreferences(WakeWordService.PREFS_NAME, 0).edit()
            .putBoolean(WakeWordService.PREF_WAKE_ACTIVE, false)
            .apply()
        context.stopService(Intent(context, WakeWordService::class.java))
        setWakeSwitch(false)
    }

    private fun setWakeSwitch(checked: Boolean) {
        if (_binding == null) return
        updatingWakeSwitch = true
        binding.switchWakeWord.isChecked = checked
        updatingWakeSwitch = false
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(requireContext(), "This setting is not available on this device.", Toast.LENGTH_SHORT).show()
        }
    }
}

