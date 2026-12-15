package com.barsentinel.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.barsentinel.R
import com.barsentinel.ui.circle.CircleScreen
import com.barsentinel.ui.components.BarSentinelBottomBar
import com.barsentinel.ui.directory.DirectoryScreen
import com.barsentinel.ui.envelopes.EnvelopeDetailScreen
import com.barsentinel.ui.home.HomeScreen
import com.barsentinel.ui.incidents.IncidentDetailScreen
import com.barsentinel.ui.incidents.IncidentFormScreen
import com.barsentinel.ui.incidents.IncidentsScreen
import com.barsentinel.ui.nearby.NearbyScreen
import com.barsentinel.ui.privacy.PrivacyCentreScreen
import com.barsentinel.ui.profile.ProfileScreen
import com.barsentinel.ui.qr.QrCardScreen
import com.barsentinel.ui.qr.QrScanScreen
import com.barsentinel.ui.records.RecordsScreen
import com.barsentinel.ui.sos.SosHistoryScreen
import com.barsentinel.ui.sos.SosScreen
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.LocalReducedMotion
import com.barsentinel.ui.timeline.TimelineVerifyScreen
import com.barsentinel.ui.vault.EvidenceDetailScreen
import com.barsentinel.ui.vault.VaultScreen
import com.barsentinel.ui.venue.VenueDetailScreen
import com.barsentinel.ui.venue.VenueFormScreen
import com.barsentinel.ui.venue.VenuesScreen
import com.barsentinel.ui.watch.WatchMeScreen
import com.barsentinel.ui.you.YouScreen

/**
 * Single-activity navigation, SOS-first: four bottom tabs (Home,
 * Circle, Records, You). Home carries the giant SOS circle; Circle,
 * Records and You pin a full-width red SOS bar above the bottom bar,
 * so SOS is never more than one tap away. Detail screens show
 * neither bar.
 */
@Composable
fun BarSentinelNavGraph(
    onSignOut: () -> Unit,
    openSos: Boolean = false,
    onOpenSosHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    // Widget / shake trigger: land straight on SOS, once. Skip if
    // already on SOS and never stack a second SOS destination (C4).
    LaunchedEffect(openSos) {
        if (openSos) {
            val current = navController.currentDestination?.route
                ?.substringBefore('?')
            if (current != Routes.SOS.substringBefore('?')) {
                navController.navigate(Routes.sos()) {
                    launchSingleTop = true
                }
            }
            onOpenSosHandled()
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // While the keyboard is open the bottom bar hides. Scaffold
    // reserves the bar's full height in the content padding, and each
    // typing screen then adds imePadding on top of that, so the form
    // stopped a bar-height short of the keyboard and a pale empty band
    // popped up above it. Hiding the bar (and the pinned SOS bar with
    // it) collapses the reserved space; both return as soon as the
    // keyboard closes. derivedStateOf so the keyboard animation only
    // recomposes this when visibility flips, not on every inset frame.
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeVisible by remember(density, imeInsets) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val showBottomBar = currentRoute in Routes.bottomNavRoutes && !imeVisible
    val showPinnedSos = currentRoute in Routes.pinnedSosRoutes && !imeVisible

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
                Column {
                    if (showPinnedSos) {
                        PinnedSosBar(
                            onClick = {
                                navController.navigate(Routes.sos()) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                    BarSentinelBottomBar(
                        currentRoute = currentRoute ?: Routes.HOME,
                        onNavigate = { route -> switchTab(route) }
                    )
                }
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
                        onOpenSos = { id -> navController.navigate(Routes.sos(id)) },
                        onOpenWatch = { navController.navigate(Routes.WATCH) },
                        onOpenCircle = { switchTab(Routes.CIRCLE) },
                        onOpenYou = { switchTab(Routes.you()) }
                    )
                }
                composable(Routes.CIRCLE) {
                    CircleScreen(
                        onOpenProfile = { navController.navigate(Routes.PROFILE) },
                        // Signpost lands on You with trusted contacts open.
                        onOpenYouContacts = { switchTab(Routes.you("contacts")) },
                        onOpenNearby = { navController.navigate(Routes.NEARBY) },
                        onOpenQrScan = { navController.navigate(Routes.QR_SCAN) }
                    )
                }
                composable(Routes.RECORDS) {
                    RecordsScreen(
                        onOpenVault = { navController.navigate(Routes.RECORDS_VAULT) },
                        onOpenSosHistory = { navController.navigate(Routes.SOS_HISTORY) },
                        onOpenIncidents = { navController.navigate(Routes.INCIDENTS) },
                        onOpenVenues = { navController.navigate(Routes.VENUES) },
                        onOpenEnvelope = { id ->
                            navController.navigate(Routes.envelopeDetail(id))
                        }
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
                ) { entry ->
                    YouScreen(
                        onOpenProfile = { navController.navigate(Routes.PROFILE) },
                        onOpenQrCard = { navController.navigate(Routes.QR_CARD) },
                        onOpenPrivacy = { navController.navigate(Routes.PRIVACY_CENTRE) },
                        onOpenNearby = { navController.navigate(Routes.NEARBY) },
                        onOpenDirectory = { navController.navigate(Routes.DIRECTORY) },
                        onSignOut = onSignOut,
                        expandContacts =
                            entry.arguments?.getString("expand") == "contacts"
                    )
                }
                composable(Routes.WATCH) {
                    WatchMeScreen(
                        onBack = { navController.popBackStack() },
                        onOpenCircle = { switchTab(Routes.CIRCLE) }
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
                ) { entry ->
                    SosScreen(
                        onBack = { navController.popBackStack() },
                        onOpenCircle = { switchTab(Routes.CIRCLE) },
                        // "Start a plan" from SOS now starts a Watch-me
                        // check-in timer instead.
                        onStartEnvelope = { navController.navigate(Routes.WATCH) },
                        envelopeId = entry.arguments?.getString("envelopeId")
                    )
                }
                composable(Routes.RECORDS_VAULT) {
                    VaultScreen(
                        onOpenEvidence = { id ->
                            navController.navigate(Routes.evidenceDetail(id))
                        },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.EVIDENCE_DETAIL) { entry ->
                    val evidenceId = entry.arguments?.getString("evidenceId").orEmpty()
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
                        onOpenVenue = { id ->
                            navController.navigate(Routes.venueDetail(id))
                        },
                        onAddVenue = {
                            navController.navigate(Routes.venueForm("new"))
                        }
                    )
                }
                composable(Routes.VENUE_DETAIL) { entry ->
                    val venueId = entry.arguments?.getString("venueId").orEmpty()
                    VenueDetailScreen(
                        venueId = venueId,
                        onBack = { navController.popBackStack() },
                        onEdit = { id -> navController.navigate(Routes.venueForm(id)) }
                    )
                }
                composable(Routes.VENUE_FORM) { entry ->
                    val venueId = entry.arguments?.getString("venueId").orEmpty()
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
                        onOpenIncident = { id ->
                            navController.navigate(Routes.incidentDetail(id))
                        },
                        onNewReportFor = { id ->
                            navController.navigate(Routes.incidentForm(id))
                        },
                        onOpenEvidence = { id ->
                            navController.navigate(Routes.evidenceDetail(id))
                        },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.INCIDENT_FORM) { entry ->
                    val envelopeId = entry.arguments?.getString("envelopeId").orEmpty()
                    IncidentFormScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onSaved = { navController.popBackStack() }
                    )
                }
                composable(Routes.INCIDENT_DETAIL) { entry ->
                    val envelopeId = entry.arguments?.getString("envelopeId").orEmpty()
                    IncidentDetailScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenEvidence = { id ->
                            navController.navigate(Routes.evidenceDetail(id))
                        }
                    )
                }
                composable(Routes.ENVELOPE_DETAIL) { entry ->
                    val envelopeId = entry.arguments?.getString("envelopeId").orEmpty()
                    EnvelopeDetailScreen(
                        envelopeId = envelopeId,
                        onBack = { navController.popBackStack() },
                        onOpenTimeline = { id ->
                            navController.navigate(Routes.timeline(id))
                        },
                        // The context-change diff screen is retired; a
                        // changed situation now means a fresh Watch-me
                        // timer. (EnvelopeDetail's button label is the
                        // coordinator's to update.)
                        onReportChange = { navController.navigate(Routes.WATCH) },
                        onReportIncident = { id ->
                            navController.navigate(Routes.incidentForm(id))
                        },
                        onOpenSos = { navController.navigate(Routes.sos(envelopeId)) },
                        onAddTrustedContact = { switchTab(Routes.you("contacts")) }
                    )
                }
                composable(Routes.TIMELINE) { entry ->
                    val envelopeId = entry.arguments?.getString("envelopeId").orEmpty()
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

/**
 * Direction C's pinned SOS bar: full-width red, one tap to the SOS
 * screen, shown above the bottom bar on Circle, Records and You
 * (Home already carries the giant SOS circle).
 */
@Composable
private fun PinnedSosBar(onClick: () -> Unit) {
    val description = stringResource(R.string.sos_bar_hint)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
            .heightIn(min = 56.dp)
            .semantics {
                role = Role.Button
                contentDescription = description
            },
        shape = RoundedCornerShape(18.dp),
        color = BentoSos,
        contentColor = BentoOnTile,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = stringResource(R.string.sos_bar_label),
                maxLines = 1,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
            if (LocalDensity.current.fontScale <= 1.3f) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.sos_bar_hint),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BentoOnTile.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}
