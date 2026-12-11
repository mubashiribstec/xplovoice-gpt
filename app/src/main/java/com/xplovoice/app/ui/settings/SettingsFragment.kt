package com.xplovoice.app.ui.settings

import android.os.Bundle
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.xplovoice.app.R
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

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { findNavController().popBackStack() }

        binding.btnManagePermissions.setOnClickListener {
            openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", requireContext().packageName, null)
            })
        }
        binding.btnAccessibilitySettings.setOnClickListener {
            openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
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

            try {
                var saved = false
                if (vercel.isNotBlank())   { viewModel.saveVercelKey(vercel); saved = true }
                if (gemini.isNotBlank())   { viewModel.saveGeminiKey(gemini); saved = true }

                if (saved) {
                    Toast.makeText(requireContext(), getString(R.string.settings_key_saved), Toast.LENGTH_SHORT).show()
                    binding.etVercel.text?.clear()
                    binding.etGemini.text?.clear()
                    refreshApiKeyStatus()
                } else {
                    Toast.makeText(requireContext(), "Paste a key first.", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(requireContext(), getString(R.string.settings_key_save_failed), Toast.LENGTH_LONG).show()
            }
        }

        // Default dialer
        binding.btnSetDefaultDialer.setOnClickListener {
            try {
                executor.openDefaultDialerSettings()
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
            findNavController().navigate(R.id.learnFragment)
        }
        binding.btnViewCorrections.setOnClickListener {
            findNavController().navigate(R.id.learnFragment)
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
        }
    }

    private fun refreshApiKeyStatus() {
        binding.tvApiKeyStatus.text = "Vercel AI Gateway · ${if (viewModel.hasVercelKey()) "Ready" else "Not set"}\nGoogle Gemini · ${if (viewModel.hasGeminiKey()) "Ready" else "Not set"}"
    }

    private fun refreshAccessSummary() {
        val context = requireContext()
        fun granted(permission: String) = ContextCompat.checkSelfPermission(
            context, permission
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val telecom = context.getSystemService(android.telecom.TelecomManager::class.java)
        val dialer = telecom?.defaultDialerPackage == context.packageName
        val accessibilitySetting = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val accessibilityComponent = ComponentName(
            context, com.xplovoice.app.service.XploAccessibilityService::class.java
        ).flattenToString()
        val accessibility = accessibilitySetting.split(':').any {
            it.equals(accessibilityComponent, ignoreCase = true)
        }
        val exactAlarms = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() == true
        val status = { allowed: Boolean -> if (allowed) "On" else "Off" }
        binding.tvAccessSummary.text = listOf(
            "Microphone · ${status(granted(android.Manifest.permission.RECORD_AUDIO))}",
            "Contacts · ${status(granted(android.Manifest.permission.READ_CONTACTS))}",
            "Phone calls · ${status(granted(android.Manifest.permission.CALL_PHONE))}",
            "Notifications · ${status(NotificationManagerCompat.from(context).areNotificationsEnabled())}",
            "Accessibility · ${status(accessibility)}",
            "Exact alarms · ${status(exactAlarms)}",
            "Default phone app · ${status(dialer)}"
        ).joinToString("\n")
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(requireContext(), "This setting is not available on this device.", Toast.LENGTH_SHORT).show()
        }
    }
}
