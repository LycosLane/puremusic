package com.lycoslane.puremusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.ui.viewmodel.ArtistRole
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

@Composable
fun ArtistsScreen(viewModel: PureMusicViewModel, onNavigateNowPlaying: () -> Unit) {
    val allTracks by viewModel.allTracks.collectAsState()
    val role by viewModel.artistRole.collectAsState()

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
