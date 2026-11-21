package com.lycoslane.puremusic.ui.library

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import java.io.File

@Composable
fun PlaylistActionBar(
    tracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    onNavigateNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
    sourcePlaylistId: Long? = null,
    sourcePlaylistName: String? = null
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(
            onClick = {
                viewModel.playerController.playQueue(
                    tracks = tracks,
                    startIndex = 0,
                    shuffleQueue = false,
                    sourcePlaylistId = sourcePlaylistId,
                    sourcePlaylistName = sourcePlaylistName
                )
                onNavigateNowPlaying()
            },
            modifier = Modifier.weight(1f)
        ) {
            Text("Queue", maxLines = 1)
        }
        OutlinedButton(
            onClick = {
                viewModel.playerController.playQueue(
                    tracks = tracks,
                    startIndex = 0,
                    shuffleQueue = false,
                    loopMode = LoopMode.ALL,
                    sourcePlaylistId = sourcePlaylistId,
                    sourcePlaylistName = sourcePlaylistName
                )
                onNavigateNowPlaying()
            },
            modifier = Modifier.weight(1.25f)
        ) {
            Text("Queue & Repeat", maxLines = 1)
        }
        OutlinedButton(
            onClick = {
                viewModel.playerController.playQueue(
                    tracks = tracks,
                    startIndex = 0,
                    shuffleQueue = true,
                    sourcePlaylistId = sourcePlaylistId,
                    sourcePlaylistName = sourcePlaylistName
                )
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
fun TrackListContent(
    tracks: List<TrackEntity>,
    viewModel: PureMusicViewModel,
    onNavigateNowPlaying: () -> Unit,
    modifier: Modifier = Modifier
) {
    var longPressedIndex by remember { mutableStateOf<Int?>(null) }

    LazyColumn(modifier = modifier.fillMaxSize()) {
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
fun TrackRowWithLongPress(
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
fun TrackLongPressSheet(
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
fun AlbumThumb(coverPath: String?, modifier: Modifier = Modifier) {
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
