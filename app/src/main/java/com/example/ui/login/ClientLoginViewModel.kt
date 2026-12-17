package com.example.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.security.InputValidators
import com.example.core.security.LoginRateLimiter
import com.example.core.security.SessionStore
import com.example.data.repository.PartnerRepository
import com.example.domain.model.Partner
import com.example.domain.model.ProviderSession
import com.example.engine.PrimeProviderEngine
import com.example.engine.ProviderErrorCode
import com.example.engine.ProviderResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ClientLoginUiState(
    val partnerCode: String = "",
    val username: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isRestoringSession: Boolean = true,
    val isAdminUser: Boolean = false,
    val errorMessage: String? = null,
    val activeSession: Pair<Partner, ProviderSession>? = null,
)

class ClientLoginViewModel(
    private val partnerRepository: PartnerRepository,
    private val sessionStore: SessionStore,
    private val providerEngine: PrimeProviderEngine,
    private val rateLimiter: LoginRateLimiter = LoginRateLimiter(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(ClientLoginUiState())
    val uiState: StateFlow<ClientLoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val admin = partnerRepository.isCurrentUserAdmin()
            _uiState.update { it.copy(isAdminUser = admin) }

            val saved = sessionStore.loadSavedSession()
            if (saved != null) {
                val (savedSession, secret) = saved
                val partner = partnerRepository.findActivePartnerByCode(savedSession.partnerCode).getOrNull()
                if (partner != null) {
                    val refreshed = providerEngine.authenticateClient(partner, savedSession.accountNumber, secret)
                    if (refreshed is ProviderResult.Success) {
                        _uiState.update {
                            it.copy(
                                isRestoringSession = false,
                                activeSession = partner to refreshed.data,
                            )
                        }
                        return@launch
                    }
                }
                sessionStore.clearSession()
            }
            _uiState.update { it.copy(isRestoringSession = false) }
        }
    }

    fun refreshAdminStatus() {
        viewModelScope.launch {
            val admin = partnerRepository.isCurrentUserAdmin()
            _uiState.update { it.copy(isAdminUser = admin) }
        }
    }

    fun onPartnerCodeChange(raw: String) {
        val filtered = InputValidators.filterDigitsOnly(raw, maxLength = 12)
        _uiState.update { it.copy(partnerCode = filtered, errorMessage = null) }
    }

    fun onUsernameChange(raw: String) {
        val filtered = InputValidators.filterDigitsOnly(raw, maxLength = 24)
        _uiState.update { it.copy(username = filtered, errorMessage = null) }
    }

    fun onPasswordChange(raw: String) {
        val filtered = InputValidators.filterDigitsOnly(raw, maxLength = 24)
        _uiState.update { it.copy(password = filtered, errorMessage = null) }
    }

    fun togglePasswordVisibility() {
        _uiState.update { it.copy(passwordVisible = !it.passwordVisible) }
    }

    fun submitLogin() {
        val state = _uiState.value
        val code = state.partnerCode
        val user = state.username
        val pass = state.password

        if (!InputValidators.isValidPartnerCode(code)) {
            _uiState.update { it.copy(errorMessage = "Informe um Código do Parceiro numérico válido (4 a 12 dígitos).") }
            return
        }
        if (!InputValidators.isDigitsOnly(user)) {
            _uiState.update { it.copy(errorMessage = "O campo Usuário aceita apenas números.") }
            return
        }
        if (!InputValidators.isDigitsOnly(pass)) {
            _uiState.update { it.copy(errorMessage = "O campo Senha aceita apenas números.") }
            return
        }

        val cooldown = rateLimiter.remainingCooldownSeconds(code)
        if (cooldown > 0) {
            _uiState.update {
                it.copy(errorMessage = "Muitas tentativas. Aguarde ${cooldown}s antes de tentar novamente.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val started = System.currentTimeMillis()

            val partnerResult = partnerRepository.findActivePartnerByCode(code)
            val partner = partnerResult.getOrNull()
            if (partnerResult.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível consultar o servidor de parcerias. Verifique sua conexão.",
                    )
                }
                return@launch
            }

            if (partner == null) {
                val lockSecs = rateLimiter.recordFailure(code)
                partnerRepository.logAuthEvent(
                    partnerId = "not_found",
                    partnerCode = code,
                    partnerName = "Código $code",
                    apiType = "UNKNOWN",
                    outcome = "PARTNER_INACTIVE",
                    diagnosticSummary = "Código do parceiro não encontrado ou inativo.",
                    latencyMs = System.currentTimeMillis() - started,
                )
                val suffix = if (lockSecs > 0) " Bloqueio temporário de ${lockSecs}s." else ""
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Código do parceiro não encontrado ou integração inativa.$suffix",
                    )
                }
                return@launch
            }

            val authResult = providerEngine.authenticateClient(partner, user, pass)
            val latency = System.currentTimeMillis() - started
            when (authResult) {
                is ProviderResult.Success -> {
                    rateLimiter.recordSuccess(code)
                    sessionStore.saveSession(authResult.data, pass)
                    partnerRepository.logAuthEvent(
                        partnerId = partner.id,
                        partnerCode = partner.partnerCode,
                        partnerName = partner.tradeName.ifBlank { partner.partnerName },
                        apiType = partner.apiType,
                        outcome = "SUCCESS",
                        diagnosticSummary = "Cliente autenticado via ${partner.apiTypeEnum.displayName}.",
                        latencyMs = latency,
                    )
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            password = "",
                            activeSession = partner to authResult.data,
                        )
                    }
                }
                is ProviderResult.Failure -> {
                    val lockSecs = rateLimiter.recordFailure(code)
                    val outcome = when (authResult.code) {
                        ProviderErrorCode.INVALID_CREDENTIALS -> "INVALID_CREDENTIALS"
                        ProviderErrorCode.API_INCOMPATIBLE, ProviderErrorCode.MISSING_DOCUMENTATION -> "API_INCOMPATIBLE"
                        ProviderErrorCode.PARTNER_INACTIVE -> "PARTNER_INACTIVE"
                        else -> "CONNECTION_FAILED"
                    }
                    partnerRepository.logAuthEvent(
                        partnerId = partner.id,
                        partnerCode = partner.partnerCode,
                        partnerName = partner.tradeName.ifBlank { partner.partnerName },
                        apiType = partner.apiType,
                        outcome = outcome,
                        diagnosticSummary = authResult.userMessage,
                        latencyMs = latency,
                    )
                    val lockInfo = if (lockSecs > 0) " Aguarde ${lockSecs}s." else ""
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "${authResult.userMessage}$lockInfo",
                        )
                    }
                }
            }
        }
    }

    fun logoutClient() {
        viewModelScope.launch {
            val current = _uiState.value.activeSession?.second
            if (current != null) {
                providerEngine.clearLocalCache(current.partnerCode, current.accountNumber)
            }
            sessionStore.clearSession()
            _uiState.update {
                it.copy(
                    activeSession = null,
                    password = "",
                    errorMessage = null,
                )
            }
        }
    }
}
