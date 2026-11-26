package com.lycoslane.puremusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lycoslane.puremusic.core.audio.LoopMode
import com.lycoslane.puremusic.core.audio.MoodMixConfig
import com.lycoslane.puremusic.core.audio.MoodMixEngine
import com.lycoslane.puremusic.core.audio.PlayerController
import com.lycoslane.puremusic.core.audio.PlayerState
import com.lycoslane.puremusic.core.audio.SimilarSongsCriteria
import com.lycoslane.puremusic.core.audio.SimilarSongsFilter
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.database.TrackLyricsEntity
import com.lycoslane.puremusic.core.network.OnlineTrackCandidate
import com.lycoslane.puremusic.core.preferences.AppPreferences
import com.lycoslane.puremusic.core.preferences.AppSettings
import com.lycoslane.puremusic.core.preferences.FolderDisplayMode
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.core.preferences.ViewMode
import com.lycoslane.puremusic.domain.repository.MusicRepository
import com.lycoslane.puremusic.ui.library.FindCategory
import com.lycoslane.puremusic.ui.theme.PureAccent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FindUiState(
    val category: FindCategory = FindCategory.ARTIST,
    val prefix: String = "",
    val searchQuery: String = "",
    val selectedEntryId: String? = null,
    val selectedIds: Set<String> = emptySet(),
    val multiSelectMode: Boolean = false
)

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

    val savedPlaylistsWithCount: StateFlow<List<com.lycoslane.puremusic.core.database.PlaylistWithCount>> =
        repository.observePlaylistsWithCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _todayPlayedTracks = MutableStateFlow<List<TrackEntity>>(emptyList())
    val todayPlayedTracks: StateFlow<List<TrackEntity>> = _todayPlayedTracks.asStateFlow()

    private val _recentHistoryTracks = MutableStateFlow<List<TrackEntity>>(emptyList())
    val recentHistoryTracks: StateFlow<List<TrackEntity>> = _recentHistoryTracks.asStateFlow()

    val playerState: StateFlow<PlayerState> = playerController.state

    private val _findUiState = MutableStateFlow(FindUiState())
    val findUiState: StateFlow<FindUiState> = _findUiState.asStateFlow()

    private val _similarCriteria = MutableStateFlow(SimilarSongsCriteria())
    val similarCriteria: StateFlow<SimilarSongsCriteria> = _similarCriteria.asStateFlow()

    val similarResults: StateFlow<List<TrackEntity>> = combine(allTracks, _similarCriteria) { tracks, criteria ->
        SimilarSongsFilter.apply(tracks, criteria)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _onlineCandidates = MutableStateFlow<List<OnlineTrackCandidate>>(emptyList())
    val onlineCandidates: StateFlow<List<OnlineTrackCandidate>> = _onlineCandidates.asStateFlow()

    private val _isFetchingLyrics = MutableStateFlow(false)
    val isFetchingLyrics: StateFlow<Boolean> = _isFetchingLyrics.asStateFlow()

    val allSavedLyrics: StateFlow<List<TrackLyricsEntity>> = repository.observeAllSavedLyrics()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeAllTracks().collect { tracks ->
                playerController.updateLibraryPool(tracks)
            }
        }
    }

    fun scanLibrary() {
        if (_isScanning.value) return
        viewModelScope.launch {
            scanLibrarySuspend()
        }
    }

    private suspend fun scanLibrarySuspend() {
        _isScanning.value = true
        try {
            val count = repository.scanDirectories(settings.value.musicRootPaths)
            _statusMessage.value = "Scanned $count updated tracks"
        } catch (e: Exception) {
            android.util.Log.e("PureMusicViewModel", "Library scan failed", e)
            _statusMessage.value = "Scan failed"
        } finally {
            _isScanning.value = false
        }
    }

    fun addMusicFolder(treeUriString: String) {
        preferences.update { it.copy(musicRootPaths = it.musicRootPaths + treeUriString) }
        scanLibrary()
    }

    fun removeMusicFolder(treeUriString: String) {
        val nextRoots = settings.value.musicRootPaths - treeUriString
        preferences.update { it.copy(musicRootPaths = nextRoots) }
        viewModelScope.launch {
            repository.removeTracksOutsideRoots(nextRoots)
        }
    }

    fun updateSimilarCriteria(transform: (SimilarSongsCriteria) -> SimilarSongsCriteria) {
        _similarCriteria.value = transform(_similarCriteria.value)
    }

    fun toggleViewMode() {
        preferences.update {
            it.copy(viewMode = if (it.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID)
        }
    }

    fun setFolderDisplayMode(mode: FolderDisplayMode) {
        preferences.update { it.copy(folderDisplayMode = mode) }
    }

    fun setHideHiddenFiles(enabled: Boolean) {
        preferences.update { it.copy(hideHiddenFiles = enabled) }
    }

    fun setShowNextUpPreview(enabled: Boolean) {
        preferences.update { it.copy(showNextUpPreview = enabled) }
    }

    fun setLyricsEnabled(enabled: Boolean) {
        preferences.update { it.copy(lyricsEnabled = enabled) }
    }

    fun observeLyrics(trackId: Long): Flow<TrackLyricsEntity?> =
        repository.observeLyricsForTrack(trackId)

    fun loadLocalLyricsIfMissing(track: TrackEntity) {
        viewModelScope.launch {
            repository.loadLocalLyricsIfMissing(track, settings.value.musicRootPaths)
        }
    }

    fun fetchLyricsOnline(track: TrackEntity) {
        if (_isFetchingLyrics.value) return
        viewModelScope.launch {
            _isFetchingLyrics.value = true
            val ok = try {
                repository.fetchLyricsOnlineAndSave(track)
            } finally {
                _isFetchingLyrics.value = false
            }
            _statusMessage.value = if (ok) {
                "Lyrics saved for ${track.title}"
            } else {
                "No online lyrics found for ${track.title}"
            }
        }
    }

    fun nudgeLyricsOffset(trackId: Long, deltaMs: Long) {
        viewModelScope.launch {
            val cur = repository.dao.getLyricsForTrackOnce(trackId) ?: return@launch
            repository.updateLyricsOffset(trackId, cur.offsetMs + deltaMs)
        }
    }

    fun resetLyricsOffset(trackId: Long) {
        viewModelScope.launch {
            repository.updateLyricsOffset(trackId, 0L)
        }
    }

    fun exportLyricsToDirectory(
        context: android.content.Context,
        treeUri: android.net.Uri,
        selectedTrackIds: Set<Long>
    ) {
        viewModelScope.launch {
            val tracksMap = allTracks.value.associateBy { it.id }
            val count = repository.exportLyricsToTree(context, treeUri, tracksMap, selectedTrackIds)
            _statusMessage.value = if (count > 0) {
                "Exported $count .lrc file(s)"
            } else {
                "No .lrc files were exported"
            }
        }
    }

    suspend fun getTracksForPlaylist(playlistId: Long): List<TrackEntity> =
        repository.getTracksForPlaylist(playlistId)

    fun setThemeMode(mode: ThemeMode) {
        preferences.update { it.copy(themeMode = mode) }
    }

    fun setAccent(accent: PureAccent) {
        preferences.update { it.copy(lightAccent = accent, darkAccent = accent) }
    }

    fun setLanguage(langCode: String) {
        preferences.update { it.copy(languageCode = langCode) }
    }

    fun saveEqPreset(id: String?, name: String, bandsMb: List<Int>) {
        val cleanName = name.trim().ifBlank { "Custom" }
        val normalizedBands = List(5) { bandsMb.getOrElse(it) { 0 }.coerceIn(-1200, 1200) }
        var assignedId = id
        preferences.update { s ->
            val existing = id?.let { targetId -> s.eqPresets.indexOfFirst { it.id == targetId } } ?: -1
            val updatedList = if (existing >= 0) {
                s.eqPresets.toMutableList().apply {
                    val cur = this[existing]
                    this[existing] = cur.copy(name = cleanName, bandsMb = normalizedBands)
                }
            } else {
                val newId = "custom_${System.currentTimeMillis()}"
                assignedId = newId
                s.eqPresets + com.lycoslane.puremusic.core.audio.EqPresetItem(
                    id = newId,
                    name = cleanName,
                    bandsMb = normalizedBands,
                    isBuiltIn = false
                )
            }
            s.copy(eqPresets = updatedList)
        }
        val activeId = assignedId ?: return
        playerController.updateEqualizer(true, activeId, normalizedBands)
    }

    fun deleteEqPreset(id: String) {
        preferences.update { s ->
            val target = s.eqPresets.firstOrNull { it.id == id }
            if (target == null || target.isBuiltIn) {
                s
            } else {
                s.copy(eqPresets = s.eqPresets.filterNot { it.id == id })
            }
        }
        val st = playerController.state.value
        if (st.eqPreset == id) {
            playerController.updateEqualizer(st.eqEnabled, "custom", st.eqBandsMb)
        }
    }

    fun resetBuiltInEqPreset(id: String) {
        val factoryItem = com.lycoslane.puremusic.core.audio.EqPresets.defaultPresets.firstOrNull { it.id == id } ?: return
        preferences.update { s ->
            val updated = s.eqPresets.map { item ->
                if (item.id == id) factoryItem else item
            }
            s.copy(eqPresets = updated)
        }
        val st = playerController.state.value
        if (st.eqPreset == id) {
            playerController.updateEqualizer(st.eqEnabled, id, factoryItem.bandsMb)
        }
    }

    fun previewMoodMixNext(config: MoodMixConfig): List<TrackEntity> {
        val s = playerState.value
        val current = s.currentTrack ?: allTracks.value.firstOrNull() ?: return emptyList()
        val excludeIds = s.sessionHistory.takeLast(10).map { it.id }.toSet()
        return MoodMixEngine.pickNextTracks(
            currentTrack = current,
            candidates = allTracks.value,
            config = config,
            limit = 7,
            excludeIds = excludeIds,
            session = playerController.currentMoodMixSession()
        )
    }

    private var searchMetadataJob: kotlinx.coroutines.Job? = null

    fun searchMetadataOnline(query: String) {
        searchMetadataJob?.cancel()
        searchMetadataJob = viewModelScope.launch {
            _onlineCandidates.value = repository.searchOnlineMetadata(query)
        }
    }

    fun clearOnlineCandidates() {
        searchMetadataJob?.cancel()
        _onlineCandidates.value = emptyList()
    }

    fun saveMetadataChanges(original: TrackEntity, updated: TrackEntity, artworkUrl: String?) {
        viewModelScope.launch {
            val res = repository.applyMetadataAndWriteToFile(original, updated, artworkUrl)
            _statusMessage.value = res.message
        }
    }

    fun refreshHistorySnapshots() {
        viewModelScope.launch {
            _todayPlayedTracks.value = repository.getTracksPlayedToday()
            _recentHistoryTracks.value = repository.getLastPlayedTracks(50)
        }
    }

    fun saveCurrentQueueAsPlaylist(name: String) {
        val q = playerState.value.queue
        if (q.isEmpty()) return
        saveTracksAsNewPlaylist(name.trim().ifBlank { "Saved Queue" }, q)
    }

    fun saveTracksAsNewPlaylist(name: String, tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        val clean = name.trim().ifBlank { "New Playlist" }
        viewModelScope.launch {
            repository.saveQueueAsPlaylist(clean, tracks)
            _statusMessage.value = "Saved '$clean' (${tracks.size} tracks)"
        }
    }

    fun overwriteExistingPlaylist(playlistId: Long, name: String, tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            repository.overwritePlaylist(playlistId, tracks)
            _statusMessage.value = "Updated '$name' (${tracks.size} tracks)"
        }
    }

    fun appendTracksToQueue(tracks: List<TrackEntity>, loopMode: LoopMode? = null) {
        if (tracks.isEmpty()) return
        playerController.appendToQueue(tracks, loopMode = loopMode)
        _statusMessage.value = "Added ${tracks.size} ${if (tracks.size == 1) "track" else "tracks"} to queue"
    }

    fun appendTracksToPlaylist(playlistId: Long, playlistName: String, tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val added = repository.appendTracksToPlaylist(playlistId, tracks)
            _statusMessage.value = if (added > 0) {
                "Added $added ${if (added == 1) "track" else "tracks"} to '$playlistName'"
            } else {
                "All selected tracks are already in '$playlistName'"
            }
        }
    }

    fun setFindCategory(category: FindCategory) {
        _findUiState.update {
            if (it.category == category) it
            else it.copy(category = category, selectedEntryId = null, selectedIds = emptySet(), multiSelectMode = false)
        }
    }

    fun setFindPrefix(prefix: String) {
        _findUiState.update { it.copy(prefix = prefix, selectedIds = emptySet()) }
    }

    fun setFindSearchQuery(query: String) {
        _findUiState.update { it.copy(searchQuery = query) }
    }

    fun setFindSelectedEntryId(entryId: String?) {
        _findUiState.update { it.copy(selectedEntryId = entryId) }
    }

    fun setFindMultiSelectMode(enabled: Boolean) {
        _findUiState.update {
            it.copy(
                multiSelectMode = enabled,
                selectedIds = if (enabled) it.selectedIds else emptySet()
            )
        }
    }

    fun toggleFindMultiSelect(entryId: String) {
        _findUiState.update { state ->
            val next = if (entryId in state.selectedIds) state.selectedIds - entryId else state.selectedIds + entryId
            state.copy(
                selectedIds = next,
                multiSelectMode = next.isNotEmpty() || state.multiSelectMode
            )
        }
    }

    fun selectAllFindEntries(entryIds: Collection<String>) {
        _findUiState.update {
            it.copy(selectedIds = it.selectedIds + entryIds, multiSelectMode = true)
        }
    }

    fun clearFindMultiSelect() {
        _findUiState.update { it.copy(selectedIds = emptySet(), multiSelectMode = false) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, newName)
        }
    }

    fun playSavedPlaylist(playlistId: Long, playlistName: String? = null, shuffle: Boolean = false) {
        viewModelScope.launch {
            val tracks = repository.getTracksForPlaylist(playlistId)
            if (tracks.isNotEmpty()) {
                playerController.playQueue(
                    tracks = tracks,
                    startIndex = 0,
                    shuffleQueue = shuffle,
                    sourcePlaylistId = playlistId,
                    sourcePlaylistName = playlistName
                )
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun exportBackup(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = com.lycoslane.puremusic.domain.repository.BackupManager.exportBackupJson(
                context, uri, preferences, allTracks.value
            )
            _statusMessage.value = if (ok) "Backup exported successfully" else "Backup export failed"
        }
    }

    fun importBackup(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = com.lycoslane.puremusic.domain.repository.BackupManager.importBackupJson(
                context, uri, preferences, repository.dao
            )
            if (ok) {
                val s = settings.value
                playerController.updateEqualizer(s.eqEnabled, s.eqPreset, s.eqBandsMb)
                playerController.setSpeedAndPitch(s.defaultSpeed, s.defaultPitchSemitones)
                playerController.setSkipIntroOutroSilence(s.skipIntroOutroSilence)
                playerController.updateAudioGuard(s.replayGainEnabled, s.hearingGuardMaxPercent)
            }
            _statusMessage.value = if (ok) "Backup imported successfully" else "Backup import failed"
        }
    }

    suspend fun getSafFolders(): List<com.lycoslane.puremusic.core.local.SafFolderNode> =
        repository.listSafFolders(settings.value.musicRootPaths)

    fun createFolder(parentFolderPath: String, name: String) {
        viewModelScope.launch {
            val ok = repository.createSafFolder(settings.value.musicRootPaths, parentFolderPath, name)
            if (ok) scanLibrarySuspend()
            _statusMessage.value = if (ok) "Created folder '$name'" else "Could not create folder"
        }
    }

    fun renameFileOrFolder(track: TrackEntity?, folderPath: String?, newName: String) {
        viewModelScope.launch {
            val ok = repository.renameSafItem(settings.value.musicRootPaths, track, folderPath, newName)
            if (ok) {
                scanLibrarySuspend()
            } else {
                _statusMessage.value = "Rename failed"
            }
        }
    }

    fun moveOrCopyItems(
        tracks: List<TrackEntity>,
        folderPaths: List<String>,
        targetFolderPath: String,
        isMove: Boolean
    ) {
        viewModelScope.launch {
            val count = repository.moveOrCopySafItems(
                settings.value.musicRootPaths, tracks, folderPaths, targetFolderPath, isMove
            )
            if (count > 0) {
                scanLibrarySuspend()
                _statusMessage.value = if (isMove) "Moved $count item(s)" else "Copied $count item(s)"
            } else {
                _statusMessage.value = if (isMove) "Move failed" else "Copy failed"
            }
        }
    }
}
