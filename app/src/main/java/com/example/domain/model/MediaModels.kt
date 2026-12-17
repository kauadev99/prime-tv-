package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MediaContentType {
    LIVE, MOVIE, SERIES, EPISODE
}

data class ProviderSession(
    val partnerId: String,
    val partnerCode: String,
    val partnerName: String,
    val apiType: ApiType,
    val accountNumber: String,
    val accountStatus: String = "Ativa",
    val expirationDate: String = "Não informado pelo painel",
    val maxConnections: String = "—",
    val activeConnections: String = "—",
    val allowedFormats: List<String> = listOf("m3u8", "ts", "mp4"),
    val authToken: String = "",
    val resolvedBaseUrl: String = "",
    val rawAccountMessage: String = "",
)

data class MediaCategory(
    val id: String,
    val name: String,
    val type: MediaContentType,
)

data class LiveChannel(
    val id: String,
    val number: Int,
    val name: String,
    val streamUrl: String,
    val logoUrl: String = "",
    val categoryId: String = "all",
    val categoryName: String = "Geral",
    val epgChannelId: String = "",
    val nowPlaying: String = "",
    val nextProgram: String = "",
)

data class EpgProgram(
    val id: String,
    val channelId: String,
    val title: String,
    val description: String = "",
    val startTimeMs: Long = 0L,
    val endTimeMs: Long = 0L,
    val startLabel: String = "",
    val endLabel: String = "",
)

data class MovieItem(
    val id: String,
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val synopsis: String = "",
    val genre: String = "",
    val year: String = "",
    val duration: String = "",
    val rating: String = "",
    val ageRating: String = "",
    val categoryId: String = "all",
    val categoryName: String = "Filmes",
    val streamUrl: String = "",
    val containerExtension: String = "mp4",
)

data class SeriesItem(
    val id: String,
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val synopsis: String = "",
    val genre: String = "",
    val year: String = "",
    val rating: String = "",
    val categoryId: String = "all",
    val categoryName: String = "Séries",
)

data class EpisodeItem(
    val id: String,
    val episodeNumber: Int,
    val seasonNumber: Int,
    val title: String,
    val synopsis: String = "",
    val duration: String = "",
    val stillUrl: String = "",
    val streamUrl: String = "",
    val containerExtension: String = "mp4",
)

data class SeasonItem(
    val seasonNumber: Int,
    val name: String,
    val episodes: List<EpisodeItem>,
)

data class SeriesDetail(
    val series: SeriesItem,
    val seasons: List<SeasonItem>,
)

@Keep
@IgnoreExtraProperties
data class UserFavorite(
    @DocumentId val id: String = "",
    val userId: String = "",
    val partnerCode: String = "",
    val accountNumber: String = "",
    val contentId: String = "",
    val contentType: String = "LIVE",
    val title: String = "",
    val posterUrl: String = "",
    val categoryName: String = "",
    val streamUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WatchHistoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val partnerCode: String = "",
    val accountNumber: String = "",
    val contentId: String = "",
    val contentType: String = "MOVIE",
    val title: String = "",
    val subtitle: String = "",
    val posterUrl: String = "",
    val streamUrl: String = "",
    val seriesId: String = "",
    val seasonNumber: Long = 0L,
    val episodeNumber: Long = 0L,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val autoReconnect: Boolean = true,
    val subtitlesEnabled: Boolean = true,
    val preferredAudioLang: String = "pt",
    val preferredSubtitleLang: String = "pt",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
