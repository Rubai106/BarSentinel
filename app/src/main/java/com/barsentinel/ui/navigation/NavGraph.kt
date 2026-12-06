package com.barsentinel.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.barsentinel.ui.components.BarSentinelBottomBar
import com.barsentinel.ui.compile.CompileFlowScreen
import com.barsentinel.ui.envelopes.EnvelopeDetailScreen
import com.barsentinel.ui.envelopes.EnvelopesScreen
import com.barsentinel.ui.home.HomeScreen
import com.barsentinel.ui.incidents.IncidentDetailScreen
import com.barsentinel.ui.incidents.IncidentFormScreen
import com.barsentinel.ui.incidents.IncidentsScreen
import com.barsentinel.ui.invalidation.InvalidationDiffScreen
import com.barsentinel.ui.more.MoreScreen
import com.barsentinel.ui.placeholder.PhasePlaceholderScreen
import com.barsentinel.ui.privacy.PrivacyCentreScreen
import com.barsentinel.ui.scenarios.ScenarioTesterScreen
import com.barsentinel.ui.timeline.TimelineVerifyScreen
import com.barsentinel.ui.vault.EvidenceDetailScreen
import com.barsentinel.ui.vault.VaultScreen

/**
 * Single-activity navigation (spec §11). Bottom navigation serves the
 * advocate role; the buddy view is deliberately smaller and is reached
 * through envelopes, not the bottom bar.
 */
@Composable
fun BarSentinelNavGraph(onSignOut: () -> Unit) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in Routes.bottomNavRoutes

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                BarSentinelBottomBar(
                    currentRoute = currentRoute ?: Routes.HOME,
                    onNavigate = { route ->
                        // Plain tab switching: pop back to Home, one copy of
                        // the tab on top. The earlier
                        // popUpTo(HOME) { saveState = true } + restoreState
                        // combination restored the wrong tab on this
                        // Navigation version (tapping Home showed Vault), so
                        // no state is saved or restored across tabs.
                        if (route != currentRoute) {
                            navController.navigate(route) {
                                popUpTo(Routes.HOME)
                                launchSingleTop = true
                            }
                        }
                    }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            NavHost(navController = navController, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onStartEnvelope = { navController.navigate(Routes.COMPILE) },
                        onOpenPrivacy = { navController.navigate(Routes.PRIVACY_CENTRE) },
                        onOpenVault = { navController.navigate(Routes.VAULT) },
                        onOpenEnvelopes = { navController.navigate(Routes.ENVELOPES) },
                        onOpenEnvelope = { id -> navController.navigate(Routes.envelopeDetail(id)) },
                        onSignOut = onSignOut
                    )
                }
                composable(Routes.ENVELOPES) {
                    EnvelopesScreen(
                        onOpenEnvelope = { id -> navController.navigate(Routes.envelopeDetail(id)) },
                        onStartEnvelope = { navController.navigate(Routes.COMPILE) }
                    )
                }
                composable(Routes.VAULT) {
                    VaultScreen(
                        onOpenEvidence = { id -> navController.navigate(Routes.evidenceDetail(id)) },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.EVIDENCE_DETAIL) { backStackEntry ->
                    val evidenceId = backStackEntry.arguments?.getString("evidenceId").orEmpty()
                    EvidenceDetailScreen(
                        evidenceId = evidenceId,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.MORE) {
                    MoreScreen(
                        onOpenEnvelopes = { navController.navigate(Routes.ENVELOPES) },
                        onOpenVault = { navController.navigate(Routes.VAULT) },
                        onOpenIncidents = { navController.navigate(Routes.INCIDENTS) },
                        onOpenScenarios = { navController.navigate(Routes.SCENARIO_TESTER) },
                        onOpenPrivacy = { navController.navigate(Routes.PRIVACY_CENTRE) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                    )
                }
                composable(Routes.INCIDENTS) {
                    IncidentsScreen(
                        onOpenIncident = { id -> navController.navigate(Routes.incidentDetail(id)) },
                        // The envelope picker lives inside the list screen;
                        // nothing to navigate to when it opens.
                        onNewReport = {},
                        onNewReportFor = { id -> navController.navigate(Routes.incidentForm(id)) },
                        onOpenEvidence = { id -> navController.navigate(Routes.evidenceDetail(id)) },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.INCIDENT_FORM) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    IncidentFormScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onSaved = { navController.popBackStack() }
                    )
                }
                composable(Routes.INCIDENT_DETAIL) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    IncidentDetailScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenEvidence = { id -> navController.navigate(Routes.evidenceDetail(id)) }
                    )
                }
                composable(Routes.COMPILE) {
                    CompileFlowScreen(onExit = { navController.popBackStack() })
                }
                // The review is the final page of the compile flow; opening
                // this route starts the flow, which reaches the review page
                // once the questions are answered.
                composable(Routes.PRECAUTIONS) {
                    CompileFlowScreen(onExit = { navController.popBackStack() })
                }
                composable(Routes.ENVELOPE_DETAIL) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    EnvelopeDetailScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenTimeline = { id -> navController.navigate(Routes.timeline(id)) },
                        onReportChange = { id -> navController.navigate(Routes.invalidationDiff(id)) },
                        onReportIncident = { id -> navController.navigate(Routes.incidentForm(id)) }
                    )
                }
                composable(Routes.INVALIDATION_DIFF) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    InvalidationDiffScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenCompile = { navController.navigate(Routes.COMPILE) }
                    )
                }
                composable(Routes.BUDDY_INCOMING) {
                    PhasePlaceholderScreen(
                        title = "Buddy — incoming",
                        onBack = { navController.popBackStack() },
                        description = "Accept or decline a specific envelope version, with the full duty summary."
                    )
                }
                composable(Routes.BUDDY_WATCHING) {
                    PhasePlaceholderScreen(
                        title = "Buddy — watching",
                        onBack = { navController.popBackStack() },
                        description = "Status only while all is well. A map appears only after a missed check-in or SOS."
                    )
                }
                composable(Routes.SOS) {
                    PhasePlaceholderScreen(
                        title = "SOS",
                        onBack = { navController.popBackStack() },
                        description = "Hold to fire, a cancel window, a category, and the 999 dialler. SOS returns with real escalation in a later phase."
                    )
                }
                composable(Routes.TIMELINE) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    TimelineVerifyScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SCENARIO_TESTER) {
                    ScenarioTesterScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.PRIVACY_CENTRE) {
                    PrivacyCentreScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.SETTINGS) {
                    PhasePlaceholderScreen(
                        title = "Settings",
                        onBack = { navController.popBackStack() },
                        description = "Language, check-in defaults, SOS window, contacts, and export or delete my data."
                    )
                }
            }
        }
    }
}
