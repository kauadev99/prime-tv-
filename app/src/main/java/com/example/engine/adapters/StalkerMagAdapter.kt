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
import com.example.engine.ProviderAdapter
import com.example.engine.ProviderErrorCode
import com.example.engine.ProviderResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Adaptador independente para Stalker Middleware, Ministra TV Platform e MAG Portal.
 * - Stalker / MAG: handshake STB + get_profile + create_link para comandos de stream.
 * - Ministra TV: suporta também do_auth (credenciais numéricas) quando configurado ou exigido pelo portal.
 * - Suporta Live, EPG, VOD, Séries/Episódios e resolução de links via action=create_link.
 */
class StalkerMagAdapter : ProviderAdapter {
    override val supportedApiTypes = setOf(
        ApiType.STALKER_MIDDLEWARE,
        ApiType.MINISTRA_TV,
        ApiType.MAG_PORTAL,
    )

    private fun resolvePortalUrl(partner: Partner): String {
        val base = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt())
        if (base.isEmpty()) return ""
        val defaultPath = if (partner.apiTypeEnum == ApiType.MAG_PORTAL) {
            "/portal.php"
        } else {
            "/stalker_portal/server/load.php"
        }
        val path = partner.apiPath.ifBlank { defaultPath }
            .let { if (it.startsWith("/")) it else "/$it" }
        return if (base.endsWith(path, ignoreCase = true)) base else "$base$path"
    }

    private fun buildStbMac(partner: Partner, numericUser: String): String {
        val prefix = partner.customConfig["stalkerMacPrefix"]?.takeIf { it.isNotBlank() } ?: "00:1A:79:"
        val hexTail = InputValidators.sha256Hex(numericUser).take(6).uppercase()
        val formattedTail = "${hexTail.substring(0, 2)}:${hexTail.substring(2, 4)}:${hexTail.substring(4, 6)}"
        return if (prefix.endsWith(":")) "$prefix$formattedTail" else "$prefix:$formattedTail"
    }

    private fun stbHeaders(partner: Partner, mac: String, token: String = ""): Map<String, String> {
        val model = when (partner.apiTypeEnum) {
            ApiType.MINISTRA_TV -> "Model: MAG420; Link: Ethernet"
            ApiType.MAG_PORTAL -> "Model: MAG254; Link: Ethernet"
            else -> "Model: MAG250; Link: Ethernet"
        }
        val map = mutableMapOf(
            "User-Agent" to "Mozilla/5.0 (QtEmbedded; U; Linux; C) MAG200",
            "X-User-Agent" to model,
            "Cookie" to "mac=${URLEncoder.encode(mac, "UTF-8")}; stb_lang=pt; timezone=America/Sao_Paulo",
        )
        if (token.isNotBlank()) {
            map["Authorization"] = "Bearer $token"
        }
        return map
    }

    override suspend fun authenticate(
        partner: Partner,
        secret: PartnerSecret?,
        username: String,
        password: String,
    ): ProviderResult<ProviderSession> = withContext(Dispatchers.IO) {
        val portalUrl = resolvePortalUrl(partner)
        if (portalUrl.isEmpty()) {
            return@withContext ProviderResult.Failure(ProviderErrorCode.HTTPS_REQUIRED, "Portal Stalker/MAG requer URL HTTPS válida.")
        }
        val mac = buildStbMac(partner, username)
        val handshakeUrl = "$portalUrl?type=stb&action=handshake&token=&JsHttpRequest=1-xml"

        return@withContext try {
            HttpClientProvider.executeGet(handshakeUrl, stbHeaders(partner, mac)).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.CONNECTION_FAILED,
                        "Portal ${partner.apiTypeEnum.displayName} retornou HTTP ${resp.code}.",
                    )
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val js = json.optJSONObject("js")
                    ?: return@withContext ProviderResult.Failure(
                        ProviderErrorCode.API_INCOMPATIBLE,
                        "Resposta de handshake incompatível com Stalker/Ministra/MAG.",
                    )
                var token = js.optString("token")
                if (token.isBlank()) {
                    return@withContext ProviderResult.Failure(
                        ProviderErrorCode.INVALID_CREDENTIALS,
                        "Falha na autorização STB/MAC no portal do fornecedor.",
                    )
                }

                // Ministra TV / Stalker credential auth (do_auth) when configured or required
                val useLoginAuth = partner.apiTypeEnum == ApiType.MINISTRA_TV ||
                    partner.customConfig["stalkerAuthMode"].equals("do_auth", ignoreCase = true)
                if (useLoginAuth && username.isNotBlank() && password.isNotBlank()) {
                    val u = URLEncoder.encode(username, "UTF-8")
                    val p = URLEncoder.encode(password, "UTF-8")
                    val doAuthUrl = "$portalUrl?type=stb&action=do_auth&login=$u&password=$p&JsHttpRequest=1-xml"
                    HttpClientProvider.executeGet(doAuthUrl, stbHeaders(partner, mac, token)).use { authResp ->
                        if (authResp.isSuccessful) {
                            val authBody = authResp.body?.string().orEmpty()
                            if (authBody.trim().startsWith("{")) {
                                val aJson = JSONObject(authBody)
                                val jsVal = aJson.opt("js")
                                if (jsVal == false) {
                                    return@withContext ProviderResult.Failure(
                                        ProviderErrorCode.INVALID_CREDENTIALS,
                                        "Usuário ou senha recusados pelo portal ${partner.apiTypeEnum.displayName}.",
                                    )
                                }
                                aJson.optJSONObject("js")?.optString("token")?.takeIf { it.isNotBlank() }?.let {
                                    token = it
                                }
                            }
                        }
                    }
                }

                val profileUrl = "$portalUrl?type=stb&action=get_profile&hd=1&JsHttpRequest=1-xml"
                var accountStatus = "Ativo (MAC $mac)"
                HttpClientProvider.executeGet(profileUrl, stbHeaders(partner, mac, token)).use { profResp ->
                    if (profResp.isSuccessful) {
                        val pJson = JSONObject(profResp.body?.string().orEmpty()).optJSONObject("js")
                        val statusInt = pJson?.optInt("status", 1) ?: 1
                        if (statusInt == 0) {
                            return@withContext ProviderResult.Failure(
                                ProviderErrorCode.INVALID_CREDENTIALS,
                                "Dispositivo/conta bloqueada no portal Stalker/MAG.",
                            )
                        }
                        val name = pJson?.optString("name", "").orEmpty()
                        if (name.isNotBlank()) accountStatus = name
                    }
                }

                ProviderResult.Success(
                    ProviderSession(
                        partnerId = partner.id,
                        partnerCode = partner.partnerCode,
                        partnerName = partner.tradeName.ifBlank { partner.partnerName },
                        apiType = partner.apiTypeEnum,
                        accountNumber = username,
                        accountStatus = accountStatus,
                        authToken = token,
                        resolvedBaseUrl = InputValidators.normalizeHttpsBaseUrl(partner.serverHost, partner.port.toInt()),
                    ),
                )
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao conectar ao portal Stalker/MAG.", e.message.orEmpty())
        }
    }

    override suspend fun fetchCategories(
        partner: Partner,
        session: ProviderSession,
        type: MediaContentType,
    ): ProviderResult<List<MediaCategory>> = withContext(Dispatchers.IO) {
        val portalUrl = resolvePortalUrl(partner)
        val mac = buildStbMac(partner, session.accountNumber)
        val query = when (type) {
            MediaContentType.LIVE -> "type=itv&action=get_genres&JsHttpRequest=1-xml"
            MediaContentType.MOVIE -> "type=vod&action=get_categories&JsHttpRequest=1-xml"
            MediaContentType.SERIES, MediaContentType.EPISODE -> "type=series&action=get_categories&JsHttpRequest=1-xml"
        }
        return@withContext try {
            HttpClientProvider.executeGet("$portalUrl?$query", stbHeaders(partner, mac, session.authToken)).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("js")
                    ?: return@withContext ProviderResult.Success(emptyList())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val title = obj.optString("title").ifBlank { obj.optString("name", "Geral") }
                        if (id.isNotBlank()) add(MediaCategory(id, title, type))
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
        val portalUrl = resolvePortalUrl(partner)
        val mac = buildStbMac(partner, session.accountNumber)
        val url = "$portalUrl?type=itv&action=get_all_channels&JsHttpRequest=1-xml"
        return@withContext try {
            HttpClientProvider.executeGet(url, stbHeaders(partner, mac, session.authToken)).use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResult.Failure(ProviderErrorCode.CONNECTION_FAILED, "Erro ao obter canais Stalker/MAG.")
                }
                val dataArr = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("js")?.optJSONArray("data")
                    ?: return@withContext ProviderResult.Success(emptyList())
                val list = buildList {
                    for (i in 0 until dataArr.length()) {
                        val obj = dataArr.optJSONObject(i) ?: continue
                        val genreId = obj.optString("tv_genre_id", "all")
                        if (!categoryId.isNullOrBlank() && categoryId != "all" && genreId != categoryId) continue
                        val rawCmd = obj.optString("cmd", "").trim()
                        if (rawCmd.isBlank()) continue
                        val cleanDirect = rawCmd.removePrefix("ffmpeg ").removePrefix("auto ").trim()
                        val finalCmd = if (InputValidators.isValidHttpsUrl(cleanDirect)) cleanDirect else "stalker-cmd://$rawCmd"
                        add(
                            LiveChannel(
                                id = obj.optString("id", "$i"),
                                number = obj.optInt("number", i + 1),
                                name = obj.optString("name", "Canal $i"),
                                streamUrl = finalCmd,
                                logoUrl = obj.optString("logo", "").takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty(),
                                categoryId = genreId,
                            ),
                        )
                    }
                }
                ProviderResult.Success(list)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(ProviderErrorCode.DATA_UNAVAILABLE, "Falha ao carregar canais Stalker/MAG.", e.message.orEmpty())
        }
    }

    override suspend fun fetchEpg(partner: Partner, session: ProviderSession, channelId: String): ProviderResult<List<EpgProgram>> = withContext(Dispatchers.IO) {
        val portalUrl = resolvePortalUrl(partner)
        val mac = buildStbMac(partner, session.accountNumber)
        val url = "$portalUrl?type=itv&action=get_short_epg&ch_id=${URLEncoder.encode(channelId, "UTF-8")}&size=10&JsHttpRequest=1-xml"
        return@withContext try {
            HttpClientProvider.executeGet(url, stbHeaders(partner, mac, session.authToken)).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("js")
                    ?: return@withContext ProviderResult.Success(emptyList())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val startStr = obj.optString("time", obj.optString("t_time", ""))
                        val stopStr = obj.optString("time_to", obj.optString("t_time_to", ""))
                        add(
                            EpgProgram(
                                id = obj.optString("id", "$channelId-$i"),
                                channelId = channelId,
                                title = obj.optString("name", "Programação"),
                                description = obj.optString("descr", ""),
                                startTimeMs = obj.optLong("start_timestamp", 0L) * 1000L,
                                endTimeMs = obj.optLong("stop_timestamp", 0L) * 1000L,
                                startLabel = startStr.substringAfter(' ').take(5),
                                endLabel = stopStr.substringAfter(' ').take(5),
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
        val portalUrl = resolvePortalUrl(partner)
        val mac = buildStbMac(partner, session.accountNumber)
        val catParam = if (!categoryId.isNullOrBlank() && categoryId != "all") "&category=${URLEncoder.encode(categoryId, "UTF-8")}" else ""
        val url = "$portalUrl?type=vod&action=get_ordered_list&p=1$catParam&JsHttpRequest=1-xml"
        return@withContext try {
            HttpClientProvider.executeGet(url, stbHeaders(partner, mac, session.authToken)).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val dataArr = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("js")?.optJSONArray("data")
                    ?: return@withContext ProviderResult.Success(emptyList())
                val list = buildList {
                    for (i in 0 until dataArr.length()) {
                        val obj = dataArr.optJSONObject(i) ?: continue
                        val rawCmd = obj.optString("cmd", "").trim()
                        if (rawCmd.isBlank()) continue
                        val cleanDirect = rawCmd.removePrefix("ffmpeg ").removePrefix("auto ").trim()
                        val finalCmd = if (InputValidators.isValidHttpsUrl(cleanDirect)) cleanDirect else "stalker-cmd://$rawCmd"
                        add(
                            MovieItem(
                                id = obj.optString("id", "$i"),
                                title = obj.optString("name", "Filme"),
                                posterUrl = obj.optString("screenshot_uri", "").takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty(),
                                synopsis = obj.optString("description", ""),
                                year = obj.optString("year", ""),
                                categoryId = obj.optString("category_id", "all"),
                                streamUrl = finalCmd,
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

    override suspend fun fetchSeries(partner: Partner, session: ProviderSession, categoryId: String?): ProviderResult<List<SeriesItem>> = withContext(Dispatchers.IO) {
        val portalUrl = resolvePortalUrl(partner)
        val mac = buildStbMac(partner, session.accountNumber)
        val catParam = if (!categoryId.isNullOrBlank() && categoryId != "all") "&category=${URLEncoder.encode(categoryId, "UTF-8")}" else ""
        val url = "$portalUrl?type=series&action=get_ordered_list&p=1$catParam&JsHttpRequest=1-xml"
        return@withContext try {
            HttpClientProvider.executeGet(url, stbHeaders(partner, mac, session.authToken)).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(emptyList())
                val dataArr = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("js")?.optJSONArray("data")
                    ?: return@withContext ProviderResult.Success(emptyList())
                val list = buildList {
                    for (i in 0 until dataArr.length()) {
                        val obj = dataArr.optJSONObject(i) ?: continue
                        add(
                            SeriesItem(
                                id = obj.optString("id", "$i"),
                                title = obj.optString("name", "Série"),
                                posterUrl = obj.optString("screenshot_uri", "").takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty(),
                                synopsis = obj.optString("description", ""),
                                year = obj.optString("year", ""),
                                categoryId = obj.optString("category_id", "all"),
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

    override suspend fun fetchSeriesDetail(partner: Partner, session: ProviderSession, series: SeriesItem): ProviderResult<SeriesDetail> = withContext(Dispatchers.IO) {
        val portalUrl = resolvePortalUrl(partner)
        val mac = buildStbMac(partner, session.accountNumber)
        val url = "$portalUrl?type=series&action=get_ordered_list&movie_id=${URLEncoder.encode(series.id, "UTF-8")}&p=1&JsHttpRequest=1-xml"
        return@withContext try {
            HttpClientProvider.executeGet(url, stbHeaders(partner, mac, session.authToken)).use { resp ->
                if (!resp.isSuccessful) return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))
                val dataArr = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("js")?.optJSONArray("data")
                    ?: return@withContext ProviderResult.Success(SeriesDetail(series, emptyList()))
                val seasons = mutableListOf<SeasonItem>()
                val flatBySeason = sortedMapOf<Int, MutableList<EpisodeItem>>()
                for (i in 0 until dataArr.length()) {
                    val sObj = dataArr.optJSONObject(i) ?: continue
                    val seasonNum = sObj.optInt("season_number", sObj.optInt("season_id", 1)).coerceAtLeast(1)
                    val epArr = sObj.optJSONArray("series")
                    if (epArr != null) {
                        val episodes = buildList {
                            for (j in 0 until epArr.length()) {
                                val epNum = epArr.optInt(j, j + 1)
                                val rawCmd = sObj.optString("cmd", "").trim()
                                val cleanDirect = rawCmd.removePrefix("ffmpeg ").removePrefix("auto ").trim()
                                val cmdUrl = if (InputValidators.isValidHttpsUrl(cleanDirect)) cleanDirect else "stalker-cmd://$rawCmd"
                                add(
                                    EpisodeItem(
                                        id = "${series.id}_s${seasonNum}_e$epNum",
                                        episodeNumber = epNum,
                                        seasonNumber = seasonNum,
                                        title = "Episódio $epNum",
                                        streamUrl = cmdUrl,
                                    ),
                                )
                            }
                        }
                        if (episodes.isNotEmpty()) {
                            seasons.add(SeasonItem(seasonNum, sObj.optString("name", "Temporada $seasonNum"), episodes))
                        }
                    } else {
                        val rawCmd = sObj.optString("cmd", "").trim()
                        if (rawCmd.isBlank()) continue
                        val cleanDirect = rawCmd.removePrefix("ffmpeg ").removePrefix("auto ").trim()
                        val cmdUrl = if (InputValidators.isValidHttpsUrl(cleanDirect)) cleanDirect else "stalker-cmd://$rawCmd"
                        val epNum = sObj.optInt("series_number", sObj.optInt("episode_num", i + 1))
                        flatBySeason.getOrPut(seasonNum) { mutableListOf() }.add(
                            EpisodeItem(
                                id = sObj.optString("id", "${series.id}_s${seasonNum}_e$epNum"),
                                episodeNumber = epNum,
                                seasonNumber = seasonNum,
                                title = sObj.optString("name", "Episódio $epNum"),
                                streamUrl = cmdUrl,
                            ),
                        )
                    }
                }
                flatBySeason.entries.forEach { (sNum, eps) ->
                    seasons.add(SeasonItem(sNum, "Temporada $sNum", eps.sortedBy { it.episodeNumber }))
                }
                ProviderResult.Success(SeriesDetail(series, seasons.sortedBy { it.seasonNumber }))
            }
        } catch (_: Exception) {
            ProviderResult.Success(SeriesDetail(series, emptyList()))
        }
    }

    override suspend fun resolveStreamUrl(
        partner: Partner,
        session: ProviderSession,
        contentType: MediaContentType,
        rawUrlOrCmd: String,
    ): String = withContext(Dispatchers.IO) {
        if (!rawUrlOrCmd.startsWith("stalker-cmd://")) return@withContext rawUrlOrCmd
        val rawCmd = rawUrlOrCmd.removePrefix("stalker-cmd://")
        val portalUrl = resolvePortalUrl(partner)
        if (portalUrl.isEmpty()) return@withContext ""
        val mac = buildStbMac(partner, session.accountNumber)
        val stalkerType = when (contentType) {
            MediaContentType.LIVE -> "itv"
            MediaContentType.MOVIE -> "vod"
            MediaContentType.SERIES, MediaContentType.EPISODE -> "vod"
        }
        val linkUrl = "$portalUrl?type=$stalkerType&action=create_link&cmd=${URLEncoder.encode(rawCmd, "UTF-8")}&JsHttpRequest=1-xml"
        return@withContext try {
            HttpClientProvider.executeGet(linkUrl, stbHeaders(partner, mac, session.authToken)).use { resp ->
                if (!resp.isSuccessful) return@withContext ""
                val cmdResult = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("js")
                    ?.optString("cmd", "")
                    .orEmpty()
                    .removePrefix("ffmpeg ")
                    .removePrefix("auto ")
                    .trim()
                if (InputValidators.isValidHttpsUrl(cmdResult)) cmdResult else ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    override suspend fun testIntegration(
        partner: Partner,
        secret: PartnerSecret?,
        testUsername: String?,
        testPassword: String?,
    ): IntegrationTestReport = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val steps = mutableListOf<IntegrationCheckStep>()
        val u = testUsername.orEmpty().ifBlank { "1001" }
        val p = testPassword.orEmpty().ifBlank { "1001" }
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
                steps = listOf(IntegrationCheckStep("Handshake ${partner.apiTypeEnum.displayName}", false, auth.code.name, auth.userMessage, elapsed)),
                totalLatencyMs = elapsed,
                technicalLog = auth.technicalDetail,
            )
            is ProviderResult.Success -> {
                val live = (fetchLiveChannels(partner, auth.data) as? ProviderResult.Success)?.data.orEmpty()
                val movies = (fetchMovies(partner, auth.data) as? ProviderResult.Success)?.data.orEmpty()
                val series = (fetchSeries(partner, auth.data) as? ProviderResult.Success)?.data.orEmpty()
                val epgOk = if (live.isNotEmpty()) {
                    (fetchEpg(partner, auth.data, live.first().id) as? ProviderResult.Success)?.data?.isNotEmpty() == true
                } else false
                steps.add(IntegrationCheckStep("Handshake STB & Perfil", true, "Autenticação funcionando", "Token obtido com sucesso", elapsed))
                steps.add(IntegrationCheckStep("Canais / VOD / Séries", live.isNotEmpty() || movies.isNotEmpty() || series.isNotEmpty(), "${live.size} canais, ${movies.size} filmes, ${series.size} séries", "Carregados do portal"))
                IntegrationTestReport(
                    overallStatus = if (live.isNotEmpty() || movies.isNotEmpty()) IntegrationDiagnosticStatus.AUTH_WORKING else IntegrationDiagnosticStatus.PARTIALLY_FUNCTIONAL,
                    summary = "Portal ${partner.apiTypeEnum.displayName} conectado (${live.size} canais, ${movies.size} filmes, ${series.size} séries).",
                    steps = steps,
                    channelsCount = live.size,
                    moviesCount = movies.size,
                    seriesCount = series.size,
                    epgAvailable = epgOk,
                    totalLatencyMs = System.currentTimeMillis() - started,
                )
            }
        }
    }
}
