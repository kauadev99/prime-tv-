package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.InputValidators
import com.example.core.security.LoginRateLimiter
import com.example.data.repository.UserMediaRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import com.example.domain.model.ApiType
import com.example.domain.model.AuthMethod
import com.example.domain.model.IntegrationDiagnosticStatus
import com.example.domain.model.MediaContentType
import com.example.domain.model.Partner
import com.example.domain.model.PartnerSecret
import com.example.domain.model.PartnerStatus
import com.example.domain.model.SeriesItem
import com.example.engine.HttpClientProvider
import com.example.engine.M3uPlaylistParser
import com.example.engine.PrimeProviderEngine
import com.example.engine.ProviderErrorCode
import com.example.engine.ProviderResult
import com.example.ui.login.ClientLoginScreen
import com.example.ui.login.ClientLoginUiState
import com.example.ui.theme.PrimeTvTheme
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun withMockHttp(handler: (Request) -> Response, block: suspend (PrimeProviderEngine) -> Unit) {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()
        HttpClientProvider.setTestClient(mockClient)
        try {
            val engine = PrimeProviderEngine()
            runBlocking { block(engine) }
        } finally {
            HttpClientProvider.setTestClient(null)
        }
    }

    private fun okJson(req: Request, body: String, code: Int = 200): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun okText(req: Request, body: String, code: Int = 200): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(body.toResponseBody("text/plain; charset=utf-8".toMediaType()))
            .build()

    @Test
    fun `read app_name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Prime TV +", appName)
    }

    @Test
    fun `numeric input validators filter non-digits and validate partner codes`() {
        assertEquals("123456", InputValidators.filterDigitsOnly("12a3!@#45-6b"))
        assertEquals("987", InputValidators.filterDigitsOnly("987xyz", maxLength = 3))
        assertTrue(InputValidators.isValidPartnerCode("123456"))
        assertFalse(InputValidators.isValidPartnerCode("123"))
        assertFalse(InputValidators.isDigitsOnly("12a4"))
    }

    @Test
    fun `https url validator rejects local and metadata endpoints`() {
        assertEquals(
            "https://painel.exemplo.com:8443",
            InputValidators.normalizeHttpsBaseUrl("http://painel.exemplo.com", 8443),
        )
        assertEquals("", InputValidators.normalizeHttpsBaseUrl("http://127.0.0.1", 8080))
        assertEquals("", InputValidators.normalizeHttpsBaseUrl("https://169.254.169.254"))
        assertEquals("", InputValidators.normalizeHttpsBaseUrl("https://192.168.0.10"))
    }

    @Test
    fun `login rate limiter locks after repeated failures and clears on success`() {
        val limiter = LoginRateLimiter(maxAttemptsBeforeLock = 3, baseCooldownMs = 30_000L)
        assertEquals(0, limiter.recordFailure("123456", nowMs = 1_000L))
        assertEquals(0, limiter.recordFailure("123456", nowMs = 2_000L))
        val lockSeconds = limiter.recordFailure("123456", nowMs = 3_000L)
        assertTrue("Expected cooldown after 3 failures", lockSeconds >= 30)
        assertTrue(limiter.remainingCooldownSeconds("123456", nowMs = 5_000L) > 0)

        limiter.recordSuccess("123456")
        assertEquals(0, limiter.remainingCooldownSeconds("123456", nowMs = 6_000L))
    }

    @Test
    fun `m3u parser categorizes channels movies series seasons episodes and xmltv`() {
        val sampleM3u = """
            #EXTM3U url-tvg="https://epg.example.com/guide.xml"
            #EXTINF:-1 tvg-id="espn" tvg-logo="https://cdn.example.com/espn.png" group-title="Esportes",ESPN HD
            https://stream.example.com/live/espn.m3u8
            #EXTINF:-1 group-title="Esportes",ESPN HD Duplicado
            https://stream.example.com/live/espn.m3u8
            #EXTINF:-1 group-title="Inseguro",Canal HTTP Invalido
            http://insecure.example.com/live/ch.m3u8
            #EXTINF:-1 group-title="Filmes Acao",Missao Teste
            https://stream.example.com/vod/missao.mp4
            #EXTINF:-1 group-title="Series",Serie Alpha S01E01
            https://stream.example.com/series/alpha_s01e01.mp4
            #EXTINF:-1 group-title="Series",Serie Alpha S02E01
            https://stream.example.com/series/alpha_s02e01.mp4
        """.trimIndent()

        val parsed = M3uPlaylistParser.parse(sampleM3u)
        assertEquals("https://epg.example.com/guide.xml", parsed.xmltvEpgUrl)
        assertEquals(1, parsed.liveChannels.size)
        assertEquals(1, parsed.movies.size)
        assertEquals(1, parsed.series.size)
        assertEquals("Serie Alpha", parsed.series.first().title)
        assertEquals(2, parsed.seriesEpisodes[parsed.series.first().id]?.size)
        assertEquals(1, parsed.discardedInvalidLinks)
        assertEquals(1, parsed.discardedDuplicates)
    }

    @Test
    fun `xtream codes adapter authenticates loads catalog series info formats and epg`() {
        val partner = Partner(
            id = "p_xtream",
            partnerCode = "123456",
            partnerName = "Xtream Partner",
            tradeName = "Xtream Play",
            apiType = ApiType.XTREAM_CODES.name,
            serverHost = "https://xtream.partner.test",
            port = 443,
            apiPath = "/player_api.php",
            status = PartnerStatus.ACTIVE.name,
        )
        withMockHttp({ req ->
            val url = req.url.toString()
            val action = req.url.queryParameter("action")
            when {
                action == null && req.url.queryParameter("username") == "99999" ->
                    okJson(req, """{"user_info":{"auth":1,"status":"Expired","exp_date":"1700000000"}}""")
                action == null ->
                    okJson(req, """{"user_info":{"auth":1,"status":"Active","exp_date":"1893456000","max_connections":"2","active_cons":"1","allowed_output_formats":["m3u8","ts"]}}""")
                action == "get_live_categories" ->
                    okJson(req, """[{"category_id":"10","category_name":"Abertos"}]""")
                action == "get_live_streams" ->
                    okJson(req, """[{"stream_id":101,"num":1,"name":"Prime News","category_id":"10","stream_icon":"https://cdn.test/news.png"}]""")
                action == "get_vod_streams" ->
                    okJson(req, """[{"stream_id":202,"name":"Filme X","category_id":"20","container_extension":"mp4"}]""")
                action == "get_series" ->
                    okJson(req, """[{"series_id":303,"name":"Série Beta","category_id":"30"}]""")
                action == "get_series_info" && req.url.queryParameter("series_id") == "303" ->
                    okJson(req, """{"episodes":{"1":[{"id":5001,"episode_num":1,"title":"Piloto","container_extension":"mp4","direct_source":"https://cdn.test/s1e1.mp4"}]}}""")
                action == "get_series_info" && req.url.queryParameter("series_id") == "304" ->
                    okJson(req, """{"episodes":[{"id":"5002","season":2,"episode_num":3,"title":"Episodio Array","container_extension":"mkv"}]}""")
                action == "get_short_epg" ->
                    okJson(req, """{"epg_listings":[{"id":"e1","title":"Sm9ybmFs","start":"2026-12-17 08:00:00","end":"2026-12-17 09:00:00"}]}""")
                else -> okJson(req, "[]")
            }
        }) { engine ->
            val inactivePartner = partner.copy(status = PartnerStatus.INACTIVE.name)
            val inactiveRes = engine.authenticateClient(inactivePartner, "1001", "2002")
            assertTrue(inactiveRes is ProviderResult.Failure)
            assertEquals(ProviderErrorCode.PARTNER_INACTIVE, (inactiveRes as ProviderResult.Failure).code)

            val expiredRes = engine.authenticateClient(partner, "99999", "12345")
            assertTrue(expiredRes is ProviderResult.Failure)
            assertEquals(ProviderErrorCode.INVALID_CREDENTIALS, (expiredRes as ProviderResult.Failure).code)

            val session = (engine.authenticateClient(partner, "1001", "2002") as ProviderResult.Success).data
            val channels = (engine.fetchLiveChannels(partner, session) as ProviderResult.Success).data
            assertEquals(1, channels.size)
            assertTrue(channels.first().streamUrl.contains("/live/1001/2002/101.m3u8"))

            val movies = (engine.fetchMovies(partner, session) as ProviderResult.Success).data
            assertEquals(1, movies.size)
            assertTrue(movies.first().streamUrl.endsWith("/movie/1001/2002/202.mp4"))

            val detailObj = (engine.fetchSeriesDetail(partner, session, SeriesItem(id = "303", title = "Série Beta")) as ProviderResult.Success).data
            assertEquals("https://cdn.test/s1e1.mp4", detailObj.seasons.first().episodes.first().streamUrl)

            val detailArr = (engine.fetchSeriesDetail(partner, session, SeriesItem(id = "304", title = "Array Series")) as ProviderResult.Success).data
            assertEquals(2, detailArr.seasons.first().seasonNumber)
            assertTrue(detailArr.seasons.first().episodes.first().streamUrl.endsWith("/series/1001/2002/5002.mkv"))

            val epg = (engine.fetchEpg(partner, session, "101") as ProviderResult.Success).data
            assertEquals("Jornal", epg.first().title)
        }
    }

    @Test
    fun `sigma adapter supports rest v1 and xtream bridge modes`() {
        val sigmaRest = Partner(
            id = "p_sigma",
            partnerCode = "789012",
            partnerName = "Sigma Partner",
            tradeName = "Sigma TV",
            apiType = ApiType.SIGMA.name,
            serverHost = "https://sigma.partner.test",
            port = 443,
            apiPath = "/api/v1/auth/login",
            authMethod = AuthMethod.BEARER_TOKEN.name,
            status = PartnerStatus.ACTIVE.name,
            customConfig = mapOf("sigmaMode" to "standard", "sigmaServerId" to "srv-7"),
        )
        withMockHttp({ req ->
            val path = req.url.encodedPath
            when {
                path.endsWith("/api/v1/auth/login") -> {
                    assertEquals("srv-7", req.header("X-Sigma-Server-Id"))
                    okJson(req, """{"authenticated":true,"status":"Active","data":{"token":"sig-jwt-99"}}""")
                }
                path.endsWith("/api/v1/categories") ->
                    okJson(req, """{"data":[{"id":"c1","name":"Cinema"}]}""")
                path.endsWith("/api/v1/channels") ->
                    okJson(req, """{"data":[{"id":"ch1","number":5,"name":"Sigma Sports","stream_url":"https://cdn.sigma.test/ch1.m3u8","category_id":"c1"}]}""")
                path.endsWith("/api/v1/movies") ->
                    okJson(req, """{"data":[{"id":"m1","title":"Filme Sigma","stream_url":"https://cdn.sigma.test/m1.mp4","category_id":"c1"}]}""")
                path.endsWith("/api/v1/series") ->
                    okJson(req, """{"data":[{"id":"s1","title":"Série Sigma","category_id":"c1"}]}""")
                path.endsWith("/api/v1/series/s1/episodes") ->
                    okJson(req, """{"seasons":[{"season_number":1,"episodes":[{"id":"ep1","episode_number":1,"title":"Inicio","stream_url":"https://cdn.sigma.test/s1e1.mp4"}]}]}""")
                path.endsWith("/api/v1/channels/ch1/epg") ->
                    okJson(req, """{"data":[{"id":"g1","title":"Ao Vivo Agora","start":"10:00","end":"11:00"}]}""")
                else -> okJson(req, "[]")
            }
        }) { engine ->
            val session = (engine.authenticateClient(sigmaRest, "4444", "5555") as ProviderResult.Success).data
            assertEquals("sig-jwt-99", session.authToken)
            assertEquals(1, (engine.fetchLiveChannels(sigmaRest, session, "c1") as ProviderResult.Success).data.size)
            assertEquals(1, (engine.fetchMovies(sigmaRest, session) as ProviderResult.Success).data.size)
            val detail = (engine.fetchSeriesDetail(sigmaRest, session, SeriesItem(id = "s1", title = "Série Sigma")) as ProviderResult.Success).data
            assertEquals(1, detail.seasons.first().episodes.size)
            assertEquals("Ao Vivo Agora", (engine.fetchEpg(sigmaRest, session, "ch1") as ProviderResult.Success).data.first().title)
        }
    }

    @Test
    fun `stalker ministra and mag adapters authenticate resolve create_link and load series and epg`() {
        val ministraPartner = Partner(
            id = "p_ministra",
            partnerCode = "334455",
            partnerName = "Ministra Partner",
            tradeName = "Ministra TV",
            apiType = ApiType.MINISTRA_TV.name,
            serverHost = "https://ministra.partner.test",
            port = 443,
            apiPath = "/stalker_portal/server/load.php",
            status = PartnerStatus.ACTIVE.name,
        )
        val magPartner = ministraPartner.copy(
            id = "p_mag",
            partnerCode = "667788",
            apiType = ApiType.MAG_PORTAL.name,
            apiPath = "/portal.php",
        )
        withMockHttp({ req ->
            val type = req.url.queryParameter("type")
            val action = req.url.queryParameter("action")
            when {
                type == "stb" && action == "handshake" ->
                    okJson(req, """{"js":{"token":"stb-token-abc"}}""")
                type == "stb" && action == "do_auth" ->
                    okJson(req, """{"js":true}""")
                type == "stb" && action == "get_profile" ->
                    okJson(req, """{"js":{"id":"99","status":"1"}}""")
                type == "itv" && action == "get_all_channels" ->
                    okJson(req, """{"js":{"data":[{"id":"77","number":"12","name":"Canal STB","cmd":"ffmpeg http://origin/ch77"}]}}""")
                type == "itv" && action == "create_link" ->
                    okJson(req, """{"js":{"cmd":"https://edge.stb.test/live/77.m3u8"}}""")
                type == "itv" && action == "get_short_epg" ->
                    okJson(req, """{"js":[{"id":"epg1","name":"Programa STB","descr":"Descricao","time":"2026-12-17 12:00:00","time_to":"2026-12-17 13:00:00"}]}""")
                type == "vod" && action == "get_ordered_list" ->
                    okJson(req, """{"js":{"data":[{"id":"vod88","name":"Filme STB","cmd":"https://edge.stb.test/vod88.mp4"}]}}""")
                type == "series" && action == "get_ordered_list" && req.url.queryParameter("movie_id") == null ->
                    okJson(req, """{"js":{"data":[{"id":"ser99","name":"Série STB","description":"Sinopse"}]}}""")
                type == "series" && action == "get_ordered_list" && req.url.queryParameter("movie_id") == "ser99" ->
                    okJson(req, """{"js":{"data":[{"id":"ep991","name":"Ep 1","season_id":"1","cmd":"ffmpeg /series/991.mp4"}]}}""")
                type == "vod" && action == "create_link" ->
                    okJson(req, """{"js":{"cmd":"https://edge.stb.test/series/991.mp4"}}""")
                else -> okJson(req, """{"js":{}}""")
            }
        }) { engine ->
            val session = (engine.authenticateClient(ministraPartner, "123456", "654321") as ProviderResult.Success).data
            assertEquals("stb-token-abc", session.authToken)

            val channels = (engine.fetchLiveChannels(ministraPartner, session) as ProviderResult.Success).data
            assertTrue(channels.first().streamUrl.startsWith("stalker-cmd://"))
            val resolved = engine.resolveStreamUrl(ministraPartner, session, MediaContentType.LIVE, channels.first().streamUrl)
            assertEquals("https://edge.stb.test/live/77.m3u8", resolved)

            val epg = (engine.fetchEpg(ministraPartner, session, "77") as ProviderResult.Success).data
            assertEquals("Programa STB", epg.first().title)

            val series = (engine.fetchSeries(ministraPartner, session) as ProviderResult.Success).data
            assertEquals(1, series.size)
            val detail = (engine.fetchSeriesDetail(ministraPartner, session, series.first()) as ProviderResult.Success).data
            val resolvedEp = engine.resolveStreamUrl(ministraPartner, session, MediaContentType.EPISODE, detail.seasons.first().episodes.first().streamUrl)
            assertEquals("https://edge.stb.test/series/991.mp4", resolvedEp)

            val magSession = (engine.authenticateClient(magPartner, "123456", "654321") as ProviderResult.Success).data
            assertEquals(ApiType.MAG_PORTAL, magSession.apiType)
        }
    }

    @Test
    fun `m3u8 and custom rest adapters load playlists and custom json schemas`() {
        val m3uPartner = Partner(
            id = "p_m3u8",
            partnerCode = "456789",
            partnerName = "M3U8 Partner",
            tradeName = "HLS Plus",
            apiType = ApiType.M3U8.name,
            serverHost = "https://hls.partner.test",
            port = 443,
            apiPath = "/playlist.m3u8",
            status = PartnerStatus.ACTIVE.name,
        )
        val customPartner = Partner(
            id = "p_custom",
            partnerCode = "987654",
            partnerName = "Custom API",
            tradeName = "Proprietary Plus",
            apiType = ApiType.PROPRIETARY.name,
            serverHost = "https://custom.partner.test",
            port = 443,
            apiPath = "/api/auth",
            authMethod = AuthMethod.HEADER_API_KEY.name,
            status = PartnerStatus.ACTIVE.name,
            customConfig = mapOf(
                "mappingTokenPath" to "auth.token",
                "mappingStreamsArray" to "payload.items",
                "mappingStreamUrl" to "media.hls",
            ),
        )
        withMockHttp({ req ->
            when (req.url.encodedPath) {
                "/playlist.m3u8" -> okText(
                    req,
                    """
                    #EXTM3U
                    #EXTINF:-1 group-title="Canais",Canal HLS
                    https://hls.partner.test/live/1.m3u8
                    #EXTINF:-1 group-title="Series",Drama S01E02
                    https://hls.partner.test/series/ep2.mp4
                    """.trimIndent(),
                )
                "/api/auth" -> okJson(req, """{"auth":{"token":"prop-key-1"}}""")
                "/api/live" -> okJson(req, """{"payload":{"items":[{"id":"10","name":"Prop Channel","media":{"hls":"https://custom.partner.test/ch10.m3u8"}}]}}""")
                "/api/series" -> okJson(req, """{"data":[{"id":"s5","title":"Prop Series"}]}""")
                "/api/series/s5" -> okJson(req, """{"seasons":[{"season":1,"episodes":[{"id":"e1","episode":1,"title":"Ep 1","media":{"hls":"https://custom.partner.test/s5e1.mp4"}}]}]}""")
                else -> okJson(req, """{"data":[]}""")
            }
        }) { engine ->
            val m3uSession = (engine.authenticateClient(m3uPartner, "111", "222") as ProviderResult.Success).data
            val m3uSeries = (engine.fetchSeries(m3uPartner, m3uSession) as ProviderResult.Success).data
            val m3uDetail = (engine.fetchSeriesDetail(m3uPartner, m3uSession, m3uSeries.first()) as ProviderResult.Success).data
            assertEquals("https://hls.partner.test/series/ep2.mp4", m3uDetail.seasons.first().episodes.first().streamUrl)

            val propSession = (engine.adapterFor(ApiType.PROPRIETARY).authenticate(customPartner, PartnerSecret(partnerId = "p_custom", authToken = "init"), "111", "222") as ProviderResult.Success).data
            assertEquals("prop-key-1", propSession.authToken)
            val propChannels = (engine.fetchLiveChannels(customPartner, propSession) as ProviderResult.Success).data
            assertEquals("Prop Channel", propChannels.first().name)
            val report = engine.testPartnerIntegration(customPartner, PartnerSecret(partnerId = "p_custom", authToken = "init"), "111", "222")
            assertEquals(IntegrationDiagnosticStatus.AUTH_WORKING, report.overallStatus)
        }
    }

    @Test
    fun `client login screen renders exact numeric fields placeholders CONECTAR button and filters non-digits`() {
        var latestPartnerCode = ""
        var latestUsername = ""
        var latestPassword = ""

        composeRule.setContent {
            PrimeTvTheme {
                var state by remember {
                    mutableStateOf(ClientLoginUiState(isRestoringSession = false, isAdminUser = false))
                }
                ClientLoginScreen(
                    uiState = state,
                    onPartnerCodeChange = { raw ->
                        val filtered = InputValidators.filterDigitsOnly(raw, maxLength = 12)
                        latestPartnerCode = filtered
                        state = state.copy(partnerCode = filtered)
                    },
                    onUsernameChange = { raw ->
                        val filtered = InputValidators.filterDigitsOnly(raw, maxLength = 24)
                        latestUsername = filtered
                        state = state.copy(username = filtered)
                    },
                    onPasswordChange = { raw ->
                        val filtered = InputValidators.filterDigitsOnly(raw, maxLength = 24)
                        latestPassword = filtered
                        state = state.copy(password = filtered)
                    },
                    onTogglePasswordVisibility = {
                        state = state.copy(passwordVisible = !state.passwordVisible)
                    },
                    onSubmit = {},
                    onOpenAdminPanel = {},
                )
            }
        }

        composeRule.onNodeWithText("Código do Parceiro").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Usuário").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Senha").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("CONECTAR").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_password_visibility").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("login_submit_button").performScrollTo().assertIsDisplayed()

        // Focus each field to verify its placeholder, then enter letters/symbols/digits to verify numeric filtering
        composeRule.onNodeWithTag("partner_code_input").performScrollTo().performClick()
        composeRule.onNodeWithText("Digite o código do parceiro.", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("partner_code_input").performTextInput("12a34@b56")

        composeRule.onNodeWithTag("client_username_input").performScrollTo().performClick()
        composeRule.onNodeWithText("Digite seu usuário.", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("client_username_input").performTextInput("98xy76")

        composeRule.onNodeWithTag("client_password_input").performScrollTo().performClick()
        composeRule.onNodeWithText("Digite sua senha.", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("client_password_input").performTextInput("43!@#21")
        composeRule.waitForIdle()

        assertEquals("123456", latestPartnerCode)
        assertEquals("9876", latestUsername)
        assertEquals("4321", latestPassword)
        composeRule.onNodeWithTag("partner_code_input").assertTextContains("123456")
    }

    @Test
    fun `client favorites and history persist locally with partner isolation and zero google auth`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        Firebase.auth.signOut()

        val repo = UserMediaRepository(context)
        val clientAScope = "client_${InputValidators.sha256Hex("123456:1001").take(16)}"
        val clientBScope = "client_${InputValidators.sha256Hex("789012:1001").take(16)}"

        repo.toggleFavorite(
            userId = clientAScope,
            partnerCode = "123456",
            accountNumber = "1001",
            contentId = "ch_a",
            contentType = "LIVE",
            title = "Canal Parceiro A",
            posterUrl = "",
            categoryName = "Esportes",
            streamUrl = "https://cdn-a.test/live/ch_a.m3u8",
            currentlyFavorite = false,
        )

        val favsA = repo.observeFavorites(clientAScope, "123456", "1001").first()
        val favsB = repo.observeFavorites(clientBScope, "789012", "1001").first()

        assertEquals(1, favsA.size)
        assertEquals("Canal Parceiro A", favsA.first().title)
        assertTrue("Partner B must remain completely isolated", favsB.isEmpty())
    }
}
