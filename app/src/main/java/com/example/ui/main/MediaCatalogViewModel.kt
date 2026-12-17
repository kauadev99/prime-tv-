package com.example.ui.main

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.PartnerRepository
import com.example.data.repository.UserMediaRepository
import com.example.domain.model.EpgProgram
import com.example.domain.model.LiveChannel
import com.example.domain.model.MediaCategory
import com.example.domain.model.MediaContentType
import com.example.domain.model.MovieItem
import com.example.domain.model.Partner
import com.example.domain.model.ProviderSession
import com.example.domain.model.SeriesDetail
import com.example.domain.model.SeriesItem
import com.example.domain.model.UserFavorite
import com.example.domain.model.UserSettings
import com.example.domain.model.WatchHistoryEntry
import com.example.engine.PrimeProviderEngine
import com.example.engine.ProviderResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val liveCategories: List<MediaCategory> = emptyList(),
    val movieCategories: List<MediaCategory> = emptyList(),
    val seriesCategories: List<MediaCategory> = emptyList(),
    val liveChannels: List<LiveChannel> = emptyList(),
    val movies: List<MovieItem> = emptyList(),
    val series: List<SeriesItem> = emptyList(),
    val selectedEpg: List<EpgProgram> = emptyList(),
    val selectedEpgChannelName: String = "",
    val isLoadingEpg: Boolean = false,
    val selectedSeriesDetail: SeriesDetail? = null,
    val isLoadingSeriesDetail: Boolean = false,
    val isAdminUser: Boolean = false,
    val statusBanner: String? = null,
)

class MediaCatalogViewModel(
    private val currentUserId: String,
    private val partner: Partner,
    val session: ProviderSession,
    private val providerEngine: PrimeProviderEngine,
    private val userMediaRepository: UserMediaRepository,
    private val partnerRepository: PartnerRepository,
) : ViewModel() {

    private val _catalogState = MutableStateFlow(CatalogUiState())
    val catalogState: StateFlow<CatalogUiState> = _catalogState.asStateFlow()

    val favorites: StateFlow<List<UserFavorite>> = userMediaRepository
        .observeFavorites(currentUserId, session.partnerCode, session.accountNumber)
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.w("CatalogVM", "Error observing favorites", fsError ?: error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val watchHistory: StateFlow<List<WatchHistoryEntry>> = userMediaRepository
        .observeWatchHistory(currentUserId, session.partnerCode, session.accountNumber)
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.w("CatalogVM", "Error observing watch history", fsError ?: error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val userSettings: StateFlow<UserSettings> = userMediaRepository
        .observeSettings(currentUserId)
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UserSettings(userId = currentUserId))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserSettings(userId = currentUserId))

    init {
        refreshCatalog()
        viewModelScope.launch {
            val admin = partnerRepository.isCurrentUserAdmin()
            _catalogState.update { it.copy(isAdminUser = admin) }
        }
    }

    fun refreshCatalog() {
        viewModelScope.launch {
            _catalogState.update { it.copy(isLoading = true, errorMessage = null) }
            val liveCatsDeferred = async { providerEngine.fetchCategories(partner, session, MediaContentType.LIVE) }
            val movieCatsDeferred = async { providerEngine.fetchCategories(partner, session, MediaContentType.MOVIE) }
            val seriesCatsDeferred = async { providerEngine.fetchCategories(partner, session, MediaContentType.SERIES) }
            val liveDeferred = async { providerEngine.fetchLiveChannels(partner, session) }
            val moviesDeferred = async { providerEngine.fetchMovies(partner, session) }
            val seriesDeferred = async { providerEngine.fetchSeries(partner, session) }

            val liveCats = (liveCatsDeferred.await() as? ProviderResult.Success)?.data.orEmpty()
            val movieCats = (movieCatsDeferred.await() as? ProviderResult.Success)?.data.orEmpty()
            val seriesCats = (seriesCatsDeferred.await() as? ProviderResult.Success)?.data.orEmpty()

            val liveRes = liveDeferred.await()
            val moviesRes = moviesDeferred.await()
            val seriesRes = seriesDeferred.await()

            val live = (liveRes as? ProviderResult.Success)?.data.orEmpty()
            val movies = (moviesRes as? ProviderResult.Success)?.data.orEmpty()
            val series = (seriesRes as? ProviderResult.Success)?.data.orEmpty()

            val firstFailure = listOf(liveRes, moviesRes, seriesRes)
                .filterIsInstance<ProviderResult.Failure>()
                .firstOrNull()

            val err = if (live.isEmpty() && movies.isEmpty() && series.isEmpty() && firstFailure != null) {
                firstFailure.userMessage
            } else null

            _catalogState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = err,
                    liveCategories = liveCats,
                    movieCategories = movieCats,
                    seriesCategories = seriesCats,
                    liveChannels = live,
                    movies = movies,
                    series = series,
                )
            }
        }
    }

    fun loadEpgForChannel(channel: LiveChannel) {
        viewModelScope.launch {
            _catalogState.update {
                it.copy(isLoadingEpg = true, selectedEpgChannelName = channel.name, selectedEpg = emptyList())
            }
            val res = providerEngine.fetchEpg(partner, session, channel.id)
            _catalogState.update {
                it.copy(
                    isLoadingEpg = false,
                    selectedEpg = (res as? ProviderResult.Success)?.data.orEmpty(),
                )
            }
        }
    }

    fun clearEpgSheet() {
        _catalogState.update { it.copy(selectedEpg = emptyList(), selectedEpgChannelName = "") }
    }

    fun loadSeriesDetail(series: SeriesItem) {
        viewModelScope.launch {
            _catalogState.update { it.copy(isLoadingSeriesDetail = true, selectedSeriesDetail = SeriesDetail(series, emptyList())) }
            val res = providerEngine.fetchSeriesDetail(partner, session, series)
            _catalogState.update {
                it.copy(
                    isLoadingSeriesDetail = false,
                    selectedSeriesDetail = (res as? ProviderResult.Success)?.data ?: SeriesDetail(series, emptyList()),
                )
            }
        }
    }

    suspend fun resolvePlaybackUrl(contentType: MediaContentType, rawUrlOrCmd: String): String {
        return providerEngine.resolveStreamUrl(partner, session, contentType, rawUrlOrCmd)
    }

    fun toggleFavorite(
        contentId: String,
        contentType: String,
        title: String,
        posterUrl: String,
        categoryName: String,
        streamUrl: String,
    ) {
        val exists = favorites.value.any { it.contentId == contentId && it.contentType == contentType }
        viewModelScope.launch {
            userMediaRepository.toggleFavorite(
                userId = currentUserId,
                partnerCode = session.partnerCode,
                accountNumber = session.accountNumber,
                contentId = contentId,
                contentType = contentType,
                title = title,
                posterUrl = posterUrl,
                categoryName = categoryName,
                streamUrl = streamUrl,
                currentlyFavorite = exists,
            )
        }
    }

    fun recordPlaybackProgress(
        contentId: String,
        contentType: String,
        title: String,
        subtitle: String,
        posterUrl: String,
        streamUrl: String,
        seriesId: String = "",
        seasonNumber: Int = 0,
        episodeNumber: Int = 0,
        positionMs: Long,
        durationMs: Long,
    ) {
        viewModelScope.launch {
            userMediaRepository.upsertWatchHistory(
                userId = currentUserId,
                partnerCode = session.partnerCode,
                accountNumber = session.accountNumber,
                contentId = contentId,
                contentType = contentType,
                title = title,
                subtitle = subtitle,
                posterUrl = posterUrl,
                streamUrl = streamUrl,
                seriesId = seriesId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                positionMs = positionMs,
                durationMs = durationMs,
            )
        }
    }

    fun updateSettings(settings: UserSettings) {
        viewModelScope.launch {
            userMediaRepository.saveSettings(currentUserId, settings)
        }
    }

    fun clearCache() {
        providerEngine.clearLocalCache(session.partnerCode, session.accountNumber)
        _catalogState.update { it.copy(statusBanner = "Cache de playlists limpo com sucesso.") }
        refreshCatalog()
    }

    fun dismissBanner() {
        _catalogState.update { it.copy(statusBanner = null) }
    }
}
