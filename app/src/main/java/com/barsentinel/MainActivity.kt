package com.barsentinel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.ui.auth.AuthScreen
import com.barsentinel.ui.auth.AuthViewModel
import com.barsentinel.ui.auth.AuthViewModelFactory
import com.barsentinel.ui.navigation.BarSentinelNavGraph
import com.barsentinel.ui.theme.BarSentinelTheme

/**
 * Single activity (spec §11). All screens are Compose destinations.
 * The auth gate runs first: nobody reaches Home without signing in
 * (spec §14, Milestone 2). Registration and login are Firebase phone
 * verification; the session persists until the advocate signs out.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BarSentinelTheme {
                val app = applicationContext as BarSentinelApp
                val authViewModel: AuthViewModel = viewModel(
                    factory = AuthViewModelFactory(app.container)
                )
                val authState by authViewModel.state.collectAsState()
                if (authState.signedInUser != null) {
                    BarSentinelNavGraph(onSignOut = { authViewModel.signOut() })
                } else {
                    AuthScreen(viewModel = authViewModel)
                }
            }
        }
    }
}
