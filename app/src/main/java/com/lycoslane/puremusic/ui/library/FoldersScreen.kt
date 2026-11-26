package com.lycoslane.puremusic.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.local.SafFolderNode
import com.lycoslane.puremusic.core.preferences.FolderDisplayMode
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import kotlinx.coroutines.launch

internal fun isHiddenFolderPath(folderPath: String): Boolean =
    folderPath.trim('/').split('/').any { it.isNotBlank() && it.startsWith('.') }

internal fun isHiddenFileName(pathOrUri: String): Boolean {
    val decoded = pathOrUri
        .replace("%2F", "/", ignoreCase = true)
        .replace("%3A", ":", ignoreCase = true)
        .replace("%2E", ".", ignoreCase = true)
    val fileName = decoded.substringAfterLast('/').substringAfterLast(':')
    return fileName.startsWith('.')
}

internal fun isHiddenTrack(track: TrackEntity): Boolean =
    isHiddenFolderPath(track.folderPath) || isHiddenFileName(track.contentUri ?: track.filePath)

@Composable
fun FoldersScreen(
    viewModel: PureMusicViewModel,
    reselectSignal: Int = 0,
    onNavigateNowPlaying: () -> Unit
) {
    val allTracks by viewModel.allTracks.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val visibleTracks = remember(allTracks, settings.hideHiddenFiles) {
        if (settings.hideHiddenFiles) allTracks.filterNot { isHiddenTrack(it) } else allTracks
    }

    if (settings.folderDisplayMode == FolderDisplayMode.SHOW_ALL_FOLDERS) {
        FlatFoldersBrowser(visibleTracks, viewModel, reselectSignal, onNavigateNowPlaying)
    } else {
        HierarchicalFoldersBrowser(visibleTracks, settings.hideHiddenFiles, viewModel, reselectSignal, onNavigateNowPlaying)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HierarchicalFoldersBrowser(
    allTracks: List<TrackEntity>,
    hideHiddenFiles: Boolean,
    viewModel: PureMusicViewModel,
    reselectSignal: Int,
    onNavigateNowPlaying: () -> Unit
) {
    var currentPath by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedFolderPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedTrackIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var folderPickerIsMove by remember { mutableStateOf<Boolean?>(null) }
    var availableSafFolders by remember { mutableStateOf<List<SafFolderNode>>(emptyList()) }
    var safFolders by remember { mutableStateOf<List<SafFolderNode>>(emptyList()) }
    var safRefreshTick by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsState()

    LaunchedEffect(allTracks, settings.musicRootPaths, safRefreshTick) {
        safFolders = viewModel.getSafFolders()
    }

    LaunchedEffect(hideHiddenFiles) {
        if (hideHiddenFiles) {
            val hiddenIdx = currentPath.indexOfFirst { it.startsWith('.') }
            if (hiddenIdx >= 0) {
                currentPath = currentPath.take(hiddenIdx)
            }
        }
    }

    val isMultiSelect = selectedFolderPaths.isNotEmpty() || selectedTrackIds.isNotEmpty()

    val segmentedTracks = remember(allTracks) {
        allTracks.map { track ->
            val segs = track.folderPath.trim('/').split('/').filter { it.isNotBlank() }
            segs to track
        }
    }

    val visibleSafFolders = remember(safFolders, hideHiddenFiles) {
        if (hideHiddenFiles) safFolders.filterNot { isHiddenFolderPath(it.folderPath) } else safFolders
    }

    val segmentedSafFolders = remember(visibleSafFolders) {
        visibleSafFolders.map { node ->
            node.folderPath.trim('/').split('/').filter { it.isNotBlank() }
        }
    }

    val rootFolders = remember(segmentedTracks, segmentedSafFolders) {
        (segmentedTracks.mapNotNull { it.first.firstOrNull() } + segmentedSafFolders.mapNotNull { it.firstOrNull() }).distinct()
    }
    val minDepth = if (rootFolders.size == 1) 1 else 0

    LaunchedEffect(rootFolders) {
        if (rootFolders.size == 1 && currentPath.isEmpty()) {
            currentPath = listOf(rootFolders.first())
        }
    }

    LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0) {
            if (isMultiSelect) {
                selectedFolderPaths = emptySet()
                selectedTrackIds = emptySet()
            } else if (currentPath.size > minDepth) {
                currentPath = currentPath.dropLast(1)
            }
        }
    }

    BackHandler(enabled = isMultiSelect || currentPath.size > minDepth) {
        if (isMultiSelect) {
            selectedFolderPaths = emptySet()
            selectedTrackIds = emptySet()
        } else {
            currentPath = currentPath.dropLast(1)
        }
    }

    val tracksUnderCurrent = remember(segmentedTracks, currentPath) {
        segmentedTracks
            .filter { (segs, _) ->
                segs.size >= currentPath.size && segs.take(currentPath.size) == currentPath
            }
            .map { it.second }
    }

    val childFolders = remember(segmentedTracks, segmentedSafFolders, currentPath) {
        val depth = currentPath.size
        val counts = sortedMapOf<String, Int>(String.CASE_INSENSITIVE_ORDER)
        segmentedSafFolders
            .filter { segs -> segs.size > depth && segs.take(depth) == currentPath }
            .forEach { segs -> counts.putIfAbsent(segs[depth], 0) }
        segmentedTracks
            .filter { (segs, _) -> segs.size > depth && segs.take(depth) == currentPath }
            .groupBy { (segs, _) -> segs[depth] }
            .forEach { (name, list) -> counts[name] = list.size }
        counts
    }

    val directTracks = remember(segmentedTracks, currentPath) {
        val depth = currentPath.size
        segmentedTracks
            .filter { (segs, _) -> segs.size == depth && segs == currentPath }
            .map { it.second }
            .sortedWith(compareBy<TrackEntity> { it.trackNumber }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isMultiSelect) {
            val totalSelected = selectedFolderPaths.size + selectedTrackIds.size
            Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            selectedFolderPaths = emptySet()
                            selectedTrackIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear Selection")
                        }
                        Text("$totalSelected selected", fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (totalSelected == 1) {
                            IconButton(onClick = { showRenameDialog = true }) {
                                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Rename")
                            }
                        }
                        IconButton(onClick = {
                            scope.launch {
                                val folders = viewModel.getSafFolders()
                                availableSafFolders = if (hideHiddenFiles) {
                                    folders.filterNot { isHiddenFolderPath(it.folderPath) }
                                } else {
                                    folders
                                }
                                folderPickerIsMove = false
                            }
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy to")
                        }
                        IconButton(onClick = {
                            scope.launch {
                                val folders = viewModel.getSafFolders()
                                availableSafFolders = if (hideHiddenFiles) {
                                    folders.filterNot { isHiddenFolderPath(it.folderPath) }
                                } else {
                                    folders
                                }
                                folderPickerIsMove = true
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move to")
                        }
                    }
                }
            }
        } else {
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentPath.isNotEmpty()) {
                        IconButton(onClick = { showNewFolderDialog = true }) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New Folder")
                        }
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
            }
        }
        HorizontalDivider()

        if (!isMultiSelect && currentPath.isNotEmpty() && tracksUnderCurrent.isNotEmpty()) {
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
                val fullFolderPath = (currentPath + folderName).joinToString("/")
                val isChecked = fullFolderPath in selectedFolderPaths
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                if (isMultiSelect) {
                                    selectedFolderPaths = if (isChecked) selectedFolderPaths - fullFolderPath else selectedFolderPaths + fullFolderPath
                                } else {
                                    currentPath = currentPath + folderName
                                }
                            },
                            onLongClick = {
                                selectedFolderPaths = selectedFolderPaths + fullFolderPath
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (isMultiSelect) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selectedFolderPaths = if (checked) selectedFolderPaths + fullFolderPath else selectedFolderPaths - fullFolderPath
                                }
                            )
                        } else {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.size(14.dp))
                        }
                        Column {
                            Text(folderName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$count tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!isMultiSelect) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
            }
            itemsIndexed(directTracks, key = { _, t -> t.id }) { idx, track ->
                val isChecked = track.id in selectedTrackIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                if (isMultiSelect) {
                                    selectedTrackIds = if (isChecked) selectedTrackIds - track.id else selectedTrackIds + track.id
                                } else {
                                    viewModel.playerController.playQueue(directTracks, idx)
                                    onNavigateNowPlaying()
                                }
                            },
                            onLongClick = {
                                selectedTrackIds = selectedTrackIds + track.id
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isMultiSelect) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { checked ->
                                selectedTrackIds = if (checked) selectedTrackIds + track.id else selectedTrackIds - track.id
                            }
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.size(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
            }
        }
    }

    if (showNewFolderDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        viewModel.createFolder(currentPath.joinToString("/"), newName)
                        safRefreshTick++
                        showNewFolderDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog) {
        val singleFolder = selectedFolderPaths.singleOrNull()
        val singleTrack = selectedTrackIds.singleOrNull()?.let { id -> directTracks.firstOrNull { it.id == id } }
        val initial = singleFolder?.substringAfterLast('/') ?: singleTrack?.title ?: ""
        var newName by remember(initial) { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        viewModel.renameFileOrFolder(singleTrack, singleFolder, newName)
                        showRenameDialog = false
                        selectedFolderPaths = emptySet()
                        selectedTrackIds = emptySet()
                    }
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    val isMoveMode = folderPickerIsMove
    if (isMoveMode != null) {
        AlertDialog(
            onDismissRequest = { folderPickerIsMove = null },
            title = { Text(if (isMoveMode) "Move to Folder" else "Copy to Folder") },
            text = {
                LazyColumn(modifier = Modifier.height(280.dp)) {
                    items(availableSafFolders) { node ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val tracksToProcess = directTracks.filter { it.id in selectedTrackIds }
                                    viewModel.moveOrCopyItems(
                                        tracks = tracksToProcess,
                                        folderPaths = selectedFolderPaths.toList(),
                                        targetFolderPath = node.folderPath,
                                        isMove = isMoveMode
                                    )
                                    folderPickerIsMove = null
                                    selectedFolderPaths = emptySet()
                                    selectedTrackIds = emptySet()
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.size(10.dp))
                            Text(node.folderPath, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { folderPickerIsMove = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FlatFoldersBrowser(
    allTracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    reselectSignal: Int,
    onNavigateNowPlaying: () -> Unit
) {
    val groupedByFolder = remember(allTracks) {
        allTracks.groupBy { it.folderPath }
            .mapValues { (_, list) ->
                list.sortedWith(compareBy<TrackEntity> { it.trackNumber }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
    var selectedFolder by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(groupedByFolder) {
        if (selectedFolder != null && selectedFolder !in groupedByFolder) {
            selectedFolder = null
        }
    }

    LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0 && selectedFolder != null) {
            selectedFolder = null
        }
    }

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
                items(groupedByFolder.entries.toList(), key = { it.key }) { (folderPath, tracks) ->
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
                                Text(folderPath.substringAfterLast("/").ifBlank { folderPath }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${tracks.size} tracks • $folderPath", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
