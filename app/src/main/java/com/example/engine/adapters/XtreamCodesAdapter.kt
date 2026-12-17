package com.example.engine.adapters

import com.example.core.security.InputValidators
import com.example.domain.model.ApiType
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
import com.example.domain.model.EpisodeItem
import com.example.domain.model.SeasonItem
import com.example.domain.model.SeriesDetail
import com.example.domain.model.SeriesItem
import com.example.engine.HttpClientProvider
import com.example.engine.ProviderAdapter
import com.example.engine.ProviderErrorCode
import com.example.engine.ProviderResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class XtreamCodesAdapter : ProviderAdapter {
    override val supportedApiTypes = setOf(ApiType.XTREAM_CODES)

    private fun resolveApiUrl(partner: Partner): String {
        val base = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt())
        if (base.isEmpty()) return ""
        val path = partner.apiPath.ifBlank { "/player_api.php" }.let {
            if (it.startsWith("/")) it else "/$it"
        }
        return if (base.endsWith(path, ignoreCase = true)) base else "$base$path"
    }

    private fun resolveStreamBase(partner: Partner): String {
        val base = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt())
        if (base.isEmpty()) return ""
        val path = partner.apiPath.ifBlank { "/player_api.php" }.let {
            if (it.startsWith("/")) it else "/$it"
        }
        return if (base.endsWith(path, ignoreCase = true)) base.dropLast(path.length) else base
    }

    private fun buildActionUrl(
        baseUrl: String,
        username: String,
        password: String,
        action: String? = null,
        extraParams: Map<String, String> = emptyMap(),
    ): String {
        val u = URLEncoder.encode(username, "UTF-8")
        val p = URLEncoder.encode(password, "UTF-8")
        val sb = StringBuilder("$baseUrl?username=$u&password=$p")
        if (!action.isNullOrBlank()) {
            sb.append("&action=").append(URLEncoder.encode(action, "UTF-8"))
        }
        extraParams.forEach { (k, v) ->
            sb.append("&").append(URLEncoder.encode(k, "UTF-8"))
                .append("=").append(URLEncoder.encode(v, "UTF-8"))
        }
        return sb.toString()
    }

    override suspend fun authenticate(
        partner: Partner,
        secret: PartnerSecret?,
        username: String,
        password: String,
    ): ProviderResult<ProviderSession> = withContext(Dispatchers.IO) {
        val baseUrl = resolveApiUrl(partner)
        if (baseUrl.isEmpty()) {
            return@withContext ProviderResult.Failure(
                ProviderErrorCode.HTTPS_REQUIRED,
                "Configuração de servidor HTTPS inválida para este parceiro.",
            )
        }

        val url = buildActionUrl(baseUrl, username, password)
        return@withContext try {
            HttpClientProvider.executeGet(url).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.CONNECTION_FAILED,
                        "Servidor do parceiro respondeu com erro HTTP ${resp.code}.",
                        "HTTP ${resp.code} em $baseUrl",
                    )
                }
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val userInfo = json.optJSONObject("user_info")
                    ?: return@withContext ProviderResult.Failure(
                        ProviderErrorCode.API_INCOMPATIBLE,
                        "Resposta incompatível com Xtream Codes.",
                        "Objeto user_info ausente",
                    )
                val auth = userInfo.optInt("auth", 0)
                val status = userInfo.optString("status", "")
                if (
                    auth != 1 ||
                    status.equals("Disabled", ignoreCase = true) ||
                    status.equals("Banned", ignoreCase = true) ||
                    status.equals("Expired", ignoreCase = true)
                ) {
                    val reason = if (status.equals("Expired", ignoreCase = true)) {
                        "Conta expirada no painel do fornecedor."
                    } else {
                        "Usuário ou senha inválidos, ou conta inativa no painel do fornecedor."
                    }
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.INVALID_CREDENTIALS,
                        reason,
                        "user_info.auth=$auth status=$status",
                    )
                }

                val expEpoch = userInfo.optString("exp_date", "").toLongOrNull()
                val expLabel = if (expEpoch != null && expEpoch > 0L) {
                    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(expEpoch * 1000L))
                } else {
                    "Ilimitado / Não informado"
                }

                val baseHost = resolveStreamBase(partner)
                ProviderResult.Success(
                    ProviderSession(
                        partnerId = partner.id,
                        partnerCode = partner.partnerCode,
                        partnerName = partner.tradeName.ifBlank { partner.partnerName },
                        apiType = ApiType.XTREAM_CODES,
                        accountNumber = username,
                        accountStatus = status.ifBlank { "Active" },
                        expirationDate = expLabel,
                        maxConnections = userInfo.optString("max_connections", "1"),
                        activeConnections = userInfo.optString("active_cons", "0"),
                        authToken = password,
                        resolvedBaseUrl = baseHost,
                        rawAccountMessage = userInfo.optString("message", ""),
                    ),
                )
            }
        } catch (e: Exception) {
            ProviderResult.Failure(
                ProviderErrorCode.CONNECTION_FAILED,
                "Não foi possível conectar ao servidor do parceiro.",
                e.message ?: e.javaClass.simpleName,
            )
        }
    }

    override suspend fun fetchCategories(
        partner: Partner,
        session: ProviderSession,
        type: MediaContentType,
    ): ProviderResult<List<MediaCategory>> = withContext(Dispatchers.IO) {
        val action = when (type) {
            MediaContentType.LIVE -> "get_live_categories"
            MediaContentType.MOVIE -> "get_vod_categories"
            MediaContentType.SERIES, MediaContentType.EPISODE -> "get_series_categories"
        }
        val apiUrl = resolveApiUrl(partner)
        val url = buildActionUrl(apiUrl, session.accountNumber, session.authToken, action)
        return@withContext try {
            HttpClientProvider.executeGet(url).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.CONNECTION_FAILED,
                        "Erro ao carregar categorias (HTTP ${resp.code}).",
                    )
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("category_id")
                        val name = obj.optString("category_name").ifBlank { "Categoria" }
                        if (id.isNotBlank()) add(MediaCategory(id, name, type))
                    }
                }
                ProviderResult.Success(items)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Falha ao ler categorias.", e.message.orEmpty())
        }
    }

    override suspend fun fetchLiveChannels(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<LiveChannel>> = withContext(Dispatchers.IO) {
        val apiUrl = resolveApiUrl(partner)
        val extra = if (!categoryId.isNullOrBlank() && categoryId != "all") mapOf("category_id" to categoryId) else emptyMap()
        val url = buildActionUrl(apiUrl, session.accountNumber, session.authToken, "get_live_streams", extra)
        val format = partner.customConfig["streamFormat"]?.takeIf { it.isNotBlank() } ?: "m3u8"

        return@withContext try {
            HttpClientProvider.executeGet(url).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao carregar canais (HTTP ${resp.code}).")
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val streamId = obj.opt("stream_id")?.toString().orEmpty()
                        if (streamId.isBlank()) continue
                        val streamUrl = "${session.resolvedBaseUrl}/live/${session.accountNumber}/${session.authToken}/$streamId.$format"
                        add(
                            LiveChannel(
                                id = streamId,
                                number = obj.optInt("num", i + 1),
                                name = obj.optString("name", "Canal $streamId"),
                                streamUrl = streamUrl,
                                logoUrl = obj.optString("stream_icon", "").takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty(),
                                categoryId = obj.optString("category_id", "all"),
                                epgChannelId = obj.optString("epg_channel_id", ""),
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Falha ao carregar canais ao vivo.", e.message.orEmpty())
        }
    }

    override suspend fun fetchEpg(
        partner: Partner,
        session: ProviderSession,
        channelId: String,
    ): ProviderResult<List<EpgProgram>> = withContext(Dispatchers.IO) {
        val apiUrl = resolveApiUrl(partner)
        val url = buildActionUrl(
            apiUrl,
            session.accountNumber,
            session.authToken,
            "get_short_epg",
            mapOf("stream_id" to channelId, "limit" to "10"),
        )
        return@withContext try {
            HttpClientProvider.executeGet(url).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Success(emptyList())
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val listings = json.optJSONArray("epg_listings") ?: return@withContext ProviderResult.Success(emptyList())
                val list = buildList {
                    for (i in 0 until listings.length()) {
                        val obj = listings.optJSONObject(i) ?: continue
                        val start = obj.optString("start", "")
                        val stop = obj.optString("end", "")
                        add(
                            EpgProgram(
                                id = obj.optString("id", "$channelId-$i"),
                                channelId = channelId,
                                title = decodeBase64IfNeeded(obj.optString("title", "Programação")),
                                description = decodeBase64IfNeeded(obj.optString("description", "")),
                                startTimeMs = obj.optLong("start_timestamp", 0L) * 1000L,
                                endTimeMs = obj.optLong("stop_timestamp", 0L) * 1000L,
                                startLabel = start.substringAfter(' ').take(5),
                                endLabel = stop.substringAfter(' ').take(5),
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (_: Exception) {
            ProviderResult.Success(emptyList())
        }
    }

    override suspend fun fetchMovies(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<MovieItem>> = withContext(Dispatchers.IO) {
        val apiUrl = resolveApiUrl(partner)
        val extra = if (!categoryId.isNullOrBlank() && categoryId != "all") mapOf("category_id" to categoryId) else emptyMap()
        val url = buildActionUrl(apiUrl, session.accountNumber, session.authToken, "get_vod_streams", extra)
        return@withContext try {
            HttpClientProvider.executeGet(url).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao carregar filmes.")
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val streamId = obj.opt("stream_id")?.toString().orEmpty()
                        if (streamId.isBlank()) continue
                        val ext = obj.optString("container_extension", "mp4").ifBlank { "mp4" }
                        val streamUrl = "${session.resolvedBaseUrl}/movie/${session.accountNumber}/${session.authToken}/$streamId.$ext"
                        add(
                            MovieItem(
                                id = streamId,
                                title = obj.optString("name", "Filme $streamId"),
                                posterUrl = obj.optString("stream_icon", "").takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty(),
                                rating = obj.optString("rating", ""),
                                categoryId = obj.optString("category_id", "all"),
                                streamUrl = streamUrl,
                                containerExtension = ext,
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Falha ao carregar filmes.", e.message.orEmpty())
        }
    }

    override suspend fun fetchSeries(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<SeriesItem>> = withContext(Dispatchers.IO) {
        val apiUrl = resolveApiUrl(partner)
        val extra = if (!categoryId.isNullOrBlank() && categoryId != "all") mapOf("category_id" to categoryId) else emptyMap()
        val url = buildActionUrl(apiUrl, session.accountNumber, session.authToken, "get_series", extra)
        return@withContext try {
            HttpClientProvider.executeGet(url).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao carregar séries.")
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.opt("series_id")?.toString().orEmpty()
                        if (id.isBlank()) continue
                        add(
                            SeriesItem(
                                id = id,
                                title = obj.optString("name", "Série $id"),
                                posterUrl = obj.optString("cover", "").takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty(),
                                synopsis = obj.optString("plot", ""),
                                genre = obj.optString("genre", ""),
                                year = obj.optString("releaseDate", "").take(4),
                                rating = obj.optString("rating", ""),
                                categoryId = obj.optString("category_id", "all"),
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Falha ao carregar séries.", e.message.orEmpty())
        }
    }

    override suspend fun fetchSeriesDetail(
        partner: Partner,
        session: ProviderSession,
        series: SeriesItem,
    ): ProviderResult<SeriesDetail> = withContext(Dispatchers.IO) {
        val apiUrl = resolveApiUrl(partner)
        val url = buildActionUrl(
            apiUrl,
            session.accountNumber,
            session.authToken,
            "get_series_info",
            mapOf("series_id" to series.id),
        )
        return@withContext try {
            HttpClientProvider.executeGet(url).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao carregar episódios da série.")
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val seasons = mutableListOf<SeasonItem>()
                val episodesObj = json.optJSONObject("episodes")
                if (episodesObj != null) {
                    val keys = episodesObj.keys().asSequence().toList().sortedBy { it.toIntOrNull() ?: 999 }
                    for (seasonKey in keys) {
                        val seasonNum = seasonKey.toIntOrNull() ?: 1
                        val epArr = episodesObj.optJSONArray(seasonKey) ?: continue
                        val eps = parseEpisodeArray(epArr, seasonNum, session)
                        if (eps.isNotEmpty()) seasons.add(SeasonItem(seasonNum, "Temporada $seasonNum", eps))
                    }
                } else {
                    val flatArr = json.optJSONArray("episodes")
                    if (flatArr != null) {
                        val grouped = linkedMapOf<Int, MutableList<EpisodeItem>>()
                        for (i in 0 until flatArr.length()) {
                            val ep = flatArr.optJSONObject(i) ?: continue
                            val sNum = ep.optInt("season", ep.optInt("season_num", 1)).coerceAtLeast(1)
                            val parsed = parseSingleEpisode(ep, sNum, i, session) ?: continue
                            grouped.getOrPut(sNum) { mutableListOf() }.add(parsed)
                        }
                        grouped.keys.sorted().forEach { sNum ->
                            seasons.add(SeasonItem(sNum, "Temporada $sNum", grouped[sNum].orEmpty()))
                        }
                    }
                }
                ProviderResult.Success(SeriesDetail(series, seasons))
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Falha ao carregar temporadas.", e.message.orEmpty())
        }
    }

    private fun parseEpisodeArray(
        epArr: JSONArray,
        seasonNum: Int,
        session: ProviderSession,
    ): List<EpisodeItem> = buildList {
        for (i in 0 until epArr.length()) {
            val ep = epArr.optJSONObject(i) ?: continue
            parseSingleEpisode(ep, seasonNum, i, session)?.let(::add)
        }
    }

    private fun parseSingleEpisode(
        ep: JSONObject,
        seasonNum: Int,
        index: Int,
        session: ProviderSession,
    ): EpisodeItem? {
        val epId = ep.opt("id")?.toString().orEmpty()
        if (epId.isBlank()) return null
        val ext = ep.optString("container_extension", "mp4").ifBlank { "mp4" }
        val info = ep.optJSONObject("info")
        val directSource = ep.optString("direct_source", "").takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty()
        val streamUrl = directSource.ifBlank {
            "${session.resolvedBaseUrl}/series/${session.accountNumber}/${session.authToken}/$epId.$ext"
        }
        return EpisodeItem(
            id = epId,
            episodeNumber = ep.optInt("episode_num", index + 1),
            seasonNumber = seasonNum,
            title = ep.optString("title", "Episódio ${index + 1}"),
            synopsis = info?.optString("plot", "").orEmpty(),
            duration = info?.optString("duration", "").orEmpty(),
            stillUrl = info?.optString("movie_image", "").orEmpty().takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty(),
            streamUrl = streamUrl,
            containerExtension = ext,
        )
    }

    override suspend fun testIntegration(
        partner: Partner,
        secret: PartnerSecret?,
        testUsername: String?,
        testPassword: String?,
    ): IntegrationTestReport = withContext(Dispatchers.IO) {
        val steps = mutableListOf<IntegrationCheckStep>()
        val started = System.currentTimeMillis()
        val apiUrl = resolveApiUrl(partner)
        if (apiUrl.isEmpty()) {
            steps.add(IntegrationCheckStep("Validação HTTPS", false, "Falha", "URL/porta inválida ou não HTTPS"))
            return@withContext IntegrationTestReport(
                overallStatus = IntegrationDiagnosticStatus.CONNECTION_FAILED,
                summary = "Endereço de servidor inválido para HTTPS obrigatório.",
                steps = steps,
            )
        }

        val u = testUsername.orEmpty().ifBlank { secret?.technicalUsername.orEmpty() }
        val p = testPassword.orEmpty().ifBlank { secret?.technicalPassword.orEmpty() }

        // 1. Server reachability
        val t0 = System.currentTimeMillis()
        val reachOk = try {
            HttpClientProvider.executeGet(apiUrl).use { it.code < 500 }
        } catch (e: Exception) {
            steps.add(IntegrationCheckStep("Conexão com servidor", false, "Falha de conexão", e.message ?: "Timeout", System.currentTimeMillis() - t0))
            return@withContext IntegrationTestReport(
                overallStatus = IntegrationDiagnosticStatus.CONNECTION_FAILED,
                summary = "Falha de conexão com $apiUrl.",
                steps = steps,
                totalLatencyMs = System.currentTimeMillis() - started,
                technicalLog = e.stackTraceToString().take(800),
            )
        }
        steps.add(IntegrationCheckStep("Conexão com servidor", reachOk, "Conexão estabelecida", "Endpoint respondeu em $apiUrl", System.currentTimeMillis() - t0))

        if (u.isBlank() || p.isBlank()) {
            return@withContext IntegrationTestReport(
                overallStatus = IntegrationDiagnosticStatus.CONNECTION_ESTABLISHED,
                summary = "Conexão estabelecida. Informe usuário e senha de teste numéricos para validar catálogo Xtream.",
                steps = steps,
                totalLatencyMs = System.currentTimeMillis() - started,
            )
        }

        // 2. Auth check
        val authRes = authenticate(partner, secret, u, p)
        if (authRes !is ProviderResult.Success) {
            val fail = authRes as ProviderResult.Failure
            steps.add(IntegrationCheckStep("Autenticação", false, fail.code.name, fail.userMessage))
            val status = when (fail.code) {
                ProviderErrorCode.INVALID_CREDENTIALS -> IntegrationDiagnosticStatus.INVALID_CREDENTIALS
                ProviderErrorCode.API_INCOMPATIBLE -> IntegrationDiagnosticStatus.API_INCOMPATIBLE
                else -> IntegrationDiagnosticStatus.CONNECTION_FAILED
            }
            return@withContext IntegrationTestReport(
                overallStatus = status,
                summary = fail.userMessage,
                steps = steps,
                totalLatencyMs = System.currentTimeMillis() - started,
                technicalLog = fail.technicalDetail,
            )
        }
        val session = authRes.data
        steps.add(IntegrationCheckStep("Autenticação", true, "Autenticação funcionando", "Conta ${session.accountNumber} (${session.accountStatus})"))

        val cats = (fetchCategories(partner, session, MediaContentType.LIVE) as? ProviderResult.Success)?.data.orEmpty()
        val live = (fetchLiveChannels(partner, session) as? ProviderResult.Success)?.data.orEmpty()
        val movies = (fetchMovies(partner, session) as? ProviderResult.Success)?.data.orEmpty()
        val series = (fetchSeries(partner, session) as? ProviderResult.Success)?.data.orEmpty()
        val epgOk = if (live.isNotEmpty()) {
            (fetchEpg(partner, session, live.first().id) as? ProviderResult.Success)?.data?.isNotEmpty() == true
        } else false

        steps.add(IntegrationCheckStep("Categorias Live", cats.isNotEmpty(), "${cats.size} categorias", "Carregadas do endpoint"))
        steps.add(IntegrationCheckStep("Canais ao Vivo", live.isNotEmpty(), "${live.size} canais", "Streams disponíveis"))
        steps.add(IntegrationCheckStep("Catálogo VOD", movies.isNotEmpty(), "${movies.size} filmes", "Filmes disponíveis"))
        steps.add(IntegrationCheckStep("Catálogo Séries", series.isNotEmpty(), "${series.size} séries", "Séries disponíveis"))
        steps.add(IntegrationCheckStep("Guia EPG", epgOk, if (epgOk) "Disponível" else "Indisponível", "Verificado no primeiro canal"))

        val totalItems = live.size + movies.size + series.size
        val overall = when {
            totalItems == 0 -> IntegrationDiagnosticStatus.DATA_UNAVAILABLE
            live.isNotEmpty() && movies.isNotEmpty() -> IntegrationDiagnosticStatus.AUTH_WORKING
            else -> IntegrationDiagnosticStatus.PARTIALLY_FUNCTIONAL
        }

        IntegrationTestReport(
            overallStatus = overall,
            summary = "Xtream Codes validado: ${cats.size} categorias, ${live.size} canais, ${movies.size} filmes, ${series.size} séries.",
            steps = steps,
            categoriesCount = cats.size,
            channelsCount = live.size,
            moviesCount = movies.size,
            seriesCount = series.size,
            epgAvailable = epgOk,
            totalLatencyMs = System.currentTimeMillis() - started,
        )
    }

    private fun decodeBase64IfNeeded(raw: String): String {
        if (raw.isBlank()) return ""
        return try {
            val decoded = android.util.Base64.decode(raw, android.util.Base64.DEFAULT)
            val str = String(decoded)
            if (str.all { !it.isISOControl() || it == '\n' }) str else raw
        } catch (_: Exception) {
            raw
        }
    }
}
