package com.example.ui.movies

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.MovieItem
import com.example.domain.model.UserFavorite
import com.example.domain.model.WatchHistoryEntry
import com.example.ui.main.CatalogUiState
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeEmptyState
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoviesScreen(
    catalogState: CatalogUiState,
    favorites: List<UserFavorite>,
    watchHistory: List<WatchHistoryEntry>,
    onPlayMovie: (MovieItem, Long) -> Unit,
    onToggleFavorite: (MovieItem, Boolean) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf("all") }
    var selectedMovie by remember { mutableStateOf<MovieItem?>(null) }

    val favoriteIds = remember(favorites) {
        favorites.filter { it.contentType == "MOVIE" }.map { it.contentId }.toSet()
    }
    val resumePositions = remember(watchHistory) {
        watchHistory.filter { it.contentType == "MOVIE" }.associate { it.contentId to it.positionMs }
    }

    val filteredMovies = remember(catalogState.movies, searchQuery, selectedCategoryId) {
        catalogState.movies.filter { movie ->
            val matchesCat = selectedCategoryId == "all" || movie.categoryId == selectedCategoryId
            val matchesSearch = searchQuery.isBlank() ||
                movie.title.contains(searchQuery, ignoreCase = true) ||
                movie.genre.contains(searchQuery, ignoreCase = true)
            matchesCat && matchesSearch
        }
    }

    Column(modifier = Modifier.fillMaxSize().testTag("movies_screen")) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Buscar filmes ou gêneros...") },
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
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("movies_search_input"),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = selectedCategoryId == "all",
                    onClick = { selectedCategoryId = "all" },
                    label = { Text("Todos (${catalogState.movies.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimeGoldBright,
                        selectedLabelColor = PrimeObsidian,
                    ),
                )
            }
            items(catalogState.movieCategories, key = { it.id }) { cat ->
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

        if (filteredMovies.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                PrimeEmptyState(
                    title = "Nenhum filme disponível",
                    description = "Altere o filtro selecionado ou verifique o catálogo VOD do parceiro.",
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
                items(filteredMovies, key = { it.id }) { movie ->
                    Surface(
                        modifier = Modifier.clickable { selectedMovie = movie },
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
                                if (movie.posterUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = movie.posterUrl,
                                        contentDescription = movie.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = PrimeGoldBright)
                                }
                            }
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = movie.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PrimeTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = listOfNotNull(
                                    movie.year.takeIf { it.isNotBlank() },
                                    movie.rating.takeIf { it.isNotBlank() },
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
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

    selectedMovie?.let { movie ->
        val isFav = movie.id in favoriteIds
        val resumeMs = resumePositions[movie.id] ?: 0L
        ModalBottomSheet(
            onDismissRequest = { selectedMovie = null },
            containerColor = PrimeSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = movie.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = PrimeTextPrimary,
                        )
                        val info = listOfNotNull(
                            movie.year.takeIf { it.isNotBlank() },
                            movie.genre.takeIf { it.isNotBlank() },
                            movie.duration.takeIf { it.isNotBlank() },
                            movie.ageRating.takeIf { it.isNotBlank() },
                        ).joinToString(" • ")
                        if (info.isNotBlank()) {
                            Text(
                                text = info,
                                style = MaterialTheme.typography.labelLarge,
                                color = PrimeGoldBright,
                            )
                        }
                    }
                    IconButton(onClick = { onToggleFavorite(movie, isFav) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favoritar filme",
                            tint = if (isFav) PrimeGoldBright else PrimeTextSecondary,
                        )
                    }
                }
                if (movie.synopsis.isNotBlank()) {
                    Text(
                        text = movie.synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PrimeTextSecondary,
                    )
                }
                Button(
                    onClick = {
                        selectedMovie = null
                        onPlayMovie(movie, resumeMs)
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimeGoldBright,
                        contentColor = PrimeObsidian,
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (resumeMs > 10_000L) "CONTINUAR REPRODUÇÃO" else "ASSISTIR FILME",
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
