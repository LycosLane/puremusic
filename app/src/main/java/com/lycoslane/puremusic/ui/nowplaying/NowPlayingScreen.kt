package com.lycoslane.puremusic.ui.nowplaying

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.audio.EnergyFlow
import com.lycoslane.puremusic.core.audio.EqPresets
import com.lycoslane.puremusic.core.audio.LoopMode
import com.lycoslane.puremusic.core.audio.ShuffleMode
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import java.io.File
import kotlin.math.roundToInt

private enum class ActiveSheet { NONE, MOOD_MIX, AUDIO_EQ, QUEUE, METADATA_DIFF }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(viewModel: PureMusicViewModel) {
    val state by viewModel.playerState.collectAsState()
    val track = state.currentTrack
    var activeSheet by remember { mutableStateOf(ActiveSheet.NONE) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Hero Album Cover
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(0.76f)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            val bitmap = remember(track?.coverPath) {
                track?.coverPath?.let { path ->
                    if (File(path).exists()) BitmapFactory.decodeFile(path) else null
                }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = track?.album,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(72.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Track Title & Subtitle
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = track?.title ?: "No Track Selected",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (track != null) "${track.artist} · ${track.album}" else "Select a folder, album, or track to play",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        // Seekbar
        Column(modifier = Modifier.fillMaxWidth()) {
            val dur = state.durationMs.coerceAtLeast(1L)
            Slider(
                value = state.positionMs.toFloat().coerceIn(0f, dur.toFloat()),
                onValueChange = { viewModel.playerController.seekTo(it.toLong()) },
                valueRange = 0f..dur.toFloat()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMs(state.positionMs), style = MaterialTheme.typography.labelSmall)
                Text(formatMs(state.durationMs), style = MaterialTheme.typography.labelSmall)
            }
        }

        // Primary Transport Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.playerController.previousTrack() }) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous")
            }
            IconButton(onClick = { viewModel.playerController.seekBy(-10_000L) }) {
                Icon(Icons.Rounded.Replay10, contentDescription = "-10s")
            }
            FilledIconButton(
                onClick = { viewModel.playerController.togglePlayPause() },
                modifier = Modifier.size(64.dp),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play/Pause",
                    modifier = Modifier.size(32.dp)
                )
            }
            IconButton(onClick = { viewModel.playerController.seekBy(10_000L) }) {
                Icon(Icons.Rounded.Forward10, contentDescription = "+10s")
            }
            IconButton(onClick = { viewModel.playerController.nextTrack(userSkipped = true) }) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
            }
        }

        // Secondary Action Bar: Loop, Shuffle, Mood Mix, Queue, Audio/EQ
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            CompactActionButton(
                icon = if (state.loopMode == LoopMode.TRACK) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                label = when (state.loopMode) {
                    LoopMode.OFF -> "Loop: Off"
                    LoopMode.ALL -> "Loop: All"
                    LoopMode.TRACK -> "Loop: 1"
                },
                active = state.loopMode != LoopMode.OFF,
                onClick = { viewModel.playerController.cycleLoopMode() }
            )
            CompactActionButton(
                icon = Icons.Rounded.Shuffle,
                label = when (state.shuffleMode) {
                    ShuffleMode.OFF -> "Shuffle"
                    ShuffleMode.DYNAMIC -> "Next ${state.shuffleWindowSize}"
                    ShuffleMode.QUEUE -> "Queue Mix"
                },
                active = state.shuffleMode != ShuffleMode.OFF,
                onClick = { viewModel.playerController.cycleShuffleMode() }
            )
            CompactActionButton(
                icon = Icons.Rounded.AutoAwesome,
                label = "Mood Mix",
                active = state.moodMix.enabled,
                onClick = { activeSheet = ActiveSheet.MOOD_MIX }
            )
            CompactActionButton(
                icon = Icons.Rounded.QueueMusic,
                label = "Queue",
                active = false,
                onClick = { activeSheet = ActiveSheet.QUEUE }
            )
            CompactActionButton(
                icon = Icons.Rounded.Equalizer,
                label = "Audio/EQ",
                active = state.eqEnabled || state.pitchSemitones != 0,
                onClick = { activeSheet = ActiveSheet.AUDIO_EQ }
            )
        }
    }

    if (activeSheet != ActiveSheet.NONE) {
        ModalBottomSheet(onDismissRequest = { activeSheet = ActiveSheet.NONE }) {
            when (activeSheet) {
                ActiveSheet.MOOD_MIX -> MoodMixSheet(viewModel)
                ActiveSheet.AUDIO_EQ -> AudioEqEditSheet(
                    viewModel = viewModel,
                    onOpenMetadataDiff = { activeSheet = ActiveSheet.METADATA_DIFF }
                )
                ActiveSheet.QUEUE -> QueueSheet(viewModel)
                ActiveSheet.METADATA_DIFF -> track?.let {
                    MetadataDiffSheet(track = it, viewModel = viewModel, onClose = { activeSheet = ActiveSheet.NONE })
                }
                ActiveSheet.NONE -> Unit
            }
        }
    }
}

@Composable
private fun CompactActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(20.dp),
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun MoodMixSheet(viewModel: PureMusicViewModel) {
    val state by viewModel.playerState.collectAsState()
    val mix = state.moodMix
    val preview = remember(mix, state.currentTrack) { viewModel.previewMoodMixNext(mix) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Personal Mood Mix", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Offline auto-continue from your library", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = mix.enabled,
                onCheckedChange = { viewModel.playerController.updateMoodMix(mix.copy(enabled = it)) }
            )
        }

        // Discovery Slider: Familiar <-> Surprise Me
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Familiar", style = MaterialTheme.typography.labelMedium)
                Text(
                    text = when {
                        mix.discoveryWeight < 0.33f -> "Favorites"
                        mix.discoveryWeight > 0.66f -> "Rediscover"
                        else -> "Balanced Mix"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text("Surprise Me", style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = mix.discoveryWeight,
                onValueChange = { viewModel.playerController.updateMoodMix(mix.copy(discoveryWeight = it)) }
            )
        }

        // Visual Triangle Energy Flow Selector
        Text("Energy Flow", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EnergyFlowButton(
                flow = EnergyFlow.RAMP_UP,
                label = "Ramp Up",
                selected = mix.energyFlow == EnergyFlow.RAMP_UP,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.playerController.updateMoodMix(mix.copy(energyFlow = EnergyFlow.RAMP_UP)) }
            )
            EnergyFlowButton(
                flow = EnergyFlow.STEADY,
                label = "Steady",
                selected = mix.energyFlow == EnergyFlow.STEADY,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.playerController.updateMoodMix(mix.copy(energyFlow = EnergyFlow.STEADY)) }
            )
            EnergyFlowButton(
                flow = EnergyFlow.COOL_DOWN,
                label = "Cool Down",
                selected = mix.energyFlow == EnergyFlow.COOL_DOWN,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.playerController.updateMoodMix(mix.copy(energyFlow = EnergyFlow.COOL_DOWN)) }
            )
        }

        if (preview.isNotEmpty()) {
            Text("Next Auto-Picks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            preview.take(3).forEach { t ->
                Text("• ${t.title} — ${t.artist} (${t.bpm} BPM)", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun EnergyFlowButton(
    flow: EnergyFlow,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val fg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(modifier = Modifier.size(width = 28.dp, height = 18.dp)) {
            val path = Path().apply {
                when (flow) {
                    EnergyFlow.RAMP_UP -> {
                        moveTo(0f, size.height)
                        lineTo(size.width, size.height)
                        lineTo(size.width, 0f)
                        close()
                    }
                    EnergyFlow.STEADY -> {
                        addRect(androidx.compose.ui.geometry.Rect(0f, size.height * 0.35f, size.width, size.height * 0.65f))
                    }
                    EnergyFlow.COOL_DOWN -> {
                        moveTo(0f, 0f)
                        lineTo(0f, size.height)
                        lineTo(size.width, size.height)
                        close()
                    }
                }
            }
            drawPath(path = path, color = fg)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AudioEqEditSheet(viewModel: PureMusicViewModel, onOpenMetadataDiff: () -> Unit) {
    val state by viewModel.playerState.collectAsState()
    val track = state.currentTrack

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Equalizer & Audio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Switch(
                checked = state.eqEnabled,
                onCheckedChange = { viewModel.playerController.updateEqualizer(it, state.eqPreset, state.eqBandsMb) }
            )
        }

        // EQ Presets
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EqPresets.presets.keys.forEach { presetKey ->
                FilterChip(
                    selected = state.eqPreset == presetKey,
                    onClick = {
                        val bands = EqPresets.presets[presetKey] ?: listOf(0, 0, 0, 0, 0)
                        viewModel.playerController.updateEqualizer(true, presetKey, bands)
                    },
                    label = { Text(presetKey.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // 5-Band EQ Sliders
        val bandLabels = listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k")
        state.eqBandsMb.forEachIndexed { idx, levelMb ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(bandLabels.getOrElse(idx) { "" }, modifier = Modifier.weight(0.2f), style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = levelMb.toFloat(),
                    onValueChange = { newVal ->
                        val updated = state.eqBandsMb.toMutableList().apply { this[idx] = newVal.roundToInt() }
                        viewModel.playerController.updateEqualizer(true, "custom", updated)
                    },
                    valueRange = -1200f..1200f,
                    modifier = Modifier.weight(0.8f)
                )
            }
        }

        // Pitch & Speed
        Text("Pitch (Sing-Along): ${state.pitchSemitones} ST", style = MaterialTheme.typography.labelMedium)
        Slider(
            value = state.pitchSemitones.toFloat(),
            onValueChange = { viewModel.playerController.setSpeedAndPitch(state.speed, it.roundToInt()) },
            valueRange = -12f..12f,
            steps = 23
        )

        Text("Playback Speed: ${"%.2f".format(state.speed)}x", style = MaterialTheme.typography.labelMedium)
        Slider(
            value = state.speed,
            onValueChange = { viewModel.playerController.setSpeedAndPitch(it, state.pitchSemitones) },
            valueRange = 0.5f..2.0f
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Skip Intro/Outro Silence", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                Text("Only trims silence at track start & end", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.skipIntroOutroSilence,
                onCheckedChange = { viewModel.playerController.setSkipIntroOutroSilence(it) }
            )
        }

        // Non-Destructive Trim & Fade
        if (track != null) {
            Text("Non-Destructive Trim & Fade", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            var trimStart by remember(track.id) { mutableStateOf(track.trimStartMs / 1000f) }
            var trimEnd by remember(track.id) { mutableStateOf(track.trimEndMs / 1000f) }
            var fadeIn by remember(track.id) { mutableStateOf(track.fadeInMs / 1000f) }
            var fadeOut by remember(track.id) { mutableStateOf(track.fadeOutMs / 1000f) }

            Text("Start Trim: ${trimStart.roundToInt()}s  |  End Trim: ${trimEnd.roundToInt()}s", style = MaterialTheme.typography.labelSmall)
            Slider(value = trimStart, onValueChange = { trimStart = it }, valueRange = 0f..30f)
            Slider(value = trimEnd, onValueChange = { trimEnd = it }, valueRange = 0f..30f)
            Text("Fade-In: ${"%.1f".format(fadeIn)}s  |  Fade-Out: ${"%.1f".format(fadeOut)}s", style = MaterialTheme.typography.labelSmall)
            Slider(value = fadeIn, onValueChange = { fadeIn = it }, valueRange = 0f..10f)
            Slider(value = fadeOut, onValueChange = { fadeOut = it }, valueRange = 0f..10f)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.playerController.updateTrackTrimFade(
                            (trimStart * 1000).toLong(),
                            (trimEnd * 1000).toLong(),
                            (fadeIn * 1000).toLong(),
                            (fadeOut * 1000).toLong()
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Save Trim/Fade") }

                OutlinedButton(onClick = onOpenMetadataDiff, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Edit Tags")
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun QueueSheet(viewModel: PureMusicViewModel) {
    val state by viewModel.playerState.collectAsState()
    var playlistName by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Working Queue (${state.queue.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { viewModel.playerController.shuffleUpcomingQueue() }) {
                Text("Shuffle Queue")
            }
        }
        // Repeat X selector: Off, Repeat 5, Repeat 10, Repeat 20
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Repeat X:", style = MaterialTheme.typography.labelMedium)
            listOf(0 to "Off", 5 to "5", 10 to "10", 20 to "20").forEach { (xVal, label) ->
                FilterChip(
                    selected = state.repeatNextX == xVal,
                    onClick = { viewModel.playerController.setRepeatNextX(xVal) },
                    label = { Text(label) }
                )
            }
        }
        if (state.queue.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    placeholder = { Text("Playlist name…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    viewModel.saveCurrentQueueAsPlaylist(playlistName)
                    playlistName = ""
                }) {
                    Text("Save List")
                }
            }
        }
        LazyColumn(modifier = Modifier.height(300.dp)) {
            itemsIndexed(state.queue) { index, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.playerController.playQueue(state.queue, index) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (index == state.currentIndex) "▶ ${item.title}" else item.title,
                            fontWeight = if (index == state.currentIndex) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(item.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row {
                        IconButton(onClick = { viewModel.playerController.moveQueueItem(index, (index - 1).coerceAtLeast(0)) }) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up")
                        }
                        IconButton(onClick = { viewModel.playerController.moveQueueItem(index, (index + 1).coerceAtMost(state.queue.lastIndex)) }) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataDiffSheet(track: TrackEntity, viewModel: PureMusicViewModel, onClose: () -> Unit) {
    var query by remember { mutableStateOf("${track.artist} ${track.title}") }
    val candidates by viewModel.onlineCandidates.collectAsState()
    var selectedCandidateIdx by remember { mutableStateOf(0) }
    var useTitle by remember { mutableStateOf(true) }
    var useArtist by remember { mutableStateOf(true) }
    var useAlbum by remember { mutableStateOf(true) }
    var useYear by remember { mutableStateOf(true) }
    var useGenre by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Online Metadata Diff & File Tag Writer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = { viewModel.searchMetadataOnline(query) }) { Text("Search") }
        }

        val cand = candidates.getOrNull(selectedCandidateIdx)
        if (cand != null) {
            Text("Comparing against: ${cand.title} — ${cand.artist}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            DiffRow("Title", track.title, cand.title, useTitle) { useTitle = it }
            DiffRow("Artist", track.artist, cand.artist, useArtist) { useArtist = it }
            DiffRow("Album", track.album, cand.album, useAlbum) { useAlbum = it }
            DiffRow("Year", track.year.toString(), cand.year.toString(), useYear) { useYear = it }
            DiffRow("Genre", track.genre, cand.genre, useGenre) { useGenre = it }

            Button(
                onClick = {
                    val updated = track.copy(
                        title = if (useTitle && cand.title.isNotBlank()) cand.title else track.title,
                        artist = if (useArtist && cand.artist.isNotBlank()) cand.artist else track.artist,
                        album = if (useAlbum && cand.album.isNotBlank()) cand.album else track.album,
                        year = if (useYear && cand.year > 0) cand.year else track.year,
                        genre = if (useGenre && cand.genre.isNotBlank()) cand.genre else track.genre
                    )
                    viewModel.saveMetadataChanges(track, updated, cand.artworkUrl)
                    onClose()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Write Selected Tags Directly to Audio File")
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun DiffRow(label: String, currentVal: String, newVal: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = checked, onCheckedChange = onToggle)
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$currentVal  →  $newVal", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}
