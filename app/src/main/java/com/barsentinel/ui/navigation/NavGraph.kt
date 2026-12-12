package com.barsentinel.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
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
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.barsentinel.ui.buddy.BuddyIncomingScreen
import com.barsentinel.ui.buddy.BuddyWatchingScreen
import com.barsentinel.ui.components.BarSentinelBottomBar
import com.barsentinel.ui.compile.CompileFlowScreen
import com.barsentinel.ui.envelopes.EnvelopeDetailScreen
import com.barsentinel.ui.envelopes.EnvelopesScreen
import com.barsentinel.ui.home.HomeScreen
import com.barsentinel.ui.incidents.IncidentDetailScreen
import com.barsentinel.ui.incidents.IncidentFormScreen
import com.barsentinel.ui.incidents.IncidentsScreen
import com.barsentinel.ui.invalidation.InvalidationDiffScreen
import com.barsentinel.ui.directory.DirectoryScreen
import com.barsentinel.ui.more.MoreScreen
import com.barsentinel.ui.nearby.NearbyScreen
import com.barsentinel.ui.qr.QrCardScreen
import com.barsentinel.ui.qr.QrScanScreen
import com.barsentinel.ui.venue.VenueDetailScreen
import com.barsentinel.ui.venue.VenueFormScreen
import com.barsentinel.ui.venue.VenuesScreen
import com.barsentinel.ui.profile.ProfileScreen
import com.barsentinel.ui.settings.SettingsScreen
import com.barsentinel.ui.sos.SosHistoryScreen
import com.barsentinel.ui.sos.SosScreen
import com.barsentinel.ui.privacy.PrivacyCentreScreen
import com.barsentinel.ui.scenarios.ScenarioTesterScreen
import com.barsentinel.ui.timeline.TimelineVerifyScreen
import com.barsentinel.ui.vault.EvidenceDetailScreen
import com.barsentinel.ui.vault.VaultScreen
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.LocalReducedMotion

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

    val reducedMotion = LocalReducedMotion.current
    Scaffold(
        containerColor = BentoBackground,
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
                .background(BentoBackground)
                .padding(padding)
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                enterTransition = {
                    if (reducedMotion) EnterTransition.None
                    else fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 24 }
                },
                exitTransition = {
                    if (reducedMotion) ExitTransition.None else fadeOut(tween(160))
                },
                popEnterTransition = {
                    if (reducedMotion) EnterTransition.None
                    else fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 24 }
                },
                popExitTransition = {
                    if (reducedMotion) ExitTransition.None
                    else fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 24 }
                }
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onStartEnvelope = { navController.navigate(Routes.COMPILE) },
                        onOpenPrivacy = { navController.navigate(Routes.PRIVACY_CENTRE) },
                        // Home tiles to tab destinations switch tabs the
                        // same way the bottom bar does, so Vault/Envelopes
                        // never stack on top of Home.
                        onOpenVault = {
                            navController.navigate(Routes.VAULT) {
                                popUpTo(Routes.HOME)
                                launchSingleTop = true
                            }
                        },
                        onOpenEnvelopes = {
                            navController.navigate(Routes.ENVELOPES) {
                                popUpTo(Routes.HOME)
                                launchSingleTop = true
                            }
                        },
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
                        onOpenEvidence = { id -> navController.navigate(Routes.evidenceDetail(id)) }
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
                        onOpenProfile = { navController.navigate(Routes.PROFILE) },
                        onOpenIncidents = { navController.navigate(Routes.INCIDENTS) },
                        onOpenScenarios = { navController.navigate(Routes.SCENARIO_TESTER) },
                        onOpenPrivacy = { navController.navigate(Routes.PRIVACY_CENTRE) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenBuddy = { navController.navigate(Routes.BUDDY_INCOMING) },
                        onOpenSosHistory = { navController.navigate(Routes.SOS_HISTORY) },
                        onOpenDirectory = { navController.navigate(Routes.DIRECTORY) },
                        onOpenVenues = { navController.navigate(Routes.VENUES) },
                        onOpenNearby = { navController.navigate(Routes.NEARBY) }
                    )
                }
                composable(Routes.PROFILE) {
                    ProfileScreen(
                        onBack = { navController.popBackStack() },
                        onOpenQrCard = { navController.navigate(Routes.QR_CARD) }
                    )
                }
                composable(Routes.QR_CARD) {
                    QrCardScreen(
                        onBack = { navController.popBackStack() },
                        onScan = { navController.navigate(Routes.QR_SCAN) }
                    )
                }
                composable(Routes.QR_SCAN) {
                    QrScanScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.DIRECTORY) {
                    DirectoryScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.NEARBY) {
                    NearbyScreen(
                        onBack = { navController.popBackStack() },
                        onOpenProfile = { navController.navigate(Routes.PROFILE) }
                    )
                }
                composable(Routes.VENUES) {
                    VenuesScreen(
                        onBack = { navController.popBackStack() },
                        onOpenVenue = { id -> navController.navigate(Routes.venueDetail(id)) },
                        onAddVenue = { navController.navigate(Routes.venueForm("new")) }
                    )
                }
                composable(Routes.VENUE_DETAIL) { backStackEntry ->
                    val venueId = backStackEntry.arguments?.getString("venueId").orEmpty()
                    VenueDetailScreen(
                        venueId = venueId,
                        onBack = { navController.popBackStack() },
                        onEdit = { id -> navController.navigate(Routes.venueForm(id)) }
                    )
                }
                composable(Routes.VENUE_FORM) { backStackEntry ->
                    val venueId = backStackEntry.arguments?.getString("venueId").orEmpty()
                    VenueFormScreen(
                        venueId = venueId,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SOS_HISTORY) {
                    SosHistoryScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.INCIDENTS) {
                    IncidentsScreen(
                        onOpenIncident = { id -> navController.navigate(Routes.incidentDetail(id)) },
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
                composable(Routes.ENVELOPE_DETAIL) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    EnvelopeDetailScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenTimeline = { id -> navController.navigate(Routes.timeline(id)) },
                        onReportChange = { id -> navController.navigate(Routes.invalidationDiff(id)) },
                        onReportIncident = { id -> navController.navigate(Routes.incidentForm(id)) },
                        onOpenSos = { navController.navigate(Routes.sos(envelopeId)) }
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
                    BuddyIncomingScreen(
                        onBack = { navController.popBackStack() },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenWatching = { navController.navigate(Routes.BUDDY_WATCHING) }
                    )
                }
                composable(Routes.BUDDY_WATCHING) {
                    BuddyWatchingScreen(
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    Routes.SOS,
                    arguments = listOf(
                        navArgument("envelopeId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { backStackEntry ->
                    SosScreen(
                        onBack = { navController.popBackStack() },
                        onStartEnvelope = { navController.navigate(Routes.COMPILE) },
                        envelopeId = backStackEntry.arguments?.getString("envelopeId")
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
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onSignOut = onSignOut
                    )
                }
            }
        }
    }
}
