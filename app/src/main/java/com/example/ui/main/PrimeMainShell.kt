package com.example.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.security.InputValidators
import com.example.domain.model.EpisodeItem
import com.example.domain.model.LiveChannel
import com.example.domain.model.MediaContentType
import com.example.domain.model.MovieItem
import com.example.domain.model.SeriesItem
import kotlinx.coroutines.launch
import com.example.ui.favorites.FavoritesAndHistoryScreen
import com.example.ui.home.HomeScreen
import com.example.ui.livetv.LiveTvScreen
import com.example.ui.movies.MoviesScreen
import com.example.ui.player.PlaybackRequest
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.series.SeriesDetailScreen
import com.example.ui.series.SeriesScreen
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary
import com.example.ui.theme.PrimeTvLogo

private data class PrimeNavTab(
    val id: String,
    val label: String,
    val icon: ImageVector,
)

private val mainTabs = listOf(
    PrimeNavTab("home", "Início", Icons.Rounded.Home),
    PrimeNavTab("live", "TV ao Vivo", Icons.Rounded.LiveTv),
    PrimeNavTab("movies", "Filmes", Icons.Rounded.Movie),
    PrimeNavTab("series", "Séries", Icons.Rounded.Tv),
    PrimeNavTab("favorites", "Favoritos", Icons.Rounded.Favorite),
    PrimeNavTab("profile", "Perfil", Icons.Rounded.Person),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrimeMainShell(
    viewModel: MediaCatalogViewModel,
    widthSizeClass: WindowWidthSizeClass,
    onOpenAdminPanel: () -> Unit,
    onLogoutClient: () -> Unit,
) {
    val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf("home") }
    var activePlayback by remember { mutableStateOf<PlaybackRequest?>(null) }
    var activeSeriesEpisodeList by remember { mutableStateOf<List<EpisodeItem>>(emptyList()) }
    var showingSeriesDetail by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(catalogState.statusBanner) {
        val msg = catalogState.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    fun launchPlayback(mediaType: MediaContentType, request: PlaybackRequest) {
        if (InputValidators.isValidHttpsUrl(request.streamUrl)) {
            activePlayback = request
        } else {
            coroutineScope.launch {
                val resolved = viewModel.resolvePlaybackUrl(mediaType, request.streamUrl)
                if (InputValidators.isValidHttpsUrl(resolved)) {
                    activePlayback = request.copy(streamUrl = resolved)
                } else {
                    snackbarHostState.showSnackbar("Não foi possível obter link HTTPS reproduzível para este conteúdo.")
                }
            }
        }
    }

    fun playChannel(ch: LiveChannel) {
        launchPlayback(
            MediaContentType.LIVE,
            PlaybackRequest(
                contentId = ch.id,
                contentType = "LIVE",
                title = ch.name,
                subtitle = ch.categoryName,
                posterUrl = ch.logoUrl,
                streamUrl = ch.streamUrl,
                isLive = true,
            ),
        )
    }

    fun playMovie(movie: MovieItem, resumeMs: Long) {
        launchPlayback(
            MediaContentType.MOVIE,
            PlaybackRequest(
                contentId = movie.id,
                contentType = "MOVIE",
                title = movie.title,
                subtitle = listOfNotNull(movie.year.takeIf { it.isNotBlank() }, movie.genre.takeIf { it.isNotBlank() }).joinToString(" • "),
                posterUrl = movie.posterUrl,
                streamUrl = movie.streamUrl,
                resumePositionMs = resumeMs,
                isLive = false,
            ),
        )
    }

    fun playEpisode(series: SeriesItem, ep: EpisodeItem, seasonEpisodes: List<EpisodeItem>, resumeMs: Long = 0L) {
        activeSeriesEpisodeList = seasonEpisodes
        val idx = seasonEpisodes.indexOfFirst { it.id == ep.id }
        val next = if (idx >= 0 && idx + 1 < seasonEpisodes.size) seasonEpisodes[idx + 1] else null
        launchPlayback(
            MediaContentType.EPISODE,
            PlaybackRequest(
                contentId = ep.id,
                contentType = "EPISODE",
                title = series.title,
                subtitle = "T${ep.seasonNumber} • E${ep.episodeNumber} — ${ep.title}",
                posterUrl = ep.stillUrl.ifBlank { series.posterUrl },
                streamUrl = ep.streamUrl,
                resumePositionMs = resumeMs,
                isLive = false,
                seriesId = series.id,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                nextEpisode = next,
            ),
        )
    }

    // Fullscreen Video Player
    val playback = activePlayback
    if (playback != null) {
        VideoPlayerScreen(
            request = playback,
            liveChannels = catalogState.liveChannels,
            settings = userSettings,
            onSwitchChannel = { ch -> playChannel(ch) },
            onPlayNextEpisode = { nextEp ->
                val series = catalogState.selectedSeriesDetail?.series ?: SeriesItem(id = playback.seriesId, title = playback.title)
                playEpisode(series, nextEp, activeSeriesEpisodeList)
            },
            onSaveProgress = { posMs, durMs ->
                viewModel.recordPlaybackProgress(
                    contentId = playback.contentId,
                    contentType = playback.contentType,
                    title = playback.title,
                    subtitle = playback.subtitle,
                    posterUrl = playback.posterUrl,
                    streamUrl = playback.streamUrl,
                    seriesId = playback.seriesId,
                    seasonNumber = playback.seasonNumber,
                    episodeNumber = playback.episodeNumber,
                    positionMs = posMs,
                    durationMs = durMs,
                )
            },
            onClose = { activePlayback = null },
        )
        return
    }

    // Series Detail subscreen
    if (showingSeriesDetail) {
        BackHandler { showingSeriesDetail = false }
        val detail = catalogState.selectedSeriesDetail
        if (detail != null) {
            SeriesDetailScreen(
                detail = detail,
                isLoading = catalogState.isLoadingSeriesDetail,
                favorites = favorites,
                onBack = { showingSeriesDetail = false },
                onToggleFavorite = { series, currentlyFav ->
                    viewModel.toggleFavorite(
                        contentId = series.id,
                        contentType = "SERIES",
                        title = series.title,
                        posterUrl = series.posterUrl,
                        categoryName = series.categoryName,
                        streamUrl = "",
                    )
                },
                onPlayEpisode = { series, ep, eps -> playEpisode(series, ep, eps) },
            )
            return
        }
    }

    if (currentTab != "home") {
        BackHandler { currentTab = "home" }
    }

    val useNavigationRail = widthSizeClass != WindowWidthSizeClass.Compact

    Scaffold(
        containerColor = PrimeObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { PrimeTvLogo(iconSize = 30.dp) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrimeObsidian),
            )
        },
        bottomBar = {
            if (!useNavigationRail) {
                NavigationBar(
                    containerColor = PrimeSurface,
                ) {
                    mainTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab.id,
                            onClick = { currentTab = tab.id },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = PrimeObsidian,
                                selectedTextColor = PrimeGoldBright,
                                indicatorColor = PrimeGoldBright,
                                unselectedIconColor = PrimeTextSecondary,
                                unselectedTextColor = PrimeTextSecondary,
                            ),
                            modifier = Modifier.testTag("nav_tab_${tab.id}"),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (useNavigationRail) {
                NavigationRail(
                    containerColor = PrimeSurface,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    Spacer(modifier = Modifier.weight(0.2f))
                    mainTabs.forEach { tab ->
                        NavigationRailItem(
                            selected = currentTab == tab.id,
                            onClick = { currentTab = tab.id },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = PrimeObsidian,
                                selectedTextColor = PrimeGoldBright,
                                indicatorColor = PrimeGoldBright,
                                unselectedIconColor = PrimeTextSecondary,
                                unselectedTextColor = PrimeTextSecondary,
                            ),
                            modifier = Modifier.testTag("rail_tab_${tab.id}"),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (currentTab) {
                    "home" -> HomeScreen(
                        session = viewModel.session,
                        catalogState = catalogState,
                        favorites = favorites,
                        watchHistory = watchHistory,
                        onRefresh = viewModel::refreshCatalog,
                        onPlayChannel = ::playChannel,
                        onPlayMovie = ::playMovie,
                        onOpenSeries = { series ->
                            viewModel.loadSeriesDetail(series)
                            showingSeriesDetail = true
                        },
                        onResumeHistory = { entry ->
                            if (entry.streamUrl.isNotBlank()) {
                                val type = runCatching { MediaContentType.valueOf(entry.contentType) }
                                    .getOrDefault(MediaContentType.MOVIE)
                                launchPlayback(
                                    type,
                                    PlaybackRequest(
                                        contentId = entry.contentId,
                                        contentType = entry.contentType,
                                        title = entry.title,
                                        subtitle = entry.subtitle,
                                        posterUrl = entry.posterUrl,
                                        streamUrl = entry.streamUrl,
                                        resumePositionMs = entry.positionMs,
                                        isLive = entry.contentType == "LIVE",
                                    ),
                                )
                            }
                        },
                        onNavigateTab = { currentTab = it },
                    )
                    "live" -> LiveTvScreen(
                        catalogState = catalogState,
                        favorites = favorites,
                        onPlayChannel = ::playChannel,
                        onToggleFavorite = { ch, _ ->
                            viewModel.toggleFavorite(
                                contentId = ch.id,
                                contentType = "LIVE",
                                title = ch.name,
                                posterUrl = ch.logoUrl,
                                categoryName = ch.categoryName,
                                streamUrl = ch.streamUrl,
                            )
                        },
                        onOpenEpg = viewModel::loadEpgForChannel,
                        onDismissEpg = viewModel::clearEpgSheet,
                    )
                    "movies" -> MoviesScreen(
                        catalogState = catalogState,
                        favorites = favorites,
                        watchHistory = watchHistory,
                        onPlayMovie = ::playMovie,
                        onToggleFavorite = { movie, _ ->
                            viewModel.toggleFavorite(
                                contentId = movie.id,
                                contentType = "MOVIE",
                                title = movie.title,
                                posterUrl = movie.posterUrl,
                                categoryName = movie.categoryName,
                                streamUrl = movie.streamUrl,
                            )
                        },
                    )
                    "series" -> SeriesScreen(
                        catalogState = catalogState,
                        onOpenSeries = { series ->
                            viewModel.loadSeriesDetail(series)
                            showingSeriesDetail = true
                        },
                    )
                    "favorites" -> FavoritesAndHistoryScreen(
                        favorites = favorites,
                        watchHistory = watchHistory,
                        onOpenFavorite = { fav ->
                            when (fav.contentType) {
                                "LIVE" -> catalogState.liveChannels.firstOrNull { it.id == fav.contentId }?.let(::playChannel)
                                    ?: if (fav.streamUrl.isNotBlank()) {
                                        launchPlayback(
                                            MediaContentType.LIVE,
                                            PlaybackRequest(fav.contentId, "LIVE", fav.title, fav.categoryName, fav.posterUrl, fav.streamUrl, isLive = true),
                                        )
                                    } else Unit
                                "MOVIE" -> catalogState.movies.firstOrNull { it.id == fav.contentId }?.let { playMovie(it, 0L) }
                                    ?: if (fav.streamUrl.isNotBlank()) {
                                        launchPlayback(
                                            MediaContentType.MOVIE,
                                            PlaybackRequest(fav.contentId, "MOVIE", fav.title, fav.categoryName, fav.posterUrl, fav.streamUrl),
                                        )
                                    } else Unit
                                "SERIES" -> catalogState.series.firstOrNull { it.id == fav.contentId }?.let {
                                    viewModel.loadSeriesDetail(it)
                                    showingSeriesDetail = true
                                }
                            }
                        },
                        onRemoveFavorite = { fav ->
                            viewModel.toggleFavorite(fav.contentId, fav.contentType, fav.title, fav.posterUrl, fav.categoryName, fav.streamUrl)
                        },
                        onResumeHistory = { entry ->
                            if (entry.streamUrl.isNotBlank()) {
                                val type = runCatching { MediaContentType.valueOf(entry.contentType) }
                                    .getOrDefault(MediaContentType.MOVIE)
                                launchPlayback(
                                    type,
                                    PlaybackRequest(
                                        contentId = entry.contentId,
                                        contentType = entry.contentType,
                                        title = entry.title,
                                        subtitle = entry.subtitle,
                                        posterUrl = entry.posterUrl,
                                        streamUrl = entry.streamUrl,
                                        resumePositionMs = entry.positionMs,
                                        isLive = entry.contentType == "LIVE",
                                    ),
                                )
                            }
                        },
                    )
                    "profile" -> ProfileScreen(
                        session = viewModel.session,
                        settings = userSettings,
                        isAdminUser = catalogState.isAdminUser,
                        historyCount = watchHistory.size,
                        favoritesCount = favorites.size,
                        onUpdateSettings = viewModel::updateSettings,
                        onClearCache = viewModel::clearCache,
                        onOpenAdminPanel = onOpenAdminPanel,
                        onLogoutClient = onLogoutClient,
                    )
                }
            }
        }
    }
}
