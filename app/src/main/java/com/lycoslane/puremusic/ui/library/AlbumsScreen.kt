package com.lycoslane.puremusic.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.preferences.ViewMode
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

@Composable
fun AlbumsScreen(
    viewModel: PureMusicViewModel,
    reselectSignal: Int = 0,
    onNavigateNowPlaying: () -> Unit
) {
    val allTracks by viewModel.allTracks.collectAsState()
    val settings by viewModel.settings.collectAsState()
    var selectedAlbumKey by remember { mutableStateOf<String?>(null) }

    // Hoisted above detail branch so scroll position is preserved when returning from an album
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0) {
            if (selectedAlbumKey != null) {
                selectedAlbumKey = null
            } else if (settings.viewMode == ViewMode.GRID) {
                gridState.animateScrollToItem(0)
            } else {
                listState.animateScrollToItem(0)
            }
        }
    }

    BackHandler(enabled = selectedAlbumKey != null) {
        selectedAlbumKey = null
    }

    // Group by normalized album title so compilations, features, and multi-disc folders stay together
    val albumsMap = remember(allTracks) {
        allTracks
            .groupBy { track ->
                val norm = track.album.trim().lowercase()
                if (norm.isBlank() || norm == "unknown album") {
                    "unknown__${track.folderPath.trim().lowercase()}"
                } else {
                    norm
                }
            }
            .mapValues { (_, list) ->
                list.sortedWith(
                    compareBy<TrackEntity> { it.discNumber }
                        .thenBy { it.trackNumber }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                )
            }
    }
    val albums = remember(albumsMap) {
        albumsMap.entries.sortedBy { it.value.firstOrNull()?.album?.lowercase() ?: "" }
    }

    val currentKey = selectedAlbumKey
    if (currentKey != null) {
        val albumTracks = albumsMap[currentKey].orEmpty()
        val rep = albumTracks.firstOrNull()
        val displayArtist = remember(albumTracks) { resolveAlbumDisplayArtist(albumTracks) }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedAlbumKey = null }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = rep?.album ?: "Album",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (rep != null) {
                        Text(
                            text = "$displayArtist · ${albumTracks.size} tracks",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            HorizontalDivider()
            if (albumTracks.isNotEmpty()) {
                PlaylistActionBar(
                    tracks = albumTracks,
                    viewModel = viewModel,
                    onNavigateNowPlaying = onNavigateNowPlaying,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                HorizontalDivider()
            }
            TrackListContent(
                tracks = albumTracks,
                viewModel = viewModel,
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
        return
    }

    if (settings.viewMode == ViewMode.GRID) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(albums, key = { it.key }) { (key, albumTracks) ->
                val rep = albumTracks.first()
                val displayArtist = remember(albumTracks) { resolveAlbumDisplayArtist(albumTracks) }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        .clickable { selectedAlbumKey = key }
                        .padding(10.dp)
                ) {
                    AlbumThumb(rep.coverPath, Modifier.fillMaxWidth().aspectRatio(1f))
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rep.album, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(displayArtist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        IconButton(
                            onClick = {
                                viewModel.playerController.playQueue(albumTracks, 0)
                                onNavigateNowPlaying()
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Album")
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(albums, key = { it.key }) { (key, albumTracks) ->
                val rep = albumTracks.first()
                val displayArtist = remember(albumTracks) { resolveAlbumDisplayArtist(albumTracks) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedAlbumKey = key }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        AlbumThumb(rep.coverPath, Modifier.size(52.dp))
                        Spacer(modifier = Modifier.size(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rep.album, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$displayArtist · ${albumTracks.size} tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = {
                        viewModel.playerController.playQueue(albumTracks, 0)
                        onNavigateNowPlaying()
                    }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Album")
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

internal fun resolveAlbumDisplayArtist(tracks: List<TrackEntity>): String {
    if (tracks.isEmpty()) return "Unknown Artist"
    val distinctArtists = tracks.map { it.albumArtist.ifBlank { it.artist }.trim() }
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }
    return when {
        distinctArtists.isEmpty() -> "Unknown Artist"
        distinctArtists.size == 1 -> distinctArtists.first()
        else -> "Various Artists"
    }
}
