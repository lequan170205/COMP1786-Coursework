package com.expensetracker.admin.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.NavigationUI
import com.expensetracker.admin.R
import com.expensetracker.admin.data.auth.AuthManager
import io.github.jan.supabase.gotrue.SessionStatus
import com.expensetracker.admin.databinding.ActivityMainBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var mainNavController: NavController
    private lateinit var authNavController: NavController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupNavHosts()
        setupAuthObserver()
        restoreSession()
    }

    private fun setupNavHosts() {
        // Main nav (projects / search / sync)
        val mainNavHostFragment = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment
        mainNavController = mainNavHostFragment.navController

        // Auth nav (login / register)
        val authNavHostFragment = supportFragmentManager
            .findFragmentById(R.id.navHostAuthFragment) as NavHostFragment
        authNavController = authNavHostFragment.navController

        // Wire bottom nav to main nav controller
        NavigationUI.setupWithNavController(binding.bottomNav, mainNavController)

        // Show / hide bottom nav based on destination
        mainNavController.addOnDestinationChangedListener { _, destination, _ ->
            binding.bottomNav.visibility = when (destination.id) {
                R.id.projectList, R.id.search, R.id.sync -> View.VISIBLE
                else -> View.GONE
            }
        }
    }

    private fun setupAuthObserver() {
        // React to session changes (sign-in / sign-out)
        lifecycleScope.launch {
            AuthManager.sessionStatus.collectLatest { status ->
                when (status) {
                    is SessionStatus.Authenticated -> showMainScreen()
                    else -> showAuthScreen()
                }
            }
        }
    }

    private fun restoreSession() {
        lifecycleScope.launch {
            AuthManager.restoreSession()
            // If logged in, show main screen (sessionStatus will also trigger this via observer,
            // but setting initial visibility here prevents a flash)
            if (AuthManager.isLoggedIn()) {
                showMainScreen()
            }
        }
    }

    /**
     * Show the main app screen. Hides auth NavHost, shows main NavHost + bottom nav.
     */
    private fun showMainScreen() {
        binding.navHostAuthFragment.visibility = View.GONE
        binding.navHostFragment.visibility = View.VISIBLE

        // Sync bottom nav — it shows on projectList/search/sync destinations
        val currentDest = mainNavController.currentDestination?.id
        binding.bottomNav.visibility = when (currentDest) {
            R.id.projectList, R.id.search, R.id.sync -> View.VISIBLE
            else -> View.GONE
        }

        // If already on projectList, don't re-navigate (avoids flicker on session restore)
        if (currentDest != R.id.projectList) {
            mainNavController.navigate(R.id.projectList)
        }
    }

    /**
     * Show the auth (login / register) screen. Hides main NavHost + bottom nav, shows auth NavHost.
     */
    private fun showAuthScreen() {
        binding.navHostFragment.visibility = View.GONE
        binding.bottomNav.visibility = View.GONE
        binding.navHostAuthFragment.visibility = View.VISIBLE

        // Clear main nav back stack to prevent back-navigation into main screens after sign-out
        mainNavController.popBackStack(R.id.projectList, true)
    }

    override fun onSupportNavigateUp(): Boolean {
        return mainNavController.navigateUp() || super.onSupportNavigateUp()
    }
}
