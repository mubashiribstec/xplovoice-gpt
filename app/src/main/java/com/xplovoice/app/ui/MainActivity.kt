package com.xplovoice.app.ui

import android.os.Bundle
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.xplovoice.app.R
import com.xplovoice.app.databinding.ActivityMainBinding
import com.xplovoice.app.service.WakeWordService
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navHost = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as? NavHostFragment
            ?: NavHostFragment.create(R.navigation.nav_graph).also { fallback ->
                supportFragmentManager.beginTransaction()
                    .replace(R.id.nav_host_fragment, fallback)
                    .commitNow()
            }
        navController = navHost.navController

        binding.bottomNavigation.setupWithNavController(navController)

        // Hide bottom nav on settings screen
        navController.addOnDestinationChangedListener { _, dest, _ ->
            when (dest.id) {
                R.id.settingsFragment -> binding.bottomNavigation.visibility =
                    android.view.View.GONE
                else -> binding.bottomNavigation.visibility = android.view.View.VISIBLE
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_DETECTED, false)) {
            if (navController.currentDestination?.id != R.id.homeFragment) {
                navController.navigate(R.id.homeFragment)
            } else {
                sendBroadcast(Intent(WakeWordService.ACTION_WAKE_DETECTED).setPackage(packageName))
                intent.removeExtra(WakeWordService.EXTRA_WAKE_DETECTED)
                setIntent(intent)
            }
        }
    }
}
