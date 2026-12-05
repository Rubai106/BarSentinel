package com.barsentinel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
 * While Firebase is still restoring a saved session the gate shows a
 * loading screen — a returning user must never briefly see the login
 * screen for a session that is about to be restored.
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
                when {
                    authState.isAuthLoading -> AuthLoadingScreen()
                    authState.signedInUser != null -> {
                        BarSentinelNavGraph(onSignOut = { authViewModel.signOut() })
                    }
                    else -> AuthScreen(viewModel = authViewModel)
                }
            }
        }
    }
}

/** Shown while Firebase is still restoring a saved session. */
@Composable
private fun AuthLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Checking your sign-in…",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}
