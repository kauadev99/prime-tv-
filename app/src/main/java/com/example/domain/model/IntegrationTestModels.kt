package com.example.domain.model

enum class IntegrationDiagnosticStatus(val label: String) {
    CONNECTION_ESTABLISHED("Conexão estabelecida"),
    AUTH_WORKING("Autenticação funcionando"),
    PARTIALLY_FUNCTIONAL("Integração parcialmente funcional"),
    CONNECTION_FAILED("Falha de conexão"),
    INVALID_CREDENTIALS("Credenciais inválidas"),
    API_INCOMPATIBLE("API incompatível"),
    DATA_UNAVAILABLE("Dados não disponíveis"),
}

data class IntegrationCheckStep(
    val name: String,
    val passed: Boolean,
    val statusLabel: String,
    val detail: String,
    val latencyMs: Long = 0L,
)

data class IntegrationTestReport(
    val overallStatus: IntegrationDiagnosticStatus,
    val summary: String,
    val steps: List<IntegrationCheckStep>,
    val categoriesCount: Int = 0,
    val channelsCount: Int = 0,
    val moviesCount: Int = 0,
    val seriesCount: Int = 0,
    val epgAvailable: Boolean = false,
    val totalLatencyMs: Long = 0L,
    val technicalLog: String = "",
)
