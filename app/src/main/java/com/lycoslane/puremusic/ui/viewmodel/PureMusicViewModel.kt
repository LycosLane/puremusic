package com.lycoslane.puremusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lycoslane.puremusic.core.audio.MoodMixConfig
import com.lycoslane.puremusic.core.audio.MoodMixEngine
import com.lycoslane.puremusic.core.audio.PlayerController
import com.lycoslane.puremusic.core.audio.PlayerState
import com.lycoslane.puremusic.core.audio.SimilarSongsCriteria
import com.lycoslane.puremusic.core.audio.SimilarSongsFilter
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.network.OnlineTrackCandidate
import com.lycoslane.puremusic.core.preferences.AppPreferences
import com.lycoslane.puremusic.core.preferences.AppSettings
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.core.preferences.ViewMode
import com.lycoslane.puremusic.domain.repository.MusicRepository
import com.lycoslane.puremusic.ui.theme.PureAccent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ArtistRole { ARTIST, ALBUM_ARTIST, COMPOSER }

class PureMusicViewModel(
    private val repository: MusicRepository,
    val preferences: AppPreferences,
    val playerController: PlayerController
) : ViewModel() {

    val settings: StateFlow<AppSettings> = preferences.settings

    val allTracks: StateFlow<List<TrackEntity>> = repository.observeAllTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayed12M: StateFlow<List<TrackEntity>> = repository.observeMostPlayedLast12Months()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyAdded: StateFlow<List<TrackEntity>> = repository.observeRecentlyAdded()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedPlaylists: StateFlow<List<com.lycoslane.puremusic.core.database.PlaylistEntity>> = repository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playerState: StateFlow<PlayerState> = playerController.state

    private val _artistRole = MutableStateFlow(ArtistRole.ARTIST)
    val artistRole: StateFlow<ArtistRole> = _artistRole.asStateFlow()

    private val _similarCriteria = MutableStateFlow(SimilarSongsCriteria())
    val similarCriteria: StateFlow<SimilarSongsCriteria> = _similarCriteria.asStateFlow()

    val similarResults: StateFlow<List<TrackEntity>> = combine(allTracks, _similarCriteria) { tracks, criteria ->
        SimilarSongsFilter.apply(tracks, criteria)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _onlineCandidates = MutableStateFlow<List<OnlineTrackCandidate>>(emptyList())
    val onlineCandidates: StateFlow<List<OnlineTrackCandidate>> = _onlineCandidates.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            allTracks.collect { tracks ->
                playerController.updateLibraryPool(tracks)
            }
        }
    }

    fun scanLibrary() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            val count = repository.scanDirectories(settings.value.musicRootPaths)
            _isScanning.value = false
            _statusMessage.value = "Scanned $count updated tracks"
        }
    }

    fun addMusicFolder(treeUriString: String) {
        preferences.update { it.copy(musicRootPaths = it.musicRootPaths + treeUriString) }
        scanLibrary()
    }

    fun removeMusicFolder(treeUriString: String) {
        preferences.update { it.copy(musicRootPaths = it.musicRootPaths - treeUriString) }
    }

    fun setArtistRole(role: ArtistRole) {
        _artistRole.value = role
    }

    fun updateSimilarCriteria(transform: (SimilarSongsCriteria) -> SimilarSongsCriteria) {
        _similarCriteria.value = transform(_similarCriteria.value)
    }

    fun toggleViewMode() {
        preferences.update {
            it.copy(viewMode = if (it.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        preferences.update { it.copy(themeMode = mode) }
    }

    fun setAccent(accent: PureAccent) {
        preferences.update { it.copy(lightAccent = accent, darkAccent = accent) }
    }

    fun setLanguage(langCode: String) {
        preferences.update { it.copy(languageCode = langCode) }
    }

    fun previewMoodMixNext(config: MoodMixConfig): List<TrackEntity> {
        val current = playerState.value.currentTrack ?: allTracks.value.firstOrNull() ?: return emptyList()
        return MoodMixEngine.pickNextTracks(current, allTracks.value, config, limit = 5)
    }

    fun searchMetadataOnline(query: String) {
        viewModelScope.launch {
            _onlineCandidates.value = repository.searchOnlineMetadata(query)
        }
    }

    fun saveMetadataChanges(original: TrackEntity, updated: TrackEntity, artworkUrl: String?) {
        viewModelScope.launch {
            val res = repository.applyMetadataAndWriteToFile(original, updated, artworkUrl)
            _statusMessage.value = res.message
        }
    }

    fun saveCurrentQueueAsPlaylist(name: String) {
        val q = playerState.value.queue
        if (q.isEmpty()) return
        viewModelScope.launch {
            repository.saveQueueAsPlaylist(name, q)
            _statusMessage.value = "Saved queue as '${name.trim().ifBlank { "Saved Queue" }}'"
        }
    }

    fun playSavedPlaylist(playlistId: Long) {
        viewModelScope.launch {
            val tracks = repository.getTracksForPlaylist(playlistId)
            if (tracks.isNotEmpty()) {
                playerController.playQueue(tracks, 0)
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
