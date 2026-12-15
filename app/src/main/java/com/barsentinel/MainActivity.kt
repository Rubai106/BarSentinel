package com.barsentinel

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.ui.auth.AuthScreen
import com.barsentinel.ui.auth.AuthViewModel
import com.barsentinel.ui.auth.AuthViewModelFactory
import com.barsentinel.ui.navigation.BarSentinelNavGraph
import com.barsentinel.ui.theme.BarSentinelTheme
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoTeal

/**
 * Single activity (spec §11). All screens are Compose destinations.
 * The auth gate runs first: nobody reaches Home without signing in
 * (spec §14, Milestone 2). Registration and login are Firebase email
 * and password; the session persists until the advocate signs out.
 * While Firebase is still restoring a saved session the gate shows a
 * loading screen — a returning user must never briefly see the login
 * screen for a session that is about to be restored.
 */
class MainActivity : ComponentActivity() {
    /** Widget/shake deep link: open SOS as soon as signed in. */
    private val openSos = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("open_sos", false)) {
            openSos.value = true
            // Clear the extra so a later recreation/rotation does
            // not replay the deep link (C4).
            intent.removeExtra("open_sos")
        }
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Shake flag vs service reconcile from the foreground,
        // where a foreground-service start is allowed.
        runCatching {
            com.barsentinel.data.sos.ShakeSosController.reconcile(this)
        }
    }

    /**
     * Applies the stored language on every launch. This activity is a
     * plain ComponentActivity, not an AppCompatActivity, so
     * AppCompatDelegate.setApplicationLocales (used by Settings) does
     * not apply below API 33 — the delegate's emulation hooks into
     * AppCompatActivity. Wrapping the base context with the locale from
     * SettingsStore ("barsentinel_settings" / "language") makes the
     * choice stick on every API level. The delegate call in Settings
     * is kept as well: it is harmless, and on API 33+ it also sets the
     * system per-app locale.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(wrapStoredLocale(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra("open_sos", false) == true) {
            openSos.value = true
            intent?.removeExtra("open_sos")
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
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
                        BarSentinelNavGraph(
                            onSignOut = { authViewModel.signOut(applicationContext) },
                            openSos = openSos.value,
                            onOpenSosHandled = { openSos.value = false }
                        )
                    }
                    else -> {
                        // Signed out: the widget/shake deep link
                        // expires here instead of firing after a
                        // later sign-in (C4).
                        if (openSos.value) {
                            androidx.compose.runtime.LaunchedEffect(Unit) {
                                openSos.value = false
                            }
                        }
                        AuthScreen(viewModel = authViewModel)
                    }
                }
            }
        }
    }
}

/** Shown while Firebase is still restoring a saved session. */
@Composable
private fun AuthLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(BentoBackground),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = BentoTeal)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.auth_checking_sign_in),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

/**
 * Returns a context whose resources resolve in the language stored in
 * SettingsStore (SharedPreferences file "barsentinel_settings", key
 * "language": "en" or "bn"). Read synchronously here so the very first
 * frame already uses the right locale.
 */
private fun wrapStoredLocale(context: Context): Context {
    val language = context
        .getSharedPreferences("barsentinel_settings", Context.MODE_PRIVATE)
        .getString("language", "en") ?: "en"
    val locale = java.util.Locale.forLanguageTag(if (language == "bn") "bn" else "en")
    val config = Configuration(context.resources.configuration)
    config.setLocale(locale)
    return context.createConfigurationContext(config)
}
