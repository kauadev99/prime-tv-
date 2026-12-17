package com.example.engine.adapters

import com.example.core.security.InputValidators
import com.example.domain.model.ApiType
import com.example.domain.model.AuthMethod
import com.example.domain.model.EpgProgram
import com.example.domain.model.IntegrationCheckStep
import com.example.domain.model.IntegrationDiagnosticStatus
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
import com.example.engine.HttpClientProvider
import com.example.engine.M3uPlaylistParser
import com.example.engine.ParsedM3uCatalog
import com.example.engine.ProviderAdapter
import com.example.engine.ProviderErrorCode
import com.example.engine.ProviderResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

class M3uPlaylistAdapter : ProviderAdapter {
    override val supportedApiTypes = setOf(ApiType.M3U, ApiType.M3U8)

    private val playlistCache = ConcurrentHashMap<String, ParsedM3uCatalog>()

    private fun buildPlaylistUrl(partner: Partner, username: String, password: String): String {
        val template = partner.customConfig["playlistUrlTemplate"].orEmpty()
        if (template.isNotBlank()) {
            val resolved = template
                .replace("{username}", URLEncoder.encode(username, "UTF-8"))
                .replace("{password}", URLEncoder.encode(password, "UTF-8"))
            return if (InputValidators.isValidHttpsUrl(resolved)) resolved else ""
        }
        val base = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt())
        if (base.isEmpty()) return ""
        val path = partner.apiPath.ifBlank { "/get.php" }.let { if (it.startsWith("/")) it else "/$it" }
        return if (partner.authMethodEnum == AuthMethod.PLAYLIST_QUERY || partner.authMethodEnum == AuthMethod.QUERY_PARAMS) {
            val u = URLEncoder.encode(username, "UTF-8")
            val p = URLEncoder.encode(password, "UTF-8")
            val sep = if (path.contains("?")) "&" else "?"
            "$base$path${sep}username=$u&password=$p&type=m3u_plus&output=ts"
        } else {
            "$base$path"
        }
    }

    private fun buildAuthHeaders(partner: Partner, secret: PartnerSecret?, username: String, password: String): Map<String, String> {
        return when (partner.authMethodEnum) {
            AuthMethod.BASIC_AUTH -> mapOf("Authorization" to Credentials.basic(username, password))
            AuthMethod.BEARER_TOKEN -> {
                val tok = secret?.authToken.orEmpty().ifBlank { password }
                mapOf("Authorization" to "Bearer $tok")
            }
            AuthMethod.HEADER_API_KEY -> {
                val tok = secret?.authToken.orEmpty().ifBlank { password }
                mapOf("X-API-Key" to tok)
            }
            else -> emptyMap()
        }
    }

    private fun cacheKey(partner: Partner, session: ProviderSession): String {
        return "${partner.partnerCode}_${session.accountNumber}"
    }

    private suspend fun loadCatalog(
        partner: Partner,
        session: ProviderSession,
        secret: PartnerSecret? = null,
    ): ProviderResult<ParsedM3uCatalog> = withContext(Dispatchers.IO) {
        val key = cacheKey(partner, session)
        playlistCache[key]?.let { return@withContext ProviderResult.Success(it) }

        val url = buildPlaylistUrl(partner, session.accountNumber, session.authToken)
        if (url.isEmpty()) {
            return@withContext ProviderResult.Failure(ProviderErrorCode.HTTPS_REQUIRED, "URL da playlist deve usar HTTPS válido.")
        }
        val headers = buildAuthHeaders(partner, secret, session.accountNumber, session.authToken)
        return@withContext try {
            HttpClientProvider.executeGet(url, headers).use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.INVALID_CREDENTIALS,
                        "Credenciais não autorizadas para baixar esta playlist.",
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.CONNECTION_FAILED,
                        "Servidor da playlist retornou HTTP ${resp.code}.",
                    )
                }
                val body = resp.body?.string().orEmpty()
                if (!body.contains("#EXTM3U", ignoreCase = true) && !body.contains("#EXTINF", ignoreCase = true)) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.API_INCOMPATIBLE,
                        "Conteúdo retornado não é uma playlist M3U/M3U8 válida.",
                    )
                }
                val parsed = M3uPlaylistParser.parse(body)
                playlistCache[key] = parsed
                ProviderResult.Success(parsed)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao baixar playlist M3U/M3U8.", e.message.orEmpty())
        }
    }

    fun clearCacheForAccount(partnerCode: String, accountNumber: String) {
        playlistCache.remove("${partnerCode}_$accountNumber")
    }

    override suspend fun authenticate(
        partner: Partner,
        secret: PartnerSecret?,
        username: String,
        password: String,
    ): ProviderResult<ProviderSession> {
        val tempSession = ProviderSession(
            partnerId = partner.id,
            partnerCode = partner.partnerCode,
            partnerName = partner.tradeName.ifBlank { partner.partnerName },
            apiType = partner.apiTypeEnum,
            accountNumber = username,
            authToken = password,
            resolvedBaseUrl = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt()),
        )
        return when (val catalog = loadCatalog(partner, tempSession, secret)) {
            is ProviderResult.Success -> ProviderResult.Success(
                tempSession.copy(
                    rawAccountMessage = "${catalog.data.liveChannels.size} canais, ${catalog.data.movies.size} filmes carregados",
                ),
            )
            is ProviderResult.Failure -> catalog
        }
    }

    override suspend fun fetchCategories(
        partner: Partner,
        session: ProviderSession,
        type: MediaContentType,
    ): ProviderResult<List<MediaCategory>> {
        return when (val res = loadCatalog(partner, session)) {
            is ProviderResult.Success -> {
                val cats = when (type) {
                    MediaContentType.LIVE -> res.data.liveCategories
                    MediaContentType.MOVIE -> res.data.movieCategories
                    MediaContentType.SERIES, MediaContentType.EPISODE -> res.data.seriesCategories
                }
                ProviderResult.Success(cats)
            }
            is ProviderResult.Failure -> res
        }
    }

    override suspend fun fetchLiveChannels(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<LiveChannel>> {
        return when (val res = loadCatalog(partner, session)) {
            is ProviderResult.Success -> {
                val filtered = if (categoryId.isNullOrBlank() || categoryId == "all") {
                    res.data.liveChannels
                } else {
                    res.data.liveChannels.filter { it.categoryId == categoryId }
                }
                ProviderResult.Success(filtered)
            }
            is ProviderResult.Failure -> res
        }
    }

    override suspend fun fetchEpg(partner: Partner, session: ProviderSession, channelId: String): ProviderResult<List<EpgProgram>> {
        return ProviderResult.Success(emptyList())
    }

    override suspend fun fetchMovies(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<MovieItem>> {
        return when (val res = loadCatalog(partner, session)) {
            is ProviderResult.Success -> {
                val filtered = if (categoryId.isNullOrBlank() || categoryId == "all") {
                    res.data.movies
                } else {
                    res.data.movies.filter { it.categoryId == categoryId }
                }
                ProviderResult.Success(filtered)
            }
            is ProviderResult.Failure -> res
        }
    }

    override suspend fun fetchSeries(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<SeriesItem>> {
        return when (val res = loadCatalog(partner, session)) {
            is ProviderResult.Success -> {
                val filtered = if (categoryId.isNullOrBlank() || categoryId == "all") {
                    res.data.series
                } else {
                    res.data.series.filter { it.categoryId == categoryId }
                }
                ProviderResult.Success(filtered)
            }
            is ProviderResult.Failure -> res
        }
    }

    override suspend fun fetchSeriesDetail(partner: Partner, session: ProviderSession, series: SeriesItem): ProviderResult<SeriesDetail> {
        return when (val res = loadCatalog(partner, session)) {
            is ProviderResult.Success -> {
                val seasons = res.data.seriesEpisodes[series.id].orEmpty()
                ProviderResult.Success(SeriesDetail(series, seasons))
            }
            is ProviderResult.Failure -> res
        }
    }

    override suspend fun testIntegration(
        partner: Partner,
        secret: PartnerSecret?,
        testUsername: String?,
        testPassword: String?,
    ): IntegrationTestReport = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val u = testUsername.orEmpty().ifBlank { secret?.technicalUsername.orEmpty() }.ifBlank { "0" }
        val p = testPassword.orEmpty().ifBlank { secret?.technicalPassword.orEmpty() }.ifBlank { "0" }
        val session = ProviderSession(
            partnerId = partner.id,
            partnerCode = partner.partnerCode,
            partnerName = partner.tradeName,
            apiType = partner.apiTypeEnum,
            accountNumber = u,
            authToken = p,
        )
        clearCacheForAccount(partner.partnerCode, u)
        val res = loadCatalog(partner, session, secret)
        val elapsed = System.currentTimeMillis() - started
        when (res) {
            is ProviderResult.Failure -> IntegrationTestReport(
                overallStatus = when (res.code) {
                    ProviderErrorCode.INVALID_CREDENTIALS -> IntegrationDiagnosticStatus.INVALID_CREDENTIALS
                    ProviderErrorCode.API_INCOMPATIBLE -> IntegrationDiagnosticStatus.API_INCOMPATIBLE
                    else -> IntegrationDiagnosticStatus.CONNECTION_FAILED
                },
                summary = res.userMessage,
                steps = listOf(IntegrationCheckStep("Leitura da Playlist M3U/M3U8", false, res.code.name, res.userMessage, elapsed)),
                totalLatencyMs = elapsed,
                technicalLog = res.technicalDetail,
            )
            is ProviderResult.Success -> {
                val cat = res.data
                IntegrationTestReport(
                    overallStatus = IntegrationDiagnosticStatus.AUTH_WORKING,
                    summary = "Playlist processada: ${cat.liveChannels.size} canais, ${cat.movies.size} filmes, ${cat.series.size} séries (${cat.discardedInvalidLinks} links inválidos, ${cat.discardedDuplicates} duplicados removidos).",
                    steps = listOf(
                        IntegrationCheckStep("Conexão e Download", true, "Conexão estabelecida", "Playlist HTTPS baixada", elapsed),
                        IntegrationCheckStep("Parser M3U/M3U8", true, "Autenticação funcionando", "Grupos: ${cat.liveCategories.size + cat.movieCategories.size}"),
                    ),
                    categoriesCount = cat.liveCategories.size + cat.movieCategories.size + cat.seriesCategories.size,
                    channelsCount = cat.liveChannels.size,
                    moviesCount = cat.movies.size,
                    seriesCount = cat.series.size,
                    totalLatencyMs = elapsed,
                )
            }
        }
    }
}
