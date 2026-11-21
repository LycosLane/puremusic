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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.preferences.FolderDisplayMode
import com.lycoslane.puremusic.core.preferences.LocaleHelper
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.ui.theme.PureAccent
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import kotlinx.coroutines.launch

@Composable
fun SettingsSheetContent(viewModel: PureMusicViewModel, onLanguageChanged: (String) -> Unit) {
    val settings by viewModel.settings.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val context = LocalContext.current

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.addMusicFolder(uri.toString())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Global Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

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

        // JSON Backup & Restore
        Text("Backup & Restore", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val allTracks by viewModel.allTracks.collectAsState()
        val exportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/json")
        ) { uri: Uri? ->
            if (uri != null) {
                scope.launch {
                    com.lycoslane.puremusic.domain.repository.BackupManager.exportBackupJson(
                        context, uri, viewModel.preferences, allTracks
                    )
                }
            }
        }
        val importLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            if (uri != null) {
                scope.launch {
                    com.lycoslane.puremusic.domain.repository.BackupManager.importBackupJson(
                        context, uri, viewModel.preferences
                    )
                }
            }
        }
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
