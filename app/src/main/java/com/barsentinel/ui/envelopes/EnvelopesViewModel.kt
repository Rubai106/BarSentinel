package com.barsentinel.ui.envelopes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.local.EnvelopeDao
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.settings.SettingsStore
import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EnvelopesUiState(
    val envelopes: List<EnvelopeEntity> = emptyList(),
    val isLoading: Boolean = true,
    /** Plans never sent to a buddy: every draft, plus a proposed
     *  version with no proposal recorded for it. */
    val unsentIds: Set<String> = emptySet()
)

class EnvelopesViewModel(
    envelopeDao: EnvelopeDao,
    authRepository: AuthRepository? = null,
    private val settingsStore: SettingsStore? = null
) : ViewModel() {

    private val _state = MutableStateFlow(EnvelopesUiState())
    val state: StateFlow<EnvelopesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = authRepository?.currentUser()?.uid
            if (uid == null) {
                _state.update { it.copy(envelopes = emptyList(), isLoading = false) }
            } else {
                envelopeDao.getLatestVersionsForOwner(uid).collect { envelopes ->
                    val unsent = envelopes.filter { envelope ->
                        envelope.status == EnvelopeLifecycle.DRAFT ||
                            (envelope.status == EnvelopeLifecycle.PROPOSED &&
                                settingsStore?.proposalId(
                                    envelope.id, envelope.version
                                ) == null)
                    }.map { it.id }.toSet()
                    _state.update {
                        it.copy(
                            envelopes = envelopes,
                            isLoading = false,
                            unsentIds = unsent
                        )
                    }
                }
            }
        }
    }
}

class EnvelopesViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(EnvelopesViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return EnvelopesViewModel(
            container.database.envelopeDao(),
            container.authRepository,
            container.settingsStore
        ) as T
    }
}
