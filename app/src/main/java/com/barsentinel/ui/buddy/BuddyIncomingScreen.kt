package com.barsentinel.ui.buddy

import com.barsentinel.ui.formatAppDateTime
import com.barsentinel.ui.tierLabel
import com.barsentinel.ui.resolve
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.UiMessage
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.buddy.BuddyResult
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.buddy.BuddyListState
import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.buddy.Proposal
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Incoming buddy requests: the proposals addressed to my own phone number. */
data class BuddyIncomingUiState(
    val isLoading: Boolean = true,
    /** My own normalised phone number; blank when none is saved in my profile. */
    val myPhoneNormalized: String = "",
    val incoming: List<Proposal> = emptyList(),
    /**
     * True when the list could not be loaded at all — offline with
     * nothing cached, or the listener failed. Distinct from an empty
     * list: the screen says "couldn't load", never "no requests",
     * for a list it never saw.
     */
    val listUnavailable: Boolean = false,
    /** Id of the proposal being answered right now; its buttons are disabled while set. */
    val workingProposalId: String? = null,
    val confirmation: UiMessage? = null,
    val error: UiMessage? = null
)

class BuddyIncomingViewModel(container: AppContainer) : ViewModel() {

    private val authRepository = container.authRepository
    private val buddyRepository = container.buddyRepository
    private val userDao = container.userDao

    private val _state = MutableStateFlow(BuddyIncomingUiState())
    val state: StateFlow<BuddyIncomingUiState> = _state.asStateFlow()

    private var myUid: String? = null

    init {
        viewModelScope.launch {
            val user = authRepository.currentUser()
            val currentUid = user?.uid
            myUid = currentUid
            val rawPhone = if (currentUid != null) {
                userDao.getById(currentUid)?.phone.orEmpty()
            } else {
                ""
            }
            val normalized = PhoneNormalization.normalize(rawPhone)
            if (normalized.isBlank()) {
                _state.update { it.copy(myPhoneNormalized = normalized, isLoading = false) }
            } else {
                // Loading stays true until the list answers (Loaded or
                // Unavailable): clearing it here would flash "no
                // requests" for a list that has not arrived yet.
                _state.update { it.copy(myPhoneNormalized = normalized) }
                buddyRepository.observeIncoming(normalized).collect { update ->
                    when (update) {
                        BuddyListState.Loading -> {
                            _state.update { it.copy(isLoading = true) }
                        }
                        is BuddyListState.Loaded -> {
                            _state.update {
                                it.copy(
                                    isLoading = false,
                                    incoming = update.proposals,
                                    listUnavailable = false
                                )
                            }
                        }
                        BuddyListState.Unavailable -> {
                            _state.update { it.copy(isLoading = false, listUnavailable = true) }
                        }
                    }
                }
            }
        }
    }

    fun accept(proposal: Proposal) {
        answer(proposal, accept = true)
    }

    fun decline(proposal: Proposal) {
        answer(proposal, accept = false)
    }

    private fun answer(proposal: Proposal, accept: Boolean) {
        val stateValue = _state.value
        if (stateValue.workingProposalId != null) return
        val uid = myUid
        if (uid == null) {
            _state.update { it.copy(error = UiMessage.Res(R.string.buddy_incoming_sign_in)) }
            return
        }
        _state.update { it.copy(workingProposalId = proposal.id, error = null, confirmation = null) }
        viewModelScope.launch {
            val result = if (accept) {
                buddyRepository.acceptProposal(proposal.id, uid ?: "")
            } else {
                buddyRepository.declineProposal(proposal.id, uid ?: "")
            }
            when (result) {
                is BuddyResult.Ok -> {
                    _state.update {
                        it.copy(
                            workingProposalId = null,
                            confirmation = if (accept) {
                                UiMessage.Res(R.string.buddy_incoming_watching)
                            } else {
                                UiMessage.Res(R.string.buddy_incoming_declined)
                            }
                        )
                    }
                }
                is BuddyResult.Failed -> {
                    _state.update { it.copy(workingProposalId = null, error = UiMessage.Text(result.message)) }
                }
            }
        }
    }
}

class BuddyIncomingViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(BuddyIncomingViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return BuddyIncomingViewModel(container) as T
    }
}

/**
 * Buddy incoming requests (spec §11, screen 6). Real Firestore data only:
 * pending proposals addressed to the phone number saved in my profile.
 * Accepting binds my uid to the proposal; the duty summary is status
 * only while healthy — no map, and an alert + SMS on a missed check-in.
 */
@Composable
fun BuddyIncomingScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWatching: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: BuddyIncomingViewModel = viewModel(
        factory = BuddyIncomingViewModelFactory(app.container)
    )
    val state by viewModel.state.collectAsState()
    val stateValue = state
    var notificationsGranted by remember {
        mutableStateOf(hasNotificationPermission(context))
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsGranted = granted }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                stringResource(R.string.buddy_incoming_title),
                color = TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                stringResource(R.string.buddy_incoming_subtitle),
                color = TextMuted,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !notificationsGranted
            ) {
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoMustardSoft
                ) {
                    Text(
                        stringResource(R.string.buddy_incoming_notify),
                        color = BentoMustardInk, fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BentoButton(
                        text = stringResource(R.string.buddy_incoming_allow_notify),
                        onClick = {
                            notificationLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (stateValue.isLoading) {
                Text(stringResource(R.string.common_loading), color = TextSecondary, fontSize = 14.sp)
            } else if (stateValue.myPhoneNormalized.isBlank()) {
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.buddy_incoming_save_phone),
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.buddy_incoming_save_phone_hint),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    BentoButton(text = stringResource(R.string.buddy_incoming_open_settings), onClick = onOpenSettings)
                }
            } else if (stateValue.listUnavailable) {
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoBrickSoft
                ) {
                    Text(
                        stringResource(R.string.buddy_incoming_unavailable),
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.buddy_incoming_unavailable_hint),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else if (stateValue.incoming.isEmpty()) {
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.buddy_incoming_none),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                stateValue.incoming.forEach { proposal ->
                    val working = stateValue.workingProposalId == proposal.id
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        BentoPill(
                            text = stringResource(R.string.status_proposed),
                            containerColor = BentoMustardSoft,
                            contentColor = BentoMustardInk
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            proposal.advocateName,
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "${engagementLabel(proposal.envelopeType)} · ${proposal.areaLabel}",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        IncomingRow(stringResource(R.string.envelope_detail_starts), formatLocalTime(proposal.startEpochMillis))
                        IncomingRow(stringResource(R.string.envelope_detail_expected_end), formatLocalTime(proposal.expectedEndEpochMillis))
                        IncomingRow(stringResource(R.string.envelope_detail_checkin_every), stringResource(R.string.common_minutes, proposal.intervalMinutes))
                        IncomingRow(stringResource(R.string.envelope_detail_tier), tierLabel(proposal.tier))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.buddy_incoming_privacy),
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        BentoButton(
                            text = if (working) stringResource(R.string.buddy_incoming_working) else stringResource(R.string.buddy_incoming_accept),
                            onClick = { viewModel.accept(proposal) },
                            enabled = !working && stateValue.workingProposalId == null
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        BentoButton(
                            text = stringResource(R.string.buddy_incoming_decline),
                            onClick = { viewModel.decline(proposal) },
                            enabled = !working && stateValue.workingProposalId == null,
                            containerColor = BentoSurfaceMuted,
                            contentColor = BentoSlate
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            val incomingError = stateValue.error
            if (incomingError != null) {
                Spacer(modifier = Modifier.height(4.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoBrickSoft
                ) {
                    Text(
                        incomingError.resolve(),
                        color = BentoBrick,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            val incomingConfirmation = stateValue.confirmation
            if (incomingConfirmation != null) {
                Spacer(modifier = Modifier.height(4.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoTealSoft
                ) {
                    Text(
                        incomingConfirmation.resolve(),
                        color = BentoTeal,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(6.dp))
            BentoButton(
                text = stringResource(R.string.buddy_incoming_watching_link),
                onClick = onOpenWatching,
                containerColor = BentoSurface,
                contentColor = BentoSlate
            )
        }
    }
}

@Composable
private fun IncomingRow(label: String, value: String) {
    // Both sides share the row equally: the label wraps inside its half
    // and the value wraps right-aligned inside its half. An unweighted
    // value would take its full width first and crush a long Bangla
    // label (or a 200% font scale) into a sliver.
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            label,
            color = TextMuted,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun formatLocalTime(epochMillis: Long): String = formatAppDateTime(epochMillis)


private fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED
}
