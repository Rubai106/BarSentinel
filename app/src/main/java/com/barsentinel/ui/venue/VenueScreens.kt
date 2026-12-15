package com.barsentinel.ui.venue

import com.barsentinel.ui.appLocale

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.IncidentDao
import com.barsentinel.data.local.IncidentRecordEntity
import com.barsentinel.data.local.VenueDao
import com.barsentinel.data.local.VenueNoteEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.venue.sortVenuesByRecency
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.incidentCategoryLabel
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.EmptyState
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Venue notes: the advocate's own notes about places they visit.
 * Local-only, written by the advocate, checked by no one — the list
 * subtitle says so once and nothing here claims otherwise.
 */

data class VenuesUiState(
    val venues: List<VenueNoteEntity> = emptyList(),
    val isLoading: Boolean = true
)

class VenuesViewModel(
    venueDao: VenueDao,
    authRepository: AuthRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(VenuesUiState())
    val state: StateFlow<VenuesUiState> = _state.asStateFlow()

    init {
        // Owner-scoped: a second account sees none of the first's notes.
        val uid = authRepository?.currentUser()?.uid
        viewModelScope.launch {
            if (uid == null) {
                _state.update { it.copy(venues = emptyList(), isLoading = false) }
                return@launch
            }
            venueDao.getAllForOwner(uid).collect { notes ->
                _state.update {
                    it.copy(
                        venues = sortVenuesByRecency(
                            notes,
                            lastVisited = { note -> note.lastVisitedEpochMillis },
                            updatedAt = { note -> note.updatedAtEpochMillis }
                        ),
                        isLoading = false
                    )
                }
            }
        }
    }
}

class VenuesViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(VenuesViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return VenuesViewModel(container.venueDao, container.authRepository) as T
    }
}

data class VenueDetailUiState(
    val venue: VenueNoteEntity? = null,
    val envelopes: List<EnvelopeEntity> = emptyList(),
    val incidents: List<IncidentRecordEntity> = emptyList(),
    val isLoading: Boolean = true,
    val deleted: Boolean = false,
    val isDeleting: Boolean = false,
    val deleteFailed: Boolean = false
)

/**
 * One venue note, plus the envelope and incident lists needed to
 * name its linked record. A link whose record is gone resolves to
 * plain words on screen, never a crash.
 */
class VenueDetailViewModel(
    private val venueId: String,
    private val venueDao: VenueDao,
    envelopeDao: EnvelopeDao,
    incidentDao: IncidentDao,
    private val authRepository: AuthRepository? = null
) : ViewModel() {

    private val uid: String? get() = authRepository?.currentUser()?.uid

    private val _state = MutableStateFlow(VenueDetailUiState())
    val state: StateFlow<VenueDetailUiState> = _state.asStateFlow()

    init {
        val ownerId = uid
        viewModelScope.launch {
            if (ownerId == null) {
                _state.update { it.copy(venue = null, isLoading = false) }
                return@launch
            }
            venueDao.getAllForOwner(ownerId).collect { notes ->
                _state.update {
                    it.copy(
                        venue = notes.firstOrNull { note -> note.id == venueId },
                        isLoading = false
                    )
                }
            }
        }
        viewModelScope.launch {
            if (ownerId != null) {
                envelopeDao.getLatestVersionsForOwner(ownerId).collect { envelopes ->
                    _state.update { it.copy(envelopes = envelopes) }
                }
            }
        }
        viewModelScope.launch {
            if (ownerId != null) {
                incidentDao.getAllForOwner(ownerId).collect { incidents ->
                    _state.update { it.copy(incidents = incidents) }
                }
            }
        }
    }

    fun delete() {
        if (_state.value.deleted || _state.value.isDeleting) return
        _state.update { it.copy(isDeleting = true, deleteFailed = false) }
        viewModelScope.launch {
            runCatching {
                val ownerId = uid ?: throw IllegalStateException("Nobody is signed in")
                check(venueDao.deleteOwned(venueId, ownerId) == 1) { "Note not found" }
            }
                .onSuccess {
                    _state.update { it.copy(isDeleting = false, deleted = true) }
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    // A failed delete must say so and leave the note
                    // (and the Delete action) usable, never crash or
                    // stick in a deleting state.
                    _state.update { it.copy(isDeleting = false, deleteFailed = true) }
                }
        }
    }
}

class VenueDetailViewModelFactory(
    private val container: AppContainer,
    private val venueId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(VenueDetailViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return VenueDetailViewModel(
            venueId,
            container.venueDao,
            container.envelopeDao,
            container.incidentDao,
            container.authRepository
        ) as T
    }
}

/**
 * Shared screen frame: back arrow, then a scrolling column capped at
 * a readable width on wide screens. The form passes [ime] so the
 * save action stays reachable above the keyboard.
 */
@Composable
internal fun VenueScaffold(
    onBack: () -> Unit,
    ime: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start).padding(start = 10.dp)) {
            Icon(
                Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = TextPrimary
            )
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of
                // this Column measures a full screen tall, so the bottom
                // (below the back button) could never be scrolled into
                // view. imePadding comes before the scroll so the
                // keyboard shrinks the viewport instead of covering it.
                .weight(1f)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .then(if (ime) Modifier.imePadding() else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp),
            content = content
        )
    }
}

@Composable
internal fun VenueLoading() {
    LoadingRow(stringResource(R.string.common_loading), modifier = Modifier.padding(vertical = 48.dp))
}

/**
 * A last-visited date. The stored value is UTC midnight of the day
 * picked in the date picker, so it is formatted in UTC: formatting
 * in the local timezone would show the previous day west of UTC.
 */
@Composable
internal fun formatVenueDate(utcMidnightMillis: Long): String {
    val format = DateFormat.getDateInstance(
        DateFormat.MEDIUM, appLocale(LocalContext.current)
    )
    format.timeZone = TimeZone.getTimeZone("UTC")
    return format.format(Date(utcMidnightMillis))
}

/** A real timestamp (an envelope start), shown in local time. */
@Composable
internal fun formatRecordDate(epochMillis: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, appLocale(LocalContext.current))
        .format(Date(epochMillis))

/**
 * Plain label for a note's linked record, or null when the note is
 * not linked. A linked record that no longer exists says so.
 */
@Composable
internal fun venueLinkLabel(
    note: VenueNoteEntity,
    envelopes: List<EnvelopeEntity>,
    incidents: List<IncidentRecordEntity>
): String? {
    val linkedId = note.linkedId ?: return null
    return when (note.linkKind) {
        "ENVELOPE" -> {
            val envelope = envelopes.firstOrNull { it.id == linkedId }
                ?: return stringResource(R.string.venues_link_missing)
            listOf(
                stringResource(R.string.venues_link_envelope),
                engagementLabel(envelope.type),
                envelope.areaLabel,
                formatRecordDate(envelope.startEpochMillis)
            ).filter { part -> part.isNotBlank() }.joinToString(" · ")
        }
        "INCIDENT" -> {
            val incident = incidents.firstOrNull { it.envelopeId == linkedId }
                ?: return stringResource(R.string.venues_link_missing)
            val envelope = envelopes.firstOrNull { it.id == linkedId }
            listOf(
                stringResource(R.string.venues_link_incident),
                incidentCategoryLabel(incident.category),
                envelope?.areaLabel ?: "",
                envelope?.let { formatRecordDate(it.startEpochMillis) } ?: ""
            ).filter { part -> part.isNotBlank() }.joinToString(" · ")
        }
        else -> null
    }
}

/** Venue notes list. Route: "venues". */
@Composable
fun VenuesScreen(
    onBack: () -> Unit,
    onOpenVenue: (String) -> Unit,
    onAddVenue: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: VenuesViewModel = viewModel(
        factory = VenuesViewModelFactory(app.container)
    )
    val state by viewModel.state.collectAsState()

    VenueScaffold(onBack = onBack) {
        Text(
            stringResource(R.string.venues_title),
            color = BentoInk,
            fontSize = 30.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = BentoTeal, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            BentoPill(
                text = stringResource(R.string.venues_subtitle),
                containerColor = BentoTealSoft,
                contentColor = BentoTeal,
                showDot = false
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        // The one obvious action.
        BentoButton(
            text = stringResource(R.string.venues_add),
            onClick = onAddVenue,
            containerColor = BentoTeal,
            contentColor = BentoOnTile
        )
        Spacer(modifier = Modifier.height(16.dp))

        when {
            state.isLoading -> VenueLoading()
            state.venues.isEmpty() -> EmptyState(icon = Icons.Filled.Place, title = stringResource(R.string.venues_empty))
            else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.venues.forEach { venue ->
                    val pillText = when {
                        venue.linkedId == null -> null
                        venue.linkKind == "ENVELOPE" ->
                            stringResource(R.string.venues_pill_envelope)
                        venue.linkKind == "INCIDENT" ->
                            stringResource(R.string.venues_pill_incident)
                        else -> null
                    }
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onOpenVenue(venue.id) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoIconChip(
                                icon = Icons.Filled.Place,
                                containerColor = BentoTealSoft,
                                contentColor = BentoTeal
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    venue.name,
                                    color = BentoInk,
                                    fontSize = 16.sp,
                                    lineHeight = 21.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                if (venue.area.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        venue.area,
                                        color = TextMuted,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                                venue.lastVisitedEpochMillis?.let { lastVisited ->
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        stringResource(
                                            R.string.venues_last_visited,
                                            formatVenueDate(lastVisited)
                                        ),
                                        color = TextMuted,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = TextFaint
                            )
                        }
                        val hasPin = validVenuePin(
                            venue.latitude, venue.longitude
                        ) != null
                        if (pillText != null || hasPin) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                if (pillText != null) {
                                    BentoPill(
                                        text = pillText,
                                        containerColor = BentoTealSoft,
                                        contentColor = BentoTeal
                                    )
                                }
                                if (hasPin) {
                                    BentoPill(
                                        text = stringResource(
                                            R.string.venue_map_preview_title
                                        ),
                                        containerColor = BentoMustardSoft,
                                        contentColor = BentoMustardInk,
                                        showDot = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One venue note. Route: "venue/{venueId}". */
@Composable
fun VenueDetailScreen(
    venueId: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: VenueDetailViewModel = viewModel(
        factory = VenueDetailViewModelFactory(app.container, venueId)
    )
    val state by viewModel.state.collectAsState()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var openMapsFailed by remember { mutableStateOf(false) }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    VenueScaffold(onBack = onBack) {
        val venue = state.venue
        when {
            // Also covers the moment after delete, before onBack runs:
            // the row is gone, but that is not a "not found".
            state.isLoading || state.deleted -> VenueLoading()
            venue == null -> MessageRow(icon = Icons.Filled.Place, title = stringResource(R.string.venues_not_found))
            else -> {
                // Focal teal tile: the place itself.
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                ) {
                    BentoIconChip(
                        icon = Icons.Filled.Place,
                        containerColor = BentoSurface,
                        contentColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        venue.name,
                        color = BentoOnTile,
                        fontSize = 30.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (venue.area.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            venue.area,
                            color = BentoOnTileMuted,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
                if (venue.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.venues_notes_label),
                            color = BentoInk,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            venue.notes,
                            color = BentoInk,
                            fontSize = 15.sp,
                            lineHeight = 20.sp
                        )
                    }
                }

                val linkLabel = venueLinkLabel(venue, state.envelopes, state.incidents)
                if (venue.lastVisitedEpochMillis != null || linkLabel != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        venue.lastVisitedEpochMillis?.let { lastVisited ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BentoIconChip(
                                    icon = Icons.Filled.Schedule,
                                    containerColor = BentoMustardSoft,
                                    contentColor = BentoMustardInk
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    stringResource(
                                        R.string.venues_last_visited,
                                        formatVenueDate(lastVisited)
                                    ),
                                    color = BentoInk,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        if (venue.lastVisitedEpochMillis != null && linkLabel != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        if (linkLabel != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BentoIconChip(
                                    icon = Icons.Filled.Link,
                                    containerColor = BentoTealSoft,
                                    contentColor = BentoTeal
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    linkLabel,
                                    color = BentoInk,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                val pin = validVenuePin(venue.latitude, venue.longitude)
                if (pin != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoIconChip(
                                icon = Icons.Filled.Place,
                                containerColor = BentoTealSoft,
                                contentColor = BentoTeal
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.venue_map_preview_title),
                                color = BentoInk,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        VenueMapPreview(
                            latitude = pin.first,
                            longitude = pin.second
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            venueCoordinatesText(pin.first, pin.second),
                            color = TextMuted,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                openMapsFailed = !openVenueInMaps(
                                    context, pin.first, pin.second
                                )
                            }
                        ) {
                            Text(
                                stringResource(R.string.venue_map_open_in_maps),
                                color = BentoTeal,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (openMapsFailed) {
                            Text(
                                stringResource(R.string.venue_map_open_failed),
                                color = TextMuted,
                                fontSize = 13.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                if (state.deleteFailed) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(icon = Icons.Filled.WarningAmber, title = stringResource(R.string.venues_delete_failed), containerColor = BentoBrickSoft, contentColor = BentoBrick)
                }

                Spacer(modifier = Modifier.height(16.dp))
                // The one obvious action.
                BentoButton(
                    text = stringResource(R.string.venues_edit),
                    onClick = { onEdit(venue.id) },
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !state.isDeleting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        tint = BentoBrick,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.venues_delete),
                        color = BentoBrick,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (showDeleteConfirm) {
                    AlertDialog(
                        modifier = Modifier.safeDrawingPadding().imePadding(),
                        properties = DialogProperties(decorFitsSystemWindows = false),
                        onDismissRequest = { showDeleteConfirm = false },
                        containerColor = BentoSurface,
                        shape = RoundedCornerShape(24.dp),
                        title = { Text(stringResource(R.string.venues_delete_title), color = TextPrimary) },
                        text = {
                            Text(stringResource(R.string.venues_delete_body, venue.name), color = TextSecondary)
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showDeleteConfirm = false
                                    viewModel.delete()
                                }
                            ) {
                                Text(
                                    stringResource(R.string.venues_delete),
                                    color = BentoBrick,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDeleteConfirm = false }) {
                                Text(
                                    stringResource(R.string.common_cancel),
                                    color = TextSecondary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}
