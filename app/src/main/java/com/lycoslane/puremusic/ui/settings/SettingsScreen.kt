package com.lycoslane.puremusic.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.R
import com.lycoslane.puremusic.core.preferences.FolderDisplayMode
import com.lycoslane.puremusic.core.preferences.LocaleHelper
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.ui.theme.PureAccent
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: PureMusicViewModel,
    onBack: () -> Unit,
    onLanguageChanged: (String) -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val allTracks by viewModel.allTracks.collectAsState()
    val savedLyrics by viewModel.allSavedLyrics.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val context = LocalContext.current
    val statusMsg by viewModel.statusMessage.collectAsState()
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    var showExportLyricsDialog by remember { mutableStateOf(false) }
    var pendingExportLyricsTrackIds by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf<List<Long>>(emptyList())
    }

    LaunchedEffect(statusMsg) {
        statusMsg?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    val lyricsFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null && pendingExportLyricsTrackIds.isNotEmpty()) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.exportLyricsToDirectory(context, uri, pendingExportLyricsTrackIds.toSet())
            pendingExportLyricsTrackIds = emptyList()
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.addMusicFolder(uri.toString())
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportBackup(context, uri)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importBackup(context, uri)
        }
    }

    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // User-Selected Music Folders (SAF - no system-wide permission needed)
            Text("Music Folders (Scoped Access)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (settings.musicRootPaths.isEmpty()) {
                Text(
                    "No folder selected yet. Pick a music folder to scan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                settings.musicRootPaths.forEach { uriStr ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = Uri.decode(uriStr).substringAfterLast(':').ifBlank { uriStr },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { viewModel.removeMusicFolder(uriStr) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove Folder", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { folderPicker.launch(null) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Add Folder")
                }
                Button(
                    onClick = { viewModel.scanLibrary() },
                    enabled = !isScanning && settings.musicRootPaths.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isScanning) "Scanning…" else "Scan Music")
                }
            }

            HorizontalDivider()

            // Folder Browsing Mode
            Text("Folder Browsing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.folderDisplayMode == FolderDisplayMode.NAVIGATE_FOLDERS,
                    onClick = { viewModel.setFolderDisplayMode(FolderDisplayMode.NAVIGATE_FOLDERS) },
                    label = { Text("Navigate Folders") }
                )
                FilterChip(
                    selected = settings.folderDisplayMode == FolderDisplayMode.SHOW_ALL_FOLDERS,
                    onClick = { viewModel.setFolderDisplayMode(FolderDisplayMode.SHOW_ALL_FOLDERS) },
                    label = { Text("Show All Subfolders") }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_hide_hidden_files),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.settings_hide_hidden_files_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.hideHiddenFiles,
                    onCheckedChange = { viewModel.setHideHiddenFiles(it) }
                )
            }

            // Player Display Options
            Text("Player Display", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_show_next_up),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.settings_show_next_up_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.showNextUpPreview,
                    onCheckedChange = { viewModel.setShowNextUpPreview(it) }
                )
            }

            HorizontalDivider()

            // Opt-In Lyrics & Bulk .lrc Export
            Text("Lyrics (Opt-In)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Show Lyrics on Player",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Reads local .lrc / MP3 tags only. Online search runs only when tapped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.lyricsEnabled,
                    onCheckedChange = { viewModel.setLyricsEnabled(it) }
                )
            }
            OutlinedButton(
                enabled = savedLyrics.isNotEmpty(),
                onClick = { showExportLyricsDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Export Saved Lyrics to Disk (${savedLyrics.size})")
            }

            HorizontalDivider()

            com.lycoslane.puremusic.ui.components.PartyModeControlsSection(
                enabled = settings.partyModeEnabled,
                crossfadeSeconds = settings.partyCrossfadeSeconds,
                bpmMatchEnabled = settings.partyBpmMatchEnabled,
                onUpdate = { en, sec, bpm -> viewModel.playerController.updatePartyMode(en, sec, bpm) }
            )

            HorizontalDivider()

            // Audio Safety & Loudness (ReplayGain + Hearing Guard)
            Text("Audio Safety & Loudness", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("ReplayGain Normalization", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        "Balances loudness across tracks using REPLAYGAIN_TRACK_GAIN tags",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.replayGainEnabled,
                    onCheckedChange = {
                        viewModel.playerController.updateAudioGuard(it, settings.hearingGuardMaxPercent)
                    }
                )
            }
            Column {
                val capLabel = if (settings.hearingGuardMaxPercent >= 100) {
                    "Hearing Guard (Max Volume Cap): Off (100%)"
                } else {
                    "Hearing Guard (Max Volume Cap): ${settings.hearingGuardMaxPercent}%"
                }
                Text(capLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Slider(
                    value = settings.hearingGuardMaxPercent.toFloat(),
                    onValueChange = {
                        viewModel.playerController.updateAudioGuard(settings.replayGainEnabled, it.toInt())
                    },
                    valueRange = 50f..100f,
                    steps = 9
                )
            }

            HorizontalDivider()

            // Language (English default + German switch)
            Text("Language", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.languageCode == LocaleHelper.LANG_ENGLISH,
                    onClick = {
                        viewModel.setLanguage(LocaleHelper.LANG_ENGLISH)
                        onLanguageChanged(LocaleHelper.LANG_ENGLISH)
                    },
                    label = { Text("English") }
                )
                FilterChip(
                    selected = settings.languageCode == LocaleHelper.LANG_GERMAN,
                    onClick = {
                        viewModel.setLanguage(LocaleHelper.LANG_GERMAN)
                        onLanguageChanged(LocaleHelper.LANG_GERMAN)
                    },
                    label = { Text("Deutsch") }
                )
            }

            // Theme Mode
            Text("Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            // Accent Swatches
            Text("Accent Color", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PureAccent.entries.forEach { accent ->
                    val selected = settings.lightAccent == accent
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accent.lightPrimary)
                            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { viewModel.setAccent(accent) }
                    )
                }
            }

            HorizontalDivider()

            // JSON Backup & Restore
            Text("Backup & Restore", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportLauncher.launch("puremusic-backup.json") }, modifier = Modifier.weight(1f)) {
                    Text("Export JSON")
                }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }, modifier = Modifier.weight(1f)) {
                    Text("Import JSON")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showExportLyricsDialog) {
        val tracksById = remember(allTracks) { allTracks.associateBy { it.id } }
        val exportableTracks = remember(savedLyrics, tracksById) {
            savedLyrics.mapNotNull { entry -> tracksById[entry.trackId] }
                .sortedBy { "${it.artist} ${it.title}".lowercase() }
        }
        com.lycoslane.puremusic.ui.components.ExportLyricsDialog(
            exportableTracks = exportableTracks,
            onConfirmExport = { chosenIds ->
                showExportLyricsDialog = false
                pendingExportLyricsTrackIds = chosenIds.toList()
                lyricsFolderPicker.launch(null)
            },
            onDismiss = { showExportLyricsDialog = false }
        )
    }
}
