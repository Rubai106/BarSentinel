package com.barsentinel.ui.incidents
import com.barsentinel.ui.statusLabel
import com.barsentinel.ui.incidentCategoryLabel
import com.barsentinel.ui.evidenceTypeLabel
import com.barsentinel.ui.engagementLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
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
import com.barsentinel.domain.incident.IncidentPdfContentBuilder
import com.barsentinel.domain.incident.IncidentPdfLabels
import com.barsentinel.domain.incident.IncidentPdfRecord
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.data.local.IncidentDao
import com.barsentinel.data.local.IncidentRecordEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.incident.evidenceIdsFromCsv
import com.barsentinel.ui.components.GlassCard
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    envelopeDao: EnvelopeDao
) : ViewModel() {

    private val _state = MutableStateFlow(IncidentsUiState())
    val state: StateFlow<IncidentsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            incidentDao.getAll().collect { records ->
                _state.update { it.copy(records = records, isLoading = false) }
            }
        }
        viewModelScope.launch {
            envelopeDao.getLatestVersions().collect { envelopes ->
                _state.update { it.copy(envelopes = envelopes) }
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
        return IncidentsViewModel(container.incidentDao, container.envelopeDao) as T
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
    evidenceDao: EvidenceDao
) : ViewModel() {

    private val _state = MutableStateFlow(IncidentDetailUiState())
    val state: StateFlow<IncidentDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            incidentDao.getAll().collect { records ->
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
            evidenceDao.getByEnvelope(envelopeId).collect { items ->
                _state.update { it.copy(evidenceItems = items) }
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
            container.evidenceDao
        ) as T
    }
}

/**
 * Incidents list with the envelope picker kept inside the screen.
 * [onNewReport] fires when the picker opens; [onNewReportFor] fires
 * with the envelope the user picks. [onOpenIncident] opens the detail
 * for a record, keyed by envelopeId.
 */
@Composable
fun IncidentsScreen(
    onOpenIncident: (String) -> Unit,
    onNewReport: () -> Unit,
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
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900))),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.incidents_title),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (showPicker) {
                Text(
                    stringResource(R.string.incidents_choose),
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.envelopes.isEmpty()) {
                    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.incidents_no_envelopes),
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        state.envelopes.forEach { envelope ->
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onNewReportFor(envelope.id) }
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        engagementLabel(envelope.type),
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${envelope.areaLabel} · ${statusLabel(envelope.status)}",
                                        color = TextMuted,
                                        fontSize = 13.sp
                                    )
                                }
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = TextFaint
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.common_cancel), color = TextMuted, fontSize = 14.sp)
                }
                return@Column
            }

            GoldButton(
                text = stringResource(R.string.incidents_new_report),
                onClick = {
                    showPicker = true
                    onNewReport()
                }
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (state.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Gold)
                }
            } else if (state.records.isEmpty()) {
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.incidents_none),
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                }
            } else {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    state.records.forEach { record ->
                        val recordEnvelope = state.envelopes.firstOrNull { it.id == record.envelopeId }
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenIncident(record.envelopeId) }
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    incidentCategoryLabel(record.category),
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (recordEnvelope != null) {
                                        "${engagementLabel(recordEnvelope.type)} · ${recordEnvelope.areaLabel}"
                                    } else {
                                        record.envelopeId
                                    },
                                    color = TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = TextFaint
                            )
                        }
                    }
                }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900))),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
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
                    CircularProgressIndicator(color = Gold)
                }
                return@Column
            }
            if (record == null) {
                GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.incidents_no_report), color = TextSecondary, fontSize = 14.sp)
                }
                return@Column
            }
            Text(
                incidentCategoryLabel(record.category),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (state.envelopeType.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "${engagementLabel(state.envelopeType)} · ${state.envelopeArea}",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            GlassColumnCard {
                Text(record.narrative, color = TextPrimary, fontSize = 15.sp)
            }
            if (!record.outcome.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(stringResource(R.string.incidents_follow_up), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(record.outcome, color = TextSecondary, fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(stringResource(R.string.incidents_attached), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            if (attachedIds.isEmpty()) {
                Text(stringResource(R.string.incidents_none_attached), color = TextSecondary, fontSize = 14.sp)
            } else {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    attachedItems.forEach { item ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenEvidence(item.id) }
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    evidenceTypeLabel(item.type),
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(item.fileReference, color = TextMuted, fontSize = 13.sp)
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = TextFaint
                            )
                        }
                    }
                    unknownIds.forEach { id ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenEvidence(id) }
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(id, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = TextFaint
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                stringResource(R.string.incidents_recorded_local),
                color = TextMuted,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            // PDF labels: the helpers are composable (they read
            // strings), so resolve them here in the composable body.
            // Neither the click handler nor the coroutine below is a
            // composable scope and neither can call them.
            val pdfEnvelopeLine = if (state.envelopeType.isNotEmpty()) {
                "${engagementLabel(state.envelopeType)} · ${state.envelopeArea}"
            } else {
                ""
            }
            val pdfCategoryText = record?.let { incidentCategoryLabel(it.category) } ?: ""
            // PDF export: generated on this phone from the stored record
            // and shared through FileProvider.
            GoldButton(
                text = if (isPreparingPdf) stringResource(R.string.incident_pdf_preparing) else stringResource(R.string.incident_pdf_share),
                onClick = {
                    val currentRecord = record ?: return@GoldButton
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
                                    evidenceFileReferences = attachedItems.map { it.fileReference } + unknownIds
                                ),
                                labels
                            )
                            val file = withContext(Dispatchers.IO) {
                                IncidentPdfRenderer.render(
                                    content,
                                    File(context.cacheDir, IncidentPdfRenderer.fileNameFor(currentRecord.envelopeId))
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
                enabled = !isPreparingPdf
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.incident_pdf_source_note),
                color = TextMuted,
                fontSize = 13.sp
            )
            if (pdfFailed) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.incident_pdf_failed),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
        }
    }
}
