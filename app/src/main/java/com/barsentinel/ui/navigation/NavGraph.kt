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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.barsentinel.ui.buddy.BuddyScreen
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
import com.barsentinel.ui.nearby.NearbyScreen
import com.barsentinel.ui.qr.QrCardScreen
import com.barsentinel.ui.qr.QrScanScreen
import com.barsentinel.ui.venue.VenueDetailScreen
import com.barsentinel.ui.venue.VenueFormScreen
import com.barsentinel.ui.venue.VenuesScreen
import com.barsentinel.ui.profile.ProfileScreen
import com.barsentinel.ui.you.YouScreen
import com.barsentinel.ui.sos.SosHistoryScreen
import com.barsentinel.ui.sos.SosScreen
import com.barsentinel.ui.privacy.PrivacyCentreScreen
import com.barsentinel.ui.timeline.TimelineVerifyScreen
import com.barsentinel.ui.vault.EvidenceDetailScreen
import com.barsentinel.ui.vault.VaultScreen
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.LocalReducedMotion

/**
 * Single-activity navigation. Five bottom tabs (Direction A): Home,
 * Plans, Buddy, Vault, You. Everything else is one tap from a tab.
 */
@Composable
fun BarSentinelNavGraph(onSignOut: () -> Unit) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // While the keyboard is open the bottom bar hides. Scaffold
    // reserves the bar's full height (~88dp) in the content padding,
    // and each typing screen then adds imePadding on top of that, so
    // the form stopped a bar-height short of the keyboard and a pale
    // empty band popped up above it (on devices that resize the
    // window for the keyboard, the white pill itself sat there).
    // Hiding the bar collapses the reserved space; the bar returns
    // as soon as the keyboard closes.
    // derivedStateOf so the keyboard animation only recomposes this
    // when visibility flips, not on every inset frame.
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeVisible by remember(density, imeInsets) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val showBottomBar = currentRoute in Routes.bottomNavRoutes && !imeVisible

    val reducedMotion = LocalReducedMotion.current
    // Tab switching the same way the bottom bar does it, so tab
    // destinations never stack on top of each other. (The earlier
    // saveState/restoreState combination restored the wrong tab on this
    // Navigation version, so no state is saved across tabs.)
    fun switchTab(route: String) {
        // Compare base routes: a destination pattern may carry an
        // optional arg ("you?expand={expand}") the tab route omits.
        if (route.substringBefore('?') != currentRoute?.substringBefore('?')) {
            navController.navigate(route) {
                popUpTo(Routes.HOME)
                launchSingleTop = true
            }
        }
    }
    Scaffold(
        containerColor = BentoBackground,
        bottomBar = {
            if (showBottomBar) {
                BarSentinelBottomBar(
                    currentRoute = currentRoute ?: Routes.HOME,
                    onNavigate = { route -> switchTab(route) }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BentoBackground)
                .padding(padding)
                // The Scaffold padding already accounts for the status
                // bar, navigation bar and bottom bar. Consuming it
                // here means a screen's imePadding only adds the part
                // of the keyboard height not already reserved, so
                // typing content lands flush on top of the keyboard
                // instead of floating a bar-height above it with a
                // pale strip in between.
                .consumeWindowInsets(padding)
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
                        onStartEnvelope = { navController.navigate(Routes.compile()) },
                        onStartPractice = {
                            navController.navigate(Routes.compile(practice = true))
                        },
                        onOpenEnvelope = { id -> navController.navigate(Routes.envelopeDetail(id)) },
                        onOpenBuddyTab = { switchTab(Routes.BUDDY) },
                        onOpenYouTab = { switchTab(Routes.you()) },
                        onOpenDirectory = { navController.navigate(Routes.DIRECTORY) },
                        onOpenNearby = { navController.navigate(Routes.NEARBY) },
                        onOpenIncidents = { navController.navigate(Routes.INCIDENTS) },
                        onOpenVenues = { navController.navigate(Routes.VENUES) },
                        onOpenSosHistory = { navController.navigate(Routes.SOS_HISTORY) },
                        onOpenTimeline = { id -> navController.navigate(Routes.timeline(id)) },
                        onOpenSos = { id -> navController.navigate(Routes.sos(id)) },
                        onOpenPlans = { switchTab(Routes.ENVELOPES) }
                    )
                }
                composable(Routes.ENVELOPES) {
                    EnvelopesScreen(
                        onOpenEnvelope = { id -> navController.navigate(Routes.envelopeDetail(id)) },
                        onStartEnvelope = { navController.navigate(Routes.compile()) }
                    )
                }
                composable(Routes.BUDDY) {
                    BuddyScreen(
                        onOpenProfile = { navController.navigate(Routes.PROFILE) },
                        // Signpost lands on You with trusted contacts open.
                        onOpenYouContacts = { switchTab(Routes.you("contacts")) }
                    )
                }
                composable(Routes.VAULT) {
                    VaultScreen(
                        onOpenEvidence = { id -> navController.navigate(Routes.evidenceDetail(id)) },
                        onOpenIncidents = { navController.navigate(Routes.INCIDENTS) }
                    )
                }
                composable(
                    Routes.YOU,
                    arguments = listOf(
                        navArgument("expand") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { backStackEntry ->
                    YouScreen(
                        onOpenProfile = { navController.navigate(Routes.PROFILE) },
                        onOpenQrCard = { navController.navigate(Routes.QR_CARD) },
                        onOpenPrivacy = { navController.navigate(Routes.PRIVACY_CENTRE) },
                        onOpenNearby = { navController.navigate(Routes.NEARBY) },
                        onSignOut = onSignOut,
                        expandContacts =
                            backStackEntry.arguments?.getString("expand") == "contacts"
                    )
                }
                composable(Routes.EVIDENCE_DETAIL) { backStackEntry ->
                    val evidenceId = backStackEntry.arguments?.getString("evidenceId").orEmpty()
                    EvidenceDetailScreen(
                        evidenceId = evidenceId,
                        onBack = { navController.popBackStack() }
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
                composable(
                    Routes.COMPILE,
                    arguments = listOf(
                        navArgument("practice") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { backStackEntry ->
                    CompileFlowScreen(
                        practice = backStackEntry.arguments
                            ?.getBoolean("practice") == true,
                        onExit = { navController.popBackStack() },
                        onOpenSavedPlan = { id ->
                            navController.navigate(Routes.envelopeDetail(id))
                        }
                    )
                }
                composable(Routes.ENVELOPE_DETAIL) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    EnvelopeDetailScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenTimeline = { id -> navController.navigate(Routes.timeline(id)) },
                        onReportChange = { id -> navController.navigate(Routes.invalidationDiff(id)) },
                        onReportIncident = { id -> navController.navigate(Routes.incidentForm(id)) },
                        onOpenSos = { navController.navigate(Routes.sos(envelopeId)) },
                        onAddTrustedContact = { switchTab(Routes.you("contacts")) }
                    )
                }
                composable(Routes.INVALIDATION_DIFF) { backStackEntry ->
                    val envelopeId = backStackEntry.arguments?.getString("envelopeId").orEmpty()
                    InvalidationDiffScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenCompile = { navController.navigate(Routes.compile()) }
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
                        onStartEnvelope = { navController.navigate(Routes.compile()) },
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
                composable(Routes.PRIVACY_CENTRE) {
                    PrivacyCentreScreen(onBack = { navController.popBackStack() })
                }
            }
        }
    }
}
