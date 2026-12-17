package com.example.engine

import com.example.domain.model.ApiType
import com.example.domain.model.EpgProgram
import com.example.domain.model.IntegrationTestReport
import com.example.domain.model.LiveChannel
import com.example.domain.model.MediaCategory
import com.example.domain.model.MediaContentType
import com.example.domain.model.MovieItem
import com.example.domain.model.Partner
import com.example.domain.model.PartnerSecret
import com.example.domain.model.PartnerStatus
import com.example.domain.model.ProviderSession
import com.example.domain.model.SeriesDetail
import com.example.domain.model.SeriesItem
import com.example.engine.adapters.CustomRestAdapter
import com.example.engine.adapters.M3uPlaylistAdapter
import com.example.engine.adapters.SigmaAdapter
import com.example.engine.adapters.StalkerMagAdapter
import com.example.engine.adapters.XtreamCodesAdapter

/**
 * PRIME TV + PROVIDER ENGINE
 * Módulo central responsável por orquestrar múltiplos adaptadores independentes
 * e normalizar autenticação, categorias, canais, filmes, séries, EPG e diagnósticos.
 */
class PrimeProviderEngine {
    private val xtreamAdapter = XtreamCodesAdapter()
    private val sigmaAdapter = SigmaAdapter()
    private val m3uAdapter = M3uPlaylistAdapter()
    private val stalkerAdapter = StalkerMagAdapter()
    private val customRestAdapter = CustomRestAdapter()

    private val registry: Map<ApiType, ProviderAdapter> = listOf(
        xtreamAdapter,
        sigmaAdapter,
        m3uAdapter,
        stalkerAdapter,
        customRestAdapter,
    ).flatMap { adapter ->
        adapter.supportedApiTypes.map { apiType -> apiType to adapter }
    }.toMap()

    fun adapterFor(apiType: ApiType): ProviderAdapter {
        return registry[apiType] ?: customRestAdapter
    }

    suspend fun authenticateClient(
        partner: Partner,
        username: String,
        password: String,
    ): ProviderResult<ProviderSession> {
        if (partner.statusEnum != PartnerStatus.ACTIVE) {
            return ProviderResult.Failure(
                ProviderErrorCode.PARTNER_INACTIVE,
                "Este parceiro está temporariamente inativo ou em manutenção.",
            )
        }
        return adapterFor(partner.apiTypeEnum).authenticate(partner, secret = null, username, password)
    }

    suspend fun fetchCategories(
        partner: Partner,
        session: ProviderSession,
        type: MediaContentType,
    ): ProviderResult<List<MediaCategory>> {
        return adapterFor(partner.apiTypeEnum).fetchCategories(partner, session, type)
    }

    suspend fun fetchLiveChannels(
        partner: Partner,
        session: ProviderSession,
        categoryId: String? = null,
    ): ProviderResult<List<LiveChannel>> {
        return adapterFor(partner.apiTypeEnum).fetchLiveChannels(partner, session, categoryId)
    }

    suspend fun fetchEpg(
        partner: Partner,
        session: ProviderSession,
        channelId: String,
    ): ProviderResult<List<EpgProgram>> {
        return adapterFor(partner.apiTypeEnum).fetchEpg(partner, session, channelId)
    }

    suspend fun fetchMovies(
        partner: Partner,
        session: ProviderSession,
        categoryId: String? = null,
    ): ProviderResult<List<MovieItem>> {
        return adapterFor(partner.apiTypeEnum).fetchMovies(partner, session, categoryId)
    }

    suspend fun fetchSeries(
        partner: Partner,
        session: ProviderSession,
        categoryId: String? = null,
    ): ProviderResult<List<SeriesItem>> {
        return adapterFor(partner.apiTypeEnum).fetchSeries(partner, session, categoryId)
    }

    suspend fun fetchSeriesDetail(
        partner: Partner,
        session: ProviderSession,
        series: SeriesItem,
    ): ProviderResult<SeriesDetail> {
        return adapterFor(partner.apiTypeEnum).fetchSeriesDetail(partner, session, series)
    }

    suspend fun resolveStreamUrl(
        partner: Partner,
        session: ProviderSession,
        contentType: MediaContentType,
        rawUrlOrCmd: String,
    ): String {
        return adapterFor(partner.apiTypeEnum).resolveStreamUrl(partner, session, contentType, rawUrlOrCmd)
    }

    suspend fun testPartnerIntegration(
        partner: Partner,
        secret: PartnerSecret?,
        testUsername: String?,
        testPassword: String?,
    ): IntegrationTestReport {
        return adapterFor(partner.apiTypeEnum).testIntegration(partner, secret, testUsername, testPassword)
    }

    fun clearLocalCache(partnerCode: String, accountNumber: String) {
        m3uAdapter.clearCacheForAccount(partnerCode, accountNumber)
    }
}
