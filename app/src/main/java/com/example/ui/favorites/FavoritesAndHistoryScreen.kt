package com.example.ui.favorites

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.domain.model.UserFavorite
import com.example.domain.model.WatchHistoryEntry
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeEmptyState
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary

@Composable
fun FavoritesAndHistoryScreen(
    favorites: List<UserFavorite>,
    watchHistory: List<WatchHistoryEntry>,
    onOpenFavorite: (UserFavorite) -> Unit,
    onRemoveFavorite: (UserFavorite) -> Unit,
    onResumeHistory: (WatchHistoryEntry) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().testTag("favorites_screen")) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = PrimeSurface,
            contentColor = PrimeGoldBright,
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Favoritos (${favorites.size})") },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Histórico (${watchHistory.size})") },
            )
        }

        if (selectedTab == 0) {
            if (favorites.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    PrimeEmptyState(
                        title = "Nenhum favorito salvo",
                        description = "Toque no ícone de coração em canais, filmes ou séries para salvá-los na sua conta.",
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(favorites, key = { it.id.ifBlank { it.contentId } }) { fav ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFavorite(fav) },
                            color = PrimeSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, PrimeBorderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (fav.posterUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = fav.posterUrl,
                                        contentDescription = fav.title,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop,
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fav.contentType,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrimeGoldBright,
                                    )
                                    Text(
                                        text = fav.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PrimeTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (fav.categoryName.isNotBlank()) {
                                        Text(
                                            text = fav.categoryName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = PrimeTextSecondary,
                                        )
                                    }
                                }
                                IconButton(onClick = { onRemoveFavorite(fav) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover favorito", tint = PrimeTextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (watchHistory.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    PrimeEmptyState(
                        title = "Histórico vazio",
                        description = "Seus canais, filmes e episódios assistidos aparecerão aqui para retomar de onde parou.",
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(watchHistory, key = { it.id.ifBlank { it.contentId } }) { entry ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onResumeHistory(entry) },
                            color = PrimeSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, PrimeBorderSubtle),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.History, contentDescription = null, tint = PrimeGoldBright)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = PrimeTextPrimary,
                                        )
                                        if (entry.subtitle.isNotBlank()) {
                                            Text(
                                                text = entry.subtitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = PrimeTextSecondary,
                                            )
                                        }
                                    }
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Retomar", tint = PrimeGoldBright)
                                }
                                if (entry.durationMs > 0L) {
                                    val progress = (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                        color = PrimeGoldBright,
                                        trackColor = PrimeObsidian,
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
