package com.barsentinel.ui.nearby

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import com.barsentinel.ui.components.ProfileAvatar
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.window.DialogProperties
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
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.EmptyState
import com.barsentinel.ui.components.DisclosureRow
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
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    /** The fetch hit its cap; more advocates may be near than are shown. */
    val searchMaybeMore: Boolean = false,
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
    private var authName: String = ""
    private var profileName: String = ""
    private var practiceAreas: String = ""
    private var chamberArea: String = ""
    private var ownPhone: String = ""

    /** Profile fields as last published, so a resume only republishes on change. */
    private var lastPublishedKey: String? = null

    /**
     * Listing mutations are serialised: init refresh, resume
     * republish, on/off and show-phone never overlap, so a publish
     * can never land after the remove that was meant to undo it.
     * [listingGeneration] + [desiredOn] are updated synchronously on
     * every toggle; a publish rechecks them at write time and
     * abandons a superseded write instead of resurrecting a listing
     * the advocate just turned off.
     */
    private val listingMutex = Mutex()
    @Volatile private var listingGeneration = 0L
    @Volatile private var desiredOn: Boolean? = null
    private var pendingMutations = 0

    private fun beginMutation() {
        synchronized(this) { pendingMutations++ }
        _state.update { it.copy(discoverableBusy = true) }
    }

    private fun endMutation() {
        val remaining = synchronized(this) { --pendingMutations }
        if (remaining <= 0) {
            _state.update { it.copy(discoverableBusy = false) }
        }
    }

    init {
        viewModelScope.launch {
            val user = authRepository.currentUser()
            if (user == null) {
                _state.update { it.copy(isLoading = false, notSignedIn = true) }
                return@launch
            }
            uid = user.uid
            authName = user.displayName?.trim().orEmpty()
            loadProfile()
            val on = settingsStore.isDiscoverable(user.uid)
            desiredOn = on
            _state.update {
                it.copy(
                    isLoading = false,
                    hasProfileName = profileName.isNotEmpty(),
                    discoverableOn = on,
                    showPhone = settingsStore.discoverableShowPhone(user.uid),
                    // Busy during the init refresh too: the switch
                    // must not be toggled against a publish that is
                    // already in flight.
                    discoverableBusy = on
                )
            }
            // While discoverable, opening this screen refreshes the
            // listing's area and freshness. Silent: if the fix or the
            // write fails, the listing simply ages and stops showing
            // after a day — the switch state stays truthful either way.
            if (on) {
                beginMutation()
                try {
                    listingMutex.withLock {
                        publishListing(
                            showPhone = _state.value.showPhone, silent = true
                        )
                    }
                } finally {
                    endMutation()
                }
            }
        }
    }

    /**
     * Reloads the saved profile into the fields publishing uses. The
     * phone falls back only to this account's own Settings number —
     * never another account's. Called on resume and before every
     * publish, so a profile edit is never published stale.
     */
    private suspend fun loadProfile() {
        val userId = uid ?: return
        val profile = userDao.getById(userId)
        profileName = profile?.displayName?.trim().orEmpty().ifEmpty { authName }
        practiceAreas = profile?.practiceAreas?.trim().orEmpty()
        chamberArea = profile?.chamber?.trim().orEmpty()
        ownPhone = profile?.phone?.trim().orEmpty()
            .ifEmpty { settingsStore.ownPhone(userId).trim() }
        _state.update { it.copy(hasProfileName = profileName.isNotEmpty()) }
    }

    private fun profileKey(showPhone: Boolean): String =
        listOf(profileName, practiceAreas, chamberArea, if (showPhone) ownPhone else "")
            .joinToString("\u0000")

    /**
     * The screen is visible again (for example back from Profile):
     * reload the profile, and if it changed while discoverable,
     * republish so the listing never shows stale details.
     */
    fun refreshProfile() {
        if (uid == null || _state.value.isLoading) return
        beginMutation()
        viewModelScope.launch {
            try {
                listingMutex.withLock {
                    loadProfile()
                    val state = _state.value
                    if (desiredOn == true && state.discoverableOn &&
                        profileKey(state.showPhone) != lastPublishedKey
                    ) {
                        publishListing(showPhone = state.showPhone, silent = true)
                    }
                }
            } finally {
                endMutation()
            }
        }
    }

    /** Caller (the screen) guarantees location permission is granted. */
    fun setDiscoverable(on: Boolean) {
        val userId = uid ?: return
        // Turning off is always allowed, whatever the profile holds,
        // and queues behind any in-flight publish; only turning on
        // needs a name to publish.
        if (on && profileName.isEmpty()) return
        if (on && _state.value.discoverableBusy) return
        // Synchronous intent: an in-flight publish rechecks this at
        // write time and abandons itself if superseded.
        val generation = ++listingGeneration
        desiredOn = on
        _state.update { it.copy(message = null) }
        beginMutation()
        viewModelScope.launch {
          try {
            listingMutex.withLock {
            if (on) {
                when (val outcome = publishListing(
                    showPhone = _state.value.showPhone, silent = false,
                    generation = generation
                )) {
                    is PublishOutcome.Published -> {
                        settingsStore.setDiscoverable(userId, outcome.showPhone)
                        _state.update {
                            it.copy(

                                discoverableOn = true,
                                showPhone = outcome.showPhone
                            )
                        }
                    }
                    is PublishOutcome.TimedOut -> reconcileAfterPublishTimeout(userId)
                    is PublishOutcome.Failed ->
                        _state.update {
                            it.copy(discoverableOn = false)
                        }
                }
            } else {
                when (val result = repository.remove(userId)) {
                    is Result.Ok -> {
                        settingsStore.setDiscoverable(null, showPhone = _state.value.showPhone)
                        lastPublishedKey = null
                        _state.update { it.copy(discoverableOn = false) }
                    }
                    is Result.Failed -> {
                        if (result.error == NearbyError.TIMED_OUT) {
                            reconcileAfterRemoveTimeout(userId)
                        } else {
                            // Honest: still discoverable until the delete lands.
                            _state.update {
                                it.copy(

                                    discoverableOn = true,
                                    message = removeFailureMessage(result.error)
                                )
                            }
                        }
                    }
                }
            }
            }
          } finally {
            endMutation()
          }
        }
    }

    fun setShowPhone(show: Boolean) {
        val userId = uid ?: return
        if (_state.value.discoverableBusy) return
        val previous = _state.value.showPhone
        if (show == previous) return
        beginMutation()
        viewModelScope.launch {
          try {
            listingMutex.withLock {
            // Fresh profile first: the number that would be published
            // is the one saved now, not the one from screen open.
            loadProfile()
            if (show && NearbyAdvocates.dialablePhone(ownPhone) == null) {
                // Nothing to show: the switch stays off and says why,
                // instead of turning on over a blank number.
                _state.update {
                    it.copy(

                        message = UiMessage.Res(R.string.nearby_show_phone_no_number)
                    )
                }
                return@withLock
            }
            _state.update { it.copy(showPhone = show, message = null) }
            settingsStore.setDiscoverableShowPhone(userId, show)
            if (!_state.value.discoverableOn || desiredOn != true) {
                return@withLock
            }
            // Republish without/with the number right away. If that
            // fails, the switch goes back: it must match the listing
            // other advocates can actually see.
            when (val outcome = publishListing(showPhone = show, silent = false)) {
                is PublishOutcome.Published -> {
                    settingsStore.setDiscoverable(userId, outcome.showPhone)
                    _state.update {
                        it.copy(showPhone = outcome.showPhone)
                    }
                }
                is PublishOutcome.TimedOut -> reconcileAfterPhoneTimeout(
                    userId, wantedShow = show, previous = previous
                )
                is PublishOutcome.Failed -> {
                    settingsStore.setDiscoverableShowPhone(userId, previous)
                    _state.update {
                        it.copy(showPhone = previous)
                    }
                }
            }
            }
          } finally {
            endMutation()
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
            val ownCell = NearbyAdvocates.coarseCell(fix.latitude, fix.longitude)
            when (val result = repository.fetchListings(ownCell.latIndex)) {
                is Result.Ok -> {
                    val nearby = NearbyAdvocates.nearbyResults(
                        listings = result.value.listings,
                        ownUid = userId,
                        ownLatitude = fix.latitude,
                        ownLongitude = fix.longitude,
                        nowEpochMillis = System.currentTimeMillis()
                    )
                    _state.update {
                        it.copy(
                            searchState = NearbySearchState.DONE,
                            results = nearby,
                            searchMaybeMore = result.value.maybeMore
                        )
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

    /** What one publish attempt actually did, timeouts kept distinct. */
    private sealed interface PublishOutcome {
        /** The write landed; [showPhone] is what the listing now carries. */
        data class Published(val showPhone: Boolean) : PublishOutcome

        /** No answer in time: the write may or may not have landed. */
        data object TimedOut : PublishOutcome

        data object Failed : PublishOutcome
    }

    /**
     * Publishes the listing from a fresh fix and the fresh saved
     * profile. On failure (unless [silent]) the message says why and
     * the caller leaves the switch as it was. A timeout is reported
     * as [PublishOutcome.TimedOut] for the caller to reconcile
     * against the server — never guessed at.
     */
    private suspend fun publishListing(
        showPhone: Boolean,
        silent: Boolean,
        generation: Long = listingGeneration
    ): PublishOutcome {
        val userId = uid ?: return PublishOutcome.Failed
        loadProfile()
        if (profileName.isEmpty()) {
            if (!silent) {
                _state.update {
                    it.copy(message = UiMessage.Res(R.string.nearby_needs_profile_name))
                }
            }
            return PublishOutcome.Failed
        }
        val tooLong = NearbyAdvocates.tooLongField(profileName, practiceAreas, chamberArea)
        if (tooLong != null) {
            // Named plainly, even on a silent refresh: the listing is
            // not updating, and unpublished rules are not the reason.
            _state.update {
                it.copy(
                    message = UiMessage.Res(
                        when (tooLong) {
                            NearbyAdvocates.FIELD_NAME -> R.string.nearby_name_too_long
                            NearbyAdvocates.FIELD_CHAMBER_AREA ->
                                R.string.nearby_chamber_too_long
                            else -> R.string.nearby_practice_too_long
                        }
                    )
                )
            }
            return PublishOutcome.Failed
        }
        // Showing a number needs a number: publish without it rather
        // than claiming it is shown, and say so.
        val effectiveShowPhone = showPhone && NearbyAdvocates.dialablePhone(ownPhone) != null
        if (showPhone && !effectiveShowPhone) {
            // The switch and the saved choice follow reality: no
            // number on the listing, no "show my number" left on.
            settingsStore.setDiscoverableShowPhone(userId, false)
            _state.update {
                it.copy(
                    showPhone = false,
                    message = UiMessage.Res(R.string.nearby_show_phone_no_number)
                )
            }
        }
        val fix = repository.currentFix()
        if (fix == null) {
            if (!silent) {
                _state.update { it.copy(message = UiMessage.Res(R.string.nearby_no_fix)) }
            }
            return PublishOutcome.Failed
        }
        val payload = NearbyAdvocates.listingPayload(
            name = profileName,
            practiceAreas = practiceAreas,
            chamberArea = chamberArea,
            cell = NearbyAdvocates.coarseCell(fix.latitude, fix.longitude),
            phone = if (effectiveShowPhone) ownPhone else null,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        // Publish only if still on at write time: a toggle-off (or a
        // newer mutation) since this publish began supersedes it.
        if (generation != listingGeneration || desiredOn == false) {
            return PublishOutcome.Failed
        }
        return when (val result = repository.publish(userId, payload)) {
            is Result.Ok -> {
                lastPublishedKey = profileKey(effectiveShowPhone)
                PublishOutcome.Published(effectiveShowPhone)
            }
            is Result.Failed -> {
                if (result.error == NearbyError.TIMED_OUT) {
                    if (!silent) {
                        _state.update {
                            it.copy(
                                message = UiMessage.Res(R.string.nearby_timeout_checking)
                            )
                        }
                    }
                    PublishOutcome.TimedOut
                } else {
                    if (!silent) {
                        _state.update {
                            it.copy(
                                message = when (result.error) {
                                    NearbyError.FAILED ->
                                        UiMessage.Res(R.string.nearby_publish_failed)
                                    NearbyError.INVALID_LISTING ->
                                        UiMessage.Res(R.string.nearby_publish_invalid)
                                    else -> errorMessage(result.error)
                                }
                            )
                        }
                    }
                    PublishOutcome.Failed
                }
            }
        }
    }

    /**
     * A publish timed out while turning discoverability on. The
     * server decides: a listing there means it did turn on; none
     * means it did not; no answer means the screen says it could not
     * confirm and that it may still turn on.
     */
    private suspend fun reconcileAfterPublishTimeout(userId: String) {
        when (val own = repository.fetchOwn(userId)) {
            is Result.Ok -> {
                if (own.value.exists) {
                    val shown = own.value.listing?.phone != null
                    settingsStore.setDiscoverable(userId, shown)
                    _state.update {
                        it.copy(

                            discoverableOn = true,
                            showPhone = shown,
                            message = UiMessage.Res(R.string.nearby_timeout_applied)
                        )
                    }
                } else {
                    _state.update {
                        it.copy(

                            discoverableOn = false,
                            message = UiMessage.Res(R.string.nearby_timeout_not_applied)
                        )
                    }
                }
            }
            is Result.Failed -> _state.update {
                it.copy(

                    discoverableOn = false,
                    message = UiMessage.Res(R.string.nearby_timeout_unknown_on)
                )
            }
        }
    }

    /** A delete timed out while turning discoverability off. */
    private suspend fun reconcileAfterRemoveTimeout(userId: String) {
        when (val own = repository.fetchOwn(userId)) {
            is Result.Ok -> {
                if (own.value.exists) {
                    _state.update {
                        it.copy(

                            discoverableOn = true,
                            message = UiMessage.Res(R.string.nearby_remove_timeout_still_on)
                        )
                    }
                } else {
                    settingsStore.setDiscoverable(null, showPhone = _state.value.showPhone)
                    lastPublishedKey = null
                    _state.update {
                        it.copy(

                            discoverableOn = false,
                            message = UiMessage.Res(R.string.nearby_timeout_applied)
                        )
                    }
                }
            }
            is Result.Failed -> _state.update {
                it.copy(

                    discoverableOn = true,
                    message = UiMessage.Res(R.string.nearby_timeout_unknown_off)
                )
            }
        }
    }

    /**
     * A republish timed out while flipping show-phone. The listing on
     * the server decides the switch. If that cannot be read and the
     * flip was off, the switch goes back on with a plain warning: the
     * number may still be exposed, and that is never left silent.
     */
    private suspend fun reconcileAfterPhoneTimeout(
        userId: String,
        wantedShow: Boolean,
        previous: Boolean
    ) {
        when (val own = repository.fetchOwn(userId)) {
            is Result.Ok -> {
                val shown = own.value.listing?.phone != null
                settingsStore.setDiscoverableShowPhone(userId, shown)
                if (own.value.exists) settingsStore.setDiscoverable(userId, shown)
                _state.update {
                    it.copy(

                        discoverableOn = own.value.exists,
                        showPhone = shown,
                        message = UiMessage.Res(
                            if (shown == wantedShow) {
                                R.string.nearby_timeout_applied
                            } else {
                                R.string.nearby_timeout_not_applied
                            }
                        )
                    )
                }
            }
            is Result.Failed -> {
                settingsStore.setDiscoverableShowPhone(userId, previous)
                _state.update {
                    it.copy(

                        showPhone = previous,
                        message = UiMessage.Res(
                            if (wantedShow) {
                                R.string.nearby_timeout_unknown_phone_on
                            } else {
                                R.string.nearby_timeout_unknown_phone_off
                            }
                        )
                    )
                }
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
            NearbyError.INVALID_LISTING -> R.string.nearby_publish_invalid
            NearbyError.CLOCK_AHEAD -> R.string.nearby_error_clock_ahead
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

@OptIn(ExperimentalLayoutApi::class)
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
    // A failed call/message is reported inside the tile that was
    // tapped, not in a banner at the top of a scrolled list.
    var contactFailure by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var pendingAction by remember { mutableStateOf<PendingAction?>(null) }
    var showRationale by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    var approximateOnly by remember { mutableStateOf(false) }
    var hasPermission by remember { mutableStateOf(false) }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        approximateOnly = !fine && coarse
        hasPermission = fine || coarse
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
        // Entry check too: approximate/stale warnings must show
        // without waiting for a resume or a permission prompt.
        hasLocationPermission()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (hasLocationPermission()) permissionDenied = false
                // Back from Profile (or anywhere): never publish or
                // gate on a stale copy of the profile.
                viewModel.refreshProfile()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showRationale) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = {
                showRationale = false
                pendingAction = null
            },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.nearby_permission_rationale_title), color = TextPrimary) },
            text = {
                Column {
                    FactRow(Icons.Filled.Group, stringResource(R.string.nearby_rationale_sort_t), subtitle = stringResource(R.string.nearby_rationale_sort_b), showDivider = true)
                    FactRow(Icons.Filled.LocationOn, stringResource(R.string.nearby_rationale_publish_t), subtitle = stringResource(R.string.nearby_rationale_publish_b), showDivider = true)
                    FactRow(Icons.Filled.VisibilityOff, stringResource(R.string.nearby_rationale_never_t), subtitle = stringResource(R.string.nearby_rationale_never_b))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }) { Text(stringResource(R.string.common_allow), color = BentoTeal, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRationale = false
                    pendingAction = null
                }) { Text(stringResource(R.string.common_cancel), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 10.dp)) {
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
            // FlowRow: at 200% font / Bangla the two pills wrap
            // instead of squeezing each other into ellipses.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BentoPill(text = stringResource(R.string.nearby_pill_discoverable), containerColor = BentoTealSoft, contentColor = BentoTeal, showDot = false)
                BentoPill(text = stringResource(R.string.nearby_pill_approx), containerColor = BentoMustardSoft, contentColor = BentoMustardInk, showDot = false)
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (state.notSignedIn) {
                MessageRow(icon = Icons.Filled.PersonOff, title = stringResource(R.string.nearby_not_signed_in))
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
                if (approximateOnly) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(R.string.nearby_approximate_warning),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    )
                }
                if (state.discoverableOn && !hasPermission) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(R.string.nearby_stale_listing_warning),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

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

                Spacer(modifier = Modifier.height(12.dp))
                DisclosureRow(
                    icon = Icons.Filled.Shield,
                    text = stringResource(R.string.nearby_query_disclosure)
                )

                if (permissionDenied) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(
                        icon = Icons.Filled.LocationOn,
                        title = stringResource(R.string.nearby_permission_denied),
                        actionLabel = stringResource(R.string.common_open_app_settings),
                        onAction = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            runCatching { context.startActivity(intent) }
                        },
                        containerColor = BentoBrickSoft,
                        contentColor = BentoBrick
                    )
                }

                val message = state.message
                if (message != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(icon = Icons.Filled.WarningAmber, title = message.resolve(), containerColor = BentoBrickSoft, contentColor = BentoBrick)
                }

                if (state.searchState == NearbySearchState.DONE) {
                    if (state.results.isEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        EmptyState(
                            icon = Icons.Filled.People,
                            title = stringResource(
                                if (state.searchMaybeMore) {
                                    R.string.nearby_empty_body_capped
                                } else {
                                    R.string.nearby_empty_body
                                }
                            )
                        )
                    } else {
                        for (result in state.results) {
                            Spacer(modifier = Modifier.height(12.dp))
                            NearbyTile(
                                result = result,
                                expanded = expandedUid == result.listing.uid,
                                onToggleExpand = {
                                    expandedUid =
                                        if (expandedUid == result.listing.uid) null
                                        else result.listing.uid
                                },
                                contactFailure = contactFailure
                                    ?.takeIf { it.first == result.listing.uid }
                                    ?.second,
                                onCall = { phone ->
                                    // ACTION_DIAL opens the dialler; never calls by itself.
                                    // Only a sanitised number reaches the URI.
                                    val dialable = NearbyAdvocates.dialablePhone(phone)
                                    val failed = dialable == null || runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialable"))
                                        )
                                    }.isFailure
                                    contactFailure =
                                        if (failed) result.listing.uid to false else null
                                },
                                onMessage = { phone ->
                                    val dialable = NearbyAdvocates.dialablePhone(phone)
                                    val failed = dialable == null || runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$dialable"))
                                        )
                                    }.isFailure
                                    contactFailure =
                                        if (failed) result.listing.uid to true else null
                                }
                            )
                        }
                        if (state.searchMaybeMore) {
                            Spacer(modifier = Modifier.height(12.dp))
                            DisclosureRow(icon = Icons.Filled.Info, text = stringResource(R.string.nearby_results_capped))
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
                enabled = !state.discoverableBusy && !state.isLoading &&
                    (on || state.hasProfileName),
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
        if (on) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoIconChip(
                    icon = Icons.Filled.Visibility,
                    containerColor = BentoSurface,
                    contentColor = BentoTeal
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    stringResource(R.string.nearby_discoverable_on),
                    color = bodyColor,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            FactRow(Icons.Filled.Visibility, stringResource(R.string.nearby_fact_see_t), subtitle = stringResource(R.string.nearby_fact_see_b), showDivider = true)
            FactRow(Icons.Filled.VisibilityOff, stringResource(R.string.nearby_fact_never_t), subtitle = stringResource(R.string.nearby_fact_never_b), showDivider = true)
            FactRow(Icons.Filled.Delete, stringResource(R.string.nearby_fact_off_t), subtitle = stringResource(R.string.nearby_fact_off_b))
        }
        if (!on && !state.hasProfileName && !state.isLoading) {
            Spacer(modifier = Modifier.height(12.dp))
            FactRow(icon = Icons.Filled.WarningAmber, title = stringResource(R.string.nearby_needs_profile_name))
            TextButton(
                onClick = onOpenProfile,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(R.string.nearby_open_profile),
                    color = BentoTeal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        run {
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
                        lineHeight = 17.sp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                val phoneSwitchLabel = stringResource(R.string.nearby_show_phone)
                Switch(
                    checked = state.showPhone,
                    onCheckedChange = onShowPhone,
                    enabled = !state.discoverableBusy,
                    modifier = Modifier.semantics { contentDescription = phoneSwitchLabel },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BentoOnTile,
                        // Teal on the white card; mustard only where the
                        // card itself is teal, so the track stays visible.
                        checkedTrackColor = if (on) BentoMustard else BentoTeal,
                        checkedBorderColor = if (on) BentoMustard else BentoTeal,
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
    /** Null, or true for a failed message / false for a failed call. */
    contactFailure: Boolean?,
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
            ProfileAvatar(name = listing.name, size = 48.dp)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    listing.name,
                    color = BentoInk,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOf(listing.practiceAreas, listing.chamberArea)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
                if (subtitle.isNotEmpty() && !expanded) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        subtitle,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        BentoPill(
            text = bandText,
            containerColor = BentoTealSoft,
            contentColor = BentoTeal,
            showDot = false
        )
        if (expanded) {
            Spacer(modifier = Modifier.height(12.dp))
            if (listing.practiceAreas.isNotEmpty()) {
                FactRow(
                    icon = Icons.Filled.Description,
                    title = stringResource(R.string.nearby_detail_practice),
                    value = listing.practiceAreas,
                    showDivider = listing.chamberArea.isNotEmpty()
                )
            }
            if (listing.chamberArea.isNotEmpty()) {
                FactRow(
                    icon = Icons.Filled.Place,
                    title = stringResource(R.string.nearby_detail_area),
                    value = listing.chamberArea
                )
            }
            DisclosureRow(icon = Icons.Filled.Shield, text = stringResource(R.string.nearby_self_declared))
            Spacer(modifier = Modifier.height(12.dp))
            val phone = listing.phone
            if (phone != null) {
                Row {
                    BentoButton(
                        text = stringResource(R.string.nearby_call),
                        onClick = { onCall(phone) },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    BentoButton(
                        text = stringResource(R.string.nearby_message),
                        onClick = { onMessage(phone) },
                        modifier = Modifier.weight(1f),
                        // Muted, not surface: white on the white
                        // card read as plain text.
                        containerColor = BentoSurfaceMuted,
                        contentColor = BentoInk
                    )
                }
                if (contactFailure != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(
                            if (contactFailure) R.string.nearby_no_sms_app
                            else R.string.nearby_no_dialler
                        ),
                        containerColor = BentoBrickSoft,
                        contentColor = BentoBrick
                    )
                }
            } else {
                FactRow(
                    icon = Icons.Filled.Call,
                    title = stringResource(R.string.nearby_call) + " / " + stringResource(R.string.nearby_message),
                    subtitle = stringResource(R.string.nearby_no_number)
                )
            }
        }
    }
}

@Composable
private fun bandLabel(band: NearbyAdvocates.DistanceBand): String = when (band) {
    NearbyAdvocates.DistanceBand.WITHIN_2_KM -> stringResource(R.string.nearby_band_within_2)
    NearbyAdvocates.DistanceBand.KM_2_TO_5 -> stringResource(R.string.nearby_band_2_5)
    NearbyAdvocates.DistanceBand.KM_5_TO_10 -> stringResource(R.string.nearby_band_5_10)
}

