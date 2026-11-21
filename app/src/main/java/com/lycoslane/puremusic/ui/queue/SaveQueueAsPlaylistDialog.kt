package com.lycoslane.puremusic.ui.queue

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.R
import com.lycoslane.puremusic.core.database.PlaylistWithCount
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

private enum class SaveScope {
    ALL_QUEUE,
    CURRENT_AND_UPCOMING,
    NEXT_X_UPCOMING,
    SESSION_HISTORY,
    TODAY_PLAYED,
    LAST_X_PLAYED
}

private const val LARGE_PLAYLIST_THRESHOLD = 200

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SaveQueueAsPlaylistDialog(
    viewModel: PureMusicViewModel,
    onDismiss: () -> Unit
) {
    val state by viewModel.playerState.collectAsState()
    val existingPlaylists by viewModel.savedPlaylistsWithCount.collectAsState()
    val todayTracks by viewModel.todayPlayedTracks.collectAsState()
    val recentTracks by viewModel.recentHistoryTracks.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.refreshHistorySnapshots()
    }

    var selectedScope by remember { mutableStateOf(SaveScope.ALL_QUEUE) }
    var nextXCount by remember { mutableIntStateOf(20) }
    var lastXCount by remember { mutableIntStateOf(20) }
    var playlistName by remember { mutableStateOf("") }

    var pendingOverwriteTarget by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var showLargeWarning by remember { mutableStateOf(false) }

    val allQueueTracks = state.queue
    val upcomingTracks = remember(allQueueTracks, state.currentIndex) {
        if (state.currentIndex in allQueueTracks.indices) allQueueTracks.drop(state.currentIndex) else allQueueTracks
    }
    val nextXTracks = remember(upcomingTracks, nextXCount) { upcomingTracks.take(nextXCount) }
    val sessionTracks = state.sessionHistory
    val lastXTracks = remember(recentTracks, lastXCount) { recentTracks.takeLast(lastXCount) }

    val selectedTracks: List<TrackEntity> = when (selectedScope) {
        SaveScope.ALL_QUEUE -> allQueueTracks
        SaveScope.CURRENT_AND_UPCOMING -> upcomingTracks
        SaveScope.NEXT_X_UPCOMING -> nextXTracks
        SaveScope.SESSION_HISTORY -> sessionTracks
        SaveScope.TODAY_PLAYED -> todayTracks
        SaveScope.LAST_X_PLAYED -> lastXTracks
    }

    val trimmedName = playlistName.trim()
    val matchingPlaylist = remember(trimmedName, existingPlaylists) {
        if (trimmedName.isBlank()) null
        else existingPlaylists.firstOrNull { it.name.equals(trimmedName, ignoreCase = true) }
    }

    fun executeSave() {
        if (selectedTracks.isEmpty()) return
        val target = matchingPlaylist
        if (target != null) {
            viewModel.overwriteExistingPlaylist(target.id, target.name, selectedTracks)
        } else {
            viewModel.saveTracksAsNewPlaylist(trimmedName.ifBlank { "Saved Queue" }, selectedTracks)
        }
        onDismiss()
    }

    fun requestSave() {
        if (selectedTracks.isEmpty()) return
        val target = matchingPlaylist
        if (target != null) {
            pendingOverwriteTarget = target
            return
        }
        if (selectedTracks.size > LARGE_PLAYLIST_THRESHOLD) {
            showLargeWarning = true
            return
        }
        executeSave()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.queue_save_as_playlist),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Text(
            text = stringResource(R.string.save_playlist_what),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )

        ScopeRadioRow(
            selected = selectedScope == SaveScope.ALL_QUEUE,
            label = stringResource(R.string.save_scope_all_queue, allQueueTracks.size),
            enabled = allQueueTracks.isNotEmpty(),
            onClick = { selectedScope = SaveScope.ALL_QUEUE }
        )
        ScopeRadioRow(
            selected = selectedScope == SaveScope.CURRENT_AND_UPCOMING,
            label = stringResource(R.string.save_scope_upcoming, upcomingTracks.size),
            enabled = upcomingTracks.isNotEmpty(),
            onClick = { selectedScope = SaveScope.CURRENT_AND_UPCOMING }
        )
        ScopeRadioRow(
            selected = selectedScope == SaveScope.NEXT_X_UPCOMING,
            label = stringResource(R.string.save_scope_next_x, nextXCount, nextXTracks.size),
            enabled = upcomingTracks.isNotEmpty(),
            onClick = { selectedScope = SaveScope.NEXT_X_UPCOMING }
        )
        if (selectedScope == SaveScope.NEXT_X_UPCOMING) {
            FlowRow(
                modifier = Modifier.padding(start = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(10, 20, 50).forEach { count ->
                    FilterChip(
                        selected = nextXCount == count,
                        onClick = { nextXCount = count },
                        label = { Text("$count") }
                    )
                }
            }
        }
        ScopeRadioRow(
            selected = selectedScope == SaveScope.SESSION_HISTORY,
            label = stringResource(R.string.save_scope_session, sessionTracks.size),
            enabled = sessionTracks.isNotEmpty(),
            onClick = { selectedScope = SaveScope.SESSION_HISTORY }
        )
        ScopeRadioRow(
            selected = selectedScope == SaveScope.TODAY_PLAYED,
            label = stringResource(R.string.save_scope_today, todayTracks.size),
            enabled = todayTracks.isNotEmpty(),
            onClick = { selectedScope = SaveScope.TODAY_PLAYED }
        )
        ScopeRadioRow(
            selected = selectedScope == SaveScope.LAST_X_PLAYED,
            label = stringResource(R.string.save_scope_last_x, lastXCount, lastXTracks.size),
            enabled = recentTracks.isNotEmpty(),
            onClick = { selectedScope = SaveScope.LAST_X_PLAYED }
        )
        if (selectedScope == SaveScope.LAST_X_PLAYED) {
            FlowRow(
                modifier = Modifier.padding(start = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(10, 20, 50).forEach { count ->
                    FilterChip(
                        selected = lastXCount == count,
                        onClick = { lastXCount = count },
                        label = { Text("$count") }
                    )
                }
            }
        }

        HorizontalDivider()

        OutlinedTextField(
            value = playlistName,
            onValueChange = { playlistName = it },
            label = { Text(stringResource(R.string.save_playlist_name_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (existingPlaylists.isNotEmpty()) {
            Text(
                text = stringResource(R.string.save_playlist_existing),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 160.dp)
            ) {
                items(existingPlaylists, key = { it.id }) { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { playlistName = pl.name }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pl.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (matchingPlaylist?.id == pl.id) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${pl.trackCount} tracks",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(android.R.string.cancel))
            }
            Button(
                enabled = selectedTracks.isNotEmpty(),
                onClick = { requestSave() },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    if (matchingPlaylist != null) {
                        stringResource(R.string.save_playlist_action_overwrite)
                    } else {
                        stringResource(R.string.save_playlist_action_save)
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    val overwriteTarget = pendingOverwriteTarget
    if (overwriteTarget != null) {
        val diff = overwriteTarget.trackCount - selectedTracks.size
        val message = if (diff > 0) {
            stringResource(
                R.string.save_playlist_confirm_overwrite_shorter,
                overwriteTarget.name,
                overwriteTarget.trackCount,
                selectedTracks.size,
                diff
            )
        } else {
            stringResource(
                R.string.save_playlist_confirm_overwrite_body,
                overwriteTarget.name,
                overwriteTarget.trackCount,
                selectedTracks.size
            )
        }
        AlertDialog(
            onDismissRequest = { pendingOverwriteTarget = null },
            title = { Text(stringResource(R.string.save_playlist_confirm_overwrite_title)) },
            text = { Text(message) },
            confirmButton = {
                Button(onClick = {
                    pendingOverwriteTarget = null
                    if (selectedTracks.size > LARGE_PLAYLIST_THRESHOLD) {
                        showLargeWarning = true
                    } else {
                        executeSave()
                    }
                }) {
                    Text(stringResource(R.string.save_playlist_action_overwrite))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOverwriteTarget = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    if (showLargeWarning) {
        AlertDialog(
            onDismissRequest = { showLargeWarning = false },
            title = { Text(stringResource(R.string.save_playlist_confirm_large_title)) },
            text = { Text(stringResource(R.string.save_playlist_confirm_large_body, selectedTracks.size)) },
            confirmButton = {
                Button(onClick = {
                    showLargeWarning = false
                    executeSave()
                }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLargeWarning = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun ScopeRadioRow(
    selected: Boolean,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = if (enabled) onClick else null, enabled = enabled)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
    }
}
