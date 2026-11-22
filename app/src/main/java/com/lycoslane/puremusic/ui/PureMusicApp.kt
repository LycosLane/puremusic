package com.lycoslane.puremusic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.R
import com.lycoslane.puremusic.core.preferences.ViewMode
import com.lycoslane.puremusic.ui.components.MiniPlayerBar
import com.lycoslane.puremusic.ui.library.AlbumsScreen
import com.lycoslane.puremusic.ui.library.ArtistsScreen
import com.lycoslane.puremusic.ui.library.FoldersScreen
import com.lycoslane.puremusic.ui.library.ListsScreen
import com.lycoslane.puremusic.ui.nowplaying.NowPlayingScreen
import com.lycoslane.puremusic.ui.queue.QueueScreen
import com.lycoslane.puremusic.ui.queue.SaveQueueAsPlaylistDialog
import com.lycoslane.puremusic.ui.settings.SettingsScreen
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel
import kotlinx.coroutines.launch

enum class PureMusicTab(val labelRes: Int) {
    NOW_PLAYING(R.string.nav_now_playing),
    FOLDERS(R.string.nav_folders),
    ARTISTS(R.string.nav_artists),
    ALBUMS(R.string.nav_albums),
    LISTS(R.string.nav_lists)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PureMusicApp(viewModel: PureMusicViewModel, onLanguageChanged: (String) -> Unit) {
    var currentTab by remember { mutableStateOf(PureMusicTab.NOW_PLAYING) }
    var tabReselectSignal by remember { mutableStateOf(0) }
    var showQueueScreen by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val settings by viewModel.settings.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val statusMsg by viewModel.statusMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = showSettings) {
        showSettings = false
    }
    BackHandler(enabled = !showSettings && showQueueScreen) {
        showQueueScreen = false
    }
    BackHandler(enabled = !showSettings && !showQueueScreen && currentTab != PureMusicTab.NOW_PLAYING) {
        currentTab = PureMusicTab.NOW_PLAYING
    }

    LaunchedEffect(statusMsg) {
        statusMsg?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    if (showSettings) {
        SettingsScreen(
            viewModel = viewModel,
            onBack = { showSettings = false },
            onLanguageChanged = onLanguageChanged
        )
        return
    }

    val showMiniPlayer = playerState.currentTrack != null &&
        (currentTab != PureMusicTab.NOW_PLAYING || showQueueScreen)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (!showQueueScreen) {
                TopAppBar(
                    title = {
                        if (currentTab == PureMusicTab.NOW_PLAYING) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF141022)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.ic_launcher_foreground),
                                        contentDescription = stringResource(R.string.app_name),
                                        modifier = Modifier.size(34.dp).scale(1.35f)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Text(stringResource(currentTab.labelRes))
                        }
                    },
                    actions = {
                        if (currentTab == PureMusicTab.ALBUMS) {
                            IconButton(onClick = { viewModel.toggleViewMode() }) {
                                Icon(
                                    imageVector = if (settings.viewMode == ViewMode.GRID) {
                                        Icons.AutoMirrored.Rounded.ViewList
                                    } else {
                                        Icons.Rounded.GridView
                                    },
                                    contentDescription = "Toggle Grid/List"
                                )
                            }
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                        }
                    }
                )
            }
        },
        bottomBar = {
            Column {
                if (showMiniPlayer) {
                    MiniPlayerBar(
                        playerState = playerState,
                        onPrevious = { viewModel.playerController.previousTrack() },
                        onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                        onNext = { viewModel.playerController.nextTrack(userSkipped = true) },
                        onOpenNowPlaying = {
                            showQueueScreen = false
                            currentTab = PureMusicTab.NOW_PLAYING
                        },
                        onOpenQueue = { showQueueScreen = !showQueueScreen },
                        isQueueOpen = showQueueScreen
                    )
                }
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
                            selected = !showQueueScreen && currentTab == tab,
                            onClick = {
                                if (!showQueueScreen && currentTab == tab) {
                                    tabReselectSignal++
                                } else {
                                    showQueueScreen = false
                                    currentTab = tab
                                }
                            },
                            icon = { Icon(icon, contentDescription = stringResource(tab.labelRes)) },
                            label = { Text(stringResource(tab.labelRes)) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (showQueueScreen) {
                QueueScreen(
                    viewModel = viewModel,
                    onBack = { showQueueScreen = false },
                    onOpenSaveDialog = { showSaveQueueDialog = true },
                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            } else {
                when (currentTab) {
                    PureMusicTab.NOW_PLAYING -> NowPlayingScreen(
                        viewModel = viewModel,
                        onOpenQueue = { showQueueScreen = true }
                    )
                    PureMusicTab.FOLDERS -> FoldersScreen(
                        viewModel = viewModel,
                        reselectSignal = if (currentTab == PureMusicTab.FOLDERS) tabReselectSignal else 0
                    ) { currentTab = PureMusicTab.NOW_PLAYING }
                    PureMusicTab.ARTISTS -> ArtistsScreen(
                        viewModel = viewModel,
                        reselectSignal = if (currentTab == PureMusicTab.ARTISTS) tabReselectSignal else 0
                    ) { currentTab = PureMusicTab.NOW_PLAYING }
                    PureMusicTab.ALBUMS -> AlbumsScreen(
                        viewModel = viewModel,
                        reselectSignal = if (currentTab == PureMusicTab.ALBUMS) tabReselectSignal else 0
                    ) { currentTab = PureMusicTab.NOW_PLAYING }
                    PureMusicTab.LISTS -> ListsScreen(
                        viewModel = viewModel,
                        reselectSignal = if (currentTab == PureMusicTab.LISTS) tabReselectSignal else 0
                    ) { currentTab = PureMusicTab.NOW_PLAYING }
                }
            }
        }
    }

    if (showSaveQueueDialog) {
        ModalBottomSheet(onDismissRequest = { showSaveQueueDialog = false }) {
            SaveQueueAsPlaylistDialog(
                viewModel = viewModel,
                onDismiss = { showSaveQueueDialog = false }
            )
        }
    }
}
