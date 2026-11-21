package com.lycoslane.puremusic.ui.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.R
import com.lycoslane.puremusic.core.audio.QueueRepeatMode
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueueScreen(
    viewModel: PureMusicViewModel,
    onBack: () -> Unit,
    onOpenSaveDialog: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val state by viewModel.playerState.collectAsState()
    val listState = rememberLazyListState()
    val upcomingCount = (state.queueItems.size - (state.currentIndex + 1)).coerceAtLeast(0)
    val shuffledMsgTemplate = stringResource(R.string.queue_shuffled_count)

    LaunchedEffect(state.currentIndex) {
        if (state.currentIndex in state.queueItems.indices) {
            listState.animateScrollToItem((state.currentIndex - 1).coerceAtLeast(0))
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "${stringResource(R.string.queue_title)} (${state.queueItems.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    enabled = upcomingCount >= 2,
                    onClick = {
                        val count = viewModel.playerController.shuffleUpcomingQueue()
                        if (count >= 2) {
                            onShowMessage(shuffledMsgTemplate.format(count))
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.shuffle_queue), maxLines = 1)
                }
                IconButton(
                    enabled = state.queueItems.isNotEmpty(),
                    onClick = onOpenSaveDialog
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = stringResource(R.string.queue_save_as_playlist),
                        tint = if (state.queueItems.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Repeat selector: Off, 5, 10, 20, All
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = stringResource(R.string.queue_repeat_label),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
            val modes = listOf(
                QueueRepeatMode.OFF to stringResource(R.string.queue_repeat_off),
                QueueRepeatMode.NEXT_5 to "5",
                QueueRepeatMode.NEXT_10 to "10",
                QueueRepeatMode.NEXT_20 to "20",
                QueueRepeatMode.ALL to stringResource(R.string.queue_repeat_all)
            )
            modes.forEach { (mode, label) ->
                FilterChip(
                    selected = state.queueRepeatMode == mode,
                    onClick = { viewModel.playerController.setQueueRepeatMode(mode) },
                    label = { Text(label) }
                )
            }
        }

        HorizontalDivider()

        if (state.queueItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.queue_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val repeatWindowEnd = if (state.queueRepeatMode.windowSize > 0) {
                minOf(state.queueItems.lastIndex, state.currentIndex + state.queueRepeatMode.windowSize - 1)
            } else {
                -1
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                itemsIndexed(
                    items = state.queueItems,
                    key = { _, item -> item.uid }
                ) { index, item ->
                    val isCurrent = index == state.currentIndex
                    val isInRepeatWindow = repeatWindowEnd >= state.currentIndex &&
                        index in state.currentIndex..repeatWindowEnd

                    val rowBackground = when {
                        isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        isInRepeatWindow -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                        else -> MaterialTheme.colorScheme.surface
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBackground)
                            .clickable { viewModel.playerController.playQueueItemAt(index) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isInRepeatWindow || isCurrent) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (isCurrent) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.secondary
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            } else {
                                Spacer(modifier = Modifier.width(12.dp))
                            }

                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isInRepeatWindow) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.track.title,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.track.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = index > 0,
                                onClick = { viewModel.playerController.moveQueueItem(index, index - 1) }
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                enabled = index < state.queueItems.lastIndex,
                                onClick = { viewModel.playerController.moveQueueItem(index, index + 1) }
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                            }
                            if (state.queueItems.size > 1) {
                                IconButton(
                                    onClick = { viewModel.playerController.removeQueueItem(index) }
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
fun QuickSaveQueueFallback(onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.queue_save_as_playlist),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = { Text("Playlist name...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onSave(name) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.queue_save_as_playlist))
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}
