package com.lycoslane.puremusic.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer

enum class FindCategory(val label: String) {
    ARTIST("Artist"),
    ALBUM("Album"),
    SONG("Song"),
    GENRE("Genre")
}

private data class FindEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverPath: String?,
    val tokens: List<String>,
    val tracks: List<TrackEntity>,
    val directTrack: TrackEntity? = null
)

private val findTokenSplitRegex = Regex("[\\s\\-_/&+.,()\\[\\]]+")

private fun normalizeFindPrefix(input: String): String {
    val pre = input.lowercase()
        .replace("ä", "a")
        .replace("ö", "o")
        .replace("ü", "u")
        .replace("ß", "s")
    val decomposed = Normalizer.normalize(pre, Normalizer.Form.NFD)
    val sb = StringBuilder(decomposed.length)
    for (ch in decomposed) {
        if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
        if (ch in 'a'..'z' || ch in '0'..'9') {
            sb.append(ch)
        }
    }
    return sb.toString()
}

private fun tokenizeFindName(name: String): List<String> {
    val rawTokens = name.split(findTokenSplitRegex)
        .map { normalizeFindPrefix(it) }
        .filter { it.isNotEmpty() }
    val full = normalizeFindPrefix(name)
    return if (full.isNotEmpty() && full !in rawTokens) rawTokens + full else rawTokens
}

private fun buildFindEntries(allTracks: List<TrackEntity>, category: FindCategory): List<FindEntry> =
    when (category) {
        FindCategory.ARTIST -> {
            allTracks.groupBy { it.artist.ifBlank { "Unknown Artist" } }
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .entries.map { (name, tracks) ->
                    FindEntry(
                        id = "artist_$name",
                        title = name,
                        subtitle = "${tracks.size} ${if (tracks.size == 1) "track" else "tracks"}",
                        coverPath = tracks.firstNotNullOfOrNull { it.coverPath },
                        tokens = tokenizeFindName(name),
                        tracks = tracks
                    )
                }
        }
        FindCategory.ALBUM -> {
            allTracks.groupBy { it.album.ifBlank { "Unknown Album" } }
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .entries.map { (name, tracks) ->
                    val sorted = tracks.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }, { it.title }))
                    val artistLabel = resolveAlbumDisplayArtist(sorted)
                    FindEntry(
                        id = "album_$name",
                        title = name,
                        subtitle = "$artistLabel • ${sorted.size} ${if (sorted.size == 1) "track" else "tracks"}",
                        coverPath = sorted.firstNotNullOfOrNull { it.coverPath },
                        tokens = tokenizeFindName(name),
                        tracks = sorted
                    )
                }
        }
        FindCategory.SONG -> {
            allTracks.sortedBy { it.title.lowercase() }
                .map { track ->
                    val subtitle = listOfNotNull(
                        track.artist.takeIf { it.isNotBlank() },
                        track.album.takeIf { it.isNotBlank() }
                    ).joinToString(" • ").ifBlank { "Track" }
                    FindEntry(
                        id = "song_${track.id}",
                        title = track.title.ifBlank { "Unknown Track" },
                        subtitle = subtitle,
                        coverPath = track.coverPath,
                        tokens = tokenizeFindName(track.title),
                        tracks = listOf(track),
                        directTrack = track
                    )
                }
        }
        FindCategory.GENRE -> {
            allTracks.groupBy { it.genre.ifBlank { "Unknown Genre" } }
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .entries.map { (name, tracks) ->
                    FindEntry(
                        id = "genre_$name",
                        title = name,
                        subtitle = "${tracks.size} ${if (tracks.size == 1) "track" else "tracks"}",
                        coverPath = tracks.firstNotNullOfOrNull { it.coverPath },
                        tokens = tokenizeFindName(name),
                        tracks = tracks
                    )
                }
        }
    }

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun FindScreen(
    viewModel: PureMusicViewModel,
    reselectSignal: Int = 0,
    onNavigateNowPlaying: () -> Unit
) {
    val allTracks by viewModel.allTracks.collectAsState()
    val findState by viewModel.findUiState.collectAsState()

    val category = findState.category
    val prefix = findState.prefix
    val searchQuery = findState.searchQuery
    val selectedIds = findState.selectedIds
    val multiSelectMode = findState.multiSelectMode

    var showPlaylistDialog by remember { mutableStateOf(false) }

    var entries by remember { mutableStateOf<List<FindEntry>>(emptyList()) }
    LaunchedEffect(allTracks, category) {
        entries = withContext(Dispatchers.Default) {
            buildFindEntries(allTracks, category)
        }
    }

    val selectedEntry = remember(entries, findState.selectedEntryId) {
        val id = findState.selectedEntryId ?: return@remember null
        entries.firstOrNull { it.id == id }
    }

    LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0) {
            when {
                multiSelectMode || selectedIds.isNotEmpty() -> viewModel.clearFindMultiSelect()
                selectedEntry != null -> viewModel.setFindSelectedEntryId(null)
                searchQuery.isNotEmpty() -> viewModel.setFindSearchQuery("")
                prefix.isNotEmpty() -> viewModel.setFindPrefix(prefix.dropLast(1))
            }
        }
    }

    BackHandler(
        enabled = multiSelectMode || selectedIds.isNotEmpty() || selectedEntry != null || prefix.isNotEmpty() || searchQuery.isNotEmpty()
    ) {
        when {
            multiSelectMode || selectedIds.isNotEmpty() -> viewModel.clearFindMultiSelect()
            selectedEntry != null -> viewModel.setFindSelectedEntryId(null)
            searchQuery.isNotEmpty() -> viewModel.setFindSearchQuery("")
            prefix.isNotEmpty() -> viewModel.setFindPrefix(prefix.dropLast(1))
        }
    }

    val currentDetail = selectedEntry
    if (currentDetail != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.setFindSelectedEntryId(null) }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                AlbumThumb(currentDetail.coverPath, Modifier.size(36.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${currentDetail.title} (${currentDetail.tracks.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentDetail.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider()
            if (currentDetail.tracks.isNotEmpty()) {
                PlaylistActionBar(
                    tracks = currentDetail.tracks,
                    viewModel = viewModel,
                    onNavigateNowPlaying = onNavigateNowPlaying,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                HorizontalDivider()
            }
            TrackListContent(
                tracks = currentDetail.tracks,
                viewModel = viewModel,
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
        return
    }

    val queryNorm = remember(searchQuery) { normalizeFindPrefix(searchQuery) }
    val activePrefix = if (queryNorm.isNotEmpty()) queryNorm else prefix

    val matchingEntries = remember(entries, activePrefix, searchQuery, queryNorm) {
        val raw = searchQuery.trim()
        val filtered = entries.filter { entry ->
            entry.tokens.any { it.startsWith(activePrefix) } ||
                (raw.isNotEmpty() && entry.title.contains(raw, ignoreCase = true))
        }
        if (raw.isEmpty()) {
            filtered
        } else {
            filtered.sortedWith(
                compareBy<FindEntry>(
                    { !it.title.startsWith(raw, ignoreCase = true) },
                    { entry -> entry.tokens.none { it.startsWith(queryNorm) } },
                    { it.title.lowercase() }
                )
            )
        }
    }

    val letterBuckets = remember(matchingEntries, activePrefix) {
        val exact = mutableListOf<FindEntry>()
        val groups = sortedMapOf<Char, MutableList<FindEntry>>(Comparator { a, b ->
            fun rank(c: Char) = when (c) {
                in 'A'..'Z' -> 0
                in '0'..'9' -> 1
                else -> 2
            }
            val rDiff = rank(a) - rank(b)
            if (rDiff != 0) rDiff else a.compareTo(b)
        })
        matchingEntries.forEach { entry ->
            val matchingTokens = entry.tokens.filter { it.startsWith(activePrefix) }
            if (matchingTokens.isEmpty()) {
                exact += entry
            } else {
                var addedExact = false
                val addedBuckets = mutableSetOf<Char>()
                matchingTokens.forEach { token ->
                    if (token.length <= activePrefix.length) {
                        if (!addedExact) {
                            exact += entry
                            addedExact = true
                        }
                    } else {
                        val ch = token[activePrefix.length].uppercaseChar()
                        val bucket = if (ch in 'A'..'Z' || ch in '0'..'9') ch else '#'
                        if (addedBuckets.add(bucket)) {
                            groups.getOrPut(bucket) { mutableListOf() }.add(entry)
                        }
                    }
                }
            }
        }
        exact to groups.entries.map { it.key to it.value.toList() }
    }

    val (exactMatches, buckets) = letterBuckets

    // Show the full scrollable list with covers & multi-select when:
    // - user typed 2+ search characters (e.g. "kontor"), OR
    // - few enough results remain (<= 35), OR
    // - only 1-2 prefix buckets remain (no meaningful letter filtering left)
    val showDirectList = remember(matchingEntries.size, buckets.size, searchQuery) {
        matchingEntries.size <= 35 ||
            searchQuery.trim().length >= 2 ||
            buckets.size <= 1 ||
            (buckets.size <= 2 && matchingEntries.size <= 60)
    }

    val selectedTracks = remember(matchingEntries, entries, selectedIds) {
        if (selectedIds.isEmpty()) emptyList()
        else {
            val ordered = (matchingEntries + entries).distinctBy { it.id }
            ordered.filter { it.id in selectedIds }.flatMap { it.tracks }
        }
    }

    val onEntryClick: (FindEntry) -> Unit = { entry ->
        if (multiSelectMode || selectedIds.isNotEmpty()) {
            viewModel.toggleFindMultiSelect(entry.id)
        } else {
            val direct = entry.directTrack
            if (direct != null) {
                val songPool = matchingEntries.mapNotNull { it.directTrack }
                val idx = songPool.indexOfFirst { it.id == direct.id }.coerceAtLeast(0)
                viewModel.playerController.playQueue(songPool.ifEmpty { listOf(direct) }, idx)
                onNavigateNowPlaying()
            } else {
                viewModel.setFindSelectedEntryId(entry.id)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            FindCategory.entries.forEachIndexed { idx, entry ->
                SegmentedButton(
                    selected = category == entry,
                    onClick = { viewModel.setFindCategory(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = FindCategory.entries.size)
                ) {
                    Text(entry.label, maxLines = 1)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setFindSearchQuery(it) },
                placeholder = { Text("Search ${category.label.lowercase()}s...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty() || prefix.isNotEmpty()) {
                        IconButton(onClick = {
                            viewModel.setFindSearchQuery("")
                            viewModel.setFindPrefix("")
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            if (showDirectList && matchingEntries.isNotEmpty()) {
                IconButton(
                    onClick = {
                        if (multiSelectMode || selectedIds.isNotEmpty()) {
                            viewModel.clearFindMultiSelect()
                        } else {
                            viewModel.setFindMultiSelectMode(true)
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Checklist,
                        contentDescription = "Multi-select",
                        tint = if (multiSelectMode || selectedIds.isNotEmpty()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        if (activePrefix.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FindBreadcrumbChip(
                        label = "All",
                        selected = false,
                        onClick = {
                            viewModel.setFindPrefix("")
                            viewModel.setFindSearchQuery("")
                        }
                    )
                    activePrefix.forEachIndexed { idx, ch ->
                        val stepPrefix = activePrefix.substring(0, idx + 1)
                        val isLast = idx == activePrefix.lastIndex
                        FindBreadcrumbChip(
                            label = ch.uppercase(),
                            selected = isLast,
                            onClick = {
                                viewModel.setFindPrefix(stepPrefix)
                                viewModel.setFindSearchQuery("")
                            }
                        )
                    }
                }
                if (prefix.isNotEmpty() && searchQuery.isEmpty()) {
                    Text(
                        text = "← Back",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { viewModel.setFindPrefix(prefix.dropLast(1)) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        HorizontalDivider()

        val maxExamples = when {
            buckets.size <= 1 || matchingEntries.size <= 16 -> Int.MAX_VALUE
            buckets.size == 2 -> 18
            buckets.size <= 4 -> 12
            else -> 8
        }

        if (matchingEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No matching ${category.label.lowercase()}s",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (showDirectList) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                item(key = "direct_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${matchingEntries.size} ${if (matchingEntries.size == 1) category.label.lowercase() else "${category.label.lowercase()}s"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (multiSelectMode || selectedIds.isNotEmpty()) {
                            TextButton(onClick = {
                                val allIds = matchingEntries.map { it.id }
                                val allSelected = allIds.all { it in selectedIds }
                                if (allSelected) {
                                    viewModel.clearFindMultiSelect()
                                } else {
                                    viewModel.selectAllFindEntries(allIds)
                                }
                            }) {
                                val allSelected = matchingEntries.all { it.id in selectedIds }
                                Text(if (allSelected) "Deselect all" else "Select all")
                            }
                        } else {
                            Text(
                                text = "Hold to select",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider()
                }
                items(matchingEntries, key = { it.id }) { entry ->
                    val isSelected = entry.id in selectedIds
                    FindDirectEntryRow(
                        entry = entry,
                        showCheckbox = multiSelectMode || selectedIds.isNotEmpty(),
                        selected = isSelected,
                        onClick = { onEntryClick(entry) },
                        onLongClick = { viewModel.toggleFindMultiSelect(entry.id) }
                    )
                    HorizontalDivider()
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (exactMatches.isNotEmpty()) {
                    item(key = "exact_matches") {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            exactMatches.forEach { entry ->
                                FindNameChip(
                                    name = entry.title,
                                    highlighted = entry.id in selectedIds || true,
                                    selected = entry.id in selectedIds,
                                    onClick = { onEntryClick(entry) },
                                    onLongClick = { viewModel.toggleFindMultiSelect(entry.id) }
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }

                items(buckets, key = { "${category.name}_${it.first}" }) { (letter, itemsInBucket) ->
                    val canDrillDown = letter in 'A'..'Z' || letter in '0'..'9'
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .clickable(enabled = canDrillDown) {
                                    viewModel.setFindPrefix(activePrefix + letter.lowercaseChar())
                                    viewModel.setFindSearchQuery("")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = letter.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }

                        FlowRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsInBucket.take(maxExamples).forEach { entry ->
                                val isSel = entry.id in selectedIds
                                FindNameChip(
                                    name = entry.title,
                                    highlighted = isSel,
                                    selected = isSel,
                                    onClick = { onEntryClick(entry) },
                                    onLongClick = { viewModel.toggleFindMultiSelect(entry.id) }
                                )
                            }
                            if (itemsInBucket.size > maxExamples && canDrillDown) {
                                Text(
                                    text = "+${itemsInBucket.size - maxExamples} more ›",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            viewModel.setFindPrefix(activePrefix + letter.lowercaseChar())
                                            viewModel.setFindSearchQuery("")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }

        if (multiSelectMode || selectedIds.isNotEmpty()) {
            Surface(tonalElevation = 4.dp, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${selectedIds.size} selected (${selectedTracks.size} ${if (selectedTracks.size == 1) "track" else "tracks"})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (matchingEntries.isNotEmpty()) {
                                TextButton(onClick = {
                                    viewModel.selectAllFindEntries(matchingEntries.map { it.id })
                                }) {
                                    Text("All")
                                }
                            }
                            TextButton(onClick = { viewModel.clearFindMultiSelect() }) {
                                Text("Clear")
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.appendTracksToQueue(selectedTracks)
                                viewModel.clearFindMultiSelect()
                            },
                            enabled = selectedTracks.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+ Queue")
                        }
                        OutlinedButton(
                            onClick = { showPlaylistDialog = true },
                            enabled = selectedTracks.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("+ Playlist")
                        }
                    }
                }
            }
        }
    }

    if (showPlaylistDialog && selectedTracks.isNotEmpty()) {
        FindAddToPlaylistDialog(
            tracks = selectedTracks,
            defaultNewName = searchQuery.trim(),
            viewModel = viewModel,
            onDismiss = { showPlaylistDialog = false },
            onCompleted = {
                showPlaylistDialog = false
                viewModel.clearFindMultiSelect()
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FindDirectEntryRow(
    entry: FindEntry,
    showCheckbox: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.surface
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showCheckbox) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (selected) "Selected" else "Not selected",
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        AlbumThumb(entry.coverPath, Modifier.size(44.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FindAddToPlaylistDialog(
    tracks: List<TrackEntity>,
    defaultNewName: String,
    viewModel: PureMusicViewModel,
    onDismiss: () -> Unit,
    onCompleted: () -> Unit
) {
    val existingPlaylists by viewModel.savedPlaylistsWithCount.collectAsState()
    var newName by remember { mutableStateOf(defaultNewName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add ${tracks.size} tracks to playlist") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.saveTracksAsNewPlaylist(newName.trim().ifBlank { "New Playlist" }, tracks)
                        onCompleted()
                    },
                    enabled = newName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create new playlist")
                }

                if (existingPlaylists.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Or add to existing playlist:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        items(existingPlaylists, key = { it.id }) { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        viewModel.appendTracksToPlaylist(pl.id, pl.name, tracks)
                                        onCompleted()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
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
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun FindBreadcrumbChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FindNameChip(
    name: String,
    highlighted: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (highlighted || selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (highlighted || selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = shape
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = if (highlighted || selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
