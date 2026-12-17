package com.example.ui.series

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.EpisodeItem
import com.example.domain.model.SeriesDetail
import com.example.domain.model.SeriesItem
import com.example.domain.model.UserFavorite
import com.example.ui.main.CatalogUiState
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeEmptyState
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary

@Composable
fun SeriesScreen(
    catalogState: CatalogUiState,
    onOpenSeries: (SeriesItem) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf("all") }

    val filteredSeries = remember(catalogState.series, searchQuery, selectedCategoryId) {
        catalogState.series.filter { s ->
            val matchesCat = selectedCategoryId == "all" || s.categoryId == selectedCategoryId
            val matchesSearch = searchQuery.isBlank() ||
                s.title.contains(searchQuery, ignoreCase = true) ||
                s.genre.contains(searchQuery, ignoreCase = true)
            matchesCat && matchesSearch
        }
    }

    Column(modifier = Modifier.fillMaxSize().testTag("series_screen")) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Buscar séries...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = PrimeGoldBright) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PrimeGoldBright,
                unfocusedBorderColor = PrimeBorderSubtle,
                focusedContainerColor = PrimeSurfaceElevated,
                unfocusedContainerColor = PrimeSurfaceElevated,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = selectedCategoryId == "all",
                    onClick = { selectedCategoryId = "all" },
                    label = { Text("Todas (${catalogState.series.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimeGoldBright,
                        selectedLabelColor = PrimeObsidian,
                    ),
                )
            }
            items(catalogState.seriesCategories, key = { it.id }) { cat ->
                FilterChip(
                    selected = selectedCategoryId == cat.id,
                    onClick = { selectedCategoryId = cat.id },
                    label = { Text(cat.name) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimeGoldBright,
                        selectedLabelColor = PrimeObsidian,
                    ),
                )
            }
        }

        if (filteredSeries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                PrimeEmptyState(
                    title = "Nenhuma série encontrada",
                    description = "Verifique os filtros selecionados ou o catálogo do provedor.",
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 140.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(filteredSeries, key = { it.id }) { series ->
                    Surface(
                        modifier = Modifier.clickable { onOpenSeries(series) },
                        color = PrimeSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PrimeBorderSubtle),
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(195.dp)
                                    .background(PrimeSurfaceElevated),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (series.posterUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = series.posterUrl,
                                        contentDescription = series.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = PrimeGoldBright)
                                }
                            }
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = series.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PrimeTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (series.year.isNotBlank()) {
                                    Text(
                                        text = series.year,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrimeGoldBright,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SeriesDetailScreen(
    detail: SeriesDetail,
    isLoading: Boolean,
    favorites: List<UserFavorite>,
    onBack: () -> Unit,
    onToggleFavorite: (SeriesItem, Boolean) -> Unit,
    onPlayEpisode: (SeriesItem, EpisodeItem, List<EpisodeItem>) -> Unit,
) {
    val isFav = favorites.any { it.contentType == "SERIES" && it.contentId == detail.series.id }
    var selectedSeasonIdx by remember(detail.seasons) { mutableIntStateOf(0) }
    val currentSeason = detail.seasons.getOrNull(selectedSeasonIdx)

    Column(modifier = Modifier.fillMaxSize().background(PrimeObsidian)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = PrimeTextPrimary)
                }
                Text(
                    text = detail.series.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = PrimeTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { onToggleFavorite(detail.series, isFav) }) {
                Icon(
                    imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favoritar série",
                    tint = if (isFav) PrimeGoldBright else PrimeTextSecondary,
                )
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = PrimeGoldBright)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (detail.series.synopsis.isNotBlank()) {
                    item {
                        Text(
                            text = detail.series.synopsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PrimeTextSecondary,
                        )
                    }
                }

                if (detail.seasons.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(detail.seasons.indices.toList()) { idx ->
                                val season = detail.seasons[idx]
                                FilterChip(
                                    selected = selectedSeasonIdx == idx,
                                    onClick = { selectedSeasonIdx = idx },
                                    label = { Text(season.name) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PrimeGoldBright,
                                        selectedLabelColor = PrimeObsidian,
                                    ),
                                )
                            }
                        }
                    }

                    val episodes = currentSeason?.episodes.orEmpty()
                    items(episodes, key = { it.id }) { ep ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlayEpisode(detail.series, ep, episodes) },
                            color = PrimeSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, PrimeBorderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = PrimeGoldBright.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "E${ep.episodeNumber}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = PrimeGoldBright,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ep.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PrimeTextPrimary,
                                    )
                                    if (ep.synopsis.isNotBlank()) {
                                        Text(
                                            text = ep.synopsis,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = PrimeTextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Reproduzir episódio",
                                    tint = PrimeGoldBright,
                                )
                            }
                        }
                    }
                } else {
                    item {
                        PrimeEmptyState(
                            title = "Episódios indisponíveis",
                            description = "O painel do parceiro não retornou temporadas para esta série.",
                        )
                    }
                }
            }
        }
    }
}
