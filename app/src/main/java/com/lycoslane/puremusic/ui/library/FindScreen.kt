package com.lycoslane.puremusic.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
                        tokens = tokenizeFindName(name),
                        tracks = tracks
                    )
                }
        }
        FindCategory.ALBUM -> {
            allTracks.groupBy { it.album.ifBlank { "Unknown Album" } }
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .entries.map { (name, tracks) ->
                    FindEntry(
                        id = "album_$name",
                        title = name,
                        tokens = tokenizeFindName(name),
                        tracks = tracks.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }, { it.title }))
                    )
                }
        }
        FindCategory.SONG -> {
            allTracks.sortedBy { it.title.lowercase() }
                .map { track ->
                    FindEntry(
                        id = "song_${track.id}",
                        title = track.title.ifBlank { "Unknown Track" },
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
                        tokens = tokenizeFindName(name),
                        tracks = tracks
                    )
                }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindScreen(
    viewModel: PureMusicViewModel,
    reselectSignal: Int = 0,
    onNavigateNowPlaying: () -> Unit
) {
    val allTracks by viewModel.allTracks.collectAsState()
    var category by remember { mutableStateOf(FindCategory.ARTIST) }
    var selectedEntry by remember { mutableStateOf<FindEntry?>(null) }
    var prefix by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0) {
            when {
                selectedEntry != null -> selectedEntry = null
                searchQuery.isNotEmpty() -> searchQuery = ""
                prefix.isNotEmpty() -> prefix = prefix.dropLast(1)
            }
        }
    }

    BackHandler(enabled = selectedEntry != null || prefix.isNotEmpty() || searchQuery.isNotEmpty()) {
        when {
            selectedEntry != null -> selectedEntry = null
            searchQuery.isNotEmpty() -> searchQuery = ""
            prefix.isNotEmpty() -> prefix = prefix.dropLast(1)
        }
    }

    var entries by remember { mutableStateOf<List<FindEntry>>(emptyList()) }
    LaunchedEffect(allTracks, category) {
        entries = withContext(Dispatchers.Default) {
            buildFindEntries(allTracks, category)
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
                IconButton(onClick = { selectedEntry = null }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "${currentDetail.title} (${currentDetail.tracks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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

    val matchingEntries = remember(entries, activePrefix, searchQuery) {
        val raw = searchQuery.trim()
        entries.filter { entry ->
            entry.tokens.any { it.startsWith(activePrefix) } ||
                (raw.isNotEmpty() && entry.title.contains(raw, ignoreCase = true))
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

    val onEntryClick: (FindEntry) -> Unit = { entry ->
        val direct = entry.directTrack
        if (direct != null) {
            val songPool = matchingEntries.mapNotNull { it.directTrack }
            val idx = songPool.indexOfFirst { it.id == direct.id }.coerceAtLeast(0)
            viewModel.playerController.playQueue(songPool.ifEmpty { listOf(direct) }, idx)
            onNavigateNowPlaying()
        } else {
            selectedEntry = entry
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
                    onClick = {
                        category = entry
                        selectedEntry = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = FindCategory.entries.size)
                ) {
                    Text(entry.label, maxLines = 1)
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search ${category.label.lowercase()}s...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty() || prefix.isNotEmpty()) {
                    IconButton(onClick = {
                        searchQuery = ""
                        prefix = ""
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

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
                            prefix = ""
                            searchQuery = ""
                        }
                    )
                    activePrefix.forEachIndexed { idx, ch ->
                        val stepPrefix = activePrefix.substring(0, idx + 1)
                        val isLast = idx == activePrefix.lastIndex
                        FindBreadcrumbChip(
                            label = ch.uppercase(),
                            selected = isLast,
                            onClick = {
                                prefix = stepPrefix
                                searchQuery = ""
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
                            .clickable { prefix = prefix.dropLast(1) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        HorizontalDivider()

        val (exactMatches, buckets) = letterBuckets
        val maxExamples = when {
            buckets.size <= 1 || matchingEntries.size <= 12 -> Int.MAX_VALUE
            buckets.size == 2 -> 10
            buckets.size <= 4 -> 6
            else -> 3
        }

        if (matchingEntries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No matching ${category.label.lowercase()}s",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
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
                                    highlighted = true,
                                    onClick = { onEntryClick(entry) }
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
                                    prefix = activePrefix + letter.lowercaseChar()
                                    searchQuery = ""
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
                                FindNameChip(
                                    name = entry.title,
                                    highlighted = false,
                                    onClick = { onEntryClick(entry) }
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
                                            prefix = activePrefix + letter.lowercaseChar()
                                            searchQuery = ""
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
    }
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

@Composable
private fun FindNameChip(
    name: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (highlighted) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            )
            .border(
                width = 1.dp,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
