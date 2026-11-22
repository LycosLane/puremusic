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
import com.lycoslane.puremusic.ui.viewmodel.ArtistRole
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import java.text.Normalizer

private data class IndexedArtist(
    val name: String,
    val tokens: List<String>,
    val tracks: List<TrackEntity>
)

private fun normalizeArtistPrefix(input: String): String {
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

private fun tokenizeArtistName(name: String): List<String> {
    val rawTokens = name.split(Regex("[\\s\\-_/&+.,()\\[\\]]+"))
        .map { normalizeArtistPrefix(it) }
        .filter { it.isNotEmpty() }
    val full = normalizeArtistPrefix(name)
    return if (full.isNotEmpty() && full !in rawTokens) rawTokens + full else rawTokens
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistsScreen(
    viewModel: PureMusicViewModel,
    reselectSignal: Int = 0,
    onNavigateNowPlaying: () -> Unit
) {
    val allTracks by viewModel.allTracks.collectAsState()
    val role by viewModel.artistRole.collectAsState()
    var selectedArtist by remember(role) { mutableStateOf<String?>(null) }
    var prefix by remember(role) { mutableStateOf("") }
    var searchQuery by remember(role) { mutableStateOf("") }

    LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0) {
            when {
                selectedArtist != null -> selectedArtist = null
                searchQuery.isNotEmpty() -> searchQuery = ""
                prefix.isNotEmpty() -> prefix = prefix.dropLast(1)
            }
        }
    }

    BackHandler(enabled = selectedArtist != null || prefix.isNotEmpty() || searchQuery.isNotEmpty()) {
        when {
            selectedArtist != null -> selectedArtist = null
            searchQuery.isNotEmpty() -> searchQuery = ""
            prefix.isNotEmpty() -> prefix = prefix.dropLast(1)
        }
    }

    val grouped = remember(allTracks, role) {
        allTracks.groupBy { t ->
            when (role) {
                ArtistRole.ARTIST -> t.artist.ifBlank { "Unknown Artist" }
                ArtistRole.ALBUM_ARTIST -> t.albumArtist.ifBlank { t.artist }
                ArtistRole.COMPOSER -> t.composer.ifBlank { "Unknown Composer" }
            }
        }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    val indexedArtists = remember(grouped) {
        grouped.entries.map { (name, tracks) ->
            IndexedArtist(
                name = name,
                tokens = tokenizeArtistName(name),
                tracks = tracks
            )
        }
    }

    val currentArtist = selectedArtist
    if (currentArtist != null) {
        val artistTracks = grouped[currentArtist].orEmpty()
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedArtist = null }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "$currentArtist (${artistTracks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HorizontalDivider()
            if (artistTracks.isNotEmpty()) {
                PlaylistActionBar(
                    tracks = artistTracks,
                    viewModel = viewModel,
                    onNavigateNowPlaying = onNavigateNowPlaying,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                HorizontalDivider()
            }
            TrackListContent(
                tracks = artistTracks,
                viewModel = viewModel,
                onNavigateNowPlaying = onNavigateNowPlaying
            )
        }
        return
    }

    val queryNorm = remember(searchQuery) { normalizeArtistPrefix(searchQuery) }
    val activePrefix = if (queryNorm.isNotEmpty()) queryNorm else prefix

    val matchingArtists = remember(indexedArtists, activePrefix, searchQuery) {
        val raw = searchQuery.trim()
        indexedArtists.filter { artist ->
            artist.tokens.any { it.startsWith(activePrefix) } ||
                (raw.isNotEmpty() && artist.name.contains(raw, ignoreCase = true))
        }
    }

    val letterBuckets = remember(matchingArtists, activePrefix) {
        val exact = mutableListOf<IndexedArtist>()
        val groups = sortedMapOf<Char, MutableList<IndexedArtist>>(Comparator { a, b ->
            when {
                a == '#' && b == '#' -> 0
                a == '#' -> 1
                b == '#' -> -1
                else -> a.compareTo(b)
            }
        })
        matchingArtists.forEach { artist ->
            val matchingTokens = artist.tokens.filter { it.startsWith(activePrefix) }
            if (matchingTokens.isEmpty()) {
                // Mid-word substring match from search bar
                exact += artist
            } else {
                var addedExact = false
                val addedBuckets = mutableSetOf<Char>()
                matchingTokens.forEach { token ->
                    if (token.length <= activePrefix.length) {
                        if (!addedExact) {
                            exact += artist
                            addedExact = true
                        }
                    } else {
                        val ch = token[activePrefix.length].uppercaseChar()
                        val bucket = if (ch in 'A'..'Z') ch else '#'
                        if (addedBuckets.add(bucket)) {
                            groups.getOrPut(bucket) { mutableListOf() }.add(artist)
                        }
                    }
                }
            }
        }
        exact to groups.entries.map { it.key to it.value.toList() }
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

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search artists...") },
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
                    BreadcrumbChip(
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
                        BreadcrumbChip(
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

        if (matchingArtists.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No matching artists",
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
                            exactMatches.forEach { artist ->
                                ArtistNameChip(
                                    name = artist.name,
                                    highlighted = true,
                                    onClick = { selectedArtist = artist.name }
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }

                items(buckets, key = { it.first.toString() }) { (letter, artistsInBucket) ->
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
                                .clickable(enabled = letter != '#') {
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
                            val maxExamples = 3
                            artistsInBucket.take(maxExamples).forEach { artist ->
                                ArtistNameChip(
                                    name = artist.name,
                                    highlighted = false,
                                    onClick = { selectedArtist = artist.name }
                                )
                            }
                            if (artistsInBucket.size > maxExamples && letter != '#') {
                                Text(
                                    text = "+${artistsInBucket.size - maxExamples} more ›",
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
private fun BreadcrumbChip(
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
private fun ArtistNameChip(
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
