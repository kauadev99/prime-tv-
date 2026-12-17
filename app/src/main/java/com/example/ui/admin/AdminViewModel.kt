package com.example.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.security.InputValidators
import com.example.data.repository.PartnerRepository
import com.example.domain.model.ApiType
import com.example.domain.model.AuthLog
import com.example.domain.model.AuthMethod
import com.example.domain.model.IntegrationDiagnosticStatus
import com.example.domain.model.IntegrationTestReport
import com.example.domain.model.PanelType
import com.example.domain.model.Partner
import com.example.domain.model.PartnerSecret
import com.example.domain.model.PartnerStatus
import com.example.engine.PrimeProviderEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminDashboardMetrics(
    val totalPartners: Int = 0,
    val activePartners: Int = 0,
    val inactivePartners: Int = 0,
    val testingOrErrorPartners: Int = 0,
    val totalAuthAttempts: Int = 0,
    val authSuccessCount: Int = 0,
    val authFailureCount: Int = 0,
    val apiBreakdown: Map<ApiType, Int> = emptyMap(),
)

data class PartnerEditorState(
    val partnerId: String = "",
    val partnerCode: String = "",
    val partnerName: String = "",
    val tradeName: String = "",
    val panelType: PanelType = PanelType.XTREAM_PANEL,
    val apiType: ApiType = ApiType.XTREAM_CODES,
    val serverHost: String = "",
    val port: String = "443",
    val apiPath: String = ApiType.XTREAM_CODES.defaultPath,
    val authMethod: AuthMethod = ApiType.XTREAM_CODES.defaultAuthMethod,
    val requiresTechnicalAuth: Boolean = false,
    val technicalUsername: String = "",
    val technicalPassword: String = "",
    val authToken: String = "",
    val status: PartnerStatus = PartnerStatus.TESTING,
    val ownerUid: String = "",
    val customConfig: Map<String, String> = emptyMap(),
    val isSaving: Boolean = false,
    val isLoadingSecret: Boolean = false,
    val formError: String? = null,
)

data class IntegrationTesterState(
    val partner: Partner? = null,
    val testUsername: String = "",
    val testPassword: String = "",
    val isRunning: Boolean = false,
    val report: IntegrationTestReport? = null,
)

data class AdminUiState(
    val searchQuery: String = "",
    val statusFilter: PartnerStatus? = null,
    val apiTypeFilter: ApiType? = null,
    val selectedTab: Int = 0,
    val editor: PartnerEditorState? = null,
    val tester: IntegrationTesterState? = null,
    val partnerPendingDelete: Partner? = null,
    val feedbackMessage: String? = null,
)

class AdminViewModel(
    private val partnerRepository: PartnerRepository,
    private val providerEngine: PrimeProviderEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    val partners: StateFlow<List<Partner>> = partnerRepository.observeAllPartners()
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            _uiState.update { it.copy(feedbackMessage = "Sem permissão ou falha ao carregar parceiros.") }
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val authLogs: StateFlow<List<AuthLog>> = partnerRepository.observeAuthLogs()
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val metrics: StateFlow<AdminDashboardMetrics> = combine(partners, authLogs) { list, logs ->
        AdminDashboardMetrics(
            totalPartners = list.size,
            activePartners = list.count { it.statusEnum == PartnerStatus.ACTIVE },
            inactivePartners = list.count { it.statusEnum == PartnerStatus.INACTIVE },
            testingOrErrorPartners = list.count {
                it.statusEnum == PartnerStatus.TESTING || it.statusEnum == PartnerStatus.ERROR
            },
            totalAuthAttempts = logs.size,
            authSuccessCount = logs.count { it.outcome == "SUCCESS" || it.outcome == "TEST_PASS" },
            authFailureCount = logs.count {
                it.outcome != "SUCCESS" && it.outcome != "TEST_PASS"
            },
            apiBreakdown = list.groupingBy { it.apiTypeEnum }.eachCount(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdminDashboardMetrics())

    fun selectTab(index: Int) {
        _uiState.update { it.copy(selectedTab = index) }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onStatusFilterChange(status: PartnerStatus?) {
        _uiState.update { it.copy(statusFilter = status) }
    }

    fun onApiTypeFilterChange(apiType: ApiType?) {
        _uiState.update { it.copy(apiTypeFilter = apiType) }
    }

    fun dismissFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun openNewPartnerEditor() {
        viewModelScope.launch {
            val generated = partnerRepository.generateUniquePartnerCode(partners.value)
            _uiState.update {
                it.copy(
                    editor = PartnerEditorState(
                        partnerCode = generated,
                        status = PartnerStatus.TESTING,
                    ),
                )
            }
        }
    }

    fun openEditPartnerEditor(partner: Partner) {
        _uiState.update {
            it.copy(
                editor = PartnerEditorState(
                    partnerId = partner.id,
                    partnerCode = partner.partnerCode,
                    partnerName = partner.partnerName,
                    tradeName = partner.tradeName,
                    panelType = partner.panelTypeEnum,
                    apiType = partner.apiTypeEnum,
                    serverHost = partner.serverHost,
                    port = partner.port.toString(),
                    apiPath = partner.apiPath,
                    authMethod = partner.authMethodEnum,
                    requiresTechnicalAuth = partner.requiresTechnicalAuth,
                    status = partner.statusEnum,
                    ownerUid = partner.ownerUid,
                    customConfig = partner.customConfig,
                    isLoadingSecret = true,
                ),
            )
        }
        viewModelScope.launch {
            val secret = partnerRepository.getPartnerSecret(partner.id).getOrNull()
            _uiState.update { current ->
                val ed = current.editor ?: return@update current
                if (ed.partnerId != partner.id) return@update current
                current.copy(
                    editor = ed.copy(
                        technicalUsername = secret?.technicalUsername.orEmpty(),
                        technicalPassword = secret?.technicalPassword.orEmpty(),
                        authToken = secret?.authToken.orEmpty(),
                        isLoadingSecret = false,
                    ),
                )
            }
        }
    }

    fun closeEditor() {
        _uiState.update { it.copy(editor = null) }
    }

    fun updateEditor(transform: (PartnerEditorState) -> PartnerEditorState) {
        _uiState.update { state ->
            val current = state.editor ?: return@update state
            state.copy(editor = transform(current).copy(formError = null))
        }
    }

    fun onEditorApiTypeSelected(apiType: ApiType) {
        val suggestedPanel = when (apiType) {
            ApiType.XTREAM_CODES -> PanelType.XTREAM_PANEL
            ApiType.SIGMA -> PanelType.SIGMA_PANEL
            ApiType.M3U, ApiType.M3U8 -> PanelType.M3U_PLAYLIST
            ApiType.STALKER_MIDDLEWARE -> PanelType.STALKER_PORTAL
            ApiType.MINISTRA_TV -> PanelType.MINISTRA_PLATFORM
            ApiType.MAG_PORTAL -> PanelType.MAG_PORTAL
            ApiType.CUSTOM_REST -> PanelType.CUSTOM_REST
            ApiType.PROPRIETARY -> PanelType.PROPRIETARY_API
        }
        updateEditor { ed ->
            ed.copy(
                apiType = apiType,
                panelType = suggestedPanel,
                apiPath = apiType.defaultPath,
                authMethod = apiType.defaultAuthMethod,
            )
        }
    }

    fun regeneratePartnerCodeInEditor() {
        viewModelScope.launch {
            val code = partnerRepository.generateUniquePartnerCode(partners.value)
            updateEditor { it.copy(partnerCode = code) }
        }
    }

    fun savePartnerFromEditor() {
        val ed = _uiState.value.editor ?: return
        val code = InputValidators.filterDigitsOnly(ed.partnerCode, 12)
        if (!InputValidators.isValidPartnerCode(code)) {
            _uiState.update {
                it.copy(editor = ed.copy(formError = "Código de parceria deve ter de 4 a 12 dígitos numéricos."))
            }
            return
        }
        if (ed.partnerName.trim().length < 2 || ed.tradeName.trim().length < 2) {
            _uiState.update {
                it.copy(editor = ed.copy(formError = "Informe o nome do parceiro e o nome comercial."))
            }
            return
        }
        val portNum = ed.port.toIntOrNull() ?: 443
        val normalizedBase = InputValidators.normalizeHttpsBaseUrl(ed.serverHost, portNum)
        if (normalizedBase.isEmpty()) {
            _uiState.update {
                it.copy(editor = ed.copy(formError = "Informe um servidor HTTPS público válido (sem IPs locais ou HTTP)."))
            }
            return
        }
        if (portNum !in 0..65535) {
            _uiState.update {
                it.copy(editor = ed.copy(formError = "Porta deve estar entre 0 e 65535."))
            }
            return
        }

        val existingPartner = partners.value.firstOrNull { it.id == ed.partnerId }
        val partner = Partner(
            id = ed.partnerId,
            partnerCode = code,
            partnerName = ed.partnerName.trim(),
            tradeName = ed.tradeName.trim(),
            panelType = ed.panelType.name,
            apiType = ed.apiType.name,
            serverHost = ed.serverHost.trim(),
            port = portNum.toLong(),
            apiPath = ed.apiPath.trim(),
            authMethod = ed.authMethod.name,
            requiresTechnicalAuth = ed.requiresTechnicalAuth,
            status = ed.status.name,
            ownerUid = ed.ownerUid.trim(),
            customConfig = ed.customConfig.filterValues { it.isNotBlank() },
            lastTestStatus = existingPartner?.lastTestStatus.orEmpty(),
            lastTestMessage = existingPartner?.lastTestMessage.orEmpty(),
        )

        viewModelScope.launch {
            _uiState.update { it.copy(editor = ed.copy(isSaving = true, formError = null)) }
            val result = partnerRepository.savePartner(
                partner = partner,
                technicalUsername = ed.technicalUsername.trim(),
                technicalPassword = ed.technicalPassword.trim(),
                authToken = ed.authToken.trim(),
                existingPartners = partners.value,
            )
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            editor = null,
                            feedbackMessage = "Parceiro ${partner.tradeName} (código ${partner.partnerCode}) salvo com sucesso.",
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            editor = ed.copy(
                                isSaving = false,
                                formError = err.message ?: "Erro ao salvar parceiro no banco de dados.",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun togglePartnerStatus(partner: Partner) {
        val next = if (partner.statusEnum == PartnerStatus.ACTIVE) {
            PartnerStatus.INACTIVE
        } else {
            PartnerStatus.ACTIVE
        }
        viewModelScope.launch {
            partnerRepository.updatePartnerStatus(partner.id, next).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(feedbackMessage = "Parceiro ${partner.tradeName} atualizado para ${next.displayName}.")
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(feedbackMessage = err.message ?: "Erro ao alterar status.") }
                },
            )
        }
    }

    fun rotatePartnerCode(partner: Partner) {
        viewModelScope.launch {
            val newCode = partnerRepository.generateUniquePartnerCode(partners.value)
            val secret = partnerRepository.getPartnerSecret(partner.id).getOrNull()
            val updated = partner.copy(partnerCode = newCode)
            partnerRepository.savePartner(
                partner = updated,
                technicalUsername = secret?.technicalUsername.orEmpty(),
                technicalPassword = secret?.technicalPassword.orEmpty(),
                authToken = secret?.authToken.orEmpty(),
                existingPartners = partners.value,
            ).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(feedbackMessage = "Novo código de parceria gerado para ${partner.tradeName}: $newCode")
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(feedbackMessage = err.message ?: "Erro ao rotacionar código.") }
                },
            )
        }
    }

    fun requestDeletePartner(partner: Partner) {
        _uiState.update { it.copy(partnerPendingDelete = partner) }
    }

    fun cancelDeletePartner() {
        _uiState.update { it.copy(partnerPendingDelete = null) }
    }

    fun confirmDeletePartner() {
        val target = _uiState.value.partnerPendingDelete ?: return
        viewModelScope.launch {
            partnerRepository.deletePartner(target.id).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            partnerPendingDelete = null,
                            feedbackMessage = "Parceiro ${target.tradeName} removido.",
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            partnerPendingDelete = null,
                            feedbackMessage = err.message ?: "Falha ao excluir parceiro.",
                        )
                    }
                },
            )
        }
    }

    fun openTester(partner: Partner) {
        _uiState.update {
            it.copy(
                tester = IntegrationTesterState(
                    partner = partner,
                    testUsername = "",
                    testPassword = "",
                    isRunning = false,
                    report = null,
                ),
            )
        }
    }

    fun openTesterFromEditor() {
        val ed = _uiState.value.editor ?: return
        val draft = Partner(
            id = ed.partnerId,
            partnerCode = ed.partnerCode.ifBlank { "000000" },
            partnerName = ed.partnerName.ifBlank { "Rascunho" },
            tradeName = ed.tradeName.ifBlank { ed.partnerName.ifBlank { "Rascunho" } },
            panelType = ed.panelType.name,
            apiType = ed.apiType.name,
            serverHost = ed.serverHost.trim(),
            port = (ed.port.toIntOrNull() ?: 443).toLong(),
            apiPath = ed.apiPath.trim(),
            authMethod = ed.authMethod.name,
            requiresTechnicalAuth = ed.requiresTechnicalAuth,
            status = ed.status.name,
            ownerUid = ed.ownerUid.trim(),
            customConfig = ed.customConfig.filterValues { it.isNotBlank() },
        )
        _uiState.update {
            it.copy(
                tester = IntegrationTesterState(
                    partner = draft,
                    testUsername = ed.technicalUsername,
                    testPassword = ed.technicalPassword,
                    isRunning = false,
                    report = null,
                ),
            )
        }
    }

    fun closeTester() {
        _uiState.update { it.copy(tester = null) }
    }

    fun updateTesterCredentials(username: String, password: String) {
        _uiState.update { state ->
            val current = state.tester ?: return@update state
            state.copy(
                tester = current.copy(
                    testUsername = InputValidators.filterDigitsOnly(username, 24),
                    testPassword = InputValidators.filterDigitsOnly(password, 24),
                ),
            )
        }
    }

    fun runIntegrationTest() {
        val currentTester = _uiState.value.tester ?: return
        val partner = currentTester.partner ?: return
        val ed = _uiState.value.editor

        viewModelScope.launch {
            _uiState.update {
                it.copy(tester = currentTester.copy(isRunning = true, report = null))
            }

            val secret: PartnerSecret? = if (partner.id.isNotBlank()) {
                partnerRepository.getPartnerSecret(partner.id).getOrNull()
            } else if (ed != null && (ed.technicalUsername.isNotBlank() || ed.technicalPassword.isNotBlank() || ed.authToken.isNotBlank())) {
                PartnerSecret(
                    partnerId = "draft",
                    technicalUsername = ed.technicalUsername.trim(),
                    technicalPassword = ed.technicalPassword.trim(),
                    authToken = ed.authToken.trim(),
                )
            } else {
                null
            }

            val report = providerEngine.testPartnerIntegration(
                partner = partner,
                secret = secret,
                testUsername = currentTester.testUsername.takeIf { it.isNotBlank() },
                testPassword = currentTester.testPassword.takeIf { it.isNotBlank() },
            )

            val outcome = when (report.overallStatus) {
                IntegrationDiagnosticStatus.AUTH_WORKING,
                IntegrationDiagnosticStatus.CONNECTION_ESTABLISHED,
                -> "TEST_PASS"
                IntegrationDiagnosticStatus.PARTIALLY_FUNCTIONAL -> "TEST_PARTIAL"
                else -> "TEST_FAIL"
            }

            if (partner.id.isNotBlank()) {
                partnerRepository.updatePartnerTestResult(
                    partnerId = partner.id,
                    testStatus = report.overallStatus.label,
                    testMessage = report.summary,
                )
            }
            partnerRepository.logAuthEvent(
                partnerId = partner.id.ifBlank { "draft" },
                partnerCode = partner.partnerCode.ifBlank { "0000" },
                partnerName = partner.tradeName.ifBlank { partner.partnerName },
                apiType = partner.apiType,
                outcome = outcome,
                diagnosticSummary = report.summary,
                latencyMs = report.totalLatencyMs,
            )

            _uiState.update { state ->
                val t = state.tester ?: return@update state
                state.copy(tester = t.copy(isRunning = false, report = report))
            }
        }
    }
}
