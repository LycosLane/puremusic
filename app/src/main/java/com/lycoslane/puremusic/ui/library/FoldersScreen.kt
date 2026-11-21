package com.lycoslane.puremusic.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.preferences.FolderDisplayMode
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

/**
 * Calm, uniform Explorer-style Folder Browser.
 * Supports hierarchical layer-by-layer navigation (default) or flat all-subfolders mode.
 */
@Composable
fun FoldersScreen(viewModel: PureMusicViewModel, onNavigateNowPlaying: () -> Unit) {
    val allTracks by viewModel.allTracks.collectAsState()
    val settings by viewModel.settings.collectAsState()

    if (settings.folderDisplayMode == FolderDisplayMode.SHOW_ALL_FOLDERS) {
        FlatFoldersBrowser(allTracks, viewModel, onNavigateNowPlaying)
    } else {
        HierarchicalFoldersBrowser(allTracks, viewModel, onNavigateNowPlaying)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HierarchicalFoldersBrowser(
    allTracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    onNavigateNowPlaying: () -> Unit
) {
    var currentPath by remember { mutableStateOf<List<String>>(emptyList()) }
    var longPressedTrackIndex by remember { mutableStateOf<Int?>(null) }

    val segmentedTracks = remember(allTracks) {
        allTracks.map { track ->
            val segs = track.folderPath.trim('/').split('/').filter { it.isNotBlank() }
            segs to track
        }
    }

    val rootFolders = remember(segmentedTracks) {
        segmentedTracks.mapNotNull { it.first.firstOrNull() }.distinct()
    }
    val minDepth = if (rootFolders.size == 1) 1 else 0

    LaunchedEffect(rootFolders) {
        if (rootFolders.size == 1 && currentPath.isEmpty()) {
            currentPath = listOf(rootFolders.first())
        }
    }

    BackHandler(enabled = currentPath.size > minDepth) {
        currentPath = currentPath.dropLast(1)
    }

    val tracksUnderCurrent = remember(segmentedTracks, currentPath) {
        segmentedTracks
            .filter { (segs, _) ->
                segs.size >= currentPath.size && segs.take(currentPath.size) == currentPath
            }
            .map { it.second }
    }

    val childFolders = remember(segmentedTracks, currentPath) {
        val depth = currentPath.size
        segmentedTracks
            .filter { (segs, _) -> segs.size > depth && segs.take(depth) == currentPath }
            .groupBy { (segs, _) -> segs[depth] }
            .mapValues { (_, list) -> list.size }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    val directTracks = remember(segmentedTracks, currentPath) {
        val depth = currentPath.size
        segmentedTracks
            .filter { (segs, _) -> segs.size == depth && segs == currentPath }
            .map { it.second }
            .sortedWith(compareBy<TrackEntity> { it.trackNumber }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (currentPath.size > minDepth) {
                    IconButton(onClick = { currentPath = currentPath.dropLast(1) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                } else {
                    Spacer(modifier = Modifier.size(12.dp))
                }
                Text(
                    text = if (currentPath.isEmpty()) "Music Folders" else currentPath.joinToString(" / "),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (tracksUnderCurrent.isNotEmpty()) {
                TextButton(onClick = {
                    viewModel.playerController.playQueue(tracksUnderCurrent, 0)
                    onNavigateNowPlaying()
                }) {
                    Text("Play Folder")
                }
            }
        }
        HorizontalDivider()

        if (currentPath.isNotEmpty() && tracksUnderCurrent.isNotEmpty()) {
            PlaylistActionBar(
                tracks = tracksUnderCurrent,
                viewModel = viewModel,
                onNavigateNowPlaying = onNavigateNowPlaying,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            HorizontalDivider()
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(childFolders.entries.toList(), key = { it.key }) { (folderName, count) ->
                FolderRow(
                    name = folderName,
                    trackCount = count,
                    onClick = { currentPath = currentPath + folderName }
                )
                HorizontalDivider()
            }
            itemsIndexed(directTracks, key = { _, t -> t.id }) { idx, track ->
                TrackRowWithLongPress(
                    track = track,
                    onClick = {
                        viewModel.playerController.playQueue(directTracks, idx)
                        onNavigateNowPlaying()
                    },
                    onLongPress = { longPressedTrackIndex = idx }
                )
                HorizontalDivider()
            }
        }
    }

    val lpIdx = longPressedTrackIndex
    if (lpIdx != null && lpIdx in directTracks.indices) {
        ModalBottomSheet(onDismissRequest = { longPressedTrackIndex = null }) {
            TrackLongPressSheet(
                tracks = directTracks,
                index = lpIdx,
                viewModel = viewModel,
                onClose = { longPressedTrackIndex = null },
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
    }
}

@Composable
private fun FlatFoldersBrowser(
    allTracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    onNavigateNowPlaying: () -> Unit
) {
    val groupedByFolder = remember(allTracks) { allTracks.groupBy { it.folderPath }.toSortedMap() }
    var selectedFolder by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedFolder != null) {
        selectedFolder = null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (selectedFolder != null) {
                    IconButton(onClick = { selectedFolder = null }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
                Text(
                    text = selectedFolder?.substringAfterLast("/") ?: "All Music Folders (${groupedByFolder.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
                    FolderRow(
                        name = folderPath.substringAfterLast("/").ifBlank { folderPath },
                        trackCount = tracks.size,
                        onClick = { selectedFolder = folderPath }
                    )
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
private fun FolderRow(name: String, trackCount: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.size(14.dp))
            Column {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$trackCount tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
