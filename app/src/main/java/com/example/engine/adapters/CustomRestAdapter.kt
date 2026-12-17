package com.example.engine.adapters

import com.example.core.security.InputValidators
import com.example.domain.model.ApiType
import com.example.domain.model.AuthMethod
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
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Adaptador dinâmico para API REST Personalizada e API Própria do Fornecedor.
 * Lê endpoints, método HTTP, cabeçalhos, tipo de autenticação e mapeamento de campos JSON
 * diretamente de `partner.customConfig` sem exigir alterações no APK.
 */
class CustomRestAdapter : ProviderAdapter {
    override val supportedApiTypes = setOf(ApiType.CUSTOM_REST, ApiType.PROPRIETARY)

    private fun resolveUrl(partner: Partner, endpointKey: String, defaultPath: String): String {
        val base = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt())
        if (base.isEmpty()) return ""
        val path = partner.customConfig[endpointKey]?.takeIf { it.isNotBlank() } ?: defaultPath
        return if (path.startsWith("https://", ignoreCase = true)) {
            if (InputValidators.isValidHttpsUrl(path)) path else ""
        } else {
            "$base${if (path.startsWith("/")) path else "/$path"}"
        }
    }

    private fun parseCustomHeaders(partner: Partner, token: String, username: String, password: String): Map<String, String> {
        val headers = mutableMapOf("Accept" to "application/json")
        val headersJson = partner.customConfig["headersJson"].orEmpty()
        if (headersJson.isNotBlank()) {
            try {
                val obj = JSONObject(headersJson)
                obj.keys().forEach { key -> headers[key] = obj.optString(key) }
            } catch (_: Exception) {
                // Ignore malformed custom header JSON safely
            }
        }
        when (partner.authMethodEnum) {
            AuthMethod.BEARER_TOKEN -> if (token.isNotBlank()) headers["Authorization"] = "Bearer $token"
            AuthMethod.BASIC_AUTH -> headers["Authorization"] = Credentials.basic(username, password)
            AuthMethod.HEADER_API_KEY -> if (token.isNotBlank()) headers["X-API-Key"] = token
            else -> Unit
        }
        return headers
    }

    private fun extractByPath(root: Any?, dotPath: String): Any? {
        if (root == null || dotPath.isBlank()) return root
        var current: Any? = root
        for (segment in dotPath.split('.')) {
            current = when (current) {
                is JSONObject -> if (current.isNull(segment)) null else current.opt(segment)
                is JSONArray -> segment.toIntOrNull()?.let { idx -> if (current.isNull(idx)) null else current.opt(idx) }
                else -> null
            }
            if (current == null || current == JSONObject.NULL) return null
        }
        return current
    }

    private fun extractArray(rawBody: String, arrayPath: String): JSONArray {
        val trimmed = rawBody.trim()
        if (trimmed.isBlank()) return JSONArray()
        if (trimmed.startsWith("[")) return JSONArray(trimmed)
        val json = JSONObject(trimmed)
        if (arrayPath.isNotBlank()) {
            val found = extractByPath(json, arrayPath)
            if (found is JSONArray) return found
        }
        return json.optJSONArray("data")
            ?: json.optJSONArray("items")
            ?: json.optJSONArray("results")
            ?: JSONArray()
    }

    override suspend fun authenticate(
        partner: Partner,
        secret: PartnerSecret?,
        username: String,
        password: String,
    ): ProviderResult<ProviderSession> = withContext(Dispatchers.IO) {
        val authUrl = resolveUrl(partner, "authEndpoint", partner.apiPath.ifBlank { "/api/auth" })
        if (authUrl.isEmpty()) {
            return@withContext ProviderResult.Failure(ProviderErrorCode.HTTPS_REQUIRED, "URL base HTTPS inválida.")
        }
        val method = partner.customConfig["httpMethod"]?.uppercase() ?: "POST"
        val headers = parseCustomHeaders(partner, secret?.authToken.orEmpty(), username, password)

        return@withContext try {
            val reqBuilder = Request.Builder().url(authUrl)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }

            if (method == "POST") {
                val payload = JSONObject().apply {
                    put("username", username)
                    put("password", password)
                }
                reqBuilder.post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            } else {
                val sep = if (authUrl.contains("?")) "&" else "?"
                reqBuilder.url("$authUrl${sep}username=$username&password=$password").get()
            }

            HttpClientProvider.client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.INVALID_CREDENTIALS, "Credenciais recusadas pela API do fornecedor.")
                }
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "API personalizada retornou HTTP ${resp.code}.")
                }
                val body = resp.body?.string().orEmpty()
                val tokenPath = partner.customConfig["mappingTokenPath"]?.takeIf { it.isNotBlank() } ?: "token"
                val token = if (body.trim().startsWith("{")) {
                    extractByPath(JSONObject(body), tokenPath)?.toString().orEmpty()
                } else ""

                ProviderResult.Success(
                    ProviderSession(
                        partnerId = partner.id,
                        partnerCode = partner.partnerCode,
                        partnerName = partner.tradeName.ifBlank { partner.partnerName },
                        apiType = partner.apiTypeEnum,
                        accountNumber = username,
                        authToken = token.ifBlank { secret?.authToken.orEmpty() }.ifBlank { password },
                        resolvedBaseUrl = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt()),
                    ),
                )
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Falha de conexão com a API do fornecedor.", e.message.orEmpty())
        }
    }

    override suspend fun fetchCategories(
        partner: Partner,
        session: ProviderSession,
        type: MediaContentType,
    ): ProviderResult<List<MediaCategory>> = withContext(Dispatchers.IO) {
        val url = resolveUrl(partner, "categoriesEndpoint", "/api/categories")
        if (url.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        val headers = parseCustomHeaders(partner, session.authToken, session.accountNumber, session.authToken)
        val idKey = partner.customConfig["mappingCategoryId"]?.takeIf { it.isNotBlank() } ?: "id"
        val nameKey = partner.customConfig["mappingCategoryName"]?.takeIf { it.isNotBlank() } ?: "name"

        return@withContext try {
            HttpClientProvider.executeGet(url, headers).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val arr = extractArray(resp.body?.string().orEmpty(), partner.customConfig["mappingCategoriesArray"].orEmpty())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = extractByPath(obj, idKey)?.toString().orEmpty()
                        val name = extractByPath(obj, nameKey)?.toString().orEmpty()
                        if (id.isNotBlank() && name.isNotBlank()) add(MediaCategory(id, name, type))
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (_: Exception) {
            ProviderResult.Success(emptyList())
        }
    }

    override suspend fun fetchLiveChannels(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<LiveChannel>> = withContext(Dispatchers.IO) {
        val url = resolveUrl(partner, "liveEndpoint", "/api/live")
        if (url.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        val headers = parseCustomHeaders(partner, session.authToken, session.accountNumber, session.authToken)
        val idKey = partner.customConfig["mappingStreamId"]?.takeIf { it.isNotBlank() } ?: "id"
        val nameKey = partner.customConfig["mappingStreamName"]?.takeIf { it.isNotBlank() } ?: "name"
        val urlKey = partner.customConfig["mappingStreamUrl"]?.takeIf { it.isNotBlank() } ?: "stream_url"
        val logoKey = partner.customConfig["mappingPoster"]?.takeIf { it.isNotBlank() } ?: "logo"
        val catKey = partner.customConfig["mappingStreamCategoryId"]?.takeIf { it.isNotBlank() } ?: "category_id"

        return@withContext try {
            HttpClientProvider.executeGet(url, headers).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao buscar canais (HTTP ${resp.code}).")
                }
                val raw = resp.body?.string().orEmpty()
                if (raw.trim().startsWith("#EXTM3U", ignoreCase = true)) {
                    val channels = M3uPlaylistParser.parse(raw).liveChannels
                    return@withContext ProviderResult.Success(
                        if (!categoryId.isNullOrBlank() && categoryId != "all") {
                            channels.filter { it.categoryId == categoryId || it.categoryName == categoryId }
                        } else {
                            channels
                        },
                    )
                }
                val arr = extractArray(raw, partner.customConfig["mappingStreamsArray"].orEmpty())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val streamUrl = extractByPath(obj, urlKey)?.toString().orEmpty()
                        if (!InputValidators.isValidHttpsUrl(streamUrl)) continue
                        val itemCategoryId = extractByPath(obj, catKey)?.toString().orEmpty().ifBlank { "all" }
                        if (!categoryId.isNullOrBlank() && categoryId != "all" && itemCategoryId != categoryId) continue
                        add(
                            LiveChannel(
                                id = extractByPath(obj, idKey)?.toString().orEmpty().ifBlank { "$i" },
                                number = i + 1,
                                name = extractByPath(obj, nameKey)?.toString().orEmpty().ifBlank { "Canal ${i + 1}" },
                                streamUrl = streamUrl,
                                logoUrl = extractByPath(obj, logoKey)?.toString().orEmpty(),
                                categoryId = itemCategoryId,
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Erro ao mapear JSON de canais.", e.message.orEmpty())
        }
    }

    override suspend fun fetchEpg(
        partner: Partner,
        session: ProviderSession,
        channelId: String,
    ): ProviderResult<List<EpgProgram>> = withContext(Dispatchers.IO) {
        val template = resolveUrl(partner, "epgEndpoint", "/api/epg")
        if (template.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        val encodedId = URLEncoder.encode(channelId, "UTF-8")
        val fullUrl = if (template.contains("{channelId}") || template.contains("{id}")) {
            template.replace("{channelId}", encodedId).replace("{id}", encodedId)
        } else {
            val sep = if (template.contains("?")) "&" else "?"
            "$template${sep}channel_id=$encodedId"
        }
        val headers = parseCustomHeaders(partner, session.authToken, session.accountNumber, session.authToken)
        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, headers).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val arr = extractArray(resp.body?.string().orEmpty(), partner.customConfig["mappingEpgArray"].orEmpty())
                val programs = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title").ifBlank { obj.optString("name") }
                        if (title.isBlank()) continue
                        add(
                            EpgProgram(
                                id = obj.optString("id", "$channelId-$i"),
                                channelId = channelId,
                                title = title,
                                description = obj.optString("description"),
                                startTimeMs = obj.optLong("start_timestamp", 0L) * 1000L,
                                endTimeMs = obj.optLong("stop_timestamp", 0L) * 1000L,
                                startLabel = obj.optString("start").takeLast(8).take(5),
                                endLabel = obj.optString("end").takeLast(8).take(5),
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
        val url = resolveUrl(partner, "vodEndpoint", "/api/movies")
        if (url.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        val headers = parseCustomHeaders(partner, session.authToken, session.accountNumber, session.authToken)
        val idKey = partner.customConfig["mappingStreamId"]?.takeIf { it.isNotBlank() } ?: "id"
        val nameKey = partner.customConfig["mappingStreamName"]?.takeIf { it.isNotBlank() } ?: "title"
        val urlKey = partner.customConfig["mappingStreamUrl"]?.takeIf { it.isNotBlank() } ?: "stream_url"
        val posterKey = partner.customConfig["mappingPoster"]?.takeIf { it.isNotBlank() } ?: "poster"
        val synopsisKey = partner.customConfig["mappingSynopsis"]?.takeIf { it.isNotBlank() } ?: "synopsis"
        val catKey = partner.customConfig["mappingStreamCategoryId"]?.takeIf { it.isNotBlank() } ?: "category_id"

        return@withContext try {
            HttpClientProvider.executeGet(url, headers).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val arr = extractArray(resp.body?.string().orEmpty(), partner.customConfig["mappingStreamsArray"].orEmpty())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val streamUrl = extractByPath(obj, urlKey)?.toString().orEmpty()
                        if (!InputValidators.isValidHttpsUrl(streamUrl)) continue
                        val itemCategoryId = extractByPath(obj, catKey)?.toString().orEmpty().ifBlank { "all" }
                        if (!categoryId.isNullOrBlank() && categoryId != "all" && itemCategoryId != categoryId) continue
                        add(
                            MovieItem(
                                id = extractByPath(obj, idKey)?.toString().orEmpty().ifBlank { "$i" },
                                title = extractByPath(obj, nameKey)?.toString().orEmpty().ifBlank { "Filme" },
                                posterUrl = extractByPath(obj, posterKey)?.toString().orEmpty(),
                                synopsis = extractByPath(obj, synopsisKey)?.toString().orEmpty(),
                                categoryId = itemCategoryId,
                                streamUrl = streamUrl,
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

    override suspend fun fetchSeries(
        partner: Partner,
        session: ProviderSession,
        categoryId: String?,
    ): ProviderResult<List<SeriesItem>> = withContext(Dispatchers.IO) {
        val url = resolveUrl(partner, "seriesEndpoint", "/api/series")
        if (url.isEmpty()) return@withContext ProviderResult.Success(emptyList())
        val headers = parseCustomHeaders(partner, session.authToken, session.accountNumber, session.authToken)
        val idKey = partner.customConfig["mappingStreamId"]?.takeIf { it.isNotBlank() } ?: "id"
        val nameKey = partner.customConfig["mappingStreamName"]?.takeIf { it.isNotBlank() } ?: "title"
        val posterKey = partner.customConfig["mappingPoster"]?.takeIf { it.isNotBlank() } ?: "poster"
        val synopsisKey = partner.customConfig["mappingSynopsis"]?.takeIf { it.isNotBlank() } ?: "synopsis"
        val catKey = partner.customConfig["mappingStreamCategoryId"]?.takeIf { it.isNotBlank() } ?: "category_id"

        return@withContext try {
            HttpClientProvider.executeGet(url, headers).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val arr = extractArray(resp.body?.string().orEmpty(), partner.customConfig["mappingSeriesArray"].orEmpty())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val itemCategoryId = extractByPath(obj, catKey)?.toString().orEmpty().ifBlank { "all" }
                        if (!categoryId.isNullOrBlank() && categoryId != "all" && itemCategoryId != categoryId) continue
                        add(
                            SeriesItem(
                                id = extractByPath(obj, idKey)?.toString().orEmpty().ifBlank { "$i" },
                                title = extractByPath(obj, nameKey)?.toString().orEmpty().ifBlank { "Série" },
                                posterUrl = extractByPath(obj, posterKey)?.toString().orEmpty(),
                                synopsis = extractByPath(obj, synopsisKey)?.toString().orEmpty(),
                                categoryId = itemCategoryId,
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
        val baseDetailUrl = resolveUrl(partner, "seriesDetailEndpoint", "/api/series/{id}")
        if (baseDetailUrl.isEmpty()) return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))
        val encodedId = URLEncoder.encode(series.id, "UTF-8")
        val fullUrl = if (baseDetailUrl.contains("{id}") || baseDetailUrl.contains("{seriesId}")) {
            baseDetailUrl.replace("{id}", encodedId).replace("{seriesId}", encodedId)
        } else {
            "${baseDetailUrl.trimEnd('/')}/$encodedId"
        }
        val headers = parseCustomHeaders(partner, session.authToken, session.accountNumber, session.authToken)
        val urlKey = partner.customConfig["mappingEpisodeUrl"]?.takeIf { it.isNotBlank() }
            ?: partner.customConfig["mappingStreamUrl"]?.takeIf { it.isNotBlank() }
            ?: "stream_url"
        val idKey = partner.customConfig["mappingStreamId"]?.takeIf { it.isNotBlank() } ?: "id"
        val titleKey = partner.customConfig["mappingStreamName"]?.takeIf { it.isNotBlank() } ?: "title"

        return@withContext try {
            HttpClientProvider.executeGet(fullUrl, headers).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.isBlank()) return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))

                val grouped = sortedMapOf<Int, MutableList<EpisodeItem>>()
                fun addEp(obj: JSONObject, defaultSeason: Int, idx: Int) {
                    val streamUrl = extractByPath(obj, urlKey)?.toString().orEmpty()
                        .ifBlank { obj.optString("url") }
                    if (!InputValidators.isValidHttpsUrl(streamUrl)) return
                    val sNum = obj.optInt("season", obj.optInt("season_number", defaultSeason)).coerceAtLeast(1)
                    val epNum = obj.optInt("episode", obj.optInt("episode_number", idx + 1))
                    grouped.getOrPut(sNum) { mutableListOf() }.add(
                        EpisodeItem(
                            id = extractByPath(obj, idKey)?.toString().orEmpty().ifBlank { "${series.id}-$sNum-$epNum" },
                            episodeNumber = epNum,
                            seasonNumber = sNum,
                            title = extractByPath(obj, titleKey)?.toString().orEmpty().ifBlank { "Episódio $epNum" },
                            synopsis = obj.optString("synopsis"),
                            duration = obj.optString("duration"),
                            stillUrl = series.posterUrl,
                            streamUrl = streamUrl,
                        ),
                    )
                }

                if (raw.startsWith("[")) {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { addEp(it, 1, i) }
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
                                eps.optJSONObject(i)?.let { addEp(it, sNum, i) }
                            }
                        }
                    } else {
                        val arr = extractArray(raw, partner.customConfig["mappingEpisodesArray"].orEmpty().ifBlank { "episodes" })
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { addEp(it, 1, i) }
                        }
                    }
                }

                val seasons = grouped.entries.map { (sNum, eps) ->
                    SeasonItem(
                        seasonNumber = sNum,
                        name = "Temporada $sNum",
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
        val started = System.currentTimeMillis()
        val u = testUsername.orEmpty().ifBlank { secret?.technicalUsername.orEmpty() }
        val p = testPassword.orEmpty().ifBlank { secret?.technicalPassword.orEmpty() }
        val auth = authenticate(partner, secret, u, p)
        val elapsed = System.currentTimeMillis() - started
        when (auth) {
            is ProviderResult.Failure -> IntegrationTestReport(
                overallStatus = when (auth.code) {
                    ProviderErrorCode.INVALID_CREDENTIALS -> IntegrationDiagnosticStatus.INVALID_CREDENTIALS
                    ProviderErrorCode.API_INCOMPATIBLE -> IntegrationDiagnosticStatus.API_INCOMPATIBLE
                    else -> IntegrationDiagnosticStatus.CONNECTION_FAILED
                },
                summary = auth.userMessage,
                steps = listOf(IntegrationCheckStep("Endpoint de Autenticação", false, auth.code.name, auth.userMessage, elapsed)),
                totalLatencyMs = elapsed,
                technicalLog = auth.technicalDetail,
            )
            is ProviderResult.Success -> {
                val live = (fetchLiveChannels(partner, auth.data) as? ProviderResult.Success)?.data.orEmpty()
                val movies = (fetchMovies(partner, auth.data) as? ProviderResult.Success)?.data.orEmpty()
                val series = (fetchSeries(partner, auth.data) as? ProviderResult.Success)?.data.orEmpty()
                IntegrationTestReport(
                    overallStatus = IntegrationDiagnosticStatus.AUTH_WORKING,
                    summary = "API personalizada conectada: ${live.size} canais, ${movies.size} filmes, ${series.size} séries mapeados.",
                    steps = listOf(
                        IntegrationCheckStep("Autenticação REST", true, "Autenticação funcionando", "Sucesso em $elapsed ms"),
                        IntegrationCheckStep("Mapeamento JSON", true, "${live.size + movies.size + series.size} itens", "Campos extraídos conforme configuração"),
                    ),
                    channelsCount = live.size,
                    moviesCount = movies.size,
                    seriesCount = series.size,
                    totalLatencyMs = elapsed,
                )
            }
        }
    }
}
