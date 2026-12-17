package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.LiveChannel
import com.example.domain.model.MovieItem
import com.example.domain.model.ProviderSession
import com.example.domain.model.SeriesItem
import com.example.domain.model.UserFavorite
import com.example.domain.model.WatchHistoryEntry
import com.example.ui.main.CatalogUiState
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeEmptyState
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeStatusPill
import com.example.ui.theme.PrimeSuccess
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary

@Composable
fun HomeScreen(
    session: ProviderSession,
    catalogState: CatalogUiState,
    favorites: List<UserFavorite>,
    watchHistory: List<WatchHistoryEntry>,
    onRefresh: () -> Unit,
    onPlayChannel: (LiveChannel) -> Unit,
    onPlayMovie: (MovieItem, Long) -> Unit,
    onOpenSeries: (SeriesItem) -> Unit,
    onResumeHistory: (WatchHistoryEntry) -> Unit,
    onNavigateTab: (String) -> Unit,
) {
    if (catalogState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = PrimeGoldBright)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Carregando catálogo de ${session.partnerName}...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PrimeTextSecondary,
                )
            }
        }
        return
    }

    val featuredMovie = catalogState.movies.firstOrNull()
    val featuredChannel = catalogState.liveChannels.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("home_screen_list"),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Hero Banner (dynamically populated from provider)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp)),
            ) {
                val heroImageUrl = featuredMovie?.backdropUrl?.ifBlank { featuredMovie.posterUrl }
                    ?: featuredChannel?.logoUrl.orEmpty()
                if (heroImageUrl.isNotBlank()) {
                    AsyncImage(
                        model = heroImageUrl,
                        contentDescription = featuredMovie?.title ?: session.partnerName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.img_prime_hero_bg),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    PrimeObsidian.copy(alpha = 0.25f),
                                    PrimeObsidian.copy(alpha = 0.78f),
                                    PrimeObsidian.copy(alpha = 0.96f),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PrimeStatusPill(
                            label = "${session.partnerName} • CONECTADO",
                            color = PrimeSuccess,
                        )
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, PrimeGoldBright.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimeGoldBright),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Atualizar", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sincronizar", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = featuredMovie?.title ?: featuredChannel?.name ?: "Catálogo ${session.partnerName}",
                            style = MaterialTheme.typography.headlineLarge,
                            color = PrimeTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = featuredMovie?.synopsis?.ifBlank { "${catalogState.liveChannels.size} canais ao vivo • ${catalogState.movies.size} filmes • ${catalogState.series.size} séries" }
                                ?: "${catalogState.liveChannels.size} canais ao vivo • ${catalogState.movies.size} filmes • ${catalogState.series.size} séries",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PrimeTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (featuredMovie != null) {
                                Button(
                                    onClick = { onPlayMovie(featuredMovie, 0L) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PrimeGoldBright,
                                        contentColor = PrimeObsidian,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Assistir Agora", fontWeight = FontWeight.Bold)
                                }
                            } else if (featuredChannel != null) {
                                Button(
                                    onClick = { onPlayChannel(featuredChannel) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PrimeGoldBright,
                                        contentColor = PrimeObsidian,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.LiveTv, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Assistir TV ao Vivo", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (catalogState.liveChannels.isEmpty() && catalogState.movies.isEmpty() && catalogState.series.isEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    PrimeEmptyState(
                        title = catalogState.errorMessage ?: "Nenhum conteúdo disponível neste provedor",
                        description = "Verifique com seu fornecedor se esta conta possui pacotes ativos ou tente sincronizar novamente.",
                        action = {
                            Button(
                                onClick = onRefresh,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PrimeGoldBright,
                                    contentColor = PrimeObsidian,
                                ),
                            ) {
                                Text("Tentar novamente")
                            }
                        },
                    )
                }
            }
        }

        // Continue Watching
        if (watchHistory.isNotEmpty()) {
            item {
                SectionHeader("Continue Assistindo", "${watchHistory.size} itens")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(watchHistory.take(15), key = { it.id.ifBlank { it.contentId } }) { entry ->
                        Surface(
                            modifier = Modifier
                                .width(200.dp)
                                .clickable { onResumeHistory(entry) },
                            color = PrimeSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, PrimeBorderSubtle),
                        ) {
                            Column {
                                Box(modifier = Modifier.fillMaxWidth().height(112.dp)) {
                                    if (entry.posterUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = entry.posterUrl,
                                            contentDescription = entry.title,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize().background(PrimeSurfaceElevated),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = PrimeGoldBright, modifier = Modifier.size(36.dp))
                                        }
                                    }
                                    val progress = if (entry.durationMs > 0L) {
                                        (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0.03f, 1f)
                                    } else 0.15f
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter),
                                        color = PrimeGoldBright,
                                        trackColor = PrimeObsidian.copy(alpha = 0.7f),
                                    )
                                }
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PrimeTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (entry.subtitle.isNotBlank()) {
                                        Text(
                                            text = entry.subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = PrimeTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Featured Live Channels
        if (catalogState.liveChannels.isNotEmpty()) {
            item {
                SectionHeader("TV ao Vivo em Destaque", "Ver todos") { onNavigateTab("live") }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(catalogState.liveChannels.take(15), key = { it.id }) { channel ->
                        Surface(
                            modifier = Modifier
                                .width(160.dp)
                                .clickable { onPlayChannel(channel) },
                            color = PrimeSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, PrimeBorderSubtle),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(74.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(PrimeSurfaceElevated),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (channel.logoUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = channel.logoUrl,
                                            contentDescription = channel.name,
                                            modifier = Modifier.fillMaxSize().padding(8.dp),
                                            contentScale = ContentScale.Fit,
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Tv, contentDescription = null, tint = PrimeGoldBright)
                                    }
                                }
                                Text(
                                    text = channel.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PrimeTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Featured Movies
        if (catalogState.movies.isNotEmpty()) {
            item {
                SectionHeader("Filmes em Destaque", "Ver todos") { onNavigateTab("movies") }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(catalogState.movies.take(15), key = { it.id }) { movie ->
                        PosterCard(
                            title = movie.title,
                            posterUrl = movie.posterUrl,
                            badge = movie.year.ifBlank { movie.rating },
                            onClick = { onPlayMovie(movie, 0L) },
                        )
                    }
                }
            }
        }

        // Featured Series
        if (catalogState.series.isNotEmpty()) {
            item {
                SectionHeader("Séries em Destaque", "Ver todas") { onNavigateTab("series") }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(catalogState.series.take(15), key = { it.id }) { series ->
                        PosterCard(
                            title = series.title,
                            posterUrl = series.posterUrl,
                            badge = series.year.ifBlank { series.rating },
                            onClick = { onOpenSeries(series) },
                        )
                    }
                }
            }
        }

        // Popular Categories
        val popularCategories = (catalogState.liveCategories + catalogState.movieCategories + catalogState.seriesCategories).distinctBy { it.name }
        if (popularCategories.isNotEmpty()) {
            item {
                SectionHeader("Categorias Populares")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(popularCategories.take(18), key = { "${it.type}_${it.id}_${it.name}" }) { cat ->
                        Surface(
                            color = PrimeSurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, PrimeBorderSubtle),
                            modifier = Modifier.clickable {
                                val target = when (cat.type) {
                                    com.example.domain.model.MediaContentType.LIVE -> "live"
                                    com.example.domain.model.MediaContentType.MOVIE -> "movies"
                                    else -> "series"
                                }
                                onNavigateTab(target)
                            },
                        ) {
                            Text(
                                text = cat.name,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = PrimeTextPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Favorites quick row
        if (favorites.isNotEmpty()) {
            item {
                SectionHeader("Seus Favoritos", "Ver todos") { onNavigateTab("favorites") }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(favorites.take(12), key = { it.id.ifBlank { it.contentId } }) { fav ->
                        PosterCard(
                            title = fav.title,
                            posterUrl = fav.posterUrl,
                            badge = fav.contentType,
                            onClick = { onNavigateTab("favorites") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = PrimeTextPrimary,
        )
        if (!actionLabel.isNullOrBlank()) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = PrimeGoldBright,
                modifier = if (onAction != null) {
                    Modifier.clickable { onAction() }.padding(horizontal = 6.dp, vertical = 4.dp)
                } else Modifier,
            )
        }
    }
}

@Composable
private fun PosterCard(
    title: String,
    posterUrl: String,
    badge: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .width(134.dp)
            .clickable { onClick() },
        color = PrimeSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, PrimeBorderSubtle),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(185.dp)
                    .background(PrimeSurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = PrimeGoldBright.copy(alpha = 0.7f),
                        modifier = Modifier.size(36.dp),
                    )
                }
                if (badge.isNotBlank()) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        color = PrimeObsidian.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = badge,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = PrimeGoldBright,
                        )
                    }
                }
            }
            Text(
                text = title,
                modifier = Modifier.padding(10.dp),
                style = MaterialTheme.typography.titleMedium,
                color = PrimeTextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
