package com.barsentinel.ui.venue

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import com.barsentinel.domain.venue.VenueError
import com.barsentinel.domain.venue.validateVenueNote
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.FactRow
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.PracticePill
import com.barsentinel.ui.engagementLabel
import com.barsentinel.ui.incidentCategoryLabel
import com.barsentinel.ui.statusLabel
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextSecondary
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Calendar
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Link kinds as stored, with their chip labels. "" means no link. */
private val linkKinds = listOf(
    "" to R.string.venues_link_none,
    "ENVELOPE" to R.string.venues_link_envelope,
    "INCIDENT" to R.string.venues_link_incident
)

data class VenueFormUiState(
    val name: String = "",
    val area: String = "",
    val notes: String = "",
    val lastVisitedEpochMillis: Long? = null,
    val linkKind: String = "",
    val linkedId: String? = null,
    /** Optional map pin; both null = no pin. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    val envelopes: List<EnvelopeEntity> = emptyList(),
    val incidents: List<IncidentRecordEntity> = emptyList(),
    val error: VenueError? = null,
    val isLoading: Boolean = true,
    val notFound: Boolean = false,
    /** The note (or its pick lists) could not be read; the form stays shut. */
    val loadFailed: Boolean = false,
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    val saveFailed: Boolean = false
)

/**
 * Add or edit one venue note. Route "venue/form/{venueId}", where
 * "new" adds and any other id edits that note. Editing preserves the
 * note's createdAt; updatedAt moves to the save. A chosen link kind
 * with no record picked is refused with a plain message, never saved
 * as a dangling kind or silently unlinked. Owner-scoped throughout:
 * another account's note, plans and reports never appear here.
 */
class VenueFormViewModel(
    private val venueId: String,
    private val venueDao: VenueDao,
    private val envelopeDao: EnvelopeDao,
    private val incidentDao: IncidentDao,
    private val authRepository: AuthRepository? = null
) : ViewModel() {

    private val uid: String? get() = authRepository?.currentUser()?.uid

    private val isNew: Boolean = venueId == "new"

    private val _state = MutableStateFlow(VenueFormUiState())
    val state: StateFlow<VenueFormUiState> = _state.asStateFlow()

    init {
        val ownerId = uid
        viewModelScope.launch {
            if (ownerId != null) {
                try {
                    envelopeDao.getLatestVersionsForOwner(ownerId).collect { envelopes ->
                        _state.update { it.copy(envelopes = envelopes) }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    _state.update { it.copy(loadFailed = true) }
                }
            }
        }
        viewModelScope.launch {
            if (ownerId != null) {
                try {
                    incidentDao.getAllForOwner(ownerId).collect { incidents ->
                        _state.update { it.copy(incidents = incidents) }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    _state.update { it.copy(loadFailed = true) }
                }
            }
        }
        viewModelScope.launch {
            try {
                if (!isNew) {
                    val existing = uid?.let { venueDao.getByIdOwned(venueId, it) }
                    if (existing == null) {
                        _state.update { it.copy(notFound = true) }
                    } else {
                        _state.update {
                            it.copy(
                                name = existing.name,
                                area = existing.area,
                                notes = existing.notes,
                                lastVisitedEpochMillis = existing.lastVisitedEpochMillis,
                                linkKind = existing.linkKind,
                                linkedId = existing.linkedId,
                                latitude = validVenuePin(
                                    existing.latitude, existing.longitude
                                )?.first,
                                longitude = validVenuePin(
                                    existing.latitude, existing.longitude
                                )?.second
                            )
                        }
                    }
                }
                // Wait for both pick lists so the form never shows a
                // linked record as missing just because it is still
                // loading.
                if (ownerId != null) {
                    envelopeDao.getLatestVersionsForOwner(ownerId).first()
                    incidentDao.getAllForOwner(ownerId).first()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A failed load is an error state, never a blank form
                // that would overwrite the saved note on save.
                _state.update { it.copy(loadFailed = true) }
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun update(transform: (VenueFormUiState) -> VenueFormUiState) {
        if (_state.value.isSaving || _state.value.saved || _state.value.loadFailed) return
        _state.update { transform(it).copy(error = null, saveFailed = false) }
    }

    /** Switching kind clears the picked record; re-tapping keeps it. */
    fun setLinkKind(kind: String) {
        if (_state.value.isSaving || _state.value.saved || _state.value.loadFailed) return
        _state.update {
            if (it.linkKind == kind) {
                it.copy(error = null, saveFailed = false)
            } else {
                it.copy(linkKind = kind, linkedId = null, error = null, saveFailed = false)
            }
        }
    }

    fun save() {
        val current = _state.value
        if (current.isLoading || current.notFound || current.loadFailed ||
            current.isSaving || current.saved
        ) {
            return
        }
        val error = validateVenueNote(
            name = current.name,
            area = current.area,
            notes = current.notes,
            lastVisitedEpochMillis = current.lastVisitedEpochMillis,
            nowEpochMillis = System.currentTimeMillis(),
            linkKind = current.linkKind,
            linkedId = current.linkedId,
            todayUtcMidnightEpochMillis = todayUtcMidnightMillis()
        )
        if (error != null) {
            _state.update { it.copy(error = error) }
            return
        }
        _state.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            runCatching {
                val ownerId = uid ?: throw IllegalStateException("Nobody is signed in")
                val linkKind = if (current.linkedId == null) "" else current.linkKind
                if (isNew) {
                    venueDao.insert(
                        VenueNoteEntity(
                            id = UUID.randomUUID().toString(),
                            name = current.name.trim(),
                            area = current.area.trim(),
                            notes = current.notes.trim(),
                            lastVisitedEpochMillis = current.lastVisitedEpochMillis,
                            linkKind = linkKind,
                            linkedId = current.linkedId,
                            createdAtEpochMillis = now,
                            updatedAtEpochMillis = now,
                            ownerId = ownerId,
                            latitude = validVenuePin(
                                current.latitude, current.longitude
                            )?.first,
                            longitude = validVenuePin(
                                current.latitude, current.longitude
                            )?.second
                        )
                    )
                } else {
                    // Atomic owner-checked update: a note deleted
                    // since the form opened is not resurrected, and
                    // another account's note is never overwritten or
                    // taken over. 0 rows = gone, said plainly below.
                    val updated = venueDao.updateOwned(
                        id = venueId,
                        ownerId = ownerId,
                        name = current.name.trim(),
                        area = current.area.trim(),
                        notes = current.notes.trim(),
                        lastVisitedEpochMillis = current.lastVisitedEpochMillis,
                        linkKind = linkKind,
                        linkedId = current.linkedId,
                        latitude = validVenuePin(
                            current.latitude, current.longitude
                        )?.first,
                        longitude = validVenuePin(
                            current.latitude, current.longitude
                        )?.second,
                        updatedAtEpochMillis = now
                    )
                    if (updated == 0) throw VenueGoneException()
                }
            }.onSuccess {
                _state.update { it.copy(isSaving = false, saved = true) }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (error is VenueGoneException) {
                    // Gone, or no longer this account's: say so plainly
                    // instead of offering a retry that cannot land.
                    _state.update { it.copy(isSaving = false, notFound = true) }
                } else {
                    // A failed save must say so, keep the typed note, and
                    // re-enable Save — never crash or stick on isSaving.
                    _state.update { it.copy(isSaving = false, saveFailed = true) }
                }
            }
        }
    }

    /**
     * The last-visited value is UTC midnight of the picked day, so
     * validation compares calendar dates: the advocate's local today,
     * encoded the same way. Today is never in the future, tomorrow
     * always is, in every timezone.
     */
    private fun todayUtcMidnightMillis(): Long =
        LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

/** The edited note vanished, or belongs to another account now. */
private class VenueGoneException : Exception()

class VenueFormViewModelFactory(
    private val container: AppContainer,
    private val venueId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(VenueFormViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return VenueFormViewModel(
            venueId,
            container.venueDao,
            container.envelopeDao,
            container.incidentDao,
            container.authRepository
        ) as T
    }
}

/** Validation code -> the words shown, in the current language. */
@Composable
private fun venueErrorText(error: VenueError): String = when (error) {
    VenueError.NAME_REQUIRED -> stringResource(R.string.venues_error_name_required)
    VenueError.NAME_TOO_LONG -> stringResource(R.string.venues_error_name_too_long)
    VenueError.AREA_TOO_LONG -> stringResource(R.string.venues_error_area_too_long)
    VenueError.NOTES_TOO_LONG -> stringResource(R.string.venues_error_notes_too_long)
    VenueError.LAST_VISITED_IN_FUTURE ->
        stringResource(R.string.venues_error_last_visited_future)
    VenueError.INVALID_LINK -> stringResource(R.string.venues_error_invalid_link)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VenueFormScreen(venueId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: VenueFormViewModel = viewModel(
        factory = VenueFormViewModelFactory(app.container, venueId)
    )
    val state by viewModel.state.collectAsState()
    // Saveable: rotating with a picker open reopens it (the map
    // picker's dropped pin is saveable too) instead of silently
    // closing it and losing the pick.
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showMapPicker by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.saved) {
        if (state.saved) onBack()
    }

    // Dates after tomorrow (UTC) cannot be picked at all. Tomorrow
    // UTC stays pickable so local today is always reachable in UTC+
    // timezones; validation still rejects a date after local today.
    val selectableDates = remember {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val now = System.currentTimeMillis()
                val startOfUtcToday = now - (now % 86_400_000L)
                return utcTimeMillis <= startOfUtcToday + 86_400_000L
            }

            override fun isSelectableYear(year: Int): Boolean {
                val calendar = Calendar.getInstance()
                return year <= calendar.get(Calendar.YEAR) + 1
            }
        }
    }

    VenueScaffold(onBack = onBack, ime = true) {
        Text(
            stringResource(
                if (venueId == "new") R.string.venues_add else R.string.venues_edit_title
            ),
            color = BentoInk,
            fontSize = 30.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(16.dp))

        when {
            state.isLoading -> VenueLoading()
            state.loadFailed -> MessageRow(
                icon = Icons.Filled.WarningAmber,
                title = stringResource(R.string.venues_load_failed),
                containerColor = BentoBrickSoft,
                contentColor = BentoBrick
            )
            state.notFound -> MessageRow(
                icon = Icons.Filled.Place,
                title = stringResource(R.string.venues_not_found)
            )
            else -> {
                FormSection(
                    title = null,
                    icon = Icons.Filled.Place,
                    chipColor = BentoTealSoft,
                    chipContentColor = BentoTeal
                ) {
                    VenueTextField(
                        value = state.name,
                        onValueChange = { value ->
                            viewModel.update { it.copy(name = value) }
                        },
                        label = stringResource(R.string.venues_name_label),
                        placeholder = stringResource(R.string.venues_name_placeholder),
                        singleLine = true,
                        enabled = !state.isSaving && !state.saved
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    VenueTextField(
                        value = state.area,
                        onValueChange = { value ->
                            viewModel.update { it.copy(area = value) }
                        },
                        label = stringResource(R.string.venues_area_label),
                        placeholder = stringResource(R.string.venues_area_placeholder),
                        singleLine = true,
                        enabled = !state.isSaving && !state.saved
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                FormSection(
                    title = stringResource(R.string.venue_map_preview_title),
                    icon = Icons.Filled.Place,
                    chipColor = BentoTealSoft,
                    chipContentColor = BentoTeal
                ) {
                    val pin = validVenuePin(state.latitude, state.longitude)
                    if (pin != null) {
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
                    } else {
                        Text(
                            stringResource(R.string.venue_map_no_pin),
                            color = TextMuted,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { showMapPicker = true },
                            enabled = !state.isSaving && !state.saved,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                stringResource(
                                    if (pin != null) {
                                        R.string.venue_map_change_pin
                                    } else {
                                        R.string.venue_map_pick
                                    }
                                ),
                                color = BentoTeal,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (pin != null) {
                            TextButton(
                                onClick = {
                                    viewModel.update {
                                        it.copy(latitude = null, longitude = null)
                                    }
                                },
                                enabled = !state.isSaving && !state.saved,
                                contentPadding = PaddingValues(
                                    horizontal = 8.dp, vertical = 8.dp
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    stringResource(R.string.venue_map_clear_pin),
                                    color = TextMuted,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                FormSection(
                    title = stringResource(R.string.venues_notes_label),
                    icon = Icons.Filled.Description,
                    chipColor = BentoTealSoft,
                    chipContentColor = BentoTeal
                ) {
                    VenueTextField(
                        value = state.notes,
                        onValueChange = { value ->
                            viewModel.update { it.copy(notes = value) }
                        },
                        placeholder = stringResource(R.string.venues_notes_placeholder),
                        singleLine = false,
                        enabled = !state.isSaving && !state.saved
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                FormSection(
                    title = stringResource(R.string.venues_last_visited_label),
                    icon = Icons.Filled.Schedule,
                    chipColor = BentoMustardSoft,
                    chipContentColor = BentoMustardInk
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.lastVisitedEpochMillis?.let { lastVisited ->
                                formatVenueDate(lastVisited)
                            } ?: stringResource(R.string.venues_date_not_set),
                            color = if (state.lastVisitedEpochMillis != null) {
                                BentoInk
                            } else {
                                TextMuted
                            },
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showDatePicker = true },
                            enabled = !state.isSaving && !state.saved,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(
                                stringResource(
                                    if (state.lastVisitedEpochMillis != null) {
                                        R.string.venues_date_change
                                    } else {
                                        R.string.venues_date_pick
                                    }
                                ),
                                color = BentoTeal,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (state.lastVisitedEpochMillis != null) {
                            TextButton(
                                onClick = {
                                    viewModel.update {
                                        it.copy(lastVisitedEpochMillis = null)
                                    }
                                },
                                enabled = !state.isSaving && !state.saved,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    stringResource(R.string.venues_date_clear),
                                    color = TextMuted,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                FormSection(
                    title = stringResource(R.string.venues_link_label),
                    icon = Icons.Filled.Link,
                    chipColor = BentoTealSoft,
                    chipContentColor = BentoTeal
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        linkKinds.forEach { (kind, kindRes) ->
                            ChoiceChip(
                                label = stringResource(kindRes),
                                selected = state.linkKind == kind,
                                enabled = !state.isSaving && !state.saved,
                                onClick = { viewModel.setLinkKind(kind) }
                            )
                        }
                    }
                    when (state.linkKind) {
                        "ENVELOPE" -> {
                            Spacer(modifier = Modifier.height(12.dp))
                            if (state.envelopes.isEmpty()) {
                                FactRow(icon = Icons.Filled.Description, title = stringResource(R.string.venues_link_no_envelopes))
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    state.envelopes.forEach { envelope ->
                                        LinkOption(
                                            title = listOf(
                                                engagementLabel(envelope.type),
                                                envelope.areaLabel
                                            ).filter { part -> part.isNotBlank() }
                                                .joinToString(" · "),
                                            subtitle = "${statusLabel(envelope.status)} · " +
                                                formatRecordDate(envelope.startEpochMillis),
                                            selected = state.linkedId == envelope.id,
                                            isPractice = envelope.isPractice,
                                            enabled = !state.isSaving && !state.saved,
                                            onClick = {
                                                viewModel.update {
                                                    it.copy(linkedId = envelope.id)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            if (state.linkedId != null &&
                                state.envelopes.none { it.id == state.linkedId }
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                FactRow(icon = Icons.Filled.WarningAmber, title = stringResource(R.string.venues_link_missing))
                            }
                        }
                        "INCIDENT" -> {
                            Spacer(modifier = Modifier.height(12.dp))
                            if (state.incidents.isEmpty()) {
                                FactRow(icon = Icons.Filled.Report, title = stringResource(R.string.venues_link_no_incidents))
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    state.incidents.forEach { incident ->
                                        val envelope = state.envelopes.firstOrNull {
                                            it.id == incident.envelopeId
                                        }
                                        LinkOption(
                                            title = incidentCategoryLabel(incident.category),
                                            subtitle = envelope?.let {
                                                listOf(
                                                    it.areaLabel,
                                                    formatRecordDate(it.startEpochMillis)
                                                ).filter { part -> part.isNotBlank() }
                                                    .joinToString(" · ")
                                            },
                                            selected = state.linkedId == incident.envelopeId,
                                            isPractice = envelope?.isPractice == true,
                                            enabled = !state.isSaving && !state.saved,
                                            onClick = {
                                                viewModel.update {
                                                    it.copy(linkedId = incident.envelopeId)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            if (state.linkedId != null &&
                                state.incidents.none { it.envelopeId == state.linkedId }
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                FactRow(icon = Icons.Filled.WarningAmber, title = stringResource(R.string.venues_link_missing))
                            }
                        }
                    }
                }

                state.error?.let { error ->
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(icon = Icons.Filled.WarningAmber, title = venueErrorText(error), containerColor = BentoBrickSoft, contentColor = BentoBrick)
                }

                if (state.saveFailed) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MessageRow(icon = Icons.Filled.WarningAmber, title = stringResource(R.string.venues_save_failed), containerColor = BentoBrickSoft, contentColor = BentoBrick)
                }

                Spacer(modifier = Modifier.height(16.dp))
                // The one obvious action.
                BentoButton(
                    text = stringResource(R.string.venues_save),
                    onClick = { viewModel.save() },
                    enabled = !state.isSaving && !state.saved,
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                )
            }
        }
    }

    if (showMapPicker) {
        VenueMapPickerDialog(
            initialLatitude = state.latitude,
            initialLongitude = state.longitude,
            onDismiss = { showMapPicker = false },
            onConfirm = { latitude, longitude, suggestedArea ->
                viewModel.update {
                    it.copy(
                        latitude = latitude,
                        longitude = longitude,
                        // Suggestion fills an empty Area box only;
                        // typed text is never overwritten, and the
                        // filled value stays editable.
                        area = if (it.area.isBlank() && !suggestedArea.isNullOrBlank()) {
                            suggestedArea
                        } else {
                            it.area
                        }
                    )
                }
                showMapPicker = false
            }
        )
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.lastVisitedEpochMillis,
            selectableDates = selectableDates
        )
        DatePickerDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showDatePicker = false },
            shape = RoundedCornerShape(24.dp),
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = datePickerState.selectedDateMillis
                        viewModel.update { it.copy(lastVisitedEpochMillis = picked) }
                        showDatePicker = false
                    }
                ) {
                    Text(
                        stringResource(R.string.venues_date_confirm),
                        color = BentoTeal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        ) {
            DatePicker(state = datePickerState, showModeToggle = false)
        }
    }
}

/** One grouped white form tile: icon chip, section label, then its inputs. */
@Composable
private fun FormSection(
    title: String?,
    icon: ImageVector,
    chipColor: Color,
    chipContentColor: Color,
    content: @Composable () -> Unit
) {
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoIconChip(
                    icon = icon,
                    containerColor = chipColor,
                    contentColor = chipContentColor
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    title,
                    color = BentoInk,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        content()
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = if (selected) BentoTeal else BentoSurfaceMuted,
        contentColor = if (selected) BentoOnTile else BentoInk,
        border = BorderStroke(1.dp, if (selected) BentoTeal else BentoBorder),
        modifier = Modifier.semantics {
            role = Role.RadioButton
            this.selected = selected
        }
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                color = if (selected) BentoOnTile else BentoInk,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** One pickable envelope or incident in the link list. */
@Composable
private fun LinkOption(
    title: String,
    subtitle: String?,
    selected: Boolean,
    isPractice: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    BentoColumnCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
        onClick = if (enabled) onClick else null,
        containerColor = if (selected) BentoTealSoft else BentoSurfaceMuted,
        contentColor = BentoInk
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    color = BentoInk,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        subtitle,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                }
            }
            if (isPractice) {
                Spacer(modifier = Modifier.width(12.dp))
                PracticePill()
            }
            if (selected) {
                Spacer(modifier = Modifier.width(12.dp))
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = BentoTeal
                )
            }
        }
    }
}

@Composable
private fun VenueTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String? = null,
    placeholder: String,
    singleLine: Boolean,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = if (label != null) {
            { Text(label, color = TextMuted, fontSize = 14.sp, lineHeight = 20.sp) }
        } else {
            null
        },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp, lineHeight = 20.sp) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 4,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = BentoInk,
            unfocusedTextColor = BentoInk,
            focusedContainerColor = BentoSurface,
            unfocusedContainerColor = BentoSurfaceMuted,
            focusedBorderColor = BentoTeal,
            unfocusedBorderColor = BentoBorder,
            focusedLabelColor = BentoTeal,
            unfocusedLabelColor = TextMuted,
            cursorColor = BentoTeal
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}
