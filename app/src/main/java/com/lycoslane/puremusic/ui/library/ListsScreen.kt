package com.lycoslane.puremusic.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.audio.SimilarSongsFilter
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import kotlin.math.roundToInt

private sealed interface ListsPage {
    data object Main : ListsPage
    data object Top12M : ListsPage
    data object Recent : ListsPage
    data object Forgotten : ListsPage
    data object SimilarFilter : ListsPage
    data class SavedPlaylist(val id: Long, val name: String) : ListsPage
}

@Composable
fun ListsScreen(
    viewModel: PureMusicViewModel,
    reselectSignal: Int = 0,
    onNavigateNowPlaying: () -> Unit
) {
    var page by remember { mutableStateOf<ListsPage>(ListsPage.Main) }

    androidx.compose.runtime.LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0 && page != ListsPage.Main) {
            page = ListsPage.Main
        }
    }

    BackHandler(enabled = page != ListsPage.Main) {
        page = ListsPage.Main
    }

    when (val current = page) {
        ListsPage.Main -> ListsMainPage(
            viewModel = viewModel,
            onOpenPage = { page = it },
            onNavigateNowPlaying = onNavigateNowPlaying
        )
        ListsPage.Top12M -> {
            val tracks by viewModel.mostPlayed12M.collectAsState()
            SmartPlaylistDetailPage(
                title = "Top 12M",
                tracks = tracks,
                viewModel = viewModel,
                onBack = { page = ListsPage.Main },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
        ListsPage.Recent -> {
            val tracks by viewModel.recentlyAdded.collectAsState()
            SmartPlaylistDetailPage(
                title = "Recently Added",
                tracks = tracks,
                viewModel = viewModel,
                onBack = { page = ListsPage.Main },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
        ListsPage.Forgotten -> {
            val allTracks by viewModel.allTracks.collectAsState()
            val forgotten = remember(allTracks) {
                val sixMonthsAgo = System.currentTimeMillis() - (180L * 86_400_000L)
                allTracks.filter { it.playCount >= 5 && it.lastPlayedAtMs in 1 until sixMonthsAgo }
            }
            SmartPlaylistDetailPage(
                title = "Forgotten Favorites",
                tracks = forgotten,
                viewModel = viewModel,
                onBack = { page = ListsPage.Main },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
        ListsPage.SimilarFilter -> {
            SimilarSongsFilterPage(
                viewModel = viewModel,
                onBack = { page = ListsPage.Main },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
        is ListsPage.SavedPlaylist -> {
            val playlists by viewModel.savedPlaylistsWithCount.collectAsState()
            val allTracks by viewModel.allTracks.collectAsState()
            var playlistTracks by remember(current.id) { mutableStateOf<List<TrackEntity>>(emptyList()) }
            LaunchedEffect(current.id, playlists, allTracks) {
                playlistTracks = viewModel.getTracksForPlaylist(current.id)
            }
            SmartPlaylistDetailPage(
                title = current.name,
                tracks = playlistTracks,
                viewModel = viewModel,
                sourcePlaylistId = current.id,
                sourcePlaylistName = current.name,
                onBack = { page = ListsPage.Main },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
    }
}

@Composable
private fun ListsMainPage(
    viewModel: PureMusicViewModel,
    onOpenPage: (ListsPage) -> Unit,
    onNavigateNowPlaying: () -> Unit
) {
    val mostPlayed by viewModel.mostPlayed12M.collectAsState()
    val recent by viewModel.recentlyAdded.collectAsState()
    val allTracks by viewModel.allTracks.collectAsState()
    val savedPlaylists by viewModel.savedPlaylistsWithCount.collectAsState()
    val forgottenCount = remember(allTracks) {
        val sixMonthsAgo = System.currentTimeMillis() - (180L * 86_400_000L)
        allTracks.count { it.playCount >= 5 && it.lastPlayedAtMs in 1 until sixMonthsAgo }
    }
    var renameTarget by remember { mutableStateOf<com.lycoslane.puremusic.core.database.PlaylistWithCount?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<com.lycoslane.puremusic.core.database.PlaylistWithCount?>(null) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                text = "Smart Playlists",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
            )
        }
        item {
            SmartEntryRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Top 12M",
                subtitle = "${mostPlayed.size} tracks",
                onClick = { onOpenPage(ListsPage.Top12M) }
            )
            HorizontalDivider()
        }
        item {
            SmartEntryRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Recently Added",
                subtitle = "${recent.size} tracks",
                onClick = { onOpenPage(ListsPage.Recent) }
            )
            HorizontalDivider()
        }
        item {
            SmartEntryRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Forgotten Favorites",
                subtitle = "$forgottenCount tracks",
                onClick = { onOpenPage(ListsPage.Forgotten) }
            )
            HorizontalDivider()
        }
        item {
            SmartEntryRow(
                icon = Icons.Rounded.Tune,
                title = androidx.compose.ui.res.stringResource(com.lycoslane.puremusic.R.string.smart_mix_builder_title),
                subtitle = "Filter by genre, BPM, and era",
                onClick = { onOpenPage(ListsPage.SimilarFilter) }
            )
            HorizontalDivider()
        }

        item {
            Text(
                text = "My Playlists (${savedPlaylists.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp)
            )
        }

        if (savedPlaylists.isEmpty()) {
            item {
                Text(
                    text = "No saved playlists yet. Open your Queue and tap the Save icon to create one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        } else {
            items(savedPlaylists, key = { it.id }) { pl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPage(ListsPage.SavedPlaylist(pl.id, pl.name)) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.size(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pl.trackCount} tracks",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            viewModel.playSavedPlaylist(pl.id, pl.name)
                            onNavigateNowPlaying()
                        }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Playlist")
                        }
                        IconButton(onClick = {
                            renameTarget = pl
                            renameText = pl.name
                        }) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Rename Playlist",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { deleteTarget = pl }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete Playlist",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }

    val toRename = renameTarget
    if (toRename != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Playlist") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        viewModel.renamePlaylist(toRename.id, renameText)
                        renameTarget = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val toDelete = deleteTarget
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Playlist?") },
            text = { Text("Delete '${toDelete.name}' (${toDelete.trackCount} tracks)?") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deletePlaylist(toDelete.id)
                    deleteTarget = null
                }) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SmartEntryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.size(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SmartPlaylistDetailPage(
    title: String,
    tracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    onBack: () -> Unit,
    onNavigateNowPlaying: () -> Unit,
    sourcePlaylistId: Long? = null,
    sourcePlaylistName: String? = null
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "$title (${tracks.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider()
        if (tracks.isNotEmpty()) {
            PlaylistActionBar(
                tracks = tracks,
                viewModel = viewModel,
                onNavigateNowPlaying = onNavigateNowPlaying,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                sourcePlaylistId = sourcePlaylistId,
                sourcePlaylistName = sourcePlaylistName
            )
            HorizontalDivider()
        }
        TrackListContent(
            tracks = tracks,
            viewModel = viewModel,
            onNavigateNowPlaying = onNavigateNowPlaying
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SimilarSongsFilterPage(
    viewModel: PureMusicViewModel,
    onBack: () -> Unit,
    onNavigateNowPlaying: () -> Unit
) {
    val criteria by viewModel.similarCriteria.collectAsState()
    val matches by viewModel.similarResults.collectAsState()
    var longPressedMatchIndex by remember { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "${androidx.compose.ui.res.stringResource(com.lycoslane.puremusic.R.string.smart_mix_title)} (${matches.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        HorizontalDivider()

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (matches.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SimilarSongsFilter.availableGenreClusters.values.flatten().forEach { g ->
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
                    Text("Era / Year Range (${criteria.minYear}-${criteria.maxYear})")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
