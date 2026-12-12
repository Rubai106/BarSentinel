package com.barsentinel.ui.incidents
import com.barsentinel.ui.statusLabel
import com.barsentinel.ui.incidentCategoryLabel
import com.barsentinel.ui.evidenceTypeLabel
import com.barsentinel.ui.engagementLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import android.content.Intent
import androidx.core.content.FileProvider
import com.barsentinel.data.pdf.IncidentPdfRenderer
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.incident.IncidentPdfContentBuilder
import com.barsentinel.domain.incident.IncidentPdfLabels
import com.barsentinel.domain.incident.IncidentPdfRecord
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.data.local.IncidentDao
import com.barsentinel.data.local.IncidentRecordEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.incident.IncidentNarrativeKeys
import com.barsentinel.domain.incident.evidenceIdsFromCsv
import com.barsentinel.domain.incident.parseNarrativeFields
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class IncidentsUiState(
    val records: List<IncidentRecordEntity> = emptyList(),
    val envelopes: List<EnvelopeEntity> = emptyList(),
    val isLoading: Boolean = true
)

/**
 * Incident reports, from Room only. An empty list shows the empty state.
 */
class IncidentsViewModel(
    incidentDao: IncidentDao,
    envelopeDao: EnvelopeDao,
    authRepository: AuthRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(IncidentsUiState())
    val state: StateFlow<IncidentsUiState> = _state.asStateFlow()

    init {
        val uid = authRepository?.currentUser()?.uid
        viewModelScope.launch {
            if (uid == null) {
                _state.update { it.copy(records = emptyList(), isLoading = false) }
            } else {
                incidentDao.getAllForOwner(uid).collect { records ->
                    _state.update { it.copy(records = records, isLoading = false) }
                }
            }
        }
        viewModelScope.launch {
            if (uid != null) {
                envelopeDao.getLatestVersionsForOwner(uid).collect { envelopes ->
                    _state.update { it.copy(envelopes = envelopes) }
                }
            }
        }
    }
}

class IncidentsViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(IncidentsViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return IncidentsViewModel(container.incidentDao, container.envelopeDao, container.authRepository) as T
    }
}

data class IncidentDetailUiState(
    val record: IncidentRecordEntity? = null,
    val envelopeType: String = "",
    val envelopeArea: String = "",
    val evidenceItems: List<EvidenceItemEntity> = emptyList(),
    val isLoading: Boolean = true
)

/** One report, keyed by envelopeId (the record's primary key). */
class IncidentDetailViewModel(
    private val envelopeId: String,
    incidentDao: IncidentDao,
    envelopeDao: EnvelopeDao,
    evidenceDao: EvidenceDao,
    authRepository: AuthRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(IncidentDetailUiState())
    val state: StateFlow<IncidentDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = authRepository?.currentUser()?.uid
            if (uid == null) {
                _state.update { it.copy(record = null, isLoading = false) }
                return@launch
            }
            incidentDao.getAllForOwner(uid).collect { records ->
                _state.update {
                    it.copy(
                        record = records.firstOrNull { r -> r.envelopeId == envelopeId },
                        isLoading = false
                    )
                }
            }
        }
        viewModelScope.launch {
            envelopeDao.getAllVersions(envelopeId).collect { versions ->
                val latest = versions.firstOrNull() ?: return@collect
                _state.update { it.copy(envelopeType = latest.type, envelopeArea = latest.areaLabel) }
            }
        }
        viewModelScope.launch {
            val uid = authRepository?.currentUser()?.uid
            evidenceDao.getByEnvelope(envelopeId).collect { items ->
                _state.update {
                    it.copy(evidenceItems = items.filter { item -> item.ownerId == uid })
                }
            }
        }
    }
}

class IncidentDetailViewModelFactory(
    private val container: AppContainer,
    private val envelopeId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(IncidentDetailViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return IncidentDetailViewModel(
            envelopeId,
            container.incidentDao,
            container.envelopeDao,
            container.evidenceDao,
            container.authRepository
        ) as T
    }
}

/**
 * Incidents list with the envelope picker kept inside the screen.
 * [onNewReportFor] fires with the envelope the user picks.
 * [onOpenIncident] opens the detail for a record, keyed by envelopeId.
 */
@Composable
fun IncidentsScreen(
    onOpenIncident: (String) -> Unit,
    onNewReportFor: (String) -> Unit,
    onOpenEvidence: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: IncidentsViewModel = viewModel(
        factory = IncidentsViewModelFactory(app.container)
    )
    val state by viewModel.state.collectAsState()
    var showPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of
                // this Column measures a full screen tall, so the bottom
                // (below the back button) could never be scrolled into view.
                .weight(1f)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.incidents_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (showPicker) {
                Text(
                    stringResource(R.string.incidents_choose),
                    color = BentoInk,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.envelopes.isEmpty()) {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    ) {
                        Text(
                            stringResource(R.string.incidents_no_envelopes),
                            color = BentoMustardInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.envelopes.forEach { envelope ->
                            val isLive = envelope.status == "LIVE"
                            val isProposed = envelope.status == "PROPOSED"
                            val containerColor = when {
                                isLive -> BentoTeal
                                isProposed -> BentoMustardSoft
                                else -> BentoSlate
                            }
                            val primaryColor = if (isProposed) BentoMustardInk else BentoOnTile
                            val secondaryColor = if (isProposed) {
                                BentoMustardInk.copy(alpha = 0.8f)
                            } else {
                                BentoOnTileMuted
                            }
                            BentoColumnCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onNewReportFor(envelope.id) },
                                containerColor = containerColor,
                                contentColor = primaryColor
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BentoPill(
                                        text = statusLabel(envelope.status),
                                        containerColor = if (isLive) BentoMustard else BentoSurface,
                                        contentColor = if (isLive) BentoMustardInk else BentoSlate
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    Icon(
                                        Icons.Filled.ChevronRight,
                                        contentDescription = null,
                                        tint = secondaryColor
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    engagementLabel(envelope.type),
                                    color = primaryColor,
                                    fontSize = 18.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    envelope.areaLabel,
                                    color = secondaryColor,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(onClick = { showPicker = false }) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = TextMuted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                return@Column
            }

            // The one obvious action.
            BentoButton(
                text = stringResource(R.string.incidents_new_report),
                onClick = { showPicker = true },
                containerColor = BentoTeal,
                contentColor = BentoOnTile
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = BentoTeal)
                }
            } else if (state.records.isEmpty()) {
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoMustardSoft,
                    contentColor = BentoMustardInk
                ) {
                    BentoIconChip(
                        icon = Icons.Filled.Report,
                        containerColor = BentoSurface,
                        contentColor = BentoMustardInk
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.incidents_none),
                        color = BentoMustardInk,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.records.forEach { record ->
                        val recordEnvelope = state.envelopes.firstOrNull { it.id == record.envelopeId }
                        // "CLOSED" is not a stored status; the terminal
                        // statuses are CLOSED_SAFE / CLOSED_SOS / EXPIRED.
                        val isClosed = recordEnvelope?.let {
                            EnvelopeLifecycle.isTerminal(it.status)
                        } == true
                        val containerColor = if (isClosed) BentoSlate else BentoSurface
                        val primaryColor = if (isClosed) BentoOnTile else BentoInk
                        val secondaryColor = if (isClosed) {
                            BentoOnTileMuted
                        } else {
                            TextMuted
                        }
                        BentoColumnCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenIncident(record.envelopeId) },
                            containerColor = containerColor,
                            contentColor = primaryColor
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BentoIconChip(
                                    icon = Icons.Filled.Report,
                                    containerColor = if (isClosed) BentoSurface else BentoBrickSoft,
                                    contentColor = if (isClosed) BentoSlate else BentoBrick
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        incidentCategoryLabel(record.category),
                                        color = primaryColor,
                                        fontSize = 16.sp,
                                        lineHeight = 21.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        if (recordEnvelope != null) {
                                            "${engagementLabel(recordEnvelope.type)} · ${recordEnvelope.areaLabel}"
                                        } else {
                                            record.envelopeId
                                        },
                                        color = secondaryColor,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = secondaryColor
                                )
                            }
                            if (recordEnvelope != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                BentoPill(
                                    text = statusLabel(recordEnvelope.status),
                                    containerColor = when (recordEnvelope.status) {
                                        "LIVE" -> BentoMustard
                                        "PROPOSED" -> BentoMustardSoft
                                        else -> BentoSurfaceMuted
                                    },
                                    contentColor = when (recordEnvelope.status) {
                                        "LIVE", "PROPOSED" -> BentoMustardInk
                                        else -> BentoSlate
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoSlate,
                contentColor = BentoOnTile
            ) {
                Text(
                    stringResource(R.string.incidents_recorded_local),
                    color = BentoOnTile,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Detail for one report. Route: "incident/{envelopeId}". */
@Composable
fun IncidentDetailScreen(
    envelopeId: String,
    onBack: () -> Unit,
    onOpenEvidence: (String) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: IncidentDetailViewModel = viewModel(
        factory = IncidentDetailViewModelFactory(app.container, envelopeId)
    )
    val state by viewModel.state.collectAsState()
    val record = state.record
    val attachedIds = record?.let { evidenceIdsFromCsv(it.evidenceIdsCsv) } ?: emptyList()
    val attachedItems = state.evidenceItems.filter { it.id in attachedIds }
    val unknownIds = attachedIds.filter { id -> attachedItems.none { it.id == id } }
    val pdfScope = rememberCoroutineScope()
    var isPreparingPdf by remember { mutableStateOf(false) }
    var pdfFailed by remember { mutableStateOf(false) }

    // Export cache does not persist indefinitely: PDFs older than a
    // day are swept when this screen opens.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val exportDir = File(context.cacheDir, "exports")
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60_000L
            exportDir.listFiles()?.forEach { file ->
                if (file.lastModified() < cutoff) file.delete()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of
                // this Column measures a full screen tall, so the bottom
                // (below the back button) could never be scrolled into view.
                .weight(1f)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            if (state.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = BentoTeal)
                }
                return@Column
            }
            if (record == null) {
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.incidents_no_report), color = TextSecondary, fontSize = 14.sp)
                }
                return@Column
            }
            // Focal slate tile: what kind of incident, and where.
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoSlate,
                contentColor = BentoOnTile
            ) {
                BentoIconChip(
                    icon = Icons.Filled.Report,
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    incidentCategoryLabel(record.category),
                    color = BentoOnTile,
                    fontSize = 26.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (state.envelopeType.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        "${engagementLabel(state.envelopeType)} · ${state.envelopeArea}",
                        color = BentoOnTileMuted,
                        fontSize = 14.sp,
                        lineHeight = 19.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            // Stored narrative is JSON (legacy: labelled text).
            val fields = parseNarrativeFields(record.narrative)
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                val rows = listOf(
                    R.string.incident_form_when_label to fields[IncidentNarrativeKeys.TIME],
                    R.string.incident_form_where_label to fields[IncidentNarrativeKeys.LOCATION],
                    R.string.incident_form_impact_other_label to fields[IncidentNarrativeKeys.IMPACT],
                    null to fields[IncidentNarrativeKeys.DESCRIPTION]
                )
                rows.forEach { (labelRes, value) ->
                    if (!value.isNullOrBlank()) {
                        if (labelRes != null) {
                            Text(
                                stringResource(labelRes),
                                color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                        Text(value, color = BentoInk, fontSize = 15.sp, lineHeight = 22.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
            // Legacy records may carry follow-up only in the narrative.
            val followUpText = record.outcome?.takeIf { it.isNotBlank() }
                ?: fields[IncidentNarrativeKeys.FOLLOW_UP]?.takeIf { it.isNotBlank() }
            if (followUpText != null) {
                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoMustardSoft,
                    contentColor = BentoMustardInk
                ) {
                    Text(
                        stringResource(R.string.incidents_follow_up),
                        color = BentoMustardInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        followUpText,
                        color = BentoMustardInk,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                stringResource(R.string.incidents_attached),
                color = BentoInk,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (attachedIds.isEmpty()) {
                Text(stringResource(R.string.incidents_none_attached), color = TextSecondary, fontSize = 14.sp)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    attachedItems.forEach { item ->
                        val containerColor = when (item.type) {
                            "PHOTO" -> BentoSurface
                            "AUDIO" -> BentoMustard
                            "VIDEO" -> BentoBrick
                            else -> BentoSlate
                        }
                        val primaryColor = when (item.type) {
                            "PHOTO" -> BentoInk
                            "AUDIO" -> BentoMustardInk
                            else -> BentoOnTile
                        }
                        val secondaryColor = when (item.type) {
                            "PHOTO" -> TextMuted
                            "AUDIO" -> BentoMustardInk.copy(alpha = 0.8f)
                            else -> BentoOnTileMuted
                        }
                        val typeIcon = when (item.type) {
                            "PHOTO" -> Icons.Filled.PhotoCamera
                            "AUDIO" -> Icons.Filled.Mic
                            "VIDEO" -> Icons.Filled.Videocam
                            else -> Icons.Filled.Description
                        }
                        BentoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenEvidence(item.id) },
                            containerColor = containerColor,
                            contentColor = primaryColor
                        ) {
                            BentoIconChip(
                                icon = typeIcon,
                                containerColor = if (item.type == "PHOTO") BentoTealSoft else BentoSurface,
                                contentColor = if (item.type == "PHOTO") BentoTeal else primaryColor
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    evidenceTypeLabel(item.type),
                                    color = primaryColor,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    item.fileReference,
                                    color = secondaryColor,
                                    fontSize = 13.sp
                                )
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = secondaryColor
                            )
                        }
                    }
                    unknownIds.forEach { _ ->
                        // Attached item no longer on this envelope:
                        // say so plainly, never show a raw id.
                        BentoColumnCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = BentoSlate,
                            contentColor = BentoOnTile
                        ) {
                            Text(
                                stringResource(R.string.incidents_attachment_unavailable),
                                color = BentoOnTile,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            // The honesty line, once, on its own slate tile.
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoSlate,
                contentColor = BentoOnTile
            ) {
                Text(
                    stringResource(R.string.incidents_recorded_local),
                    color = BentoOnTile,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            // PDF labels: the helpers are composable (they read
            // strings), so resolve them here in the composable body.
            // Neither the click handler nor the coroutine below is a
            // composable scope and neither can call them.
            val pdfEnvelopeLine = if (state.envelopeType.isNotEmpty()) {
                "${engagementLabel(state.envelopeType)} · ${state.envelopeArea}"
            } else {
                ""
            }
            val pdfCategoryText = incidentCategoryLabel(record.category)
            // PDF export: generated on this phone from the stored record
            // and shared through FileProvider.
            BentoButton(
                text = if (isPreparingPdf) stringResource(R.string.incident_pdf_preparing) else stringResource(R.string.incident_pdf_share),
                onClick = {
                    val currentRecord = record
                    isPreparingPdf = true
                    pdfFailed = false
                    pdfScope.launch {
                        try {
                            val labels = IncidentPdfLabels(
                                title = context.getString(R.string.incident_pdf_title),
                                sourceNote = context.getString(R.string.incident_pdf_source_note),
                                detailsHeading = context.getString(R.string.incident_pdf_details),
                                categoryLabel = context.getString(R.string.incident_pdf_category),
                                timeLabel = context.getString(R.string.incident_pdf_time),
                                locationLabel = context.getString(R.string.incident_pdf_location),
                                impactLabel = context.getString(R.string.incident_pdf_impact),
                                whatHappenedLabel = context.getString(R.string.incident_pdf_what_happened),
                                followUpHeading = context.getString(R.string.incident_pdf_follow_up),
                                evidenceHeading = context.getString(R.string.incident_pdf_evidence),
                                notRecorded = context.getString(R.string.incident_pdf_not_recorded),
                                noneAttached = context.getString(R.string.incident_pdf_none_attached)
                            )
                            val content = IncidentPdfContentBuilder.build(
                                IncidentPdfRecord(
                                    envelopeId = currentRecord.envelopeId,
                                    categoryLabel = pdfCategoryText,
                                    envelopeLine = pdfEnvelopeLine,
                                    narrative = currentRecord.narrative,
                                    outcome = currentRecord.outcome,
                                    evidenceFileReferences = attachedItems.map { it.fileReference } +
                                        unknownIds.map {
                                            context.getString(
                                                R.string.incidents_attachment_unavailable
                                            )
                                        }
                                ),
                                labels
                            )
                            val file = withContext(Dispatchers.IO) {
                                val exportDir = File(context.cacheDir, "exports")
                                    .apply { mkdirs() }
                                // Only the newest export is kept.
                                exportDir.listFiles()?.forEach { it.delete() }
                                IncidentPdfRenderer.render(
                                    content,
                                    File(exportDir, IncidentPdfRenderer.fileNameFor(currentRecord.envelopeId))
                                )
                            }
                            val uri = FileProvider.getUriForFile(
                                context,
                                "com.barsentinel.fileprovider",
                                file
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, context.getString(R.string.incident_pdf_share_title))
                            )
                        } catch (e: Exception) {
                            pdfFailed = true
                        } finally {
                            isPreparingPdf = false
                        }
                    }
                },
                enabled = !isPreparingPdf,
                containerColor = BentoTeal,
                contentColor = BentoOnTile
            )
            if (pdfFailed) {
                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                ) {
                    Text(
                        stringResource(R.string.incident_pdf_failed),
                        color = BentoBrick,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
