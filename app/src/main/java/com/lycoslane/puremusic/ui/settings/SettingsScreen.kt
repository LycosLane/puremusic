package com.lycoslane.puremusic.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.core.local.HighSpeedMusicScanner
import com.lycoslane.puremusic.core.preferences.LocaleHelper
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.ui.theme.PureAccent
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

@Composable
fun SettingsSheetContent(viewModel: PureMusicViewModel, onLanguageChanged: (String) -> Unit) {
    val settings by viewModel.settings.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Global Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // High-Speed Storage & Scan
        Text("Library & High-Speed File Access", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !HighSpeedMusicScanner.hasDirectFileAccess()) {
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Grant File Access")
                }
            }
            Button(
                onClick = { viewModel.scanLibrary() },
                enabled = !isScanning,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (isScanning) "Scanning…" else "Scan Music")
            }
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

        Spacer(modifier = Modifier.height(16.dp))
    }
}
