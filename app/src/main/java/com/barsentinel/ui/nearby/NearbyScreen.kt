package com.barsentinel.ui.nearby

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.UserDao
import com.barsentinel.data.nearby.FirestoreDiscoverableRepository
import com.barsentinel.data.nearby.FirestoreDiscoverableRepository.NearbyError
import com.barsentinel.data.nearby.FirestoreDiscoverableRepository.Result
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.nearby.NearbyAdvocates
import com.barsentinel.ui.UiMessage
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.resolve
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoSurface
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

/**
 * Nearby advocates: SHAREit-style discovery between advocates who
 * opted in. Off by default; publishing sends name, practice areas,
 * chamber area and a coarse ~1 km grid cell only — never an exact
 * position. Search sorts on this phone; the searcher's position is
 * never uploaded. An empty result is shown as empty: no seeded or
 * sample advocates, ever.
 */

enum class NearbySearchState { IDLE, SEARCHING, DONE, FAILED }

data class NearbyUiState(
    val isLoading: Boolean = true,
    val notSignedIn: Boolean = false,
    val hasProfileName: Boolean = false,
    val discoverableOn: Boolean = false,
    val showPhone: Boolean = false,
    val discoverableBusy: Boolean = false,
    val searchState: NearbySearchState = NearbySearchState.IDLE,
    val results: List<NearbyAdvocates.NearbyResult> = emptyList(),
    val message: UiMessage? = null
)

class NearbyViewModel(
    private val authRepository: AuthRepository,
    private val userDao: UserDao,
    private val repository: FirestoreDiscoverableRepository,
    private val settingsStore: SettingsStore
) : ViewModel() {

    private val _state = MutableStateFlow(NearbyUiState())
    val state: StateFlow<NearbyUiState> = _state.asStateFlow()

    private var uid: String? = null
    private var profileName: String = ""
    private var practiceAreas: String = ""
    private var chamberArea: String = ""
    private var ownPhone: String = ""

    init {
        viewModelScope.launch {
            val user = authRepository.currentUser()
            if (user == null) {
                _state.update { it.copy(isLoading = false, notSignedIn = true) }
                return@launch
            }
            uid = user.uid
            val profile = userDao.getById(user.uid)
            profileName = profile?.displayName?.trim().orEmpty()
                .ifEmpty { user.displayName?.trim().orEmpty() }
            practiceAreas = profile?.practiceAreas?.trim().orEmpty()
            chamberArea = profile?.chamber?.trim().orEmpty()
            ownPhone = profile?.phone?.trim().orEmpty()
                .ifEmpty { settingsStore.ownPhone.trim() }
            val on = settingsStore.isDiscoverable(user.uid)
            _state.update {
                it.copy(
                    isLoading = false,
                    hasProfileName = profileName.isNotEmpty(),
                    discoverableOn = on,
                    showPhone = settingsStore.discoverableShowPhone
                )
            }
            // While discoverable, opening this screen refreshes the
            // listing's area and freshness. Silent: if the fix or the
            // write fails, the listing simply ages and stops showing
            // after a day — the switch state stays truthful either way.
            if (on) publishListing(showPhone = settingsStore.discoverableShowPhone, silent = true)
        }
    }

    /** Caller (the screen) guarantees location permission is granted. */
    fun setDiscoverable(on: Boolean) {
        val userId = uid ?: return
        if (_state.value.discoverableBusy) return
        if (on && profileName.isEmpty()) return
        _state.update { it.copy(discoverableBusy = true, message = null) }
        viewModelScope.launch {
            if (on) {
                val published = publishListing(showPhone = _state.value.showPhone, silent = false)
                if (published) {
                    settingsStore.setDiscoverable(userId, _state.value.showPhone)
                    _state.update { it.copy(discoverableBusy = false, discoverableOn = true) }
                } else {
                    _state.update { it.copy(discoverableBusy = false, discoverableOn = false) }
                }
            } else {
                when (val result = repository.remove(userId)) {
                    is Result.Ok -> {
                        settingsStore.setDiscoverable(null, showPhone = _state.value.showPhone)
                        _state.update { it.copy(discoverableBusy = false, discoverableOn = false) }
                    }
                    is Result.Failed -> {
                        // Honest: still discoverable until the delete lands.
                        _state.update {
                            it.copy(
                                discoverableBusy = false,
                                discoverableOn = true,
                                message = removeFailureMessage(result.error)
                            )
                        }
                    }
                }
            }
        }
    }

    fun setShowPhone(show: Boolean) {
        if (_state.value.discoverableBusy) return
        val previous = _state.value.showPhone
        _state.update { it.copy(showPhone = show, message = null) }
        settingsStore.discoverableShowPhone = show
        if (!_state.value.discoverableOn) return
        // Republish without/with the number right away. If that
        // fails, the switch goes back: it must match the listing
        // other advocates can actually see.
        _state.update { it.copy(discoverableBusy = true) }
        viewModelScope.launch {
            val published = publishListing(showPhone = show, silent = false)
            if (published) {
                uid?.let { settingsStore.setDiscoverable(it, show) }
                _state.update { it.copy(discoverableBusy = false) }
            } else {
                settingsStore.discoverableShowPhone = previous
                _state.update { it.copy(discoverableBusy = false, showPhone = previous) }
            }
        }
    }

    /** Caller (the screen) guarantees location permission is granted. */
    fun search() {
        val userId = uid ?: return
        if (_state.value.searchState == NearbySearchState.SEARCHING) return
        _state.update { it.copy(searchState = NearbySearchState.SEARCHING, message = null) }
        viewModelScope.launch {
            val fix = repository.currentFix()
            if (fix == null) {
                _state.update {
                    it.copy(
                        searchState = NearbySearchState.FAILED,
                        message = UiMessage.Res(R.string.nearby_no_fix)
                    )
                }
                return@launch
            }
            when (val result = repository.fetchListings()) {
                is Result.Ok -> {
                    val nearby = NearbyAdvocates.nearbyResults(
                        listings = result.value,
                        ownUid = userId,
                        ownLatitude = fix.latitude,
                        ownLongitude = fix.longitude,
                        nowEpochMillis = System.currentTimeMillis()
                    )
                    _state.update {
                        it.copy(searchState = NearbySearchState.DONE, results = nearby)
                    }
                }
                is Result.Failed -> {
                    _state.update {
                        it.copy(
                            searchState = NearbySearchState.FAILED,
                            message = errorMessage(result.error)
                        )
                    }
                }
            }
        }
    }

    /**
     * Publishes the listing from a fresh fix. Returns true only when
     * the write landed; on failure (unless [silent]) the message says
     * why and the caller leaves the switch as it was.
     */
    private suspend fun publishListing(showPhone: Boolean, silent: Boolean): Boolean {
        val userId = uid ?: return false
        val fix = repository.currentFix()
        if (fix == null) {
            if (!silent) {
                _state.update { it.copy(message = UiMessage.Res(R.string.nearby_no_fix)) }
            }
            return false
        }
        val payload = NearbyAdvocates.listingPayload(
            name = profileName,
            practiceAreas = practiceAreas,
            chamberArea = chamberArea,
            cell = NearbyAdvocates.coarseCell(fix.latitude, fix.longitude),
            phone = if (showPhone) ownPhone else null,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        return when (val result = repository.publish(userId, payload)) {
            is Result.Ok -> true
            is Result.Failed -> {
                if (!silent) {
                    _state.update {
                        it.copy(
                            message = if (result.error == NearbyError.FAILED) {
                                UiMessage.Res(R.string.nearby_publish_failed)
                            } else {
                                errorMessage(result.error)
                            }
                        )
                    }
                }
                false
            }
        }
    }

    private fun removeFailureMessage(error: NearbyError): UiMessage =
        if (error == NearbyError.FAILED) {
            UiMessage.Res(R.string.nearby_remove_failed)
        } else {
            errorMessage(error)
        }

    private fun errorMessage(error: NearbyError): UiMessage = UiMessage.Res(
        when (error) {
            NearbyError.NOT_CONFIGURED -> R.string.nearby_error_not_configured
            NearbyError.RULES_NOT_PUBLISHED -> R.string.nearby_error_rules
            NearbyError.TIMED_OUT -> R.string.nearby_error_timeout
            NearbyError.FAILED -> R.string.nearby_error_failed
        }
    )
}

class NearbyViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(NearbyViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return NearbyViewModel(
            container.authRepository,
            container.userDao,
            container.discoverableRepository,
            container.settingsStore
        ) as T
    }
}

private enum class PendingAction { ENABLE_DISCOVERABLE, SEARCH }

@Composable
fun NearbyScreen(
    onBack: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as BarSentinelApp).container }
    val viewModel: NearbyViewModel = viewModel(factory = NearbyViewModelFactory(container))
    val state by viewModel.state.collectAsState()

    var expandedUid by remember { mutableStateOf<String?>(null) }
    var dialFailed by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<PendingAction?>(null) }
    var showRationale by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    var approximateOnly by remember { mutableStateOf(false) }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        approximateOnly = !fine && coarse
        return fine || coarse
    }

    fun runPending(action: PendingAction) {
        when (action) {
            PendingAction.ENABLE_DISCOVERABLE -> viewModel.setDiscoverable(true)
            PendingAction.SEARCH -> viewModel.search()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val action = pendingAction
        pendingAction = null
        if (granted) {
            permissionDenied = false
            hasLocationPermission()
            if (action != null) runPending(action)
        } else {
            permissionDenied = true
        }
    }

    fun withLocationPermission(action: PendingAction) {
        if (hasLocationPermission()) {
            permissionDenied = false
            runPending(action)
        } else {
            pendingAction = action
            showRationale = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasLocationPermission()) {
                permissionDenied = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showRationale) {
        AlertDialog(
            onDismissRequest = {
                showRationale = false
                pendingAction = null
            },
            title = { Text(stringResource(R.string.nearby_permission_rationale_title)) },
            text = { Text(stringResource(R.string.nearby_permission_rationale_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }) { Text(stringResource(R.string.common_allow)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRationale = false
                    pendingAction = null
                }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = TextPrimary
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.nearby_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.nearby_intro),
                color = TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(18.dp))

            if (state.notSignedIn) {
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoMustardSoft
                ) {
                    Text(
                        stringResource(R.string.nearby_not_signed_in),
                        color = BentoInk,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                DiscoverableCard(
                    state = state,
                    onToggle = { on ->
                        if (on) {
                            withLocationPermission(PendingAction.ENABLE_DISCOVERABLE)
                        } else {
                            viewModel.setDiscoverable(false)
                        }
                    },
                    onShowPhone = { show -> viewModel.setShowPhone(show) },
                    onOpenProfile = onOpenProfile
                )
                Spacer(modifier = Modifier.height(14.dp))

                val searching = state.searchState == NearbySearchState.SEARCHING
                BentoButton(
                    text = stringResource(
                        when {
                            searching -> R.string.nearby_searching
                            state.searchState == NearbySearchState.DONE ||
                                state.searchState == NearbySearchState.FAILED ->
                                R.string.nearby_refresh
                            else -> R.string.nearby_find
                        }
                    ),
                    onClick = { withLocationPermission(PendingAction.SEARCH) },
                    enabled = !searching && !state.isLoading
                )

                if (permissionDenied) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoBrickSoft
                    ) {
                        Text(
                            stringResource(R.string.nearby_permission_denied),
                            color = BentoInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            runCatching { context.startActivity(intent) }
                        }) {
                            Text(stringResource(R.string.common_open_app_settings))
                        }
                    }
                }

                val message = state.message
                if (message != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoBrickSoft
                    ) {
                        Text(
                            message.resolve(),
                            color = BentoInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (dialFailed) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoMustardSoft
                    ) {
                        Text(
                            stringResource(R.string.nearby_no_dialler),
                            color = BentoInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (state.searchState == NearbySearchState.DONE) {
                    if (approximateOnly) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.nearby_approximate),
                            color = TextMuted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    if (state.results.isEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                            BentoIconChip(
                                icon = Icons.Filled.People,
                                containerColor = BentoTealSoft,
                                contentColor = BentoTeal
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.nearby_empty_title),
                                color = BentoInk,
                                fontSize = 17.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.nearby_empty_body),
                                color = TextSecondary,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp
                            )
                        }
                    } else {
                        for (result in state.results) {
                            Spacer(modifier = Modifier.height(10.dp))
                            NearbyTile(
                                result = result,
                                expanded = expandedUid == result.listing.uid,
                                onToggleExpand = {
                                    expandedUid =
                                        if (expandedUid == result.listing.uid) null
                                        else result.listing.uid
                                },
                                onCall = { phone ->
                                    // ACTION_DIAL opens the dialler; never calls by itself.
                                    val intent = Intent(
                                        Intent.ACTION_DIAL,
                                        Uri.parse("tel:$phone")
                                    )
                                    dialFailed = runCatching {
                                        context.startActivity(intent)
                                    }.isFailure
                                },
                                onMessage = { phone ->
                                    val intent = Intent(
                                        Intent.ACTION_SENDTO,
                                        Uri.parse("smsto:$phone")
                                    )
                                    dialFailed = runCatching {
                                        context.startActivity(intent)
                                    }.isFailure
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverableCard(
    state: NearbyUiState,
    onToggle: (Boolean) -> Unit,
    onShowPhone: (Boolean) -> Unit,
    onOpenProfile: () -> Unit
) {
    val on = state.discoverableOn
    val titleColor = if (on) BentoOnTile else BentoInk
    val bodyColor = if (on) BentoOnTileMuted else TextSecondary
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (on) BentoTeal else BentoSurface,
        contentColor = titleColor
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.nearby_discoverable_title),
                color = titleColor,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f)
            )
            val switchLabel = stringResource(R.string.nearby_discoverable_title)
            Switch(
                checked = on,
                onCheckedChange = onToggle,
                enabled = !state.discoverableBusy && !state.isLoading && state.hasProfileName,
                modifier = Modifier.semantics { contentDescription = switchLabel },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BentoOnTile,
                    checkedTrackColor = BentoMustard,
                    checkedBorderColor = BentoMustard,
                    uncheckedThumbColor = BentoOnTile,
                    uncheckedTrackColor = BentoBorder,
                    uncheckedBorderColor = BentoBorder
                )
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(
                if (on) R.string.nearby_discoverable_on
                else R.string.nearby_discoverable_explain
            ),
            color = bodyColor,
            fontSize = 13.5.sp,
            lineHeight = 19.sp
        )
        if (!state.hasProfileName && !state.isLoading) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                stringResource(R.string.nearby_needs_profile_name),
                color = BentoBrick,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onOpenProfile) {
                Text(stringResource(R.string.nearby_open_profile))
            }
        }
        if (on) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.nearby_show_phone),
                        color = titleColor,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.nearby_show_phone_explain),
                        color = bodyColor,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                val phoneSwitchLabel = stringResource(R.string.nearby_show_phone)
                Switch(
                    checked = state.showPhone,
                    onCheckedChange = onShowPhone,
                    enabled = !state.discoverableBusy,
                    modifier = Modifier.semantics { contentDescription = phoneSwitchLabel },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BentoOnTile,
                        checkedTrackColor = BentoMustard,
                        checkedBorderColor = BentoMustard,
                        uncheckedThumbColor = BentoOnTile,
                        uncheckedTrackColor = BentoBorder,
                        uncheckedBorderColor = BentoBorder
                    )
                )
            }
        }
    }
}

@Composable
private fun NearbyTile(
    result: NearbyAdvocates.NearbyResult,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val listing = result.listing
    val bandText = bandLabel(result.band)
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onToggleExpand
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(BentoMustard, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    initialsOf(listing.name),
                    color = BentoMustardInk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    listing.name,
                    color = BentoInk,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                val subtitle = listOf(listing.practiceAreas, listing.chamberArea)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        subtitle,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            BentoPill(
                text = bandText.uppercase(),
                containerColor = BentoTealSoft,
                contentColor = BentoTeal,
                showDot = false
            )
        }
        if (expanded) {
            Spacer(modifier = Modifier.height(14.dp))
            if (listing.practiceAreas.isNotEmpty()) {
                DetailLine(
                    label = stringResource(R.string.nearby_detail_practice),
                    value = listing.practiceAreas
                )
            }
            if (listing.chamberArea.isNotEmpty()) {
                DetailLine(
                    label = stringResource(R.string.nearby_detail_area),
                    value = listing.chamberArea
                )
            }
            Text(
                stringResource(R.string.nearby_self_declared),
                color = TextMuted,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            val phone = listing.phone
            if (phone != null) {
                Row {
                    BentoButton(
                        text = stringResource(R.string.nearby_call),
                        onClick = { onCall(phone) },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    BentoButton(
                        text = stringResource(R.string.nearby_message),
                        onClick = { onMessage(phone) },
                        modifier = Modifier.weight(1f),
                        containerColor = BentoSurface,
                        contentColor = BentoInk
                    )
                }
            } else {
                Text(
                    stringResource(R.string.nearby_no_number),
                    color = TextSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Text(
        label.uppercase(),
        color = TextMuted,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp
    )
    Text(
        value,
        color = BentoInk,
        fontSize = 14.5.sp,
        lineHeight = 20.sp
    )
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun bandLabel(band: NearbyAdvocates.DistanceBand): String = when (band) {
    NearbyAdvocates.DistanceBand.WITHIN_1_KM -> stringResource(R.string.nearby_band_within_1)
    NearbyAdvocates.DistanceBand.KM_1_TO_5 -> stringResource(R.string.nearby_band_1_5)
    NearbyAdvocates.DistanceBand.KM_5_TO_20 -> stringResource(R.string.nearby_band_5_20)
}

/** First letters of the first two name words, for the avatar tile. */
private fun initialsOf(name: String): String =
    name.trim().split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }
