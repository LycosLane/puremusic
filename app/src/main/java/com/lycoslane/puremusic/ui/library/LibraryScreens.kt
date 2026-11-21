package com.lycoslane.puremusic.ui.library

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.audio.LoopMode
import com.lycoslane.puremusic.core.audio.SimilarSongsFilter
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.preferences.ViewMode
import com.lycoslane.puremusic.ui.viewmodel.ArtistRole
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import java.io.File
import kotlin.math.roundToInt

/**
 * Calm, uniform Explorer-style Folder Browser.
 */
@Composable
fun FoldersScreen(viewModel: PureMusicViewModel, onNavigateNowPlaying: () -> Unit) {
    val allTracks by viewModel.allTracks.collectAsState()
    val groupedByFolder = remember(allTracks) { allTracks.groupBy { it.folderPath }.toSortedMap() }
    var selectedFolder by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedFolder?.substringAfterLast("/") ?: "All Music Folders (${groupedByFolder.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = selectedFolder != null) { selectedFolder = null }
            )
            if (selectedFolder != null) {
                val folderTracks = groupedByFolder[selectedFolder].orEmpty()
                TextButton(onClick = {
                    viewModel.playerController.playQueue(folderTracks, 0)
                    onNavigateNowPlaying()
                }) {
                    Text("Play Folder")
                }
            }
        }
        HorizontalDivider()

        if (selectedFolder == null) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(groupedByFolder.entries.toList()) { (folderPath, tracks) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedFolder = folderPath }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.size(14.dp))
                            Column {
                                Text(
                                    text = folderPath.substringAfterLast("/").ifBlank { folderPath },
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${tracks.size} tracks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
        } else {
            val folderTracks = groupedByFolder[selectedFolder].orEmpty()
            PlaylistActionBar(
                tracks = folderTracks,
                viewModel = viewModel,
                onNavigateNowPlaying = onNavigateNowPlaying,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            HorizontalDivider()
            TrackListContent(
                tracks = folderTracks,
                viewModel = viewModel,
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
    }
}

@Composable
fun ArtistsScreen(viewModel: PureMusicViewModel, onNavigateNowPlaying: () -> Unit) {
    val allTracks by viewModel.allTracks.collectAsState()
    val role by viewModel.artistRole.collectAsState()
    val settings by viewModel.settings.collectAsState()

    val grouped = remember(allTracks, role) {
        allTracks.groupBy { t ->
            when (role) {
                ArtistRole.ARTIST -> t.artist.ifBlank { "Unknown Artist" }
                ArtistRole.ALBUM_ARTIST -> t.albumArtist.ifBlank { t.artist }
                ArtistRole.COMPOSER -> t.composer.ifBlank { "Unknown Composer" }
            }
        }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            ArtistRole.entries.forEachIndexed { idx, entry ->
                val label = when (entry) {
                    ArtistRole.ARTIST -> "Artist"
                    ArtistRole.ALBUM_ARTIST -> "Album Artist"
                    ArtistRole.COMPOSER -> "Composer"
                }
                SegmentedButton(
                    selected = role == entry,
                    onClick = { viewModel.setArtistRole(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = ArtistRole.entries.size)
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        if (settings.viewMode == ViewMode.GRID) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(grouped.entries.toList()) { (name, tracks) ->
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .clickable {
                                viewModel.playerController.playQueue(tracks, 0)
                                onNavigateNowPlaying()
                            }
                            .padding(12.dp)
                    ) {
                        Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${tracks.size} tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(grouped.entries.toList()) { (name, tracks) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.playerController.playQueue(tracks, 0)
                                onNavigateNowPlaying()
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${tracks.size} tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play")
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun AlbumsScreen(viewModel: PureMusicViewModel, onNavigateNowPlaying: () -> Unit) {
    val allTracks by viewModel.allTracks.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val albums = remember(allTracks) {
        allTracks.groupBy { "${it.album}__${it.albumArtist}" }.values.toList()
    }

    if (settings.viewMode == ViewMode.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(albums) { albumTracks ->
                val rep = albumTracks.first()
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        .clickable {
                            viewModel.playerController.playQueue(albumTracks, 0)
                            onNavigateNowPlaying()
                        }
                        .padding(10.dp)
                ) {
                    AlbumThumb(rep.coverPath, Modifier.fillMaxWidth().aspectRatio(1f))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(rep.album, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rep.albumArtist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    } else {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(albums) { albumTracks ->
                val rep = albumTracks.first()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.playerController.playQueue(albumTracks, 0)
                            onNavigateNowPlaying()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumThumb(rep.coverPath, Modifier.size(52.dp))
                    Spacer(modifier = Modifier.size(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rep.album, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${rep.albumArtist} · ${albumTracks.size} tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListsScreen(viewModel: PureMusicViewModel, onNavigateNowPlaying: () -> Unit) {
    val mostPlayed by viewModel.mostPlayed12M.collectAsState()
    val recent by viewModel.recentlyAdded.collectAsState()
    val savedPlaylists by viewModel.savedPlaylists.collectAsState()
    val criteria by viewModel.similarCriteria.collectAsState()
    val matches by viewModel.similarResults.collectAsState()
    var longPressedMatchIndex by remember { mutableStateOf<Int?>(null) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Smart Playlists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        item {
            val allTracks by viewModel.allTracks.collectAsState()
            val forgotten = remember(allTracks) {
                val sixMonthsAgo = System.currentTimeMillis() - (180L * 86_400_000L)
                allTracks.filter { it.playCount >= 5 && it.lastPlayedAtMs in 1 until sixMonthsAgo }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = false,
                    onClick = {
                        viewModel.playerController.playQueue(mostPlayed, 0)
                        onNavigateNowPlaying()
                    },
                    label = { Text("Top 12M (${mostPlayed.size})") }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        viewModel.playerController.playQueue(recent, 0)
                        onNavigateNowPlaying()
                    },
                    label = { Text("Recent (${recent.size})") }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        viewModel.playerController.playQueue(forgotten, 0)
                        onNavigateNowPlaying()
                    },
                    label = { Text("Forgotten (${forgotten.size})") }
                )
            }
        }

        if (savedPlaylists.isNotEmpty()) {
            item {
                Text("Saved Lists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedPlaylists.forEach { pl ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                viewModel.playSavedPlaylist(pl.id)
                                onNavigateNowPlaying()
                            },
                            label = { Text(pl.name) }
                        )
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text("Similar Songs Filter (${matches.size} matches)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (matches.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                PlaylistActionBar(tracks = matches, viewModel = viewModel, onNavigateNowPlaying = onNavigateNowPlaying)
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = criteria.filterByGenres,
                    onCheckedChange = { checked -> viewModel.updateSimilarCriteria { it.copy(filterByGenres = checked) } }
                )
                Text("Related Genres", fontWeight = FontWeight.Medium)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SimilarSongsFilter.availableGenreClusters.values.flatten().take(5).forEach { g ->
                    val isSelected = g in criteria.selectedGenres
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            viewModel.updateSimilarCriteria { c ->
                                val next = if (isSelected) c.selectedGenres - g else c.selectedGenres + g
                                c.copy(selectedGenres = next)
                            }
                        },
                        label = { Text(g) }
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = criteria.filterByBpm,
                    onCheckedChange = { checked -> viewModel.updateSimilarCriteria { it.copy(filterByBpm = checked) } }
                )
                Text("Similar BPM (${criteria.targetBpm} ± ${criteria.bpmTolerance})")
            }
            Slider(
                value = criteria.targetBpm.toFloat(),
                onValueChange = { v -> viewModel.updateSimilarCriteria { it.copy(targetBpm = v.roundToInt()) } },
                valueRange = 60f..180f
            )
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = criteria.filterByYearRange,
                    onCheckedChange = { checked -> viewModel.updateSimilarCriteria { it.copy(filterByYearRange = checked) } }
                )
                Text("Era / Year Range (${criteria.minYear}–${criteria.maxYear})")
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "80s" to (1980 to 1989),
                    "90s" to (1990 to 1999),
                    "00s" to (2000 to 2009),
                    "2020s" to (2020 to 2026)
                ).forEach { (label, range) ->
                    val selected = criteria.filterByYearRange && criteria.minYear == range.first && criteria.maxYear == range.second
                    FilterChip(
                        selected = selected,
                        onClick = {
                            viewModel.updateSimilarCriteria {
                                it.copy(filterByYearRange = true, minYear = range.first, maxYear = range.second)
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        itemsIndexed(matches) { idx, track ->
            TrackRowWithLongPress(
                track = track,
                onClick = {
                    viewModel.playerController.playQueue(matches, idx)
                    onNavigateNowPlaying()
                },
                onLongPress = { longPressedMatchIndex = idx }
            )
            HorizontalDivider()
        }
    }

    val lpIdx = longPressedMatchIndex
    if (lpIdx != null && lpIdx in matches.indices) {
        ModalBottomSheet(onDismissRequest = { longPressedMatchIndex = null }) {
            TrackLongPressSheet(
                tracks = matches,
                index = lpIdx,
                viewModel = viewModel,
                onClose = { longPressedMatchIndex = null },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
    }
}

@Composable
private fun PlaylistActionBar(
    tracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    onNavigateNowPlaying: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(
            onClick = {
                viewModel.playerController.playQueue(tracks, 0, shuffleQueue = false)
                onNavigateNowPlaying()
            },
            modifier = Modifier.weight(1f)
        ) {
            Text("Queue", maxLines = 1)
        }
        OutlinedButton(
            onClick = {
                viewModel.playerController.playQueue(tracks, 0, shuffleQueue = false, loopMode = LoopMode.ALL)
                onNavigateNowPlaying()
            },
            modifier = Modifier.weight(1.25f)
        ) {
            Text("Queue & Repeat", maxLines = 1)
        }
        OutlinedButton(
            onClick = {
                viewModel.playerController.playQueue(tracks, 0, shuffleQueue = true)
                onNavigateNowPlaying()
            },
            modifier = Modifier.weight(1.25f)
        ) {
            Text("Queue & Shuffle", maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackListContent(
    tracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    onNavigateNowPlaying: () -> Unit
) {
    var longPressedIndex by remember { mutableStateOf<Int?>(null) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(tracks) { idx, track ->
            TrackRowWithLongPress(
                track = track,
                onClick = {
                    viewModel.playerController.playQueue(tracks, idx)
                    onNavigateNowPlaying()
                },
                onLongPress = { longPressedIndex = idx }
            )
            HorizontalDivider()
        }
    }

    val idx = longPressedIndex
    if (idx != null && idx in tracks.indices) {
        ModalBottomSheet(onDismissRequest = { longPressedIndex = null }) {
            TrackLongPressSheet(
                tracks = tracks,
                index = idx,
                viewModel = viewModel,
                onClose = { longPressedIndex = null },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRowWithLongPress(
    track: TrackEntity,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TrackLongPressSheet(
    tracks: List<TrackEntity>,
    index: Int,
    viewModel: PureMusicViewModel,
    onClose: () -> Unit,
    onNavigateNowPlaying: () -> Unit
) {
    val track = tracks[index]
    Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(track.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = {
            viewModel.playerController.playQueue(tracks.subList(0, index + 1), 0)
            onClose()
            onNavigateNowPlaying()
        }, modifier = Modifier.fillMaxWidth()) { Text("Queue up to here (${index + 1} tracks)") }

        TextButton(onClick = {
            viewModel.playerController.playQueue(tracks.subList(index, tracks.size), 0)
            onClose()
            onNavigateNowPlaying()
        }, modifier = Modifier.fillMaxWidth()) { Text("Queue from here (${tracks.size - index} tracks)") }

        TextButton(onClick = {
            viewModel.playerController.appendToQueue(listOf(track))
            onClose()
        }, modifier = Modifier.fillMaxWidth()) { Text("Append track to Queue") }

        TextButton(onClick = {
            viewModel.playerController.appendToQueue(tracks.subList(index, tracks.size))
            onClose()
        }, modifier = Modifier.fillMaxWidth()) { Text("Append from here to Queue") }

        TextButton(onClick = {
            viewModel.saveTracksAsNewPlaylist("From ${track.title}", tracks.subList(index, tracks.size))
            onClose()
        }, modifier = Modifier.fillMaxWidth()) { Text("New Playlist from here") }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun AlbumThumb(coverPath: String?, modifier: Modifier = Modifier) {
    val bmp = remember(coverPath) {
        coverPath?.let { if (File(it).exists()) BitmapFactory.decodeFile(it) else null }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(bitmap = bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Rounded.Album, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}
