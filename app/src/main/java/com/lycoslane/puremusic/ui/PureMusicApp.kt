package com.lycoslane.puremusic.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lycoslane.puremusic.R

enum class PureMusicTab(val labelRes: Int) {
    NOW_PLAYING(R.string.nav_now_playing),
    FOLDERS(R.string.nav_folders),
    ARTISTS(R.string.nav_artists),
    ALBUMS(R.string.nav_albums),
    LISTS(R.string.nav_lists)
}

@Composable
fun PureMusicApp() {
    var currentTab by remember { mutableStateOf(PureMusicTab.NOW_PLAYING) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                PureMusicTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        PureMusicTab.NOW_PLAYING -> Icons.Rounded.PlayCircle
                        PureMusicTab.FOLDERS -> Icons.Rounded.Folder
                        PureMusicTab.ARTISTS -> Icons.Rounded.Person
                        PureMusicTab.ALBUMS -> Icons.Rounded.Album
                        PureMusicTab.LISTS -> Icons.Rounded.LibraryMusic
                    }
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(icon, contentDescription = stringResource(tab.labelRes)) },
                        label = { Text(stringResource(tab.labelRes)) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Text(text = stringResource(currentTab.labelRes))
        }
    }
}
