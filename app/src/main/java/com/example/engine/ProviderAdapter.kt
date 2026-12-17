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
import com.example.domain.model.ProviderSession
import com.example.domain.model.SeriesDetail
import com.example.domain.model.SeriesItem
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

sealed class ProviderResult<out T> {
    data class Success<T>(val data: T) : ProviderResult<T>()
    data class Failure(
        val code: ProviderErrorCode,
        val userMessage: String,
        val technicalDetail: String = "",
    ) : ProviderResult<Nothing>()
}

enum class ProviderErrorCode {
    INVALID_CREDENTIALS,
    CONNECTION_FAILED,
    API_INCOMPATIBLE,
    DATA_UNAVAILABLE,
    PARTNER_INACTIVE,
    HTTPS_REQUIRED,
    MISSING_DOCUMENTATION,
}

interface ProviderAdapter {
    val supportedApiTypes: Set<ApiType>

    suspend fun authenticate(
        partner: Partner,
        secret: PartnerSecret?,
        username: String,
        password: String,
    ): ProviderResult<ProviderSession>

    suspend fun fetchCategories(
        partner: Partner,
        session: ProviderSession,
        type: MediaContentType,
    ): ProviderResult<List<MediaCategory>>

    suspend fun fetchLiveChannels(
        partner: Partner,
        session: ProviderSession,
        categoryId: String? = null,
    ): ProviderResult<List<LiveChannel>>

    suspend fun fetchEpg(
        partner: Partner,
        session: ProviderSession,
        channelId: String,
    ): ProviderResult<List<EpgProgram>>

    suspend fun fetchMovies(
        partner: Partner,
        session: ProviderSession,
        categoryId: String? = null,
    ): ProviderResult<List<MovieItem>>

    suspend fun fetchSeries(
        partner: Partner,
        session: ProviderSession,
        categoryId: String? = null,
    ): ProviderResult<List<SeriesItem>>

    suspend fun fetchSeriesDetail(
        partner: Partner,
        session: ProviderSession,
        series: SeriesItem,
    ): ProviderResult<SeriesDetail>

    suspend fun resolveStreamUrl(
        partner: Partner,
        session: ProviderSession,
        contentType: MediaContentType,
        rawUrlOrCmd: String,
    ): String = rawUrlOrCmd

    suspend fun testIntegration(
        partner: Partner,
        secret: PartnerSecret?,
        testUsername: String?,
        testPassword: String?,
    ): IntegrationTestReport
}

object HttpClientProvider {
    private val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Volatile
    private var overrideClient: OkHttpClient? = null

    val client: OkHttpClient
        get() = overrideClient ?: defaultClient

    @androidx.annotation.VisibleForTesting
    fun setTestClient(testClient: OkHttpClient?) {
        overrideClient = testClient
    }

    fun executeGet(url: String, headers: Map<String, String> = emptyMap()): Response {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", "PrimeTVPlus/1.0 (Android)")
        headers.forEach { (k, v) -> builder.header(k, v) }
        return client.newCall(builder.build()).execute()
    }
}
