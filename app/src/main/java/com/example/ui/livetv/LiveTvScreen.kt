package com.example.ui.livetv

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.LiveChannel
import com.example.domain.model.UserFavorite
import com.example.ui.main.CatalogUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeEmptyState
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeSuccess
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTvScreen(
    catalogState: CatalogUiState,
    favorites: List<UserFavorite>,
    onPlayChannel: (LiveChannel) -> Unit,
    onToggleFavorite: (LiveChannel, Boolean) -> Unit,
    onOpenEpg: (LiveChannel) -> Unit,
    onDismissEpg: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf("all") }

    val favoriteIds = remember(favorites) {
        favorites.filter { it.contentType == "LIVE" }.map { it.contentId }.toSet()
    }

    val filteredChannels = remember(catalogState.liveChannels, searchQuery, selectedCategoryId) {
        catalogState.liveChannels.filter { ch ->
            val matchesCat = selectedCategoryId == "all" || ch.categoryId == selectedCategoryId
            val matchesSearch = searchQuery.isBlank() ||
                ch.name.contains(searchQuery, ignoreCase = true) ||
                ch.number.toString().contains(searchQuery)
            matchesCat && matchesSearch
        }
    }

    Column(modifier = Modifier.fillMaxSize().testTag("live_tv_screen")) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Buscar canais por nome ou número...") },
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
                .testTag("live_search_input"),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = selectedCategoryId == "all",
                    onClick = { selectedCategoryId = "all" },
                    label = { Text("Todos (${catalogState.liveChannels.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimeGoldBright,
                        selectedLabelColor = PrimeObsidian,
                    ),
                )
            }
            items(catalogState.liveCategories, key = { it.id }) { cat ->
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

        if (filteredChannels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                PrimeEmptyState(
                    title = "Nenhum canal encontrado",
                    description = "Ajuste os filtros ou a busca para visualizar os canais autorizados pelo parceiro.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filteredChannels, key = { it.id }) { channel ->
                    val isFav = channel.id in favoriteIds
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayChannel(channel) },
                        color = PrimeSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PrimeBorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(PrimeSurfaceElevated),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (channel.logoUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = channel.logoUrl,
                                        contentDescription = channel.name,
                                        modifier = Modifier.fillMaxSize().padding(6.dp),
                                        contentScale = ContentScale.Fit,
                                    )
                                } else {
                                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = PrimeGoldBright)
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "#${channel.number}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = PrimeGoldBright,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "AO VIVO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrimeSuccess,
                                    )
                                }
                                Text(
                                    text = channel.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PrimeTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (channel.nowPlaying.isNotBlank()) {
                                    Text(
                                        text = channel.nowPlaying,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PrimeTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(onClick = { onOpenEpg(channel) }) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarToday,
                                    contentDescription = "Guia EPG",
                                    tint = PrimeTextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(onClick = { onToggleFavorite(channel, isFav) }) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = if (isFav) "Remover favorito" else "Favoritar canal",
                                    tint = if (isFav) PrimeGoldBright else PrimeTextSecondary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            IconButton(onClick = { onPlayChannel(channel) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Reproduzir canal",
                                    tint = PrimeGoldBright,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (catalogState.selectedEpgChannelName.isNotBlank()) {
        ModalBottomSheet(
            onDismissRequest = onDismissEpg,
            containerColor = PrimeSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Guia EPG — ${catalogState.selectedEpgChannelName}",
                    style = MaterialTheme.typography.titleLarge,
                    color = PrimeGoldBright,
                )
                if (catalogState.isLoadingEpg) {
                    Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = PrimeGoldBright)
                    }
                } else if (catalogState.selectedEpg.isEmpty()) {
                    Text(
                        text = "O provedor não disponibilizou programação EPG para este canal no momento.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PrimeTextSecondary,
                        modifier = Modifier.padding(bottom = 24.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(catalogState.selectedEpg, key = { it.id }) { epg ->
                            Surface(
                                color = PrimeSurfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, PrimeBorderSubtle),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "${epg.startLabel} - ${epg.endLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrimeGoldBright,
                                    )
                                    Text(
                                        text = epg.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PrimeTextPrimary,
                                    )
                                    if (epg.description.isNotBlank()) {
                                        Text(
                                            text = epg.description,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = PrimeTextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
