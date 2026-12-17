package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ApiType(
    val displayName: String,
    val defaultPath: String,
    val defaultAuthMethod: AuthMethod,
    val description: String,
) {
    XTREAM_CODES(
        displayName = "Xtream Codes API",
        defaultPath = "/player_api.php",
        defaultAuthMethod = AuthMethod.QUERY_PARAMS,
        description = "API padrão player_api.php com Live, VOD, Séries e EPG.",
    ),
    SIGMA(
        displayName = "Sigma API",
        defaultPath = "/api/v1",
        defaultAuthMethod = AuthMethod.BEARER_TOKEN,
        description = "Integração específica para painéis Sigma (endpoints/token configuráveis).",
    ),
    M3U(
        displayName = "M3U Playlist",
        defaultPath = "/get.php",
        defaultAuthMethod = AuthMethod.PLAYLIST_QUERY,
        description = "Lista M3U dinâmica com suporte a grupos, logos e metadados.",
    ),
    M3U8(
        displayName = "M3U8 HLS Playlist",
        defaultPath = "/playlist.m3u8",
        defaultAuthMethod = AuthMethod.PLAYLIST_QUERY,
        description = "Playlist HLS M3U8 direta com streams adaptativos.",
    ),
    STALKER_MIDDLEWARE(
        displayName = "Stalker Middleware",
        defaultPath = "/stalker_portal/server/load.php",
        defaultAuthMethod = AuthMethod.MAC_HANDSHAKE,
        description = "Portal Stalker com handshake STB, token e criação de links.",
    ),
    MINISTRA_TV(
        displayName = "Ministra TV Platform",
        defaultPath = "/stalker_portal/server/load.php",
        defaultAuthMethod = AuthMethod.MAC_HANDSHAKE,
        description = "Plataforma Ministra TV baseada no protocolo Stalker/STB.",
    ),
    MAG_PORTAL(
        displayName = "MAG Portal",
        defaultPath = "/portal.php",
        defaultAuthMethod = AuthMethod.MAC_HANDSHAKE,
        description = "Portal MAG compatível com autenticação por MAC/Token.",
    ),
    CUSTOM_REST(
        displayName = "API REST Personalizada",
        defaultPath = "/api",
        defaultAuthMethod = AuthMethod.BEARER_TOKEN,
        description = "Endpoints, método HTTP, cabeçalhos e mapeamento JSON dinâmicos.",
    ),
    PROPRIETARY(
        displayName = "API Própria do Fornecedor",
        defaultPath = "/api/partner",
        defaultAuthMethod = AuthMethod.HEADER_API_KEY,
        description = "Adaptador configurável para APIs proprietárias de fornecedores.",
    );

    companion object {
        fun fromString(raw: String): ApiType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: XTREAM_CODES
    }
}

enum class PanelType(val displayName: String) {
    XTREAM_PANEL("Painel Xtream"),
    SIGMA_PANEL("Painel Sigma"),
    M3U_PLAYLIST("Servidor M3U / M3U8"),
    STALKER_PORTAL("Stalker Middleware"),
    MINISTRA_PLATFORM("Ministra TV"),
    MAG_PORTAL("MAG Portal"),
    CUSTOM_REST("API REST Personalizada"),
    PROPRIETARY_API("API Própria do Fornecedor");

    companion object {
        fun fromString(raw: String): PanelType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: XTREAM_PANEL
    }
}

enum class AuthMethod(val displayName: String) {
    QUERY_PARAMS("Parâmetros de Query (user/pass)"),
    BEARER_TOKEN("Bearer Token"),
    BASIC_AUTH("HTTP Basic Auth"),
    HEADER_API_KEY("Cabeçalho X-API-Key"),
    JSON_BODY("JSON POST (username/password)"),
    MAC_HANDSHAKE("Handshake MAC / STB Token"),
    PLAYLIST_QUERY("Playlist com Credenciais na URL"),
    NONE("Sem Autenticação Adicional");

    companion object {
        fun fromString(raw: String): AuthMethod =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QUERY_PARAMS
    }
}

enum class PartnerStatus(val displayName: String) {
    ACTIVE("Ativo"),
    INACTIVE("Inativo"),
    ERROR("Com Erro"),
    TESTING("Em Teste");

    companion object {
        fun fromString(raw: String): PartnerStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INACTIVE
    }
}

@Keep
@IgnoreExtraProperties
data class Partner(
    @DocumentId val id: String = "",
    val partnerCode: String = "",
    val partnerName: String = "",
    val tradeName: String = "",
    val panelType: String = PanelType.XTREAM_PANEL.name,
    val apiType: String = ApiType.XTREAM_CODES.name,
    val serverHost: String = "",
    val port: Long = 443L,
    val apiPath: String = "/player_api.php",
    val authMethod: String = AuthMethod.QUERY_PARAMS.name,
    val requiresTechnicalAuth: Boolean = false,
    val status: String = PartnerStatus.TESTING.name,
    val ownerUid: String = "",
    val customConfig: Map<String, String> = emptyMap(),
    val lastTestStatus: String = "",
    val lastTestMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val apiTypeEnum: ApiType get() = ApiType.fromString(apiType)
    val panelTypeEnum: PanelType get() = PanelType.fromString(panelType)
    val authMethodEnum: AuthMethod get() = AuthMethod.fromString(authMethod)
    val statusEnum: PartnerStatus get() = PartnerStatus.fromString(status)
}

@Keep
@IgnoreExtraProperties
data class PartnerSecret(
    @DocumentId val id: String = "",
    val partnerId: String = "",
    val technicalUsername: String = "",
    val technicalPassword: String = "",
    val authToken: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AuthLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val partnerId: String = "",
    val partnerCode: String = "",
    val partnerName: String = "",
    val apiType: String = "",
    val outcome: String = "",
    val diagnosticSummary: String = "",
    val latencyMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AdminUser(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = "OPERATOR",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
