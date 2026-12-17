package com.example.engine.adapters

import com.example.core.security.InputValidators
import com.example.domain.model.ApiType
import com.example.domain.model.EpisodeItem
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
import com.example.domain.model.SeasonItem
import com.example.domain.model.SeriesDetail
import com.example.domain.model.SeriesItem
import com.example.engine.HttpClientProvider
import com.example.engine.M3uPlaylistParser
import com.example.engine.ProviderAdapter
import com.example.engine.ProviderErrorCode
import com.example.engine.ProviderResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Adaptador dedicado para Sigma API.
 * Formatos e versões suportados:
 * 1) Sigma REST v1/v2 (`/api/v1/auth/login` ou endpoint customizado): POST JSON (`username`/`password`),
 *    token Bearer (`token`, `access_token` ou `data.token`), header opcional `X-Sigma-Server-Id`,
 *    respostas JSON (`[...]` ou `{ "data": [...] }`) e listas M3U/M3U8 em canais ao vivo.
 * 2) Modo Híbrido Xtream Bridge (`customConfig["sigmaMode"] == "xtream_bridge"` ou `apiPath` com `player_api.php`),
 *    delegando integralmente ao adaptador Xtream Codes.
 */
class SigmaAdapter : ProviderAdapter {
    override val supportedApiTypes = setOf(ApiType.SIGMA)

    private val xtreamDelegate = XtreamCodesAdapter()

    private fun resolveBaseUrl(partner: Partner): String {
        return InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt())
    }

    private fun isXtreamBridgeMode(partner: Partner): Boolean {
        return partner.customConfig["sigmaMode"].equals("xtream_bridge", ignoreCase = true) ||
            partner.apiPath.contains("player_api.php", ignoreCase = true)
    }

    private fun JSONObject.optText(key: String, fallback: String = ""): String {
        if (!has(key) || isNull(key)) return fallback
        return optString(key, fallback).takeUnless { it.equals("null", ignoreCase = true) } ?: fallback
    }

    private fun buildEndpointUrl(baseUrl: String, endpoint: String): String {
        if (endpoint.startsWith("https://", ignoreCase = true)) {
            return if (InputValidators.isValidHttpsUrl(endpoint)) endpoint else ""
        }
        return "$baseUrl${if (endpoint.startsWith("/")) endpoint else "/$endpoint"}"
    }

    override suspend fun authenticate(
        partner: Partner,
        secret: PartnerSecret?,
        username: String,
        password: String,
    ): ProviderResult<ProviderSession> = withContext(Dispatchers.IO) {
        val baseUrl = resolveBaseUrl(partner)
        if (baseUrl.isEmpty()) {
            return@withContext ProviderResult.Failure(
                ProviderErrorCode.HTTPS_REQUIRED,
                "Servidor Sigma requer URL HTTPS válida.",
            )
        }

        if (isXtreamBridgeMode(partner)) {
            return@withContext xtreamDelegate.authenticate(partner, secret, username, password)
        }

        val authEndpoint = partner.customConfig["authEndpoint"]?.takeIf { it.isNotBlank() }
            ?: partner.apiPath.takeIf { it.isNotBlank() && it != "/api/v1" }
            ?: "/api/v1/auth/login"
        val fullUrl = buildEndpointUrl(baseUrl, authEndpoint)
        if (fullUrl.isEmpty()) {
            return@withContext ProviderResult.Failure(
                ProviderErrorCode.HTTPS_REQUIRED,
                "Endpoint Sigma inválido.",
            )
        }

        val headers = mutableMapOf(
            "Accept" to "application/json",
            "User-Agent" to "PrimeTVPlus-SigmaAdapter/1.0",
        )
        val techToken = secret?.authToken.orEmpty()
        if (techToken.isNotBlank()) {
            headers["Authorization"] = "Bearer $techToken"
        }
        val sigmaServerId = partner.customConfig["sigmaServerId"].orEmpty()
        if (sigmaServerId.isNotBlank()) {
            headers["X-Sigma-Server-Id"] = sigmaServerId
        }

        return@withContext try {
            val payload = JSONObject().apply {
                put("username", username)
                put("password", password)
                if (sigmaServerId.isNotBlank()) put("server_id", sigmaServerId)
            }
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }

            HttpClientProvider.client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.INVALID_CREDENTIALS,
                        "Credenciais inválidas ou bloqueadas no painel Sigma.",
                        "HTTP ${resp.code} em $fullUrl",
                    )
                }
                if (resp.code == 404 || resp.code == 405) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.MISSING_DOCUMENTATION,
                        "Endpoint Sigma ($authEndpoint) não corresponde à versão do painel deste fornecedor. Verifique o caminho da API e a documentação Sigma no Painel Admin.",
                        "HTTP ${resp.code} em $fullUrl",
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.CONNECTION_FAILED,
                        "Painel Sigma retornou erro HTTP ${resp.code}.",
                        "HTTP ${resp.code} em $fullUrl",
                    )
                }

                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val dataObj = json.optJSONObject("data")
                val token = json.optText("token")
                    .ifBlank { json.optText("access_token") }
                    .ifBlank { dataObj?.optText("token").orEmpty() }
                    .ifBlank { dataObj?.optText("access_token").orEmpty() }
                    .ifBlank { techToken }

                val statusText = json.optText("status")
                    .ifBlank { dataObj?.optText("status").orEmpty() }
                val active = json.optBoolean("authenticated", true) &&
                    !statusText.equals("disabled", ignoreCase = true) &&
                    !statusText.equals("expired", ignoreCase = true)
                if (!active) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.INVALID_CREDENTIALS,
                        "Conta desativada ou expirada no painel Sigma.",
                    )
                }

                ProviderResult.Success(
                    ProviderSession(
                        partnerId = partner.id,
                        partnerCode = partner.partnerCode,
                        partnerName = partner.tradeName.ifBlank { partner.partnerName },
                        apiType = ApiType.SIGMA,
                        accountNumber = username,
                        accountStatus = statusText.ifBlank { "Ativa" },
                        expirationDate = json.optText("expires_at")
                            .ifBlank { dataObj?.optText("expires_at").orEmpty() }
                            .ifBlank { "Não informado pelo Sigma" },
                        maxConnections = json.optText("max_connections")
                            .ifBlank { dataObj?.optText("max_connections").orEmpty() }
                            .ifBlank { "—" },
                        activeConnections = json.optText("active_connections")
                            .ifBlank { dataObj?.optText("active_connections").orEmpty() }
                            .ifBlank { "—" },
                        authToken = token.ifBlank { password },
                        resolvedBaseUrl = baseUrl,
                    ),
                )
            }
        } catch (e: Exception) {
            ProviderResult.Failure(
                ProviderErrorCode.CONNECTION_FAILED,
                "Falha ao comunicar com a API Sigma do parceiro.",
                e.message ?: e.javaClass.simpleName,
            )
        }
    }

    private fun buildHeaders(partner: Partner, session: ProviderSession): Map<String, String> {
        val map = mutableMapOf(
            "Accept" to "application/json",
            "User-Agent" to "PrimeTVPlus-SigmaAdapter/1.0",
        )
        if (session.authToken.isNotBlank()) {
            map["Authorization"] = "Bearer ${session.authToken}"
        }
        val sigmaServerId = partner.customConfig["sigmaServerId"].orEmpty()
        if (sigmaServerId.isNotBlank()) {
            map["X-Sigma-Server-Id"] = sigmaServerId
        }
        return map
    }

    override suspend fun fetchCategories(
        partner: Partner,
        session: ProviderSession,
        type: MediaContentType,
    ): ProviderResult<List<MediaCategory>> = withContext(Dispatchers.IO) {
        if (isXtreamBridgeMode(partner)) return@withContext xtreamDelegate.fetchCategories(partner, session, type)
        val endpoint = partner.customConfig["categoriesEndpoint"]?.takeIf { it.isNotBlank() } ?: "/api/v1/categories"
        val baseEndpoint = buildEndpointUrl(session.resolvedBaseUrl, endpoint)
        if (baseEndpoint.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        val sep = if (baseEndpoint.contains("?")) "&" else "?"
        val fullUrl = "$baseEndpoint${sep}type=${type.name.lowercase()}"
        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, buildHeaders(partner, session)).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.API_INCOMPATIBLE, "Endpoint de categorias Sigma retornou HTTP ${resp.code}.")
                }
                val raw = resp.body?.string().orEmpty().trim()
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("data") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optText("id").ifBlank { obj.optText("category_id") }
                        val name = obj.optText("name").ifBlank { obj.optText("category_name") }
                        if (id.isNotBlank() && name.isNotBlank()) add(MediaCategory(id, name, type))
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Erro ao consultar categorias Sigma.", e.message.orEmpty())
        }
    }

    override suspend fun fetchLiveChannels(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<LiveChannel>> = withContext(Dispatchers.IO) {
        if (isXtreamBridgeMode(partner)) return@withContext xtreamDelegate.fetchLiveChannels(partner, session, categoryId)
        val endpoint = partner.customConfig["liveEndpoint"]?.takeIf { it.isNotBlank() } ?: "/api/v1/channels"
        val fullUrl = buildEndpointUrl(session.resolvedBaseUrl, endpoint)
        if (fullUrl.isEmpty()) return@withContext ProviderResult.Failure(ProviderErrorCode.HTTPS_REQUIRED, "Endpoint Sigma inválido.")
        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, buildHeaders(partner, session)).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.API_INCOMPATIBLE, "Endpoint Sigma de canais retornou HTTP ${resp.code}.")
                }
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.startsWith("#EXTM3U", ignoreCase = true)) {
                    val channels = M3uPlaylistParser.parse(raw).liveChannels
                    return@withContext ProviderResult.Success(
                        if (!categoryId.isNullOrBlank() && categoryId != "all") {
                            channels.filter { it.categoryId == categoryId || it.categoryName == categoryId }
                        } else {
                            channels
                        },
                    )
                }
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("data") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val streamUrl = obj.optText("stream_url").ifBlank { obj.optText("url") }
                        if (!InputValidators.isValidHttpsUrl(streamUrl)) continue
                        val itemCategoryId = obj.optText("category_id", "all")
                        if (!categoryId.isNullOrBlank() && categoryId != "all" && itemCategoryId != categoryId) continue
                        add(
                            LiveChannel(
                                id = obj.optText("id", "$i"),
                                number = obj.optInt("number", i + 1),
                                name = obj.optText("name", "Canal ${i + 1}"),
                                streamUrl = streamUrl,
                                logoUrl = obj.optText("logo").ifBlank { obj.optText("stream_icon") },
                                categoryId = itemCategoryId,
                                categoryName = obj.optText("category_name", "Geral"),
                                epgChannelId = obj.optText("epg_channel_id"),
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Erro ao carregar canais Sigma.", e.message.orEmpty())
        }
    }

    override suspend fun fetchEpg(
        partner: Partner,
        session: ProviderSession,
        channelId: String,
    ): ProviderResult<List<EpgProgram>> = withContext(Dispatchers.IO) {
        if (isXtreamBridgeMode(partner)) return@withContext xtreamDelegate.fetchEpg(partner, session, channelId)
        val template = partner.customConfig["epgEndpoint"]?.takeIf { it.isNotBlank() }
            ?: "/api/v1/channels/{channelId}/epg"
        val encodedId = URLEncoder.encode(channelId, "UTF-8")
        val resolvedPath = if (template.contains("{channelId}") || template.contains("{id}")) {
            template.replace("{channelId}", encodedId).replace("{id}", encodedId)
        } else {
            val sep = if (template.contains("?")) "&" else "?"
            "$template${sep}channel_id=$encodedId"
        }
        val fullUrl = buildEndpointUrl(session.resolvedBaseUrl, resolvedPath)
        if (fullUrl.isEmpty()) return@withContext ProviderResult.Success(emptyList())

        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, buildHeaders(partner, session)).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.isBlank()) return@withContext ProviderResult.Success(emptyList())
                val arr = when {
                    raw.startsWith("[") -> JSONArray(raw)
                    else -> {
                        val json = JSONObject(raw)
                        json.optJSONArray("data") ?: json.optJSONArray("epg_listings") ?: json.optJSONArray("programs") ?: JSONArray()
                    }
                }
                val programs = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optText("title").ifBlank { obj.optText("name") }
                        if (title.isBlank()) continue
                        add(
                            EpgProgram(
                                id = obj.optText("id", "$channelId-$i"),
                                channelId = channelId,
                                title = title,
                                description = obj.optText("description").ifBlank { obj.optText("desc") },
                                startTimeMs = obj.optLong("start_timestamp", 0L) * 1000L,
                                endTimeMs = obj.optLong("stop_timestamp", 0L) * 1000L,
                                startLabel = obj.optText("start").takeLast(8).take(5),
                                endLabel = obj.optText("end").ifBlank { obj.optText("stop") }.takeLast(8).take(5),
                            ),
                        )
                    }
                }
                ProviderResult.Success(programs)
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
        if (isXtreamBridgeMode(partner)) return@withContext xtreamDelegate.fetchMovies(partner, session, categoryId)
        val endpoint = partner.customConfig["vodEndpoint"]?.takeIf { it.isNotBlank() } ?: "/api/v1/movies"
        val fullUrl = buildEndpointUrl(session.resolvedBaseUrl, endpoint)
        if (fullUrl.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, buildHeaders(partner, session)).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Catálogo de filmes Sigma indisponível (HTTP ${resp.code}).")
                }
                val raw = resp.body?.string().orEmpty().trim()
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("data") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val streamUrl = obj.optText("stream_url").ifBlank { obj.optText("url") }
                        if (!InputValidators.isValidHttpsUrl(streamUrl)) continue
                        val itemCategoryId = obj.optText("category_id", "all")
                        if (!categoryId.isNullOrBlank() && categoryId != "all" && itemCategoryId != categoryId) continue
                        add(
                            MovieItem(
                                id = obj.optText("id", "$i"),
                                title = obj.optText("title").ifBlank { obj.optText("name", "Filme") },
                                posterUrl = obj.optText("poster").ifBlank { obj.optText("stream_icon") },
                                backdropUrl = obj.optText("backdrop"),
                                synopsis = obj.optText("synopsis").ifBlank { obj.optText("plot") },
                                genre = obj.optText("genre"),
                                year = obj.optText("year"),
                                rating = obj.optText("rating"),
                                categoryId = itemCategoryId,
                                categoryName = obj.optText("category_name", "Filmes"),
                                streamUrl = streamUrl,
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Erro ao carregar filmes Sigma.", e.message.orEmpty())
        }
    }

    override suspend fun fetchSeries(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<SeriesItem>> = withContext(Dispatchers.IO) {
        if (isXtreamBridgeMode(partner)) return@withContext xtreamDelegate.fetchSeries(partner, session, categoryId)
        val endpoint = partner.customConfig["seriesEndpoint"]?.takeIf { it.isNotBlank() } ?: "/api/v1/series"
        val fullUrl = buildEndpointUrl(session.resolvedBaseUrl, endpoint)
        if (fullUrl.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, buildHeaders(partner, session)).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Success(emptyList())
                }
                val raw = resp.body?.string().orEmpty().trim()
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("data") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val itemCategoryId = obj.optText("category_id", "all")
                        if (!categoryId.isNullOrBlank() && categoryId != "all" && itemCategoryId != categoryId) continue
                        add(
                            SeriesItem(
                                id = obj.optText("id", "$i"),
                                title = obj.optText("title").ifBlank { obj.optText("name", "Série") },
                                posterUrl = obj.optText("poster").ifBlank { obj.optText("cover") },
                                backdropUrl = obj.optText("backdrop"),
                                synopsis = obj.optText("synopsis").ifBlank { obj.optText("plot") },
                                genre = obj.optText("genre"),
                                year = obj.optText("year"),
                                rating = obj.optText("rating"),
                                categoryId = itemCategoryId,
                                categoryName = obj.optText("category_name", "Séries"),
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

    override suspend fun fetchSeriesDetail(
        partner: Partner,
        session: ProviderSession,
        series: SeriesItem,
    ): ProviderResult<SeriesDetail> = withContext(Dispatchers.IO) {
        if (isXtreamBridgeMode(partner)) return@withContext xtreamDelegate.fetchSeriesDetail(partner, session, series)
        val template = partner.customConfig["seriesDetailEndpoint"]?.takeIf { it.isNotBlank() }
            ?: "/api/v1/series/{id}/episodes"
        val encodedId = URLEncoder.encode(series.id, "UTF-8")
        val resolvedPath = if (template.contains("{id}") || template.contains("{seriesId}")) {
            template.replace("{id}", encodedId).replace("{seriesId}", encodedId)
        } else {
            val clean = template.trimEnd('/')
            "$clean/$encodedId"
        }
        val fullUrl = buildEndpointUrl(session.resolvedBaseUrl, resolvedPath)
        if (fullUrl.isEmpty()) return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))

        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, buildHeaders(partner, session)).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.isBlank()) return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))

                val grouped = sortedMapOf<Int, MutableList<EpisodeItem>>()
                fun addEpisode(epObj: JSONObject, defaultSeason: Int, index: Int) {
                    val streamUrl = epObj.optText("stream_url").ifBlank { epObj.optText("url") }
                    if (!InputValidators.isValidHttpsUrl(streamUrl)) return
                    val seasonNum = epObj.optInt("season", epObj.optInt("season_number", defaultSeason)).coerceAtLeast(1)
                    val epNum = epObj.optInt("episode_num", epObj.optInt("episode_number", index + 1))
                    grouped.getOrPut(seasonNum) { mutableListOf() }.add(
                        EpisodeItem(
                            id = epObj.optText("id", "${series.id}-$seasonNum-$epNum"),
                            episodeNumber = epNum,
                            seasonNumber = seasonNum,
                            title = epObj.optText("title").ifBlank { epObj.optText("name", "Episódio $epNum") },
                            synopsis = epObj.optText("synopsis").ifBlank { epObj.optText("plot") },
                            duration = epObj.optText("duration"),
                            stillUrl = epObj.optText("still").ifBlank { series.posterUrl },
                            streamUrl = streamUrl,
                            containerExtension = epObj.optText("container_extension", "mp4"),
                        ),
                    )
                }

                if (raw.startsWith("[")) {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { addEpisode(it, 1, i) }
                    }
                } else {
                    val json = JSONObject(raw)
                    val seasonsArr = json.optJSONArray("seasons")
                    if (seasonsArr != null) {
                        for (s in 0 until seasonsArr.length()) {
                            val sObj = seasonsArr.optJSONObject(s) ?: continue
                            val sNum = sObj.optInt("season_number", sObj.optInt("season", s + 1)).coerceAtLeast(1)
                            val eps = sObj.optJSONArray("episodes") ?: continue
                            for (i in 0 until eps.length()) {
                                eps.optJSONObject(i)?.let { addEpisode(it, sNum, i) }
                            }
                        }
                    } else {
                        val episodesObj = json.optJSONObject("episodes")
                        if (episodesObj != null) {
                            episodesObj.keys().forEach { key ->
                                val sNum = key.toIntOrNull() ?: 1
                                val eps = episodesObj.optJSONArray(key) ?: return@forEach
                                for (i in 0 until eps.length()) {
                                    eps.optJSONObject(i)?.let { addEpisode(it, sNum, i) }
                                }
                            }
                        } else {
                            val arr = json.optJSONArray("episodes") ?: json.optJSONArray("data") ?: JSONArray()
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { addEpisode(it, 1, i) }
                            }
                        }
                    }
                }

                val seasons = grouped.entries.map { (seasonNum, eps) ->
                    SeasonItem(
                        seasonNumber = seasonNum,
                        name = "Temporada $seasonNum",
                        episodes = eps.sortedBy { it.episodeNumber },
                    )
                }
                ProviderResult.Success(SeriesDetail(series, seasons))
            }
        } catch (_: Exception) {
            ProviderResult.Success(SeriesDetail(series, emptyList()))
        }
    }

    override suspend fun testIntegration(
        partner: Partner,
        secret: PartnerSecret?,
        testUsername: String?,
        testPassword: String?,
    ): IntegrationTestReport = withContext(Dispatchers.IO) {
        if (isXtreamBridgeMode(partner)) {
            return@withContext xtreamDelegate.testIntegration(partner, secret, testUsername, testPassword)
        }
        val started = System.currentTimeMillis()
        val steps = mutableListOf<IntegrationCheckStep>()
        val baseUrl = resolveBaseUrl(partner)
        if (baseUrl.isEmpty()) {
            steps.add(IntegrationCheckStep("Validação HTTPS Sigma", false, "Falha", "Host Sigma deve usar HTTPS"))
            return@withContext IntegrationTestReport(
                overallStatus = IntegrationDiagnosticStatus.CONNECTION_FAILED,
                summary = "URL do servidor Sigma inválida.",
                steps = steps,
            )
        }

        val reachOk = try {
            HttpClientProvider.executeGet(baseUrl).use { it.code < 500 }
        } catch (e: Exception) {
            steps.add(IntegrationCheckStep("Conexão Sigma", false, "Falha de conexão", e.message.orEmpty()))
            return@withContext IntegrationTestReport(
                overallStatus = IntegrationDiagnosticStatus.CONNECTION_FAILED,
                summary = "Não foi possível alcançar o servidor Sigma $baseUrl.",
                steps = steps,
                totalLatencyMs = System.currentTimeMillis() - started,
            )
        }
        steps.add(IntegrationCheckStep("Conexão Sigma", reachOk, "Conexão estabelecida", "Servidor acessível em $baseUrl"))

        if (testUsername.isNullOrBlank() || testPassword.isNullOrBlank()) {
            return@withContext IntegrationTestReport(
                overallStatus = IntegrationDiagnosticStatus.CONNECTION_ESTABLISHED,
                summary = "Servidor Sigma acessível. Informe credenciais de teste numéricas ou token técnico Sigma para validar autenticação e catálogo.",
                steps = steps,
                totalLatencyMs = System.currentTimeMillis() - started,
            )
        }

        val auth = authenticate(partner, secret, testUsername, testPassword)
        if (auth !is ProviderResult.Success) {
            val fail = auth as ProviderResult.Failure
            steps.add(IntegrationCheckStep("Autenticação Sigma", false, fail.code.name, fail.userMessage))
            val status = when (fail.code) {
                ProviderErrorCode.INVALID_CREDENTIALS -> IntegrationDiagnosticStatus.INVALID_CREDENTIALS
                ProviderErrorCode.MISSING_DOCUMENTATION, ProviderErrorCode.API_INCOMPATIBLE -> IntegrationDiagnosticStatus.API_INCOMPATIBLE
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

        val session = auth.data
        val live = (fetchLiveChannels(partner, session) as? ProviderResult.Success)?.data.orEmpty()
        val movies = (fetchMovies(partner, session) as? ProviderResult.Success)?.data.orEmpty()
        val series = (fetchSeries(partner, session) as? ProviderResult.Success)?.data.orEmpty()
        steps.add(IntegrationCheckStep("Autenticação Sigma", true, "Autenticação funcionando", "Sessão Sigma validada"))
        steps.add(IntegrationCheckStep("Conteúdos Sigma", live.isNotEmpty() || movies.isNotEmpty(), "${live.size} canais / ${movies.size} filmes", "Catálogo carregado"))

        IntegrationTestReport(
            overallStatus = if (live.isNotEmpty() || movies.isNotEmpty()) IntegrationDiagnosticStatus.AUTH_WORKING else IntegrationDiagnosticStatus.PARTIALLY_FUNCTIONAL,
            summary = "Sigma API validada (${live.size} canais, ${movies.size} filmes, ${series.size} séries).",
            steps = steps,
            channelsCount = live.size,
            moviesCount = movies.size,
            seriesCount = series.size,
            totalLatencyMs = System.currentTimeMillis() - started,
        )
    }
}
