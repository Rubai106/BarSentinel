package com.barsentinel.ui.incidents
import com.barsentinel.ui.evidenceTypeLabel
import com.barsentinel.ui.engagementLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.data.local.IncidentDao
import com.barsentinel.data.local.IncidentRecordEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.domain.incident.IncidentForm
import com.barsentinel.domain.incident.buildNarrative
import com.barsentinel.domain.incident.evidenceIdsFromCsv
import com.barsentinel.domain.incident.evidenceIdsToCsv
import com.barsentinel.domain.incident.validate
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BarSentinelShapes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Incident type keys (stored as-is) with their display labels. */
private val incidentTypes = listOf(
    "Intimidation" to R.string.incident_intimidation,
    "Threat" to R.string.incident_threat,
    "Unsafe venue" to R.string.incident_unsafe_venue,
    "Verbal abuse" to R.string.incident_verbal_abuse,
    "Physical incident" to R.string.incident_physical,
    "Other" to R.string.incident_other
)
private val impactOptions = listOf(
    "Felt unsafe" to R.string.impact_felt_unsafe,
    "Left early" to R.string.impact_left_early,
    "Missed the engagement" to R.string.impact_missed,
    "Other" to R.string.impact_other
)

data class IncidentFormUiState(
    val envelopeType: String = "",
    val envelopeArea: String = "",
    val type: String = "",
    val typeOther: String = "",
    val timeText: String = "",
    val location: String = "",
    val impact: String = "",
    val impactOther: String = "",
    val description: String = "",
    val followUp: String = "",
    val evidenceItems: List<EvidenceItemEntity> = emptyList(),
    val selectedEvidenceIds: Set<String> = emptySet(),
    val errors: List<String> = emptyList(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val saved: Boolean = false
)

/**
 * Guided incident form for one envelope (spec §13). The report is
 * stored on this phone only — nothing is submitted anywhere. Saving
 * replaces any earlier report for the same envelope (the envelope id
 * is the record's primary key, inserted with REPLACE).
 */
class IncidentFormViewModel(
    private val envelopeId: String,
    private val incidentDao: IncidentDao,
    private val evidenceDao: EvidenceDao,
    private val envelopeDao: EnvelopeDao
) : ViewModel() {

    private val _state = MutableStateFlow(IncidentFormUiState())
    val state: StateFlow<IncidentFormUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            envelopeDao.getAllVersions(envelopeId).collect { versions ->
                val latest = versions.firstOrNull() ?: return@collect
                _state.update {
                    it.copy(envelopeType = latest.type, envelopeArea = latest.areaLabel)
                }
            }
        }
        viewModelScope.launch {
            evidenceDao.getByEnvelope(envelopeId).collect { items ->
                _state.update { it.copy(evidenceItems = items) }
            }
        }
        viewModelScope.launch {
            try {
                val existing = incidentDao.getByEnvelope(envelopeId)
                if (existing != null) {
                    val fields = parseNarrative(existing.narrative)
                    _state.update {
                        it.copy(
                            type = existing.category,
                            timeText = fields["Time"] ?: "",
                            location = fields["Broad location"] ?: "",
                            impact = fields["Impact"] ?: "",
                            description = fields["What happened"] ?: "",
                            followUp = existing.outcome ?: fields["Follow-up needs"] ?: "",
                            selectedEvidenceIds = evidenceIdsFromCsv(existing.evidenceIdsCsv).toSet()
                        )
                    }
                }
                // Wait for the vault list so the form never shows before it is ready.
                evidenceDao.getByEnvelope(envelopeId).first()
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun update(transform: (IncidentFormUiState) -> IncidentFormUiState) {
        _state.update { transform(it).copy(errors = emptyList()) }
    }

    fun toggleEvidence(id: String) {
        _state.update {
            val selected = it.selectedEvidenceIds.toMutableSet()
            if (!selected.add(id)) selected.remove(id)
            it.copy(selectedEvidenceIds = selected)
        }
    }

    /** The type as stored: "Other" means the free-text value. */
    private fun IncidentFormUiState.effectiveType(): String =
        if (type == "Other") typeOther else type

    /** The impact as stored: "Other" means the free-text value. */
    private fun IncidentFormUiState.effectiveImpact(): String =
        if (impact == "Other") impactOther else impact

    fun save() {
        if (_state.value.isSaving || _state.value.saved) return
        val current = _state.value
        val form = IncidentForm(
            type = current.effectiveType(),
            timeText = current.timeText,
            location = current.location,
            impact = current.effectiveImpact(),
            description = current.description,
            followUp = current.followUp,
            evidenceIds = current.selectedEvidenceIds.toList()
        )
        val errors = validate(form)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors) }
            return
        }
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            incidentDao.insert(
                IncidentRecordEntity(
                    envelopeId = envelopeId,
                    category = form.type,
                    narrative = buildNarrative(form),
                    outcome = form.followUp.ifBlank { null },
                    evidenceIdsCsv = evidenceIdsToCsv(form.evidenceIds)
                )
            )
            _state.update { it.copy(isSaving = false, saved = true) }
        }
    }
}

class IncidentFormViewModelFactory(
    private val container: AppContainer,
    private val envelopeId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(IncidentFormViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return IncidentFormViewModel(
            envelopeId,
            container.incidentDao,
            container.evidenceDao,
            container.envelopeDao
        ) as T
    }
}

/** Reads back the labelled lines written by buildNarrative; tolerant of missing lines. */
private fun parseNarrative(narrative: String): Map<String, String> {
    val labels = listOf("Time", "Broad location", "Impact", "What happened", "Follow-up needs")
    val fields = mutableMapOf<String, String>()
    narrative.lines().forEach { line ->
        labels.forEach { label ->
            val prefix = "$label: "
            if (line.startsWith(prefix)) fields[label] = line.removePrefix(prefix)
        }
    }
    return fields
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncidentFormScreen(envelopeId: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: IncidentFormViewModel = viewModel(
        factory = IncidentFormViewModelFactory(app.container, envelopeId)
    )
    val state by viewModel.state.collectAsState()

    // The confirmation stays visible briefly so the user sees the save
    // land before leaving the screen.
    LaunchedEffect(state.saved) {
        if (state.saved) {
            delay(1200)
            onSaved()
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
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .imePadding()
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.incident_form_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(14.dp))
            // Focal slate tile: which envelope, and the replace rule.
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoSlate,
                contentColor = Color.White
            ) {
                if (state.envelopeType.isNotEmpty()) {
                    Text(
                        "${engagementLabel(state.envelopeType)} · ${state.envelopeArea}",
                        color = Color.White,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                }
                Text(
                    stringResource(R.string.incident_form_replace),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }

            if (state.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = BentoTeal)
                }
            } else {

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_type),
                icon = Icons.Filled.Report,
                chipColor = BentoBrickSoft,
                chipContentColor = BentoBrick
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    incidentTypes.forEach { (option, optionRes) ->
                        ChoiceChip(
                            label = stringResource(optionRes),
                            selected = state.type == option,
                            onClick = { viewModel.update { it.copy(type = option) } }
                        )
                    }
                }
                if (state.type == "Other") {
                    Spacer(modifier = Modifier.height(12.dp))
                    IncidentTextField(
                        value = state.typeOther,
                        onValueChange = { value -> viewModel.update { it.copy(typeOther = value) } },
                        label = stringResource(R.string.incident_form_type_other_label),
                        placeholder = stringResource(R.string.incident_form_type_other_placeholder),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_when),
                icon = Icons.Filled.Schedule,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                IncidentTextField(
                    value = state.timeText,
                    onValueChange = { value -> viewModel.update { it.copy(timeText = value) } },
                    label = stringResource(R.string.incident_form_when_label),
                    placeholder = stringResource(R.string.incident_form_when_placeholder),
                    singleLine = true
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_where),
                icon = Icons.Filled.Place,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                IncidentTextField(
                    value = state.location,
                    onValueChange = { value -> viewModel.update { it.copy(location = value) } },
                    label = stringResource(R.string.incident_form_where_label),
                    placeholder = stringResource(R.string.incident_form_where_placeholder),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.incident_form_area_only),
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_impact),
                icon = Icons.Filled.WarningAmber,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    impactOptions.forEach { (option, optionRes) ->
                        ChoiceChip(
                            label = stringResource(optionRes),
                            selected = state.impact == option,
                            onClick = { viewModel.update { it.copy(impact = option) } },
                            selectedColor = BentoMustard,
                            selectedContentColor = BentoMustardInk
                        )
                    }
                }
                if (state.impact == "Other") {
                    Spacer(modifier = Modifier.height(12.dp))
                    IncidentTextField(
                        value = state.impactOther,
                        onValueChange = { value -> viewModel.update { it.copy(impactOther = value) } },
                        label = stringResource(R.string.incident_form_impact_other_label),
                        placeholder = stringResource(R.string.incident_form_type_other_placeholder),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_what_happened),
                icon = Icons.Filled.Description,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                IncidentTextField(
                    value = state.description,
                    onValueChange = { value -> viewModel.update { it.copy(description = value) } },
                    label = stringResource(R.string.incident_form_what_happened),
                    placeholder = stringResource(R.string.incident_form_what_happened_placeholder),
                    singleLine = false
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incident_form_supporting),
                icon = Icons.Filled.AttachFile,
                chipColor = BentoSurfaceMuted,
                chipContentColor = BentoInk
            ) {
                if (state.evidenceItems.isEmpty()) {
                    Text(
                        stringResource(R.string.incident_form_no_vault),
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.evidenceItems.forEach { item ->
                            val selected = state.selectedEvidenceIds.contains(item.id)
                            BentoColumnCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { viewModel.toggleEvidence(item.id) },
                                containerColor = if (selected) BentoTealSoft else BentoSurfaceMuted,
                                contentColor = BentoInk
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = selected,
                                        onCheckedChange = null,
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = BentoTeal,
                                            uncheckedColor = TextMuted,
                                            checkmarkColor = Color.White
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            evidenceTypeLabel(item.type),
                                            color = BentoInk,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            item.fileReference,
                                            color = TextSecondary,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            formatLocalTime(item.capturedAtEpochMillis),
                                            color = TextMuted,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FormSection(
                title = stringResource(R.string.incidents_follow_up),
                icon = Icons.Filled.SupportAgent,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                IncidentTextField(
                    value = state.followUp,
                    onValueChange = { value -> viewModel.update { it.copy(followUp = value) } },
                    label = stringResource(R.string.incident_form_follow_up_label),
                    placeholder = stringResource(R.string.incident_form_follow_up_placeholder),
                    singleLine = false
                )
            }

            if (state.errors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoBrickSoft,
                    contentColor = BentoBrick
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoIconChip(
                            icon = Icons.Filled.WarningAmber,
                            containerColor = BentoSurface,
                            contentColor = BentoBrick
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            state.errors.forEach { error ->
                                Text(
                                    error,
                                    color = BentoBrick,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            // The one obvious action.
            BentoButton(
                text = stringResource(R.string.incident_form_save),
                onClick = { viewModel.save() },
                enabled = !state.isSaving && !state.saved,
                containerColor = BentoTeal,
                contentColor = Color.White
            )
            if (state.saved) {
                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoTealSoft,
                    contentColor = BentoTeal
                ) {
                    Text(
                        stringResource(R.string.incident_form_saved),
                        color = BentoTeal,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoSlate,
                contentColor = Color.White
            ) {
                Text(
                    stringResource(R.string.incidents_recorded_local),
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            }
        }
    }
}

/** One grouped white form tile: icon chip, section label, then its inputs. */
@Composable
private fun FormSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    chipColor: Color,
    chipContentColor: Color,
    content: @Composable () -> Unit
) {
    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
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
        content()
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    selectedColor: Color = BentoTeal,
    selectedContentColor: Color = Color.White
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) selectedColor else BentoSurfaceMuted,
        contentColor = if (selected) selectedContentColor else BentoInk,
        border = BorderStroke(1.dp, if (selected) selectedColor else BentoBorder)
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            color = if (selected) selectedContentColor else BentoInk,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Normal
        )
    }
}

@Composable
private fun IncidentTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    singleLine: Boolean
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextMuted, fontSize = 14.sp) },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp) },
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

private val timeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

private fun formatLocalTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
