package com.barsentinel.ui.vault
import com.barsentinel.ui.evidenceTypeLabel
import com.barsentinel.ui.evidenceEnvelopeLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.barsentinel.data.local.EvidenceDao
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Evidence detail (Feature 3). Shows one real item from Room: full hash,
 * capture time, type, envelope, and the local access log. Opening the
 * screen appends a "Viewed …" line to that log.
 */
data class EvidenceDetailUiState(
    val item: EvidenceItemEntity? = null,
    val isLoading: Boolean = true
)

class EvidenceDetailViewModel(
    private val evidenceId: String,
    private val evidenceDao: EvidenceDao
) : ViewModel() {

    private val _state = MutableStateFlow(EvidenceDetailUiState())
    val state: StateFlow<EvidenceDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val found = evidenceDao.getById(evidenceId)
            if (found == null) {
                _state.value = EvidenceDetailUiState(item = null, isLoading = false)
                return@launch
            }
            val now = System.currentTimeMillis()
            val updatedLog = found.accessLogReference
                ?.takeIf { it.isNotBlank() }
                ?.let { "$it; Viewed ${formatTime(now)}" }
                ?: "Viewed ${formatTime(now)}"
            evidenceDao.updateAccessLog(evidenceId, updatedLog)
            _state.value = EvidenceDetailUiState(
                item = found.copy(accessLogReference = updatedLog),
                isLoading = false
            )
        }
    }
}

class EvidenceDetailViewModelFactory(
    private val evidenceDao: EvidenceDao,
    private val evidenceId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(EvidenceDetailViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return EvidenceDetailViewModel(evidenceId, evidenceDao) as T
    }
}

@Composable
fun EvidenceDetailScreen(
    evidenceId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: EvidenceDetailViewModel = viewModel(
        factory = EvidenceDetailViewModelFactory(app.container.evidenceDao, evidenceId)
    )
    val state by viewModel.state.collectAsState()
    val item = state.item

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
                stringResource(R.string.vault_evidence_title),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                stringResource(R.string.vault_subtitle),
                color = TextSecondary,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            when {
                state.isLoading -> Text(stringResource(R.string.common_loading), color = TextMuted, fontSize = 14.sp)
                item == null -> GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.vault_item_not_found),
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
                else -> GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
                    DetailRow(stringResource(R.string.vault_type), evidenceTypeLabel(item.type))
                    DetailRow(stringResource(R.string.vault_captured), formatTime(item.capturedAtEpochMillis))
                    DetailRow(
                        stringResource(R.string.vault_envelope),
                        evidenceEnvelopeLabel(item.envelopeId)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("SHA-256", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    SelectionContainer {
                        Text(item.sha256, color = TextPrimary, fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(stringResource(R.string.vault_access_log), color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        item.accessLogReference ?: stringResource(R.string.vault_no_access),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Text(label, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(2.dp))
    Text(value, color = TextPrimary, fontSize = 15.sp)
    Spacer(modifier = Modifier.height(10.dp))
}
