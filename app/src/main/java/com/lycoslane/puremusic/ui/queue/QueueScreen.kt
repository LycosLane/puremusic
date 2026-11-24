package com.lycoslane.puremusic.ui.queue

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lycoslane.puremusic.R
import com.lycoslane.puremusic.core.audio.QueueItem
import com.lycoslane.puremusic.core.audio.QueueRepeatMode
import com.lycoslane.puremusic.ui.library.AlbumThumb
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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

    var isEditMode by remember { mutableStateOf(false) }
    var selectedUids by remember { mutableStateOf(setOf<Long>()) }
    var quickMenuUid by remember { mutableStateOf<Long?>(null) }
    var showPartyModeSheet by remember { mutableStateOf(false) }
    var draggedUid by remember { mutableStateOf<Long?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(0) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var editRowHeightPx by remember { mutableIntStateOf(160) }

    BackHandler(enabled = isEditMode) {
        isEditMode = false
        selectedUids = emptySet()
        draggedUid = null
        dragOffsetY = 0f
    }

    LaunchedEffect(state.queueItems) {
        val validUids = state.queueItems.map { it.uid }.toSet()
        if (selectedUids.any { it !in validUids }) {
            selectedUids = selectedUids.intersect(validUids)
        }
        if (state.queueItems.isEmpty()) {
            isEditMode = false
        }
    }

    LaunchedEffect(state.currentIndex) {
        if (!isEditMode && state.currentIndex in state.queueItems.indices) {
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
                IconButton(onClick = {
                    if (isEditMode) {
                        isEditMode = false
                        selectedUids = emptySet()
                    } else {
                        onBack()
                    }
                }) {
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!isEditMode) {
                    FilterChip(
                        selected = state.partyModeEnabled,
                        onClick = { showPartyModeSheet = true },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(
                                text = if (state.partyModeEnabled) {
                                    stringResource(R.string.party_mode_chip_on, state.partyCrossfadeSeconds)
                                } else {
                                    stringResource(R.string.party_mode_chip_off)
                                },
                                maxLines = 1
                            )
                        }
                    )
                    IconButton(
                        enabled = upcomingCount >= 2,
                        onClick = {
                            viewModel.playerController.shuffleUpcomingQueue()
                            onShowMessage(shuffledMsgTemplate.format(upcomingCount))
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = stringResource(R.string.shuffle_queue),
                            tint = if (upcomingCount >= 2) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        )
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
                if (state.queueItems.isNotEmpty()) {
                    IconButton(onClick = {
                        if (isEditMode) {
                            isEditMode = false
                            selectedUids = emptySet()
                            draggedUid = null
                            dragOffsetY = 0f
                        } else {
                            isEditMode = true
                        }
                    }) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                            contentDescription = if (isEditMode) stringResource(R.string.queue_done_editing) else stringResource(R.string.queue_edit_mode),
                            tint = if (isEditMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (isEditMode) {
            // Multi-select Edit Action Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.queue_selected_count, selectedUids.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            enabled = selectedUids.isNotEmpty(),
                            onClick = { viewModel.playerController.moveSelectedQueueItems(selectedUids, -1) }
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up")
                        }
                        IconButton(
                            enabled = selectedUids.isNotEmpty(),
                            onClick = { viewModel.playerController.moveSelectedQueueItems(selectedUids, 1) }
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down")
                        }
                        IconButton(
                            enabled = selectedUids.isNotEmpty(),
                            onClick = { viewModel.playerController.moveSelectedQueueItemsToNext(selectedUids) }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.PlaylistPlay,
                                contentDescription = stringResource(R.string.queue_move_next)
                            )
                        }
                        IconButton(
                            enabled = selectedUids.isNotEmpty(),
                            onClick = {
                                viewModel.playerController.removeQueueItems(selectedUids)
                                selectedUids = emptySet()
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.queue_remove),
                                tint = if (selectedUids.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val allSelected = selectedUids.size == state.queueItems.size && state.queueItems.isNotEmpty()
                        TextButton(onClick = {
                            selectedUids = if (allSelected) {
                                emptySet()
                            } else {
                                state.queueItems.map { it.uid }.toSet()
                            }
                        }) {
                            Text(
                                text = if (allSelected) stringResource(R.string.queue_clear_selection) else stringResource(R.string.queue_select_all),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        } else {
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
                    val isSelected = item.uid in selectedUids

                    val rowBackground = when {
                        isEditMode && isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        isInRepeatWindow -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                        else -> MaterialTheme.colorScheme.surface
                    }

                    if (isEditMode) {
                        val isDraggingThis = draggedUid == item.uid
                        val activeTargetIdx = if (draggedUid != null && state.queueItems.isNotEmpty()) {
                            (dragStartIndex + (dragOffsetY / editRowHeightPx.coerceAtLeast(1)).roundToInt())
                                .coerceIn(0, state.queueItems.lastIndex)
                        } else {
                            -1
                        }
                        val isDropTarget = draggedUid != null && activeTargetIdx == index && !isDraggingThis
                        val movingGroupCount = if (isSelected && selectedUids.size > 1) selectedUids.size else 1
                        QueueEditRow(
                            index = index,
                            item = item,
                            isCurrent = isCurrent,
                            isSelected = isSelected,
                            isDragging = isDraggingThis,
                            isDropTarget = isDropTarget,
                            dragTranslationY = if (isDraggingThis) dragOffsetY else 0f,
                            movingGroupCount = movingGroupCount,
                            rowBackground = rowBackground,
                            onMeasuredHeight = { h -> if (h > 0) editRowHeightPx = h },
                            onToggleSelect = {
                                selectedUids = if (isSelected) selectedUids - item.uid else selectedUids + item.uid
                            },
                            onLongPress = {
                                selectedUids = selectedUids + item.uid
                                quickMenuUid = item.uid
                            },
                            onDragStart = {
                                draggedUid = item.uid
                                dragStartIndex = index
                                dragOffsetY = 0f
                            },
                            onDragDelta = { deltaY -> dragOffsetY += deltaY },
                            onDragFinish = {
                                val targetIdx = if (state.queueItems.isEmpty()) {
                                    0
                                } else {
                                    (dragStartIndex + (dragOffsetY / editRowHeightPx.coerceAtLeast(1)).roundToInt())
                                        .coerceIn(0, state.queueItems.lastIndex)
                                }
                                viewModel.playerController.moveQueueGroup(item.uid, selectedUids, targetIdx)
                                draggedUid = null
                                dragOffsetY = 0f
                            },
                            onDragCancel = {
                                draggedUid = null
                                dragOffsetY = 0f
                            }
                        )
                    } else {
                        QueueSwipeRow(
                            index = index,
                            item = item,
                            isCurrent = isCurrent,
                            isInRepeatWindow = isInRepeatWindow,
                            rowBackground = rowBackground,
                            canMoveUp = index > 0,
                            canMoveDown = index < state.queueItems.lastIndex,
                            onClick = { viewModel.playerController.playQueueItemAt(index) },
                            onLongPress = {
                                isEditMode = true
                                selectedUids = setOf(item.uid)
                            },
                            onMoveUp = { viewModel.playerController.moveQueueItem(index, index - 1) },
                            onMoveDown = { viewModel.playerController.moveQueueItem(index, index + 1) },
                            onSwipeRemove = { viewModel.playerController.removeQueueItems(setOf(item.uid)) }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }

    val qmUid = quickMenuUid
    val qmIdx = if (qmUid != null) state.queueItems.indexOfFirst { it.uid == qmUid } else -1
    if (qmUid != null && qmIdx in state.queueItems.indices) {
        val targetItem = state.queueItems[qmIdx]
        val targetTrack = targetItem.track
        ModalBottomSheet(onDismissRequest = { quickMenuUid = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = targetTrack.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                HorizontalDivider()

                TextButton(
                    onClick = {
                        selectedUids = selectedUids + state.queueItems.subList(0, qmIdx + 1).map { it.uid }
                        quickMenuUid = null
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.queue_mark_and_above))
                }

                TextButton(
                    onClick = {
                        selectedUids = selectedUids + state.queueItems.subList(qmIdx, state.queueItems.size).map { it.uid }
                        quickMenuUid = null
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.queue_mark_and_below))
                }

                if (targetTrack.artist.isNotBlank()) {
                    TextButton(
                        onClick = {
                            selectedUids = selectedUids + state.queueItems
                                .filter { it.track.artist.equals(targetTrack.artist, ignoreCase = true) }
                                .map { it.uid }
                            quickMenuUid = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.queue_mark_same_artist, targetTrack.artist))
                    }
                }

                if (targetTrack.composer.isNotBlank()) {
                    TextButton(
                        onClick = {
                            selectedUids = selectedUids + state.queueItems
                                .filter { it.track.composer.equals(targetTrack.composer, ignoreCase = true) }
                                .map { it.uid }
                            quickMenuUid = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.queue_mark_same_composer, targetTrack.composer))
                    }
                }

                if (targetTrack.album.isNotBlank()) {
                    TextButton(
                        onClick = {
                            selectedUids = selectedUids + state.queueItems
                                .filter { it.track.album.equals(targetTrack.album, ignoreCase = true) }
                                .map { it.uid }
                            quickMenuUid = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.queue_mark_same_album, targetTrack.album))
                    }
                }

                if (targetTrack.artist.isNotBlank()) {
                    TextButton(
                        onClick = {
                            val removedUids = state.queueItems
                                .filter { it.track.artist.equals(targetTrack.artist, ignoreCase = true) }
                                .map { it.uid }
                                .toSet()
                            viewModel.playerController.removeQueueItemsByArtist(targetTrack.artist)
                            selectedUids = selectedUids - removedUids
                            quickMenuUid = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.queue_delete_all_artist, targetTrack.artist),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showPartyModeSheet) {
        ModalBottomSheet(onDismissRequest = { showPartyModeSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                com.lycoslane.puremusic.ui.components.PartyModeControlsSection(
                    enabled = state.partyModeEnabled,
                    crossfadeSeconds = state.partyCrossfadeSeconds,
                    bpmMatchEnabled = state.partyBpmMatchEnabled,
                    onUpdate = { en, sec, bpm -> viewModel.playerController.updatePartyMode(en, sec, bpm) }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueEditRow(
    index: Int,
    item: QueueItem,
    isCurrent: Boolean,
    isSelected: Boolean,
    isDragging: Boolean,
    isDropTarget: Boolean,
    dragTranslationY: Float,
    movingGroupCount: Int,
    rowBackground: androidx.compose.ui.graphics.Color,
    onMeasuredHeight: (Int) -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragFinish: () -> Unit,
    onDragCancel: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragDelta by rememberUpdatedState(onDragDelta)
    val latestDragFinish by rememberUpdatedState(onDragFinish)
    val latestDragCancel by rememberUpdatedState(onDragCancel)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 2f else 0f)
            .graphicsLayer {
                translationY = dragTranslationY
                if (isDragging) {
                    scaleX = 1.02f
                    scaleY = 1.02f
                    shadowElevation = 10f
                }
            }
            .onSizeChanged { onMeasuredHeight(it.height) }
    ) {
        if (isDropTarget) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isDragging) MaterialTheme.colorScheme.secondaryContainer else rowBackground)
                .combinedClickable(onClick = onToggleSelect, onLongClick = onLongPress)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() }
            )
            Spacer(modifier = Modifier.width(6.dp))
            AlbumThumb(item.track.coverPath, Modifier.size(42.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isCurrent) "▶ ${item.track.title}" else "${index + 1}. ${item.track.title}",
                    fontWeight = if (isCurrent || isSelected || isDragging) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isDragging && movingGroupCount > 1) {
                        "${item.track.artist}  •  Moving $movingGroupCount selected"
                    } else {
                        item.track.artist
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDragging && movingGroupCount > 1) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .pointerInput(item.uid) {
                        detectDragGestures(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestDragStart()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestDragDelta(dragAmount.y)
                            },
                            onDragEnd = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestDragFinish()
                            },
                            onDragCancel = {
                                latestDragCancel()
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = "Reorder",
                    tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueSwipeRow(
    index: Int,
    item: QueueItem,
    isCurrent: Boolean,
    isInRepeatWindow: Boolean,
    rowBackground: androidx.compose.ui.graphics.Color,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSwipeRemove: () -> Unit
) {
    val latestRemove by rememberUpdatedState(onSwipeRemove)
    val haptic = LocalHapticFeedback.current
    val thresholdFraction = 0.45f
    var rowWidthPx by remember { mutableIntStateOf(0) }
    var dismissStateHolder: SwipeToDismissBoxState? = null

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.Settled) {
                true
            } else {
                val offset = runCatching { dismissStateHolder?.requireOffset() }.getOrNull() ?: 0f
                val fraction = if (rowWidthPx > 0) abs(offset) / rowWidthPx.toFloat() else 0f
                fraction >= thresholdFraction
            }
        },
        positionalThreshold = { totalDistance -> totalDistance * thresholdFraction }
    )
    dismissStateHolder = dismissState

    val swipeFraction by remember {
        derivedStateOf {
            val offset = runCatching { dismissState.requireOffset() }.getOrDefault(0f)
            if (rowWidthPx > 0) (abs(offset) / rowWidthPx.toFloat()).coerceIn(0f, 1f) else 0f
        }
    }
    val reachedThreshold = swipeFraction >= thresholdFraction

    LaunchedEffect(reachedThreshold) {
        if (reachedThreshold) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            latestRemove()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        modifier = Modifier.onSizeChanged { rowWidthPx = it.width },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val bgAlpha = (0.35f + (swipeFraction / thresholdFraction).coerceIn(0f, 1f) * 0.65f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = bgAlpha))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.alpha((swipeFraction / 0.15f).coerceIn(0f, 1f))
                ) {
                    Text(
                        text = stringResource(R.string.queue_remove),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.queue_remove),
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBackground)
                .combinedClickable(onClick = onClick, onLongClick = onLongPress)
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
                Spacer(modifier = Modifier.width(6.dp))

                AlbumThumb(item.track.coverPath, Modifier.size(42.dp))
                Spacer(modifier = Modifier.width(10.dp))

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
                    enabled = canMoveUp,
                    onClick = onMoveUp
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    enabled = canMoveDown,
                    onClick = onMoveDown
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
