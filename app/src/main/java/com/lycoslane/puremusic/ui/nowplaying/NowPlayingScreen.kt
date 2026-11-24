package com.lycoslane.puremusic.ui.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.R
import com.lycoslane.puremusic.core.audio.EnergyFlow
import com.lycoslane.puremusic.core.audio.EqPresets
import com.lycoslane.puremusic.core.audio.LoopMode
import com.lycoslane.puremusic.core.audio.ShuffleMode
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.ui.components.AudioOutputPill
import com.lycoslane.puremusic.ui.components.EqPresetsManagerDialog
import com.lycoslane.puremusic.ui.components.LyricsSheet
import com.lycoslane.puremusic.ui.components.rememberCoverAccentColor
import com.lycoslane.puremusic.ui.components.rememberCoverBitmap
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import java.io.File
import kotlin.math.roundToInt

private enum class ActiveSheet { NONE, MOOD_MIX, AUDIO_EQ, PARTY_MODE, METADATA_DIFF, LYRICS }

private val placeholderGenres = setOf(
    "other", "unknown", "unbekannt", "miscellaneous", "genre", "none", "n/a", "(12)"
)

private fun isIncompleteMetadata(track: TrackEntity): Boolean =
    track.genre.isBlank() ||
        track.genre.trim().lowercase() in placeholderGenres ||
        track.year <= 0 ||
        track.artist.equals("Unknown Artist", ignoreCase = true)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    viewModel: PureMusicViewModel,
    onOpenQueue: () -> Unit = {}
) {
    val state by viewModel.playerState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val track = state.currentTrack
    var activeSheet by remember { mutableStateOf(ActiveSheet.NONE) }
    val coverAccent by animateColorAsState(
        targetValue = rememberCoverAccentColor(track?.coverPath, MaterialTheme.colorScheme.primary),
        label = "coverAccent"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        coverAccent.copy(alpha = 0.16f),
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Hero Album Cover (with smooth dual-cover transition during crossfade)
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(0.76f)
                .aspectRatio(1f),
            contentAlignment = Alignment.Center
        ) {
            val outgoing = state.outgoingTrack
            val p = if (outgoing != null && state.crossfadeProgress > 0f) {
                state.crossfadeProgress.coerceIn(0f, 1f)
            } else {
                0f
            }

            if (outgoing != null && p > 0f) {
                HeroCoverArtCard(
                    track = outgoing,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = -36.dp.toPx() * p
                            val s = 1f - 0.12f * p
                            scaleX = s
                            scaleY = s
                            alpha = 1f - 0.75f * p
                        }
                )
            }

            HeroCoverArtCard(
                track = track,
                modifier = Modifier
                    .fillMaxSize()
                    .let { base ->
                        if (outgoing != null && p > 0f) {
                            base.graphicsLayer {
                                translationX = 48.dp.toPx() * (1f - p)
                                val s = 0.92f + 0.08f * p
                                scaleX = s
                                scaleY = s
                                alpha = p
                            }
                        } else {
                            base
                        }
                    }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Track Title & Subtitle + Optional Opt-In Lyrics Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                horizontalAlignment = if (settings.lyricsEnabled && track != null) Alignment.Start else Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = track?.title ?: "No Track Selected",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (settings.lyricsEnabled && track != null) TextAlign.Start else TextAlign.Center
                )
                Text(
                    text = if (track != null) "${track.artist} · ${track.album}" else "Select a folder, album, or track to play",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (settings.lyricsEnabled && track != null) TextAlign.Start else TextAlign.Center
                )
            }
            if (settings.lyricsEnabled && track != null) {
                FilterChip(
                    selected = activeSheet == ActiveSheet.LYRICS,
                    onClick = {
                        activeSheet = if (activeSheet == ActiveSheet.LYRICS) ActiveSheet.NONE else ActiveSheet.LYRICS
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            text = if (activeSheet == ActiveSheet.LYRICS) "Hide Lyrics" else "Lyrics",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        }

        if (track != null && isIncompleteMetadata(track)) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                onClick = { activeSheet = ActiveSheet.METADATA_DIFF }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = "Complete Song Info",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        // Grouped Transport Card (Seekbar + Primary Transport Controls)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val dur = state.durationMs.coerceAtLeast(1L)
                var isScrubbing by remember(track?.id) { mutableStateOf(false) }
                var scrubPosMs by remember(track?.id) { mutableStateOf(0f) }
                val displayPosMs = if (isScrubbing) scrubPosMs.toLong() else state.positionMs

                Slider(
                    value = (if (isScrubbing) scrubPosMs else state.positionMs.toFloat()).coerceIn(0f, dur.toFloat()),
                    onValueChange = {
                        isScrubbing = true
                        scrubPosMs = it
                    },
                    onValueChangeFinished = {
                        if (isScrubbing) {
                            viewModel.playerController.seekTo(scrubPosMs.toLong())
                            isScrubbing = false
                        }
                    },
                    valueRange = 0f..dur.toFloat()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatMs(displayPosMs), style = MaterialTheme.typography.labelSmall)
                    Text(formatMs(state.durationMs), style = MaterialTheme.typography.labelSmall)
                }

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
            }
        }

        // Sneak preview of next track (configurable in Settings)
        val nextTrack = if (settings.showNextUpPreview) {
            when {
                state.loopMode == LoopMode.TRACK -> track
                state.moodMix.enabled && state.moodMixPreview.isNotEmpty() -> state.moodMixPreview.firstOrNull()
                else -> state.queueItems.getOrNull(state.currentIndex + 1)?.track
                    ?: if (state.loopMode == LoopMode.ALL && state.queueItems.size > 1 && state.currentIndex == state.queueItems.lastIndex) {
                        state.queueItems.firstOrNull()?.track
                    } else {
                        null
                    }
            }
        } else {
            null
        }
        if (nextTrack != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .clickable(onClick = onOpenQueue)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.lycoslane.puremusic.ui.library.AlbumThumb(
                    coverPath = nextTrack.coverPath,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "${stringResource(R.string.player_up_next)}: ${nextTrack.title} · ${nextTrack.artist}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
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
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = "Queue",
                active = false,
                onClick = onOpenQueue
            )
            CompactActionButton(
                icon = Icons.Rounded.Equalizer,
                label = "Audio/EQ",
                active = state.eqEnabled || state.pitchSemitones != 0 || state.partyModeEnabled || state.sleepTimerRemainingSec > 0,
                onClick = { activeSheet = ActiveSheet.AUDIO_EQ }
            )
        }

        // Thumb-zone Output Switcher & Sleep Timer / Queue Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AudioOutputPill(trackKey = track?.id)
            if (state.sleepTimerRemainingSec > 0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    onClick = { activeSheet = ActiveSheet.AUDIO_EQ }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        val min = (state.sleepTimerRemainingSec + 59) / 60
                        Text(
                            text = "${min}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    onClick = onOpenQueue
                ) {
                    val queueLabel = if (state.queueItems.isNotEmpty()) {
                        "Queue ${state.currentIndex + 1}/${state.queueItems.size}"
                    } else {
                        "Queue"
                    }
                    Text(
                        text = queueLabel,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    if (activeSheet != ActiveSheet.NONE) {
        ModalBottomSheet(onDismissRequest = { activeSheet = ActiveSheet.NONE }) {
            when (activeSheet) {
                ActiveSheet.MOOD_MIX -> MoodMixSheet(
                    viewModel = viewModel,
                    onOpenPartyMode = { activeSheet = ActiveSheet.PARTY_MODE }
                )
                ActiveSheet.AUDIO_EQ -> AudioEqEditSheet(
                    viewModel = viewModel,
                    onOpenMetadataDiff = { activeSheet = ActiveSheet.METADATA_DIFF }
                )
                ActiveSheet.PARTY_MODE -> Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    com.lycoslane.puremusic.ui.components.PartyModeControlsSection(
                        enabled = state.partyModeEnabled,
                        crossfadeSeconds = state.partyCrossfadeSeconds,
                        bpmMatchEnabled = state.partyBpmMatchEnabled,
                        onUpdate = { en, sec, bpm -> viewModel.playerController.updatePartyMode(en, sec, bpm) }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
                ActiveSheet.METADATA_DIFF -> track?.let {
                    MetadataDiffSheet(track = it, viewModel = viewModel, onClose = { activeSheet = ActiveSheet.NONE })
                }
                ActiveSheet.LYRICS -> track?.let { currentTrack ->
                    val lyricsFlow = remember(currentTrack.id) { viewModel.observeLyrics(currentTrack.id) }
                    val lyrics by lyricsFlow.collectAsState(initial = null)
                    val isFetchingLyrics by viewModel.isFetchingLyrics.collectAsState()
                    LyricsSheet(
                        track = currentTrack,
                        lyrics = lyrics,
                        positionMs = state.positionMs,
                        isFetchingOnline = isFetchingLyrics,
                        onLoadOffline = { viewModel.loadLocalLyricsIfMissing(currentTrack) },
                        onFindOnline = { viewModel.fetchLyricsOnline(currentTrack) },
                        onSeekMs = { targetMs -> viewModel.playerController.seekTo(targetMs) },
                        onNudgeOffsetMs = { delta -> viewModel.nudgeLyricsOffset(currentTrack.id, delta) },
                        onResetOffset = { viewModel.resetLyricsOffset(currentTrack.id) },
                        onClose = { activeSheet = ActiveSheet.NONE }
                    )
                }
                ActiveSheet.NONE -> Unit
            }
        }
    }
}

@Composable
private fun HeroCoverArtCard(track: TrackEntity?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        val bitmap = com.lycoslane.puremusic.ui.components.rememberCoverBitmap(track?.coverPath)
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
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
private fun MoodMixSheet(
    viewModel: PureMusicViewModel,
    onOpenPartyMode: () -> Unit
) {
    val state by viewModel.playerState.collectAsState()
    val allTracks by viewModel.allTracks.collectAsState()
    val mix = state.moodMix
    val preview = if (mix.enabled) state.moodMixPreview else emptyList()
    LaunchedEffect(mix.enabled, state.currentTrack?.id, allTracks.size) {
        if (mix.enabled && state.moodMixPreview.isEmpty() && allTracks.isNotEmpty()) {
            viewModel.playerController.refreshMoodMixPreview()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.mood_mix_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (mix.enabled) {
                        "Playing instead of queue • Turn off to resume queue at #1"
                    } else {
                        "Offline auto-continue from your library"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = mix.enabled,
                onCheckedChange = { viewModel.playerController.updateMoodMix(mix.copy(enabled = it)) }
            )
        }

        // Discovery Slider: Similar <-> Surprise Me
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.mood_mix_familiar), style = MaterialTheme.typography.labelMedium)
                Text(
                    text = when {
                        mix.discoveryWeight < 0.33f -> stringResource(R.string.mood_mix_familiar)
                        mix.discoveryWeight > 0.66f -> stringResource(R.string.mood_mix_surprise)
                        else -> stringResource(R.string.mood_mix_balanced)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(stringResource(R.string.mood_mix_surprise), style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = mix.discoveryWeight,
                onValueChange = { viewModel.playerController.updateMoodMix(mix.copy(discoveryWeight = it)) }
            )
        }

        // Stay in Era Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.mood_mix_stay_in_era),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.mood_mix_stay_in_era_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = mix.stayInEra,
                onCheckedChange = { viewModel.playerController.updateMoodMix(mix.copy(stayInEra = it)) }
            )
        }

        // Prominent Party Mode / Crossfade Entry
        OutlinedButton(
            onClick = onOpenPartyMode,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (state.partyModeEnabled) {
                    stringResource(R.string.party_mode_status_on, state.partyCrossfadeSeconds)
                } else {
                    stringResource(R.string.party_mode_status_off)
                }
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

        if (mix.enabled) {
            androidx.compose.material3.HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Up Next in Mood Mix (${preview.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Queue paused",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (preview.isEmpty()) {
                Text(
                    text = "No matching tracks available in library yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    preview.forEachIndexed { idx, t ->
                        val coverBmp = rememberCoverBitmap(t.coverPath)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .clickable { viewModel.playerController.playMoodMixTrack(t) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(18.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (coverBmp != null) {
                                    Image(
                                        bitmap = coverBmp,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = t.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildString {
                                    append(t.artist)
                                    if (t.bpm > 0) append(" • ${t.bpm} BPM")
                                    if (t.genre.isNotBlank()) append(" • ${t.genre}")
                                }
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = formatMs(t.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioEqEditSheet(viewModel: PureMusicViewModel, onOpenMetadataDiff: () -> Unit) {
    val state by viewModel.playerState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val track = state.currentTrack
    val eqPresets = settings.eqPresets
    val activePreset = eqPresets.firstOrNull { it.id == state.eqPreset }
    val isModifiedFromSelected = activePreset != null && activePreset.bandsMb != state.eqBandsMb
    val isModifiedBuiltIn = activePreset?.isBuiltIn == true &&
        EqPresets.defaultBandsFor(activePreset.id)?.let { it != state.eqBandsMb } == true
    var showPresetsDialog by remember { mutableStateOf(false) }
    var showSaveNewDialog by remember { mutableStateOf(false) }
    var saveNewName by remember { mutableStateOf("") }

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

        // EQ Presets & 5-Band EQ Sliders (visible only while EQ is enabled; band positions remain saved)
        AnimatedVisibility(visible = state.eqEnabled) {
            val quickPresets = remember(eqPresets, state.eqPreset) {
                val top = eqPresets.take(4)
                val extraActive = eqPresets.firstOrNull { it.id == state.eqPreset }
                if (extraActive != null && top.none { it.id == extraActive.id }) {
                    eqPresets.take(3) + extraActive
                } else {
                    top
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    quickPresets.forEach { preset ->
                        val isSelected = state.eqPreset == preset.id
                        val chipText = if (isSelected && isModifiedFromSelected) "${preset.name}*" else preset.name
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.playerController.updateEqualizer(true, preset.id, preset.bandsMb) },
                            label = { Text(chipText, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { showPresetsDialog = true },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("More (${eqPresets.size})", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    )
                }

                val bandLabels = listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k")
                var dragBands by remember(state.eqBandsMb) { mutableStateOf(state.eqBandsMb) }
                dragBands.forEachIndexed { idx, levelMb ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(bandLabels.getOrElse(idx) { "" }, modifier = Modifier.weight(0.2f), style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = levelMb.toFloat(),
                            onValueChange = { newVal ->
                                dragBands = dragBands.toMutableList().apply { this[idx] = newVal.roundToInt() }
                            },
                            onValueChangeFinished = {
                                val keepId = activePreset?.id ?: "custom"
                                viewModel.playerController.updateEqualizer(true, keepId, dragBands)
                            },
                            valueRange = -1200f..1200f,
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                }

                if (isModifiedFromSelected || activePreset == null || isModifiedBuiltIn) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (activePreset != null && isModifiedFromSelected) {
                            OutlinedButton(
                                onClick = { viewModel.saveEqPreset(activePreset.id, activePreset.name, state.eqBandsMb) }
                            ) {
                                Text("Save ${activePreset.name}", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                saveNewName = ""
                                showSaveNewDialog = true
                            }
                        ) {
                            Text("Save as New", maxLines = 1)
                        }
                        if (activePreset?.isBuiltIn == true && isModifiedBuiltIn) {
                            TextButton(
                                onClick = { viewModel.resetBuiltInEqPreset(activePreset.id) }
                            ) {
                                Text("Reset Default")
                            }
                        }
                    }
                }
            }
        }

        if (showPresetsDialog) {
            EqPresetsManagerDialog(
                presets = eqPresets,
                activePresetId = state.eqPreset,
                currentBandsMb = state.eqBandsMb,
                onSelectPreset = { preset ->
                    viewModel.playerController.updateEqualizer(true, preset.id, preset.bandsMb)
                },
                onSaveNewPreset = { name, bands ->
                    viewModel.saveEqPreset(null, name, bands)
                },
                onRenamePreset = { id, newName, bands ->
                    viewModel.saveEqPreset(id, newName, bands)
                },
                onDeletePreset = { id ->
                    viewModel.deleteEqPreset(id)
                },
                onResetBuiltIn = { id ->
                    viewModel.resetBuiltInEqPreset(id)
                },
                onDismiss = { showPresetsDialog = false }
            )
        }

        if (showSaveNewDialog) {
            AlertDialog(
                onDismissRequest = { showSaveNewDialog = false },
                title = { Text("Save New EQ Preset") },
                text = {
                    OutlinedTextField(
                        value = saveNewName,
                        onValueChange = { saveNewName = it },
                        placeholder = { Text("e.g. Car Audio") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        enabled = saveNewName.isNotBlank(),
                        onClick = {
                            viewModel.saveEqPreset(null, saveNewName.trim(), state.eqBandsMb)
                            showSaveNewDialog = false
                        }
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { showSaveNewDialog = false }) { Text("Cancel") }
                }
            )
        }

        // Pitch & Speed (apply onValueChangeFinished to avoid flooding SonicAudioProcessor mid-drag)
        var dragPitch by remember(state.pitchSemitones) { mutableStateOf(state.pitchSemitones.toFloat()) }
        var dragSpeed by remember(state.speed) { mutableStateOf(state.speed) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pitch (Sing-Along): ${dragPitch.roundToInt()} ST", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state.pitchSemitones != 0 || state.speed != 1.0f) {
                    TextButton(onClick = {
                        dragPitch = 0f
                        dragSpeed = 1.0f
                        viewModel.playerController.setSpeedAndPitch(1.0f, 0)
                    }) {
                        Text("Reset")
                    }
                }
                TextButton(onClick = {
                    dragPitch = 0f
                    dragSpeed = 1.0f
                    viewModel.playerController.resetAudioEngine()
                }) {
                    Text("Reset Audio")
                }
            }
        }
        Slider(
            value = dragPitch,
            onValueChange = { dragPitch = it },
            onValueChangeFinished = {
                viewModel.playerController.setSpeedAndPitch(dragSpeed, dragPitch.roundToInt())
            },
            valueRange = -12f..12f,
            steps = 23
        )

        Text("Playback Speed: ${"%.2f".format(dragSpeed)}x", style = MaterialTheme.typography.labelMedium)
        Slider(
            value = dragSpeed,
            onValueChange = { dragSpeed = it },
            onValueChangeFinished = {
                viewModel.playerController.setSpeedAndPitch(dragSpeed, dragPitch.roundToInt())
            },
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

        com.lycoslane.puremusic.ui.components.PartyModeControlsSection(
            enabled = state.partyModeEnabled,
            crossfadeSeconds = state.partyCrossfadeSeconds,
            bpmMatchEnabled = state.partyBpmMatchEnabled,
            onUpdate = { en, sec, bpm -> viewModel.playerController.updatePartyMode(en, sec, bpm) }
        )

        // Sleep Timer
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val sleepLabel = if (state.sleepTimerRemainingSec > 0) {
                val mins = state.sleepTimerRemainingSec / 60
                val secs = state.sleepTimerRemainingSec % 60
                "Sleep Timer (%02d:%02d)".format(mins, secs)
            } else {
                "Sleep Timer"
            }
            Text(sleepLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                    val active = (mins == 0 && state.sleepTimerRemainingSec == 0) ||
                        (mins > 0 && state.sleepTimerRemainingSec > 0 && ((state.sleepTimerRemainingSec + 59) / 60) in (mins - 14)..mins)
                    FilterChip(
                        selected = active,
                        onClick = { viewModel.playerController.setSleepTimerMinutes(mins) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataDiffSheet(track: TrackEntity, viewModel: PureMusicViewModel, onClose: () -> Unit) {
    val targetTrack = remember(track.id) { track }
    var query by remember(targetTrack.id) { mutableStateOf("${targetTrack.artist} ${targetTrack.title}") }
    val candidates by viewModel.onlineCandidates.collectAsState()
    var selectedCandidateIdx by remember(targetTrack.id, candidates) { mutableStateOf(0) }
    var useTitle by remember(targetTrack.id) { mutableStateOf(true) }
    var useArtist by remember(targetTrack.id) { mutableStateOf(true) }
    var useAlbum by remember(targetTrack.id) { mutableStateOf(true) }
    var useYear by remember(targetTrack.id) { mutableStateOf(true) }
    var useGenre by remember(targetTrack.id) { mutableStateOf(true) }

    androidx.compose.runtime.DisposableEffect(targetTrack.id) {
        viewModel.clearOnlineCandidates()
        onDispose { viewModel.clearOnlineCandidates() }
    }

    val quickGenres = listOf(
        "Goa", "Techno", "House", "Dance", "Pop", "K-Pop",
        "Rock", "Hip-Hop", "Film", "Acoustic", "Kinderlieder"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Complete Song Info", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = "Quick 1-Tap Genre (offline)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            quickGenres.forEach { genre ->
                FilterChip(
                    selected = track.genre.equals(genre, ignoreCase = true),
                    onClick = {
                        viewModel.saveMetadataChanges(targetTrack, targetTrack.copy(genre = genre), null)
                        onClose()
                    },
                    label = { Text(genre, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Text(
            text = "Online Lookup (iTunes / MusicBrainz)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = { viewModel.searchMetadataOnline(query) }) { Text("Search") }
        }

        val cand = candidates.getOrNull(selectedCandidateIdx)
        if (cand != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Comparing against: ${cand.title} - ${cand.artist}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (candidates.size > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                selectedCandidateIdx = (selectedCandidateIdx - 1 + candidates.size) % candidates.size
                            }
                        ) { Text("<") }
                        Text("${selectedCandidateIdx + 1}/${candidates.size}", style = MaterialTheme.typography.labelSmall)
                        TextButton(
                            onClick = {
                                selectedCandidateIdx = (selectedCandidateIdx + 1) % candidates.size
                            }
                        ) { Text(">") }
                    }
                }
            }
            DiffRow("Title", targetTrack.title, cand.title, useTitle) { useTitle = it }
            DiffRow("Artist", targetTrack.artist, cand.artist, useArtist) { useArtist = it }
            DiffRow("Album", targetTrack.album, cand.album, useAlbum) { useAlbum = it }
            DiffRow("Year", targetTrack.year.toString(), cand.year.toString(), useYear) { useYear = it }
            DiffRow("Genre", targetTrack.genre, cand.genre, useGenre) { useGenre = it }

            Button(
                onClick = {
                    val updated = targetTrack.copy(
                        title = if (useTitle && cand.title.isNotBlank()) cand.title else targetTrack.title,
                        artist = if (useArtist && cand.artist.isNotBlank()) cand.artist else targetTrack.artist,
                        album = if (useAlbum && cand.album.isNotBlank()) cand.album else targetTrack.album,
                        year = if (useYear && cand.year > 0) cand.year else targetTrack.year,
                        genre = if (useGenre && cand.genre.isNotBlank()) cand.genre else targetTrack.genre
                    )
                    viewModel.saveMetadataChanges(targetTrack, updated, cand.artworkUrl)
                    onClose()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save & Write Tags to Audio File")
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
