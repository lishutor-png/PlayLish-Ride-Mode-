package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioDuplicateDetector
import com.example.audio.AudioPlayerEngine
import com.example.audio.CandidateFingerprintDraft
import com.example.audio.DuplicateCheckOutcome
import com.example.audio.DuplicateMatchReason
import com.example.audio.LoudnessAnalyzer
import com.example.audio.MusicPlaybackCoordinator
import com.example.audio.OrderedShuffleQueue
import com.example.audio.SleepTimerFadeController
import com.example.data.lyrics.LyricsAutoLoader
import com.example.data.model.AudioProfileMode
import com.example.data.model.LyricLine
import com.example.data.model.LyricsParser
import com.example.data.model.Playlist
import com.example.data.model.PlaylistSortOption
import com.example.data.model.Track
import com.example.data.model.TrackSortOption
import com.example.data.model.UserSettings
import com.example.data.model.sortTracksList
import com.example.data.preferences.SettingsDataStore
import com.example.data.repository.MusicRepository
import com.example.data.storage.TrackStorage
import com.example.data.storage.VaultStorage
import com.example.vault.VaultCryptoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PlaybackRepeatMode {
    OFF, ALL, ONE
}

data class PlayerUiState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isShuffleEnabled: Boolean = false,
    val tabShuffleStates: Map<String, Boolean> = emptyMap(),
    val tabShuffleOrderMaps: Map<String, Map<String, Int>> = emptyMap(),
    val activePlaybackTabKey: String = "category_Semua",
    val shuffleVersion: Long = 0L,
    val repeatMode: PlaybackRepeatMode = PlaybackRepeatMode.ALL,
    val shuffleOrderMap: Map<String, Int> = emptyMap(),
    val currentQueuePosition: Int = 1,
    val totalQueueCount: Int = 0,
    val currentLyrics: List<LyricLine> = emptyList(),
    val activeLyricIndex: Int = -1,
    val isSleepTimerActive: Boolean = false,
    val sleepTimerRemainingSeconds: Long = 0L,
    val isWaitingForTrackEndToSleep: Boolean = false,
    val isSleepFadePending: Boolean = false,
    val sleepFadeProgress: Float = 0f,
    val currentDecibels: Float = 0.0f,
    val effectiveVolumePercent: Int = 100,
    val selectedCategory: String = "Semua",
    val searchQuery: String = "",
    val sortQueueByShuffleOrder: Boolean = false,
    val trackSortOption: TrackSortOption = TrackSortOption.DEFAULT,
    val playlistSortOption: PlaylistSortOption = PlaylistSortOption.DATE_NEWEST,
    val selectedMainTrackIds: Set<String> = emptySet(),
    val isMainSelectionMode: Boolean = false,
    val isScanningDevice: Boolean = false,
    val isFullPlayerOpen: Boolean = false,
    val showSleepTimerDialog: Boolean = false,
    val showEqualizerDialog: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showLyricsFullScreen: Boolean = false,
    val showSortDialog: Boolean = false,
    val loudnessNormalizationActive: Boolean = false,
    val appliedNormalizationGainDb: Float = 0.0f,
    val trackToDelete: Track? = null,
    val playlistToDelete: Playlist? = null,
    val importStatusMessage: String? = null,
    val playlists: List<Playlist> = emptyList(),
    val selectedPlaylistId: String? = null,
    val showPlaylistModal: Boolean = false,
    val showCreatePlaylistDialog: Boolean = false,
    val trackToAddToPlaylist: Track? = null,
    val trackToImportLyrics: Track? = null,
    val showPasteLyricsDialog: Boolean = false,
    val showDeleteAllTracksDialog: Boolean = false,
    val showDeleteSelectedMainDialog: Boolean = false,
    val isRideModeActive: Boolean = false,
    val userVolumePercent: Int = 100,
    val audioProfileMode: AudioProfileMode = AudioProfileMode.BALANCED,
    val vocalClarityEnabled: Boolean = false,
    val dynamicControlEnabled: Boolean = false,
    val truePeakLimiterEnabled: Boolean = false,
    val isPeakProtected: Boolean = false,
    // Hidden Music Vault State (Isolated from Main Library)
    val showVaultAuthDialog: Boolean = false,
    val isVaultUnlocked: Boolean = false,
    val isVaultScreenOpen: Boolean = false,
    val isVaultPinConfigured: Boolean = false,
    val vaultAuthError: String? = null,
    val vaultTracks: List<Track> = emptyList(),
    val vaultFavoriteTrackIds: Set<String> = emptySet(),
    val isVaultFavoritesFilterActive: Boolean = false,
    val vaultSortOption: TrackSortOption = TrackSortOption.DEFAULT,
    val showVaultSortDialog: Boolean = false,
    val selectedVaultTrackIds: Set<String> = emptySet(),
    val isVaultSelectionMode: Boolean = false,
    val showDeleteSelectedVaultDialog: Boolean = false,
    val vaultUnavailableTrackIds: Set<String> = emptySet(),
    val isVaultPlaying: Boolean = false,
    val activeVaultTrack: Track? = null,
    val vaultPositionMs: Long = 0L,
    val vaultDurationMs: Long = 0L,
    val vaultLyrics: List<LyricLine> = emptyList(),
    val vaultActiveLyricIndex: Int = -1,
    val isVaultShuffleEnabled: Boolean = false,
    val vaultShuffleOrderMap: Map<String, Int> = emptyMap(),
    val vaultQueuePosition: Int = 1,
    val vaultTotalQueueCount: Int = 0,
    val vaultStatusMessage: String? = null,
    val grantedMusicFolders: List<LyricsAutoLoader.GrantedFolderHealth> = emptyList(),
    val folderPermissionWarning: String? = null,
    val isInitialDataLoaded: Boolean = false
)

class MusicPlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MusicRepository(application.applicationContext)
    private val settingsDataStore = SettingsDataStore(application.applicationContext)
    private val vaultStorage = VaultStorage(application.applicationContext)
    private val duplicateDetector = AudioDuplicateDetector(
        context = application.applicationContext,
        storage = repository.trackStorage
    )
    private val vaultDuplicateDetector = AudioDuplicateDetector(
        context = application.applicationContext,
        storage = repository.trackStorage,
        inMemoryOnly = true
    )
    // Per-tab shuffle queues: key is tabKey (e.g. "category_Semua", "playlist_pl_favorites")
    private val tabShuffleQueues = mutableMapOf<String, OrderedShuffleQueue>()
    // Dedicated isolated queue & state for Hidden Music Vault
    private val vaultQueue = OrderedShuffleQueue()
    private var loadedVaultTracks: List<Track> = emptyList()
    private var loadedVaultFavoriteIds: List<String> = emptyList()
    private var loadedVaultCurrentTrackId: String? = null
    private var loadedVaultPositionMs: Long = 0L
    @Volatile
    private var isEnginePlayingVaultTrack: Boolean = false
    @Volatile
    private var awaitingVaultDocumentPicker: Boolean = false

    fun getOrCreateQueueForTab(tabKey: String): OrderedShuffleQueue {
        return tabShuffleQueues.getOrPut(tabKey) { OrderedShuffleQueue() }
    }

    val currentTabKey: String
        get() = if (_uiState.value.selectedPlaylistId != null) {
            "playlist_${_uiState.value.selectedPlaylistId}"
        } else {
            "category_${_uiState.value.selectedCategory}"
        }

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _allTracks = MutableStateFlow<List<Track>>(emptyList())
    val allTracks: StateFlow<List<Track>> = _allTracks.asStateFlow()

    val userSettings: StateFlow<UserSettings> = settingsDataStore.userSettingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettings()
    )

    private val audioEngine: AudioPlayerEngine = AudioPlayerEngine(
        context = application.applicationContext,
        onTrackCompleted = { handleTrackCompletion() },
        onPlaybackStateSyncNeeded = { isPlaying -> handleEngineStateSync(isPlaying) },
        onMediaError = { track, reason -> handleEngineMediaError(track, reason) }
    )

    private var playbackProgressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var backgroundIndexJob: Job? = null
    private var backgroundLoudnessJob: Job? = null
    private var backgroundVaultLoudnessJob: Job? = null
    private var mainLyricLoadJob: Job? = null
    private var vaultLyricLoadJob: Job? = null
    @Volatile
    private var mainLyricLoadToken: Long = 0L
    @Volatile
    private var vaultLyricLoadToken: Long = 0L
    private var waitingForTrackToEndToSleep: Boolean = false
    @Volatile
    private var sleepFadeTarget: SleepTimerFadeController.SleepFadeTarget? = null
    @Volatile
    private var isInitialLoadComplete: Boolean = false
    private var lastPersistedPositionTickMs: Long = 0L

    init {
        audioEngine.setExtraAudioProcessingEnabled(false)
        viewModelScope.launch {
            settingsDataStore.applyOneTimeAudioRecoveryResetIfNeeded()
        }
        setupMediaCoordinator()
        loadInitialTracks()
        observeSettings()
        observeTabShuffleStates()
        startProgressTracker()
    }

    private fun setupMediaCoordinator() {
        MusicPlaybackCoordinator.onPlayAction = { resume() }
        MusicPlaybackCoordinator.onPauseAction = { pause() }
        MusicPlaybackCoordinator.onNextAction = { playNext() }
        MusicPlaybackCoordinator.onPrevAction = { playPrevious() }
        MusicPlaybackCoordinator.onSeekAction = { pos -> seekTo(pos) }
        MusicPlaybackCoordinator.onStopAction = {
            pause()
            MusicPlaybackCoordinator.stopService(getApplication())
        }
    }

    private fun handleEngineStateSync(isPlaying: Boolean) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            if (isEnginePlayingVaultTrack) {
                val activeVault = _uiState.value.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
                val pos = audioEngine.currentPosition.coerceAtLeast(_uiState.value.vaultPositionMs)
                _uiState.value = _uiState.value.copy(
                    isVaultPlaying = isPlaying,
                    vaultPositionMs = pos
                )
                MusicPlaybackCoordinator.updatePlaybackState(
                    context = getApplication(),
                    track = activeVault,
                    isPlaying = isPlaying,
                    positionMs = pos,
                    durationMs = _uiState.value.vaultDurationMs,
                    isPrivateVault = true
                )
                persistVaultPlaybackStateAsync()
            } else {
                val pos = audioEngine.currentPosition.coerceAtLeast(_uiState.value.currentPositionMs)
                _uiState.value = _uiState.value.copy(
                    isPlaying = isPlaying,
                    currentPositionMs = pos
                )
                MusicPlaybackCoordinator.updatePlaybackState(
                    context = getApplication(),
                    track = _uiState.value.currentTrack,
                    isPlaying = isPlaying,
                    positionMs = pos,
                    durationMs = _uiState.value.durationMs,
                    isPrivateVault = false
                )
                persistPlaybackStateAsync()
            }
        }
    }

    private fun handleEngineMediaError(track: Track, reason: String) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            if (isEnginePlayingVaultTrack) {
                val updatedUnavailable = _uiState.value.vaultUnavailableTrackIds + track.id
                _uiState.value = _uiState.value.copy(
                    isVaultPlaying = false,
                    vaultUnavailableTrackIds = updatedUnavailable,
                    vaultStatusMessage = "Tidak dapat memutar \"${track.title}\": $reason"
                )
                MusicPlaybackCoordinator.updatePlaybackState(
                    context = getApplication(),
                    track = track,
                    isPlaying = false,
                    positionMs = _uiState.value.vaultPositionMs,
                    durationMs = _uiState.value.vaultDurationMs,
                    isPrivateVault = true
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    isPlaying = false,
                    importStatusMessage = "Gagal memutar \"${track.title}\": $reason"
                )
            }
        }
    }

    private fun loadInitialTracks() {
        viewModelScope.launch {
            val savedVaultTracks = vaultStorage.loadVaultTracks()
            val savedVaultState = vaultStorage.loadVaultPlaybackState()
            val pinConfigured = vaultStorage.hasConfiguredPin()

            loadedVaultTracks = savedVaultTracks
            loadedVaultCurrentTrackId = savedVaultState.currentTrackId ?: savedVaultTracks.firstOrNull()?.id
            loadedVaultPositionMs = savedVaultState.currentPositionMs
            vaultQueue.restoreQueue(
                sequence = savedVaultState.sequence,
                activePosition = savedVaultState.activePosition,
                shuffle = savedVaultState.isShuffleEnabled
            )
            vaultQueue.reconcileTracks(savedVaultTracks, loadedVaultCurrentTrackId)

            val vaultUriSet = savedVaultTracks.mapNotNull { it.uri }.toSet()
            val vaultIdSet = savedVaultTracks.map { it.id }.toSet()

            val rawSavedTracks = repository.getSavedTracks()
            val savedTracks = rawSavedTracks.filter { t ->
                t.id !in vaultIdSet && (t.uri == null || t.uri !in vaultUriSet)
            }
            if (savedTracks.size != rawSavedTracks.size) {
                repository.saveTracks(savedTracks)
            }

            val savedPlaylists = repository.getPlaylists()
            val savedPlaybackState = repository.loadPlaybackState()
            val savedDataStoreShuffle = settingsDataStore.tabShuffleStatesFlow.first()

            val restoredCategory = savedPlaybackState?.selectedCategory?.takeIf { it.isNotBlank() } ?: "Semua"
            val restoredPlaylistId = savedPlaybackState?.selectedPlaylistId?.takeIf { plId ->
                savedPlaylists.any { it.id == plId }
            }
            val restoredActiveTabKey = savedPlaybackState?.activePlaybackTabKey?.takeIf { it.isNotBlank() }
                ?: if (restoredPlaylistId != null) "playlist_$restoredPlaylistId" else "category_$restoredCategory"
            val restoredRepeatMode = savedPlaybackState?.repeatMode?.let {
                runCatching { PlaybackRepeatMode.valueOf(it) }.getOrNull()
            } ?: PlaybackRepeatMode.ALL

            val mergedShuffleStates = mutableMapOf<String, Boolean>()
            savedPlaybackState?.tabQueues?.forEach { (tabKey, persistedQueue) ->
                mergedShuffleStates[tabKey] = persistedQueue.isShuffleEnabled
            }
            savedDataStoreShuffle.forEach { (tabKey, enabled) ->
                mergedShuffleStates[tabKey] = enabled
            }

            // Restore persisted per-tab shuffle queues deterministically without reshuffling
            savedPlaybackState?.tabQueues?.forEach { (tabKey, persistedQueue) ->
                val queue = getOrCreateQueueForTab(tabKey)
                val effectiveShuffle = mergedShuffleStates[tabKey] ?: persistedQueue.isShuffleEnabled
                queue.restoreQueue(
                    sequence = persistedQueue.sequence,
                    activePosition = persistedQueue.activePosition,
                    shuffle = effectiveShuffle
                )
                val tracksForTab = getTracksForTabFromData(tabKey, savedTracks, savedPlaylists)
                val targetTrackId = if (tabKey == restoredActiveTabKey) {
                    savedPlaybackState.currentTrackId
                } else null
                queue.reconcileTracks(tracksForTab, targetTrackId)
            }

            val restoredTrack = savedPlaybackState?.currentTrackId?.let { savedId ->
                savedTracks.find { it.id == savedId }
            } ?: savedTracks.firstOrNull()

            val restoredPos = if (restoredTrack != null && savedPlaybackState?.currentTrackId == restoredTrack.id) {
                savedPlaybackState.currentPositionMs.coerceIn(0L, restoredTrack.durationMs.coerceAtLeast(0L))
            } else {
                0L
            }

            val restoredLyrics = restoredTrack?.let { LyricsParser.parse(it.rawLyrics) } ?: emptyList()
            val restoredLyricIdx = if (restoredTrack != null) {
                LyricsParser.findActiveIndex(restoredLyrics, restoredPos)
            } else -1

            _allTracks.value = savedTracks
            _uiState.value = _uiState.value.copy(
                playlists = savedPlaylists,
                selectedCategory = restoredCategory,
                selectedPlaylistId = restoredPlaylistId,
                activePlaybackTabKey = restoredActiveTabKey,
                repeatMode = restoredRepeatMode,
                tabShuffleStates = mergedShuffleStates,
                currentTrack = restoredTrack,
                currentPositionMs = restoredPos,
                durationMs = restoredTrack?.durationMs ?: 0L,
                currentLyrics = restoredLyrics,
                activeLyricIndex = restoredLyricIdx,
                totalQueueCount = savedTracks.size,
                isVaultPinConfigured = pinConfigured,
                isVaultShuffleEnabled = savedVaultState.isShuffleEnabled,
                vaultTotalQueueCount = savedVaultTracks.size,
                isInitialDataLoaded = true
            )
            isInitialLoadComplete = true
            syncUiForCurrentTab()
            refreshFolderHealthAsync()
            restoredTrack?.let { refreshTrackLyricsAsync(it, isVault = false) }
            startBackgroundFingerprintIndexing(savedTracks)
            startBackgroundLoudnessAnalysis(savedTracks)
        }
    }

    private fun startBackgroundFingerprintIndexing(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        backgroundIndexJob?.cancel()
        backgroundIndexJob = viewModelScope.launch(Dispatchers.IO) {
            duplicateDetector.indexTracksIncrementally(tracks)
        }
    }

    /**
     * Analyzes unmeasured device tracks in background using streaming EBU R128 LUFS + 4x True Peak.
     * Persists results so tracks are never re-analyzed without reason.
     */
    private fun startBackgroundLoudnessAnalysis(tracks: List<Track>) {
        val pending = tracks.filter { !it.loudnessAnalyzed && it.isDeviceFile && !it.uri.isNullOrBlank() }
        if (pending.isEmpty()) return
        backgroundLoudnessJob?.cancel()
        backgroundLoudnessJob = viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>()
            var anyUpdated = false
            for (candidate in pending) {
                if (!isActive) break
                val uriStr = candidate.uri ?: continue
                val result = try {
                    LoudnessAnalyzer.analyzeUriStreaming(
                        context = appContext,
                        uri = android.net.Uri.parse(uriStr),
                        knownDurationMs = candidate.durationMs
                    )
                } catch (_: Throwable) {
                    null
                }
                if (result != null) {
                    anyUpdated = true
                    val updatedTrack = candidate.copy(
                        integratedLufs = result.integratedLufs,
                        truePeakDbtp = result.truePeakDbtp,
                        replayGainDb = result.recommendedReplayGainDb,
                        loudnessAnalyzed = true
                    )
                    withContext(Dispatchers.Main.immediate) {
                        val latestList = _allTracks.value.map { t ->
                            if (t.id == updatedTrack.id) updatedTrack else t
                        }
                        _allTracks.value = latestList
                        if (_uiState.value.currentTrack?.id == updatedTrack.id) {
                            _uiState.value = _uiState.value.copy(currentTrack = updatedTrack)
                            audioEngine.updateCurrentTrackLoudness(updatedTrack)
                        }
                    }
                }
            }
            if (anyUpdated && isActive) {
                repository.saveTracks(_allTracks.value)
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            userSettings.collect { settings ->
                val mode = AudioProfileMode.fromId(settings.audioProfileMode)
                audioEngine.setHearingSafety(
                    enabled = settings.hearingProtectionEnabled,
                    maxSafeCapPercent = settings.maxSafeVolumePercent
                )
                audioEngine.setLoudnessNormalization(
                    enabled = settings.loudnessNormalizationEnabled,
                    targetLufs = settings.targetLoudnessLufs
                )
                audioEngine.setBalancedPlusConfig(
                    profileMode = mode,
                    vocalClarityEnabled = settings.vocalClarityEnabled,
                    dynamicControlEnabled = settings.dynamicControlEnabled,
                    truePeakLimiterEnabled = settings.truePeakLimiterEnabled,
                    customPresetName = settings.equalizerPreset,
                    bassBoostLevel = settings.bassBoostLevel
                )
                val extraActive = audioEngine.isExtraAudioProcessingEnabled
                _uiState.value = _uiState.value.copy(
                    loudnessNormalizationActive = extraActive && settings.loudnessNormalizationEnabled,
                    audioProfileMode = mode,
                    vocalClarityEnabled = extraActive && settings.vocalClarityEnabled,
                    dynamicControlEnabled = extraActive && settings.dynamicControlEnabled,
                    truePeakLimiterEnabled = extraActive && settings.truePeakLimiterEnabled,
                    appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb,
                    isPeakProtected = audioEngine.isPeakProtected,
                    effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
                    userVolumePercent = audioEngine.currentUserVolumePercent,
                    currentDecibels = audioEngine.currentDecibels
                )
            }
        }
    }

    private fun observeTabShuffleStates() {
        viewModelScope.launch {
            settingsDataStore.tabShuffleStatesFlow.collect { savedStates ->
                if (!isInitialLoadComplete) return@collect
                if (savedStates != _uiState.value.tabShuffleStates) {
                    _uiState.value = _uiState.value.copy(
                        tabShuffleStates = savedStates
                    )
                    syncUiForCurrentTab()
                }
            }
        }
    }

    private fun startProgressTracker() {
        playbackProgressJob?.cancel()
        playbackProgressJob = viewModelScope.launch {
            while (isActive) {
                if (audioEngine.isPlaying) {
                    val pos = audioEngine.currentPosition
                    val dur = audioEngine.duration.coerceAtLeast(1L)

                    if (isEnginePlayingVaultTrack) {
                        loadedVaultPositionMs = pos
                        val activeVaultId = _uiState.value.activeVaultTrack?.id ?: loadedVaultCurrentTrackId
                        val shouldStopForFade = evaluateSleepFadeForPosition(activeVaultId, isVault = true, positionMs = pos)
                        if (shouldStopForFade) {
                            stopAndSleep()
                            continue
                        }
                        val vLyrics = _uiState.value.vaultLyrics
                        val vActiveLyric = LyricsParser.findActiveIndex(vLyrics, pos)
                        _uiState.value = _uiState.value.copy(
                            vaultPositionMs = pos,
                            vaultDurationMs = dur,
                            isVaultPlaying = true,
                            isPlaying = false,
                            vaultActiveLyricIndex = vActiveLyric,
                            currentDecibels = audioEngine.currentDecibels,
                            effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
                            appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb,
                            isPeakProtected = audioEngine.isPeakProtected
                        )
                        val now = System.currentTimeMillis()
                        if (now - lastPersistedPositionTickMs >= 5000L) {
                            lastPersistedPositionTickMs = now
                            persistVaultPlaybackStateAsync()
                        }
                    } else {
                        val activeMainId = _uiState.value.currentTrack?.id
                        val shouldStopForFade = evaluateSleepFadeForPosition(activeMainId, isVault = false, positionMs = pos)
                        if (shouldStopForFade) {
                            stopAndSleep()
                            continue
                        }
                        val lyrics = _uiState.value.currentLyrics
                        val activeLyric = LyricsParser.findActiveIndex(lyrics, pos)

                        _uiState.value = _uiState.value.copy(
                            currentPositionMs = pos,
                            durationMs = dur,
                            isPlaying = true,
                            isVaultPlaying = false,
                            activeLyricIndex = activeLyric,
                            currentDecibels = audioEngine.currentDecibels,
                            effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
                            appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb,
                            isPeakProtected = audioEngine.isPeakProtected
                        )

                        val now = System.currentTimeMillis()
                        if (now - lastPersistedPositionTickMs >= 5000L) {
                            lastPersistedPositionTickMs = now
                            persistPlaybackStateAsync()
                        }
                    }
                } else if (isEnginePlayingVaultTrack && _uiState.value.isVaultPlaying && !audioEngine.isPreparingOrPlaying) {
                    val latestPos = audioEngine.currentPosition.coerceAtLeast(_uiState.value.vaultPositionMs)
                    loadedVaultPositionMs = latestPos
                    _uiState.value = _uiState.value.copy(
                        isVaultPlaying = false,
                        vaultPositionMs = latestPos
                    )
                    MusicPlaybackCoordinator.updatePlaybackState(
                        context = getApplication(),
                        track = _uiState.value.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId),
                        isPlaying = false,
                        positionMs = latestPos,
                        durationMs = _uiState.value.vaultDurationMs,
                        isPrivateVault = true
                    )
                    persistVaultPlaybackStateAsync()
                } else if (!isEnginePlayingVaultTrack && _uiState.value.isPlaying && !audioEngine.isPreparingOrPlaying) {
                    // Sync UI back to paused if underlying audio engine stopped or errored while active
                    val latestPos = audioEngine.currentPosition.coerceAtLeast(_uiState.value.currentPositionMs)
                    _uiState.value = _uiState.value.copy(
                        isPlaying = false,
                        currentPositionMs = latestPos
                    )
                    MusicPlaybackCoordinator.updatePlaybackState(
                        context = getApplication(),
                        track = _uiState.value.currentTrack,
                        isPlaying = false,
                        positionMs = latestPos,
                        durationMs = _uiState.value.durationMs,
                        isPrivateVault = false
                    )
                    persistPlaybackStateAsync()
                }
                delay(100)
            }
        }
    }

    private fun buildPlaybackSnapshot(): TrackStorage.PersistedPlaybackState {
        val state = _uiState.value
        val activeEngineTrack = audioEngine.currentTrack
        val currentTrackId = state.currentTrack?.id
        val livePos = if (!isEnginePlayingVaultTrack && currentTrackId != null && activeEngineTrack?.id == currentTrackId) {
            audioEngine.currentPosition.coerceAtLeast(state.currentPositionMs)
        } else {
            state.currentPositionMs
        }

        val queuesSnapshot = tabShuffleQueues.mapValues { (tabKey, queue) ->
            val isShuffle = state.tabShuffleStates[tabKey] ?: queue.isShuffleActive
            TrackStorage.PersistedTabQueue(
                isShuffleEnabled = isShuffle,
                sequence = queue.playbackSequence.toList(),
                activePosition = queue.currentSequencePosition
            )
        }

        return TrackStorage.PersistedPlaybackState(
            currentTrackId = currentTrackId,
            currentPositionMs = livePos.coerceAtLeast(0L),
            activePlaybackTabKey = state.activePlaybackTabKey,
            selectedCategory = state.selectedCategory,
            selectedPlaylistId = state.selectedPlaylistId,
            repeatMode = state.repeatMode.name,
            tabQueues = queuesSnapshot
        )
    }

    private fun persistPlaybackStateAsync() {
        if (!isInitialLoadComplete) return
        val snapshot = buildPlaybackSnapshot()
        viewModelScope.launch {
            withContext(NonCancellable) {
                repository.savePlaybackState(snapshot)
            }
        }
    }

    private fun persistVaultPlaybackStateAsync() {
        if (!isInitialLoadComplete) return
        val state = _uiState.value
        val snapshot = VaultStorage.VaultPlaybackState(
            isShuffleEnabled = state.isVaultShuffleEnabled,
            sequence = vaultQueue.playbackSequence.toList(),
            activePosition = vaultQueue.currentSequencePosition,
            currentTrackId = loadedVaultCurrentTrackId,
            currentPositionMs = loadedVaultPositionMs.coerceAtLeast(0L)
        )
        viewModelScope.launch {
            withContext(NonCancellable) {
                vaultStorage.saveVaultPlaybackState(snapshot)
            }
        }
    }

    fun onAppBackgrounded() {
        val state = _uiState.value
        val preserveVaultForPicker = awaitingVaultDocumentPicker && state.isVaultUnlocked
        val shouldCloseFullPlayer = !preserveVaultForPicker && (state.isVaultScreenOpen || isEnginePlayingVaultTrack)
        if (isEnginePlayingVaultTrack) {
            val livePos = audioEngine.currentPosition.coerceAtLeast(state.vaultPositionMs)
            loadedVaultPositionMs = livePos
            _uiState.value = state.copy(
                vaultPositionMs = livePos,
                // Auto-lock Vault when leaving app, unless SAF document picker is open for Vault import
                isVaultUnlocked = if (preserveVaultForPicker) true else false,
                isVaultScreenOpen = if (preserveVaultForPicker) state.isVaultScreenOpen else false,
                showVaultAuthDialog = state.showVaultAuthDialog,
                vaultAuthError = state.vaultAuthError,
                vaultTracks = if (preserveVaultForPicker) state.vaultTracks else emptyList(),
                vaultLyrics = if (preserveVaultForPicker) state.vaultLyrics else emptyList(),
                vaultActiveLyricIndex = if (preserveVaultForPicker) state.vaultActiveLyricIndex else -1,
                isFullPlayerOpen = if (shouldCloseFullPlayer) false else state.isFullPlayerOpen,
                showLyricsFullScreen = if (shouldCloseFullPlayer) false else state.showLyricsFullScreen
            )
            persistVaultPlaybackStateAsync()
        } else {
            val livePos = if (state.currentTrack != null && audioEngine.currentTrack?.id == state.currentTrack.id) {
                audioEngine.currentPosition.coerceAtLeast(state.currentPositionMs)
            } else {
                state.currentPositionMs
            }
            _uiState.value = state.copy(
                currentPositionMs = livePos,
                // Auto-lock Vault when leaving app, unless SAF document picker is open for Vault import
                isVaultUnlocked = if (preserveVaultForPicker) true else false,
                isVaultScreenOpen = if (preserveVaultForPicker) state.isVaultScreenOpen else false,
                showVaultAuthDialog = state.showVaultAuthDialog,
                vaultAuthError = state.vaultAuthError,
                vaultTracks = if (preserveVaultForPicker) state.vaultTracks else emptyList(),
                vaultLyrics = if (preserveVaultForPicker) state.vaultLyrics else emptyList(),
                vaultActiveLyricIndex = if (preserveVaultForPicker) state.vaultActiveLyricIndex else -1,
                isFullPlayerOpen = if (shouldCloseFullPlayer) false else state.isFullPlayerOpen,
                showLyricsFullScreen = if (shouldCloseFullPlayer) false else state.showLyricsFullScreen
            )
            persistPlaybackStateAsync()
        }
    }

    fun onAppForegrounded() {
        val state = _uiState.value
        refreshFolderHealthAsync()
        if (state.isVaultUnlocked) {
            refreshVaultMediaAvailability()
        }
        if (isEnginePlayingVaultTrack) {
            val vaultTrack = state.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
            if (vaultTrack != null && audioEngine.currentTrack?.id == vaultTrack.id) {
                val enginePlaying = audioEngine.isPreparingOrPlaying
                val enginePos = audioEngine.currentPosition.coerceAtLeast(state.vaultPositionMs)
                val engineDur = audioEngine.duration.coerceAtLeast(state.vaultDurationMs)
                _uiState.value = _uiState.value.copy(
                    isVaultPlaying = enginePlaying,
                    vaultPositionMs = enginePos,
                    vaultDurationMs = engineDur
                )
            } else if (state.isVaultPlaying && audioEngine.currentTrack == null) {
                _uiState.value = _uiState.value.copy(isVaultPlaying = false)
            }
            return
        }

        val track = state.currentTrack
        if (track != null && audioEngine.currentTrack?.id == track.id) {
            val enginePlaying = audioEngine.isPreparingOrPlaying
            val enginePos = audioEngine.currentPosition.coerceAtLeast(state.currentPositionMs)
            val engineDur = audioEngine.duration.coerceAtLeast(state.durationMs)
            if (state.isPlaying != enginePlaying || enginePos != state.currentPositionMs) {
                _uiState.value = state.copy(
                    isPlaying = enginePlaying,
                    currentPositionMs = enginePos,
                    durationMs = engineDur
                )
            }
        } else if (state.isPlaying && audioEngine.currentTrack == null) {
            _uiState.value = state.copy(isPlaying = false)
        }
    }

    private fun getTracksForTabFromData(
        tabKey: String,
        tracks: List<Track>,
        playlists: List<Playlist>
    ): List<Track> {
        return if (tabKey.startsWith("playlist_")) {
            val plId = tabKey.removePrefix("playlist_")
            val playlist = playlists.find { it.id == plId }
            if (playlist != null) {
                val trackMap = tracks.associateBy { it.id }
                playlist.trackIds.mapNotNull { trackMap[it] }
            } else {
                emptyList()
            }
        } else {
            val cat = tabKey.removePrefix("category_")
            tracks.filter { track ->
                when (cat) {
                    "Semua" -> true
                    "Hi-Res" -> track.isHiRes
                    "Enerjik" -> track.category == "Enerjik"
                    "Pengantar Tidur" -> track.category == "Pengantar Tidur"
                    "Perangkat" -> track.isDeviceFile
                    else -> true
                }
            }
        }
    }

    fun getTracksForTab(tabKey: String): List<Track> {
        return getTracksForTabFromData(tabKey, _allTracks.value, _uiState.value.playlists)
    }

    fun syncUiForCurrentTab() {
        val tabKey = currentTabKey
        val isShuffleForTab = _uiState.value.tabShuffleStates[tabKey] ?: false
        val tabTracks = getTracksForTab(tabKey)
        val queue = getOrCreateQueueForTab(tabKey)
        val currentId = _uiState.value.currentTrack?.id

        var queueChanged = false
        if (queue.playbackSequence.isEmpty() && tabTracks.isNotEmpty()) {
            queue.setupQueue(tabTracks, isShuffleForTab, currentId)
            queueChanged = true
        } else if (queue.isShuffleActive != isShuffleForTab) {
            queue.setupQueue(tabTracks, isShuffleForTab, currentId)
            queueChanged = true
        } else {
            val prevSequence = queue.playbackSequence.toList()
            queue.reconcileTracks(tabTracks, currentId)
            if (queue.playbackSequence != prevSequence) {
                queueChanged = true
            }
        }

        val queuePos = if (isShuffleForTab) {
            if (currentId != null) queue.getOrderBadge(currentId) else 1
        } else {
            val idx = tabTracks.indexOfFirst { it.id == currentId }
            if (idx != -1) idx + 1 else 1
        }

        val orderMapCopy = queue.orderIndexMap.toMap()
        val updatedOrderMaps = _uiState.value.tabShuffleOrderMaps + (tabKey to orderMapCopy)

        _uiState.value = _uiState.value.copy(
            isShuffleEnabled = isShuffleForTab,
            shuffleOrderMap = orderMapCopy,
            tabShuffleOrderMaps = updatedOrderMaps,
            totalQueueCount = tabTracks.size,
            currentQueuePosition = queuePos
        )

        if (queueChanged) {
            persistPlaybackStateAsync()
        }
    }

    private fun syncQueueWithFilteredTracks() {
        syncUiForCurrentTab()
    }

    fun getFilteredTracks(): List<Track> {
        val tabKey = currentTabKey
        var filtered = getTracksForTab(tabKey)
        val query = _uiState.value.searchQuery.trim().lowercase()

        if (query.isNotEmpty()) {
            filtered = filtered.filter {
                it.title.lowercase().contains(query) ||
                        it.artist.lowercase().contains(query) ||
                        it.album.lowercase().contains(query)
            }
        }

        val isShuffleForTab = _uiState.value.tabShuffleStates[tabKey] ?: false
        val tabQueue = getOrCreateQueueForTab(tabKey)

        filtered = if (_uiState.value.trackSortOption == TrackSortOption.DEFAULT && isShuffleForTab) {
            filtered.sortedBy { tabQueue.getOrderBadge(it.id) }
        } else {
            sortTracksList(
                tracks = filtered,
                sortOption = _uiState.value.trackSortOption,
                isShuffleEnabled = isShuffleForTab,
                shuffleOrderMap = tabQueue.orderIndexMap
            )
        }

        return filtered
    }

    // --- Audio Playback Controls ---

    fun playTrack(track: Track, fromTabKey: String? = null) {
        val targetTabKey = fromTabKey ?: currentTabKey
        val isSameTrack = !isEnginePlayingVaultTrack && _uiState.value.currentTrack?.id == track.id
        if (isSameTrack && _uiState.value.isPlaying && audioEngine.isPreparingOrPlaying) {
            pause()
            return
        }

        isEnginePlayingVaultTrack = false
        waitingForTrackToEndToSleep = false
        clearSleepFadeTarget(restoreVolume = true)
        audioEngine.playTrack(track)

        val playbackQueue = getOrCreateQueueForTab(targetTabKey)
        val tabTracks = getTracksForTab(targetTabKey)
        val isShuffle = _uiState.value.tabShuffleStates[targetTabKey] ?: false

        if (playbackQueue.playbackSequence.isEmpty() && tabTracks.isNotEmpty()) {
            playbackQueue.setupQueue(tabTracks, isShuffle, track.id)
        } else {
            if (playbackQueue.isShuffleActive != isShuffle) {
                playbackQueue.setupQueue(tabTracks, isShuffle, track.id)
            } else {
                playbackQueue.reconcileTracks(tabTracks, track.id)
            }
            playbackQueue.moveToTrack(track.id)
        }

        val currentQueuePos = if (isShuffle) {
            playbackQueue.getOrderBadge(track.id)
        } else {
            val idx = tabTracks.indexOfFirst { it.id == track.id }
            if (idx != -1) idx + 1 else 1
        }

        val orderMapCopy = playbackQueue.orderIndexMap.toMap()
        val updatedOrderMaps = _uiState.value.tabShuffleOrderMaps + (targetTabKey to orderMapCopy)

        val parsedTrackLyrics = LyricsParser.parse(track.rawLyrics)
        _uiState.value = _uiState.value.copy(
            currentTrack = track,
            activePlaybackTabKey = targetTabKey,
            isPlaying = true,
            isVaultPlaying = false,
            currentPositionMs = 0L,
            durationMs = track.durationMs,
            currentLyrics = parsedTrackLyrics,
            activeLyricIndex = LyricsParser.findActiveIndex(parsedTrackLyrics, 0L),
            currentQueuePosition = currentQueuePos,
            totalQueueCount = tabTracks.size,
            tabShuffleOrderMaps = updatedOrderMaps,
            shuffleOrderMap = if (targetTabKey == currentTabKey) orderMapCopy else _uiState.value.shuffleOrderMap
        )

        MusicPlaybackCoordinator.updatePlaybackState(
            context = getApplication(),
            track = track,
            isPlaying = true,
            positionMs = 0L,
            durationMs = track.durationMs,
            isPrivateVault = false
        )
        persistPlaybackStateAsync()
        refreshTrackLyricsAsync(track, isVault = false)
    }

    fun togglePlayPause() {
        if (isEnginePlayingVaultTrack) {
            toggleVaultPlayPause()
            return
        }
        if (_uiState.value.isPlaying) {
            pause()
        } else {
            resume()
        }
    }

    fun pause() {
        audioEngine.pause()
        if (isEnginePlayingVaultTrack) {
            val pausedPos = audioEngine.currentPosition.coerceAtLeast(_uiState.value.vaultPositionMs)
            loadedVaultPositionMs = pausedPos
            val vaultTrack = _uiState.value.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
            _uiState.value = _uiState.value.copy(
                isVaultPlaying = false,
                vaultPositionMs = pausedPos
            )
            MusicPlaybackCoordinator.updatePlaybackState(
                context = getApplication(),
                track = vaultTrack,
                isPlaying = false,
                positionMs = pausedPos,
                durationMs = _uiState.value.vaultDurationMs,
                isPrivateVault = true
            )
            persistVaultPlaybackStateAsync()
            return
        }
        val pausedPos = audioEngine.currentPosition.coerceAtLeast(_uiState.value.currentPositionMs)
        _uiState.value = _uiState.value.copy(
            isPlaying = false,
            currentPositionMs = pausedPos
        )
        MusicPlaybackCoordinator.updatePlaybackState(
            context = getApplication(),
            track = _uiState.value.currentTrack,
            isPlaying = false,
            positionMs = pausedPos,
            durationMs = _uiState.value.durationMs,
            isPrivateVault = false
        )
        persistPlaybackStateAsync()
    }

    fun resume() {
        if (isEnginePlayingVaultTrack) {
            val vaultTrack = _uiState.value.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
            if (vaultTrack != null) {
                if (!vaultStorage.isTrackSourceAccessible(vaultTrack)) {
                    _uiState.value = _uiState.value.copy(
                        isVaultPlaying = false,
                        vaultUnavailableTrackIds = _uiState.value.vaultUnavailableTrackIds + vaultTrack.id,
                        vaultStatusMessage = "File audio \"${vaultTrack.title}\" tidak dapat diakses atau izin dicabut."
                    )
                    return
                }
                val resumePos = loadedVaultPositionMs.coerceAtLeast(_uiState.value.vaultPositionMs).coerceAtLeast(0L)
                if (!audioEngine.isPlaying) {
                    if (audioEngine.currentTrack == null || audioEngine.currentTrack?.id != vaultTrack.id) {
                        audioEngine.playTrack(vaultTrack, resumePos, allowSynthFallback = !vaultTrack.isDeviceFile)
                    } else {
                        audioEngine.resume(fallbackPositionMs = resumePos)
                    }
                }
                waitingForTrackToEndToSleep = false
                val syncedPos = audioEngine.currentPosition.coerceAtLeast(resumePos)
                val syncedDur = _uiState.value.vaultDurationMs.coerceAtLeast(vaultTrack.durationMs)
                loadedVaultPositionMs = syncedPos
                _uiState.value = _uiState.value.copy(
                    isVaultPlaying = true,
                    isPlaying = false,
                    activeVaultTrack = vaultTrack,
                    vaultPositionMs = syncedPos,
                    vaultDurationMs = syncedDur
                )
                MusicPlaybackCoordinator.updatePlaybackState(
                    context = getApplication(),
                    track = vaultTrack,
                    isPlaying = true,
                    positionMs = syncedPos,
                    durationMs = syncedDur,
                    isPrivateVault = true
                )
                persistVaultPlaybackStateAsync()
                refreshTrackLyricsAsync(vaultTrack, isVault = true)
                return
            }
        }

        isEnginePlayingVaultTrack = false
        var track = _uiState.value.currentTrack
        if (track == null) {
            val currentTracks = getTracksForTab(currentTabKey)
            track = currentTracks.firstOrNull() ?: _allTracks.value.firstOrNull()
            if (track != null) {
                playTrack(track)
                return
            }
        }
        if (track != null) {
            val resumePos = _uiState.value.currentPositionMs.coerceAtLeast(0L)
            if (!audioEngine.isPlaying) {
                if (audioEngine.currentTrack == null || audioEngine.currentTrack?.id != track.id) {
                    audioEngine.playTrack(track, resumePos)
                } else {
                    audioEngine.resume(fallbackPositionMs = resumePos)
                }
            }
            waitingForTrackToEndToSleep = false
            val syncedPos = audioEngine.currentPosition.coerceAtLeast(resumePos)
            val syncedDur = _uiState.value.durationMs.coerceAtLeast(track.durationMs)
            _uiState.value = _uiState.value.copy(
                isPlaying = true,
                isVaultPlaying = false,
                currentPositionMs = syncedPos,
                durationMs = syncedDur
            )
            MusicPlaybackCoordinator.updatePlaybackState(
                context = getApplication(),
                track = track,
                isPlaying = true,
                positionMs = syncedPos,
                durationMs = syncedDur,
                isPrivateVault = false
            )
            persistPlaybackStateAsync()
            refreshTrackLyricsAsync(track, isVault = false)
        }
    }

    fun seekTo(positionMs: Long) {
        if (isEnginePlayingVaultTrack) {
            seekVaultTo(positionMs)
            return
        }
        audioEngine.seekTo(positionMs)
        val currentId = _uiState.value.currentTrack?.id
        val shouldStopForFade = evaluateSleepFadeForPosition(currentId, isVault = false, positionMs = positionMs)
        if (shouldStopForFade) {
            stopAndSleep()
            return
        }
        val activeLyric = LyricsParser.findActiveIndex(_uiState.value.currentLyrics, positionMs)
        _uiState.value = _uiState.value.copy(
            currentPositionMs = positionMs,
            activeLyricIndex = activeLyric,
            effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
            currentDecibels = audioEngine.currentDecibels
        )
        MusicPlaybackCoordinator.updatePlaybackState(
            context = getApplication(),
            track = _uiState.value.currentTrack,
            isPlaying = _uiState.value.isPlaying,
            positionMs = positionMs,
            durationMs = _uiState.value.durationMs,
            isPrivateVault = false
        )
        persistPlaybackStateAsync()
    }

    fun playNext() {
        if (isEnginePlayingVaultTrack) {
            playVaultNext()
            return
        }
        val playbackTabKey = _uiState.value.activePlaybackTabKey
        var tabTracks = getTracksForTab(playbackTabKey)
        if (tabTracks.isEmpty()) {
            tabTracks = getTracksForTab(currentTabKey)
        }
        if (tabTracks.isEmpty()) {
            tabTracks = _allTracks.value
        }
        if (tabTracks.isEmpty()) return

        val isShuffle = _uiState.value.tabShuffleStates[playbackTabKey] ?: false
        val queue = getOrCreateQueueForTab(playbackTabKey)
        val currentTrackId = _uiState.value.currentTrack?.id
        if (queue.playbackSequence.isEmpty()) {
            queue.setupQueue(tabTracks, isShuffle, currentTrackId)
        } else if (queue.isShuffleActive != isShuffle) {
            queue.setupQueue(tabTracks, isShuffle, currentTrackId)
        } else {
            queue.reconcileTracks(tabTracks, currentTrackId)
        }

        val repeatMode = _uiState.value.repeatMode

        val nextTrack = if (isShuffle) {
            val nextId = queue.moveToNext(repeatAll = repeatMode != PlaybackRepeatMode.OFF)
            tabTracks.find { it.id == nextId } ?: _allTracks.value.find { it.id == nextId }
        } else {
            // Natural playlist order: strictly sequential
            val currentIndex = tabTracks.indexOfFirst { it.id == currentTrackId }
            if (currentIndex != -1) {
                val nextIndex = currentIndex + 1
                if (nextIndex < tabTracks.size) {
                    tabTracks[nextIndex]
                } else if (repeatMode != PlaybackRepeatMode.OFF) {
                    tabTracks.firstOrNull()
                } else {
                    null
                }
            } else {
                tabTracks.firstOrNull()
            }
        }

        if (nextTrack != null) {
            playTrack(nextTrack, fromTabKey = playbackTabKey)
        } else {
            // Reached the end of queue in repeat OFF mode
            pause()
            seekTo(0L)
        }
    }

    fun playPrevious() {
        if (isEnginePlayingVaultTrack) {
            playVaultPrevious()
            return
        }
        // If current position > 3 seconds, restart current track
        if (_uiState.value.currentPositionMs > 3000L) {
            seekTo(0L)
            return
        }

        val playbackTabKey = _uiState.value.activePlaybackTabKey
        var tabTracks = getTracksForTab(playbackTabKey)
        if (tabTracks.isEmpty()) {
            tabTracks = getTracksForTab(currentTabKey)
        }
        if (tabTracks.isEmpty()) {
            tabTracks = _allTracks.value
        }
        if (tabTracks.isEmpty()) return

        val isShuffle = _uiState.value.tabShuffleStates[playbackTabKey] ?: false
        val queue = getOrCreateQueueForTab(playbackTabKey)
        val currentTrackId = _uiState.value.currentTrack?.id
        if (queue.playbackSequence.isEmpty()) {
            queue.setupQueue(tabTracks, isShuffle, currentTrackId)
        } else if (queue.isShuffleActive != isShuffle) {
            queue.setupQueue(tabTracks, isShuffle, currentTrackId)
        } else {
            queue.reconcileTracks(tabTracks, currentTrackId)
        }

        val repeatMode = _uiState.value.repeatMode

        val prevTrack = if (isShuffle) {
            val prevId = queue.moveToPrevious(repeatAll = repeatMode != PlaybackRepeatMode.OFF)
            tabTracks.find { it.id == prevId } ?: _allTracks.value.find { it.id == prevId }
        } else {
            // Natural playlist order: strictly sequential
            val currentIndex = tabTracks.indexOfFirst { it.id == currentTrackId }
            if (currentIndex != -1) {
                val prevIndex = currentIndex - 1
                if (prevIndex >= 0) {
                    tabTracks[prevIndex]
                } else if (repeatMode != PlaybackRepeatMode.OFF) {
                    tabTracks.lastOrNull()
                } else {
                    tabTracks.firstOrNull()
                }
            } else {
                tabTracks.firstOrNull()
            }
        }

        if (prevTrack != null) {
            playTrack(prevTrack, fromTabKey = playbackTabKey)
        }
    }

    private fun handleTrackCompletion() {
        val hadActiveFadeForTrack = sleepFadeTarget != null
        if (isEnginePlayingVaultTrack) {
            if (waitingForTrackToEndToSleep || hadActiveFadeForTrack) {
                waitingForTrackToEndToSleep = false
                stopAndSleep()
                return
            }
            if (_uiState.value.repeatMode == PlaybackRepeatMode.ONE) {
                val vaultTrack = _uiState.value.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
                vaultTrack?.let { playVaultTrack(it, bypassUnlockCheck = true) }
                return
            }
            playVaultNext()
            return
        }

        if (waitingForTrackToEndToSleep || hadActiveFadeForTrack) {
            // Sleep timer expired and waited for track end / fade completion!
            waitingForTrackToEndToSleep = false
            stopAndSleep()
            return
        }

        if (_uiState.value.repeatMode == PlaybackRepeatMode.ONE) {
            _uiState.value.currentTrack?.let { playTrack(it, fromTabKey = _uiState.value.activePlaybackTabKey) }
            return
        }

        playNext()
    }

    // --- Ordered Shuffle Feature (Per-Tab Rules) ---

    /**
     * Toggles shuffle mode for the current tab.
     * Each tab (e.g. Semua Lagu, Favorit, Hi-Res) maintains its own independent shuffle state.
     */
    fun toggleShuffle(explicitShuffleState: Boolean? = null) {
        val tabKey = currentTabKey
        val currentIsShuffle = _uiState.value.tabShuffleStates[tabKey] ?: false
        val newShuffle = explicitShuffleState ?: !currentIsShuffle
        val currentTrackId = _uiState.value.currentTrack?.id
        val tabTracks = getTracksForTab(tabKey)
        val queue = getOrCreateQueueForTab(tabKey)

        // Do not recreate or reshuffle if shuffle is already active with an existing sequence
        if (explicitShuffleState != null && newShuffle == currentIsShuffle && queue.playbackSequence.isNotEmpty()) {
            syncUiForCurrentTab()
            return
        }

        queue.setupQueue(tabTracks, newShuffle, currentTrackId)

        val updatedShuffleStates = _uiState.value.tabShuffleStates + (tabKey to newShuffle)
        val orderMapCopy = queue.orderIndexMap.toMap()
        val updatedOrderMaps = _uiState.value.tabShuffleOrderMaps + (tabKey to orderMapCopy)

        val queuePos = if (newShuffle) {
            if (currentTrackId != null) queue.getOrderBadge(currentTrackId) else 1
        } else {
            val idx = tabTracks.indexOfFirst { it.id == currentTrackId }
            if (idx != -1) idx + 1 else 1
        }

        val updatedSortOption = if (!newShuffle && _uiState.value.trackSortOption == TrackSortOption.SHUFFLE_ORDER) {
            TrackSortOption.DEFAULT
        } else {
            _uiState.value.trackSortOption
        }

        _uiState.value = _uiState.value.copy(
            isShuffleEnabled = newShuffle,
            tabShuffleStates = updatedShuffleStates,
            tabShuffleOrderMaps = updatedOrderMaps,
            trackSortOption = updatedSortOption,
            shuffleVersion = _uiState.value.shuffleVersion + 1L,
            shuffleOrderMap = orderMapCopy,
            currentQueuePosition = queuePos,
            totalQueueCount = tabTracks.size
        )

        viewModelScope.launch {
            settingsDataStore.updateTabShuffleState(tabKey, newShuffle)
        }
        persistPlaybackStateAsync()
    }

    /**
     * Reshuffles the active tracks in the current tab and visibly re-indexes order badges #1..#N.
     * Should ONLY be invoked when the user explicitly requests a new shuffle order.
     */
    fun reshuffle() {
        val tabKey = currentTabKey
        val currentTrackId = _uiState.value.currentTrack?.id
        val tabTracks = getTracksForTab(tabKey)
        val queue = getOrCreateQueueForTab(tabKey)

        val previousFirstId = queue.playbackSequence.firstOrNull()
        queue.reshuffle(tabTracks, currentTrackId, forceDifferentFromTrackId = previousFirstId)

        val updatedShuffleStates = _uiState.value.tabShuffleStates + (tabKey to true)
        val orderMapCopy = queue.orderIndexMap.toMap()
        val updatedOrderMaps = _uiState.value.tabShuffleOrderMaps + (tabKey to orderMapCopy)

        _uiState.value = _uiState.value.copy(
            isShuffleEnabled = true,
            tabShuffleStates = updatedShuffleStates,
            tabShuffleOrderMaps = updatedOrderMaps,
            shuffleVersion = _uiState.value.shuffleVersion + 1L,
            shuffleOrderMap = orderMapCopy,
            currentQueuePosition = if (currentTrackId != null) queue.getOrderBadge(currentTrackId) else 1,
            totalQueueCount = tabTracks.size
        )

        viewModelScope.launch {
            settingsDataStore.updateTabShuffleState(tabKey, true)
        }
        persistPlaybackStateAsync()
    }

    fun toggleSortQueueByShuffle() {
        val newSort = !_uiState.value.sortQueueByShuffleOrder
        _uiState.value = _uiState.value.copy(sortQueueByShuffleOrder = newSort)
        viewModelScope.launch {
            settingsDataStore.updateShuffleState(_uiState.value.isShuffleEnabled, newSort)
        }
    }

    fun cycleRepeatMode() {
        val nextMode = when (_uiState.value.repeatMode) {
            PlaybackRepeatMode.OFF -> PlaybackRepeatMode.ALL
            PlaybackRepeatMode.ALL -> PlaybackRepeatMode.ONE
            PlaybackRepeatMode.ONE -> PlaybackRepeatMode.OFF
        }
        _uiState.value = _uiState.value.copy(repeatMode = nextMode)
        persistPlaybackStateAsync()
    }

    // --- Sleep Timer (Position-Based Fade-Out) & Ear Protection Feature ---

    fun startSleepTimer(
        minutes: Int,
        finishCurrentSong: Boolean,
        fadeVolume: Boolean,
        fadeDurationSec: Int = SleepTimerFadeController.DEFAULT_FADE_DURATION_SECONDS
    ) {
        sleepTimerJob?.cancel()
        waitingForTrackToEndToSleep = false
        clearSleepFadeTarget(restoreVolume = true)

        val normalizedFadeSec = SleepTimerFadeController.normalizeFadeDurationSeconds(fadeDurationSec)
        val totalSeconds = minutes.toLong().coerceAtLeast(1L) * 60L

        _uiState.value = _uiState.value.copy(
            isSleepTimerActive = true,
            isWaitingForTrackEndToSleep = false,
            isSleepFadePending = false,
            sleepFadeProgress = 0f,
            sleepTimerRemainingSeconds = totalSeconds
        )

        viewModelScope.launch {
            settingsDataStore.updateSleepSettings(
                minutes = minutes,
                finishSong = finishCurrentSong,
                volumeFade = fadeVolume,
                fadeDurationSec = normalizedFadeSec
            )
        }

        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            // Stage A: Countdown runs while keeping playback volume completely normal (multiplier = 1.0f)
            while (remaining > 0 && isActive) {
                delay(1000)
                remaining--
                _uiState.value = _uiState.value.copy(sleepTimerRemainingSeconds = remaining)
            }
            if (!isActive) return@launch

            // Stage B: Timer reached 0
            onSleepTimerCountdownExpired(
                finishCurrentSong = finishCurrentSong,
                fadeVolume = fadeVolume,
                fadeDurationSec = normalizedFadeSec
            )
        }
    }

    internal fun onSleepTimerCountdownExpired(
        finishCurrentSong: Boolean,
        fadeVolume: Boolean,
        fadeDurationSec: Int
    ) {
        val isVault = isEnginePlayingVaultTrack
        val activeTrack = if (isVault) {
            _uiState.value.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
        } else {
            _uiState.value.currentTrack
        }
        val activePos = if (isVault) {
            audioEngine.currentPosition.coerceAtLeast(_uiState.value.vaultPositionMs)
        } else {
            audioEngine.currentPosition.coerceAtLeast(_uiState.value.currentPositionMs)
        }
        val activeDur = if (isVault) {
            audioEngine.duration.takeIf { it > 0L } ?: _uiState.value.vaultDurationMs
        } else {
            audioEngine.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
        }
        val activePlaying = if (isVault) _uiState.value.isVaultPlaying else _uiState.value.isPlaying

        if (activeTrack == null || (!activePlaying && !fadeVolume && !finishCurrentSong)) {
            stopAndSleep()
            return
        }

        if (fadeVolume) {
            val target = SleepTimerFadeController.prepareTarget(
                trackId = activeTrack.id,
                isVault = isVault,
                currentPositionMs = activePos,
                durationMs = activeDur,
                selectedFadeDurationSec = fadeDurationSec,
                originalVolume = _uiState.value.userVolumePercent / 100f
            )
            if (target == null) {
                stopAndSleep()
                return
            }
            sleepFadeTarget = target
            waitingForTrackToEndToSleep = true
            audioEngine.setAutoEndFadeSuppressed(true)
            _uiState.value = _uiState.value.copy(
                isSleepTimerActive = true,
                isWaitingForTrackEndToSleep = true,
                isSleepFadePending = true,
                sleepTimerRemainingSeconds = 0L
            )
            val stopNow = evaluateSleepFadeForPosition(activeTrack.id, isVault, activePos)
            if (stopNow) {
                stopAndSleep()
            }
        } else if (finishCurrentSong && activePlaying) {
            waitingForTrackToEndToSleep = true
            _uiState.value = _uiState.value.copy(
                isSleepTimerActive = true,
                isWaitingForTrackEndToSleep = true,
                isSleepFadePending = false,
                sleepFadeProgress = 0f,
                sleepTimerRemainingSeconds = 0L
            )
        } else {
            stopAndSleep()
        }
    }

    internal fun evaluateSleepFadeForPosition(
        currentTrackId: String?,
        isVault: Boolean,
        positionMs: Long
    ): Boolean {
        val target = sleepFadeTarget ?: return false
        val eval = SleepTimerFadeController.evaluate(
            target = target,
            currentTrackId = currentTrackId,
            isVault = isVault,
            currentPositionMs = positionMs
        )
        audioEngine.setFadeMultiplier(eval.multiplier)
        if (_uiState.value.sleepFadeProgress != eval.progress ||
            _uiState.value.effectiveVolumePercent != (audioEngine.effectiveVolume * 100).toInt()
        ) {
            _uiState.value = _uiState.value.copy(
                sleepFadeProgress = eval.progress,
                effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
                currentDecibels = audioEngine.currentDecibels
            )
        }
        return eval.shouldStop
    }

    internal fun getSleepFadeTargetForTesting(): SleepTimerFadeController.SleepFadeTarget? = sleepFadeTarget

    private fun clearSleepFadeTarget(restoreVolume: Boolean) {
        sleepFadeTarget = null
        audioEngine.setAutoEndFadeSuppressed(false)
        if (restoreVolume) {
            audioEngine.setFadeMultiplier(1.0f)
        }
        if (_uiState.value.isSleepFadePending || _uiState.value.sleepFadeProgress != 0f) {
            _uiState.value = _uiState.value.copy(
                isSleepFadePending = false,
                sleepFadeProgress = 0f,
                effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
                currentDecibels = audioEngine.currentDecibels
            )
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        waitingForTrackToEndToSleep = false
        clearSleepFadeTarget(restoreVolume = true)
        _uiState.value = _uiState.value.copy(
            isSleepTimerActive = false,
            isWaitingForTrackEndToSleep = false,
            isSleepFadePending = false,
            sleepFadeProgress = 0f,
            sleepTimerRemainingSeconds = 0L
        )
    }

    fun extendSleepTimer(extraMinutes: Int) {
        val currentSec = _uiState.value.sleepTimerRemainingSeconds
        val addedSec = extraMinutes.toLong() * 60L
        val newTotalMinutes = ((currentSec + addedSec) / 60L).toInt().coerceAtLeast(1)
        startSleepTimer(
            minutes = newTotalMinutes,
            finishCurrentSong = userSettings.value.sleepModeFinishSong,
            fadeVolume = userSettings.value.sleepVolumeFade,
            fadeDurationSec = userSettings.value.sleepFadeDurationSeconds
        )
    }

    private fun stopAndSleep() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        pause()
        waitingForTrackToEndToSleep = false
        clearSleepFadeTarget(restoreVolume = true)
        _uiState.value = _uiState.value.copy(
            isSleepTimerActive = false,
            isWaitingForTrackEndToSleep = false,
            isSleepFadePending = false,
            sleepFadeProgress = 0f,
            sleepTimerRemainingSeconds = 0L
        )
    }

    fun updateHearingProtection(enabled: Boolean, maxVolumePercent: Int, targetDb: Float) {
        audioEngine.setHearingSafety(enabled, maxVolumePercent)
        _uiState.value = _uiState.value.copy(
            currentDecibels = audioEngine.currentDecibels,
            effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt()
        )
        viewModelScope.launch {
            settingsDataStore.updateHearingProtection(enabled, maxVolumePercent, targetDb)
        }
    }

    fun setUserVolume(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 100)
        audioEngine.setUserVolume(clamped / 100.0f)
        _uiState.value = _uiState.value.copy(
            userVolumePercent = audioEngine.currentUserVolumePercent,
            effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
            currentDecibels = audioEngine.currentDecibels
        )
    }

    fun adjustUserVolume(deltaPercent: Int) {
        setUserVolume(_uiState.value.userVolumePercent + deltaPercent)
    }

    // --- Single Main Player Enforcement (Ride Mode separate player disabled) ---

    fun enterRideMode() {
        _uiState.value = _uiState.value.copy(isRideModeActive = false)
    }

    fun exitRideMode() {
        _uiState.value = _uiState.value.copy(isRideModeActive = false)
    }

    // --- Balanced Plus & Vocal Mode ---

    fun setAudioProfileMode(mode: AudioProfileMode) {
        val currentSettings = userSettings.value
        val state = _uiState.value
        val presetName = when (mode) {
            AudioProfileMode.BALANCED -> "Flat"
            AudioProfileMode.VOCAL -> "Vocal Focus"
            AudioProfileMode.BALANCED_PLUS -> "Balanced Plus"
        }
        audioEngine.setBalancedPlusConfig(
            profileMode = mode,
            vocalClarityEnabled = state.vocalClarityEnabled,
            dynamicControlEnabled = state.dynamicControlEnabled,
            truePeakLimiterEnabled = state.truePeakLimiterEnabled,
            customPresetName = presetName,
            bassBoostLevel = currentSettings.bassBoostLevel
        )
        _uiState.value = state.copy(
            audioProfileMode = mode,
            appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb,
            isPeakProtected = audioEngine.isPeakProtected
        )
        viewModelScope.launch {
            settingsDataStore.updateBalancedPlusProfile(
                profileMode = mode.id,
                vocalClarityEnabled = state.vocalClarityEnabled,
                dynamicControlEnabled = state.dynamicControlEnabled,
                truePeakLimiterEnabled = state.truePeakLimiterEnabled
            )
            settingsDataStore.updateEqualizer(presetName, currentSettings.bassBoostLevel)
        }
    }

    fun toggleVocalClarity(enabled: Boolean) {
        val s = userSettings.value
        val state = _uiState.value
        audioEngine.setBalancedPlusConfig(
            profileMode = state.audioProfileMode,
            vocalClarityEnabled = enabled,
            dynamicControlEnabled = state.dynamicControlEnabled,
            truePeakLimiterEnabled = state.truePeakLimiterEnabled,
            customPresetName = s.equalizerPreset,
            bassBoostLevel = s.bassBoostLevel
        )
        _uiState.value = state.copy(
            vocalClarityEnabled = enabled,
            appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb,
            isPeakProtected = audioEngine.isPeakProtected
        )
        viewModelScope.launch {
            settingsDataStore.updateBalancedPlusProfile(
                profileMode = state.audioProfileMode.id,
                vocalClarityEnabled = enabled,
                dynamicControlEnabled = state.dynamicControlEnabled,
                truePeakLimiterEnabled = state.truePeakLimiterEnabled
            )
        }
    }

    fun toggleDynamicControl(enabled: Boolean) {
        val s = userSettings.value
        val state = _uiState.value
        audioEngine.setBalancedPlusConfig(
            profileMode = state.audioProfileMode,
            vocalClarityEnabled = state.vocalClarityEnabled,
            dynamicControlEnabled = enabled,
            truePeakLimiterEnabled = state.truePeakLimiterEnabled,
            customPresetName = s.equalizerPreset,
            bassBoostLevel = s.bassBoostLevel
        )
        _uiState.value = state.copy(
            dynamicControlEnabled = enabled,
            appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb,
            isPeakProtected = audioEngine.isPeakProtected
        )
        viewModelScope.launch {
            settingsDataStore.updateBalancedPlusProfile(
                profileMode = state.audioProfileMode.id,
                vocalClarityEnabled = state.vocalClarityEnabled,
                dynamicControlEnabled = enabled,
                truePeakLimiterEnabled = state.truePeakLimiterEnabled
            )
        }
    }

    fun toggleTruePeakLimiter(enabled: Boolean) {
        val s = userSettings.value
        val state = _uiState.value
        audioEngine.setBalancedPlusConfig(
            profileMode = state.audioProfileMode,
            vocalClarityEnabled = state.vocalClarityEnabled,
            dynamicControlEnabled = state.dynamicControlEnabled,
            truePeakLimiterEnabled = enabled,
            customPresetName = s.equalizerPreset,
            bassBoostLevel = s.bassBoostLevel
        )
        _uiState.value = state.copy(
            truePeakLimiterEnabled = enabled,
            appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb,
            isPeakProtected = audioEngine.isPeakProtected
        )
        viewModelScope.launch {
            settingsDataStore.updateBalancedPlusProfile(
                profileMode = state.audioProfileMode.id,
                vocalClarityEnabled = state.vocalClarityEnabled,
                dynamicControlEnabled = state.dynamicControlEnabled,
                truePeakLimiterEnabled = enabled
            )
        }
    }

    // --- Equalizer & Settings ---

    fun setEqualizerPreset(preset: String, bassBoost: Int) {
        viewModelScope.launch {
            settingsDataStore.updateEqualizer(preset, bassBoost)
        }
    }

    fun toggleHiResEngine(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateHiResEngine(enabled)
        }
    }

    // --- Categories & Filtering ---

    fun selectCategory(category: String) {
        _uiState.value = _uiState.value.copy(
            selectedCategory = category,
            selectedPlaylistId = null
        )
        syncUiForCurrentTab()
        persistPlaybackStateAsync()
    }

    fun setSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        syncQueueWithFilteredTracks()
    }

    fun scanDeviceAudio() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isScanningDevice = true)
            val vaultUris = loadedVaultTracks.mapNotNull { it.uri }.toSet()
            val deviceFiles = repository.queryDeviceAudio(excludedUris = vaultUris)
            if (deviceFiles.isNotEmpty()) {
                val existingSnapshot = _allTracks.value
                val existingIds = existingSnapshot.map { it.id }.toSet()
                val candidates = deviceFiles.filter { it.id !in existingIds && (it.uri == null || it.uri !in vaultUris) }

                val acceptedBatch = mutableListOf<Pair<Track, CandidateFingerprintDraft>>()
                val duplicateEntries = mutableListOf<Pair<Track, DuplicateMatchReason>>()

                for (candidate in candidates) {
                    when (val outcome = duplicateDetector.checkExistingModelForDuplicate(
                        candidateTrack = candidate,
                        existingTracks = existingSnapshot,
                        batchTracks = acceptedBatch
                    )) {
                        is DuplicateCheckOutcome.Duplicate -> {
                            duplicateEntries.add(candidate to outcome.match.reason)
                        }
                        is DuplicateCheckOutcome.Unique -> {
                            acceptedBatch.add(candidate to outcome.draft)
                            duplicateDetector.registerAcceptedTrack(candidate, outcome.draft)
                        }
                    }
                }
                duplicateDetector.flushCache()

                val newTracks = acceptedBatch.map { it.first }
                if (newTracks.isNotEmpty()) {
                    val latestIds = _allTracks.value.map { it.id }.toSet()
                    val safeNewTracks = newTracks.filter { it.id !in latestIds }
                    val updated = _allTracks.value + safeNewTracks
                    _allTracks.value = updated
                    repository.saveTracks(updated)

                    if (_uiState.value.currentTrack == null && updated.isNotEmpty()) {
                        val first = updated.first()
                        _uiState.value = _uiState.value.copy(
                            currentTrack = first,
                            durationMs = first.durationMs,
                            currentLyrics = LyricsParser.parse(first.rawLyrics)
                        )
                    }
                    startBackgroundLoudnessAnalysis(updated)
                }

                val statusMsg = when {
                    newTracks.isNotEmpty() && duplicateEntries.isNotEmpty() ->
                        "Berhasil menambahkan ${newTracks.size} lagu baru dari perangkat.\n" +
                            "${duplicateEntries.size} file duplikat dilewati karena audio sudah ada di koleksi (file asli tetap aman)."
                    newTracks.isNotEmpty() ->
                        "Berhasil menambahkan ${newTracks.size} lagu dari perangkat!"
                    duplicateEntries.isNotEmpty() ->
                        "Tidak ada lagu baru yang ditambahkan. Ditemukan ${duplicateEntries.size} file duplikat yang identik dengan lagu di koleksi (file asli tidak dihapus)."
                    else ->
                        "Tidak ditemukan file audio baru di penyimpanan."
                }
                _uiState.value = _uiState.value.copy(importStatusMessage = statusMsg)
            } else {
                _uiState.value = _uiState.value.copy(
                    importStatusMessage = "Tidak ditemukan file audio baru di penyimpanan."
                )
            }
            _uiState.value = _uiState.value.copy(isScanningDevice = false)
            syncQueueWithFilteredTracks()
        }
    }

    // --- Modal Navigation State ---

    fun openFullPlayer() {
        _uiState.value = _uiState.value.copy(isFullPlayerOpen = true)
    }

    fun closeFullPlayer() {
        _uiState.value = _uiState.value.copy(isFullPlayerOpen = false)
    }

    fun setShowSleepTimerDialog(show: Boolean) {
        _uiState.value = _uiState.value.copy(showSleepTimerDialog = show)
    }

    fun setShowEqualizerDialog(show: Boolean) {
        _uiState.value = _uiState.value.copy(showEqualizerDialog = show)
    }

    fun setShowSettingsDialog(show: Boolean) {
        _uiState.value = _uiState.value.copy(showSettingsDialog = show)
    }

    fun setShowLyricsFullScreen(show: Boolean) {
        _uiState.value = _uiState.value.copy(showLyricsFullScreen = show)
    }

    // --- Playlist Management ---

    fun selectPlaylist(playlistId: String?) {
        _uiState.value = _uiState.value.copy(selectedPlaylistId = playlistId)
        syncUiForCurrentTab()
        persistPlaybackStateAsync()
    }

    fun createPlaylist(name: String, description: String = "") {
        if (name.isBlank()) return
        val newPl = Playlist(
            id = "pl_${System.currentTimeMillis()}",
            name = name.trim(),
            description = description.trim(),
            trackIds = emptyList()
        )
        val updated = _uiState.value.playlists + newPl
        _uiState.value = _uiState.value.copy(
            playlists = updated,
            showCreatePlaylistDialog = false,
            selectedPlaylistId = newPl.id
        )
        viewModelScope.launch {
            repository.savePlaylists(updated)
        }
        syncQueueWithFilteredTracks()
    }

    fun deletePlaylist(playlistId: String) {
        val updated = _uiState.value.playlists.filter { it.id != playlistId }
        val newSelected = if (_uiState.value.selectedPlaylistId == playlistId) null else _uiState.value.selectedPlaylistId
        _uiState.value = _uiState.value.copy(
            playlists = updated,
            selectedPlaylistId = newSelected
        )
        viewModelScope.launch {
            repository.savePlaylists(updated)
        }
        syncQueueWithFilteredTracks()
    }

    fun addTrackToPlaylist(trackId: String, playlistId: String) {
        val targetPlaylist = _uiState.value.playlists.find { it.id == playlistId }
        val candidateTrack = _allTracks.value.find { it.id == trackId }

        if (targetPlaylist != null && candidateTrack != null) {
            if (targetPlaylist.trackIds.contains(trackId)) {
                _uiState.value = _uiState.value.copy(trackToAddToPlaylist = null)
                return
            }

            val existingPlaylistTracks = targetPlaylist.trackIds.mapNotNull { id ->
                _allTracks.value.find { it.id == id }
            }
            if (existingPlaylistTracks.isNotEmpty()) {
                viewModelScope.launch {
                    var matchedDuplicateTitle: String? = null
                    for (existing in existingPlaylistTracks) {
                        if (duplicateDetector.areExistingTracksDuplicates(candidateTrack, existing)) {
                            matchedDuplicateTitle = existing.title
                            break
                        }
                    }
                    if (matchedDuplicateTitle != null) {
                        _uiState.value = _uiState.value.copy(
                            trackToAddToPlaylist = null,
                            importStatusMessage = "Lagu yang identik dengan \"${matchedDuplicateTitle}\" sudah ada di playlist \"${targetPlaylist.name}\"."
                        )
                    } else {
                        commitAddTrackToPlaylist(trackId, playlistId)
                    }
                }
                return
            }
        }

        commitAddTrackToPlaylist(trackId, playlistId)
    }

    private fun commitAddTrackToPlaylist(trackId: String, playlistId: String) {
        val updated = _uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                if (!pl.trackIds.contains(trackId)) {
                    pl.copy(trackIds = pl.trackIds + trackId)
                } else pl
            } else pl
        }
        _uiState.value = _uiState.value.copy(
            playlists = updated,
            trackToAddToPlaylist = null
        )
        viewModelScope.launch {
            repository.savePlaylists(updated)
        }
        syncQueueWithFilteredTracks()
    }

    fun removeTrackFromPlaylist(trackId: String, playlistId: String) {
        val updated = _uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                pl.copy(trackIds = pl.trackIds.filter { it != trackId })
            } else pl
        }
        _uiState.value = _uiState.value.copy(playlists = updated)
        viewModelScope.launch {
            repository.savePlaylists(updated)
        }
        syncQueueWithFilteredTracks()
    }

    fun promptAddToPlaylist(track: Track) {
        _uiState.value = _uiState.value.copy(trackToAddToPlaylist = track)
    }

    fun cancelAddToPlaylist() {
        _uiState.value = _uiState.value.copy(trackToAddToPlaylist = null)
    }

    /**
     * Checks if a track is in the Favorites playlist.
     */
    fun isTrackFavorite(trackId: String): Boolean {
        val favPlaylist = _uiState.value.playlists.find {
            it.id == "pl_favorites" ||
            it.name.contains("Favorit", ignoreCase = true) ||
            it.name.contains("Favorite", ignoreCase = true)
        }
        return favPlaylist?.trackIds?.contains(trackId) == true
    }

    /**
     * Toggles a track in/out of the Favorites playlist.
     * Instant one-tap Love action.
     */
    fun toggleFavoriteTrack(trackId: String) {
        val existingFav = _uiState.value.playlists.find {
            it.id == "pl_favorites" ||
            it.name.contains("Favorit", ignoreCase = true) ||
            it.name.contains("Favorite", ignoreCase = true)
        }

        if (existingFav != null) {
            if (existingFav.trackIds.contains(trackId)) {
                removeTrackFromPlaylist(trackId, existingFav.id)
            } else {
                addTrackToPlaylist(trackId, existingFav.id)
            }
        } else {
            val newFav = Playlist(
                id = "pl_favorites",
                name = "Favorit Saya",
                description = "Kumpulan lagu yang paling disukai",
                trackIds = listOf(trackId)
            )
            val updated = listOf(newFav) + _uiState.value.playlists
            _uiState.value = _uiState.value.copy(playlists = updated)
            viewModelScope.launch {
                repository.savePlaylists(updated)
            }
            syncQueueWithFilteredTracks()
        }
    }

    fun setShowPlaylistModal(show: Boolean) {
        _uiState.value = _uiState.value.copy(showPlaylistModal = show)
    }

    fun setShowCreatePlaylistDialog(show: Boolean) {
        _uiState.value = _uiState.value.copy(showCreatePlaylistDialog = show)
    }

    // --- Playlist & Track Sorting & Management ---

    fun setTrackSortOption(option: TrackSortOption) {
        _uiState.value = _uiState.value.copy(trackSortOption = option)
        if (option == TrackSortOption.SHUFFLE_ORDER) {
            if (!_uiState.value.isShuffleEnabled) {
                toggleShuffle(explicitShuffleState = true)
            } else {
                // Shuffle queue already exists for this tab — display it without reshuffling!
                syncUiForCurrentTab()
            }
        } else {
            syncQueueWithFilteredTracks()
        }
    }

    fun setPlaylistSortOption(option: PlaylistSortOption) {
        _uiState.value = _uiState.value.copy(playlistSortOption = option)
    }

    fun setShowSortDialog(show: Boolean) {
        _uiState.value = _uiState.value.copy(showSortDialog = show)
    }

    // --- Normal Mode Multi-Select (Non-Destructive) ---

    fun toggleMainTrackSelection(trackId: String) {
        val current = _uiState.value.selectedMainTrackIds
        val updated = if (trackId in current) current - trackId else current + trackId
        _uiState.value = _uiState.value.copy(
            selectedMainTrackIds = updated,
            isMainSelectionMode = updated.isNotEmpty()
        )
    }

    fun selectAllVisibleMainTracks() {
        val visibleIds = getFilteredTracks().map { it.id }.toSet()
        if (visibleIds.isEmpty()) return
        val current = _uiState.value.selectedMainTrackIds
        val allSelected = visibleIds.all { it in current }
        val updated = if (allSelected) current - visibleIds else current + visibleIds
        _uiState.value = _uiState.value.copy(
            selectedMainTrackIds = updated,
            isMainSelectionMode = true
        )
    }

    fun enterMainSelectionMode() {
        _uiState.value = _uiState.value.copy(isMainSelectionMode = true)
    }

    fun clearMainSelection() {
        _uiState.value = _uiState.value.copy(
            selectedMainTrackIds = emptySet(),
            isMainSelectionMode = false,
            showDeleteSelectedMainDialog = false
        )
    }

    fun promptDeleteSelectedMainTracks() {
        if (_uiState.value.selectedMainTrackIds.isEmpty()) return
        _uiState.value = _uiState.value.copy(showDeleteSelectedMainDialog = true)
    }

    fun cancelDeleteSelectedMainTracks() {
        _uiState.value = _uiState.value.copy(showDeleteSelectedMainDialog = false)
    }

    fun confirmDeleteSelectedMainTracks() {
        val ids = _uiState.value.selectedMainTrackIds
        _uiState.value = _uiState.value.copy(showDeleteSelectedMainDialog = false)
        if (ids.isEmpty()) return
        removeTracksFromMain(ids)
    }

    fun removeTracksFromMain(trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        val existing = _allTracks.value
        val removedCount = existing.count { it.id in trackIds }
        if (removedCount == 0) {
            clearMainSelection()
            return
        }

        val updatedList = existing.filter { it.id !in trackIds }
        _allTracks.value = updatedList

        val updatedPlaylists = _uiState.value.playlists.map { pl ->
            pl.copy(trackIds = pl.trackIds.filter { it !in trackIds })
        }

        val currentTrack = _uiState.value.currentTrack
        val isDeletingCurrent = currentTrack != null && currentTrack.id in trackIds

        _uiState.value = _uiState.value.copy(
            playlists = updatedPlaylists,
            selectedMainTrackIds = emptySet(),
            isMainSelectionMode = false,
            showDeleteSelectedMainDialog = false,
            importStatusMessage = "$removedCount lagu dihapus dari daftar putar. File audio asli di perangkat tidak dihapus."
        )

        viewModelScope.launch {
            repository.saveTracks(updatedList)
            repository.savePlaylists(updatedPlaylists)
            trackIds.forEach { duplicateDetector.removeRecord(it) }
        }

        if (isDeletingCurrent) {
            val remainingFiltered = getFilteredTracks()
            if (remainingFiltered.isNotEmpty() && !isEnginePlayingVaultTrack) {
                playNext()
            } else {
                if (!isEnginePlayingVaultTrack) {
                    audioEngine.clearTrackAndStop()
                    MusicPlaybackCoordinator.updatePlaybackState(
                        context = getApplication(),
                        track = null,
                        isPlaying = false,
                        positionMs = 0L,
                        durationMs = 0L
                    )
                }
                val fallback = remainingFiltered.firstOrNull()
                _uiState.value = _uiState.value.copy(
                    currentTrack = fallback,
                    isPlaying = false,
                    currentPositionMs = 0L,
                    durationMs = fallback?.durationMs ?: 0L,
                    currentLyrics = LyricsParser.parse(fallback?.rawLyrics),
                    activeLyricIndex = -1,
                    isFullPlayerOpen = false,
                    showLyricsFullScreen = false
                )
            }
        }
        syncQueueWithFilteredTracks()
        persistPlaybackStateAsync()
    }

    // --- Hidden Music Vault Sorting & Multi-Select Parity (Isolated & Non-Destructive) ---

    fun getFilteredVaultTracks(): List<Track> {
        val state = _uiState.value
        val base = if (state.isVaultFavoritesFilterActive) {
            state.vaultTracks.filter { it.id in state.vaultFavoriteTrackIds }
        } else {
            state.vaultTracks
        }
        return sortTracksList(
            tracks = base,
            sortOption = state.vaultSortOption,
            isShuffleEnabled = state.isVaultShuffleEnabled,
            shuffleOrderMap = state.vaultShuffleOrderMap
        )
    }

    fun setVaultSortOption(option: TrackSortOption) {
        _uiState.value = _uiState.value.copy(vaultSortOption = option)
        if (option == TrackSortOption.SHUFFLE_ORDER && !_uiState.value.isVaultShuffleEnabled) {
            toggleVaultShuffle(explicitState = true)
        }
    }

    fun setShowVaultSortDialog(show: Boolean) {
        _uiState.value = _uiState.value.copy(showVaultSortDialog = show)
    }

    fun toggleVaultTrackSelection(trackId: String) {
        val current = _uiState.value.selectedVaultTrackIds
        val updated = if (trackId in current) current - trackId else current + trackId
        _uiState.value = _uiState.value.copy(
            selectedVaultTrackIds = updated,
            isVaultSelectionMode = updated.isNotEmpty()
        )
    }

    fun selectAllVisibleVaultTracks() {
        val visibleIds = getFilteredVaultTracks().map { it.id }.toSet()
        if (visibleIds.isEmpty()) return
        val current = _uiState.value.selectedVaultTrackIds
        val allSelected = visibleIds.all { it in current }
        val updated = if (allSelected) current - visibleIds else current + visibleIds
        _uiState.value = _uiState.value.copy(
            selectedVaultTrackIds = updated,
            isVaultSelectionMode = true
        )
    }

    fun enterVaultSelectionMode() {
        _uiState.value = _uiState.value.copy(isVaultSelectionMode = true)
    }

    fun clearVaultSelection() {
        _uiState.value = _uiState.value.copy(
            selectedVaultTrackIds = emptySet(),
            isVaultSelectionMode = false,
            showDeleteSelectedVaultDialog = false
        )
    }

    fun promptDeleteSelectedVaultTracks() {
        if (!_uiState.value.isVaultUnlocked || _uiState.value.selectedVaultTrackIds.isEmpty()) return
        _uiState.value = _uiState.value.copy(showDeleteSelectedVaultDialog = true)
    }

    fun cancelDeleteSelectedVaultTracks() {
        _uiState.value = _uiState.value.copy(showDeleteSelectedVaultDialog = false)
    }

    fun confirmDeleteSelectedVaultTracks() {
        val ids = _uiState.value.selectedVaultTrackIds
        _uiState.value = _uiState.value.copy(showDeleteSelectedVaultDialog = false)
        if (ids.isEmpty()) return
        removeTracksFromVault(ids)
    }

    fun promptDeletePlaylist(playlist: Playlist) {
        _uiState.value = _uiState.value.copy(playlistToDelete = playlist)
    }

    fun cancelDeletePlaylist() {
        _uiState.value = _uiState.value.copy(playlistToDelete = null)
    }

    fun confirmDeletePlaylist() {
        val pl = _uiState.value.playlistToDelete ?: return
        deletePlaylist(pl.id)
        _uiState.value = _uiState.value.copy(playlistToDelete = null)
    }

    fun getSortedPlaylists(): List<Playlist> {
        val list = _uiState.value.playlists
        return when (_uiState.value.playlistSortOption) {
            PlaylistSortOption.NAME_ASC -> list.sortedBy { it.name.lowercase() }
            PlaylistSortOption.NAME_DESC -> list.sortedByDescending { it.name.lowercase() }
            PlaylistSortOption.TRACKS_COUNT_DESC -> list.sortedByDescending { it.trackIds.size }
            PlaylistSortOption.DATE_NEWEST -> list.sortedByDescending { it.createdAtEpoch }
            PlaylistSortOption.DATE_OLDEST -> list.sortedBy { it.createdAtEpoch }
        }
    }

    // --- Import Audio & Lyrics Files ---
    fun importAudioFiles(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val parsedBatch = repository.prepareAudioAndLyricsBatch(uris)
            val orphanLyrics = parsedBatch.orphanLyricsMap

            val vaultUris = loadedVaultTracks.mapNotNull { it.uri }.toSet()
            val existingTracksSnapshot = _allTracks.value
            val existingMainUris = existingTracksSnapshot.mapNotNull { it.uri }.toSet()
            val acceptedBatch = mutableListOf<Pair<Track, CandidateFingerprintDraft>>()
            val acceptedUris = mutableSetOf<String>()
            val duplicateMatches = mutableListOf<Pair<String, String>>() // imported filename -> existing title

            for (entry in parsedBatch.audioEntries) {
                val audioUri = entry.audioUri
                val uriStr = audioUri.toString()
                if (uriStr in vaultUris) {
                    continue
                }
                val candidateFileName = repository.getFileNameFromUri(audioUri)
                val uriMatch = if (uriStr in existingMainUris) {
                    existingTracksSnapshot.firstOrNull { it.uri == uriStr }?.title ?: candidateFileName
                } else if (uriStr in acceptedUris) {
                    acceptedBatch.firstOrNull { it.first.uri == uriStr }?.first?.title ?: candidateFileName
                } else {
                    null
                }
                if (uriMatch != null) {
                    duplicateMatches.add(candidateFileName to uriMatch)
                    continue
                }
                when (val outcome = duplicateDetector.checkUriForDuplicate(
                    candidateUri = audioUri,
                    knownDurationMs = 0L,
                    existingTracks = existingTracksSnapshot,
                    batchTracks = acceptedBatch
                )) {
                    is DuplicateCheckOutcome.Duplicate -> {
                        duplicateMatches.add(candidateFileName to outcome.match.existingTrackTitle)
                    }
                    is DuplicateCheckOutcome.Unique -> {
                        val metadataDup = findMetadataDuplicate(
                            fileName = candidateFileName,
                            durationMs = outcome.draft.durationMs,
                            existingTracks = existingTracksSnapshot,
                            batchTracks = acceptedBatch.map { it.first }
                        )
                        if (metadataDup != null) {
                            duplicateMatches.add(candidateFileName to metadataDup.title)
                        } else {
                            val importedTrack = repository.importAudioFromUri(
                                uri = audioUri,
                                companionLyrics = entry.companionLyrics,
                                companionLyricsUri = entry.companionLyricsUri
                            )
                            if (importedTrack != null) {
                                acceptedBatch.add(importedTrack to outcome.draft)
                                acceptedUris.add(uriStr)
                                duplicateDetector.registerAcceptedTrack(importedTrack, outcome.draft)
                            }
                        }
                    }
                }
            }
            duplicateDetector.flushCache()

            val newlyImported = acceptedBatch.map { it.first }
            var currentTracksList = _allTracks.value
            var matchedOrphanCount = 0

            // Strict exact basename match for orphan .lrc files (never overwrite manual lyrics)
            if (orphanLyrics.isNotEmpty()) {
                currentTracksList = currentTracksList.map { track ->
                    if (track.isManualLyrics || !track.rawLyrics.isNullOrBlank()) {
                        track
                    } else {
                        val baseKey = strictTrackBaseNameKey(track)
                        val matchedLrc = orphanLyrics[baseKey]
                        if (matchedLrc != null) {
                            matchedOrphanCount++
                            track.copy(
                                rawLyrics = matchedLrc.rawLyrics,
                                lyricsUri = matchedLrc.uriString,
                                isManualLyrics = false
                            )
                        } else track
                    }
                }
            }

            if (newlyImported.isNotEmpty() || matchedOrphanCount > 0) {
                val existingIds = currentTracksList.map { it.id }.toSet()
                val uniqueImported = newlyImported.filter { it.id !in existingIds }
                val updated = (currentTracksList + uniqueImported).distinctBy { it.id }
                _allTracks.value = updated
                repository.saveTracks(updated)

                // If a playlist is selected, add imported songs directly to it
                val currentPlId = _uiState.value.selectedPlaylistId
                if (currentPlId != null && uniqueImported.isNotEmpty()) {
                    val updatedPlaylists = _uiState.value.playlists.map { pl ->
                        if (pl.id == currentPlId) {
                            pl.copy(trackIds = (pl.trackIds + uniqueImported.map { it.id }).distinct())
                        } else pl
                    }
                    _uiState.value = _uiState.value.copy(playlists = updatedPlaylists)
                    repository.savePlaylists(updatedPlaylists)
                }

                syncQueueWithFilteredTracks()

                // Update current track lyrics if active song was matched
                val activeTrack = _uiState.value.currentTrack
                if (activeTrack != null) {
                    val updatedActive = updated.find { it.id == activeTrack.id }
                    if (updatedActive != null && updatedActive.rawLyrics != activeTrack.rawLyrics) {
                        val parsed = LyricsParser.parse(updatedActive.rawLyrics)
                        _uiState.value = _uiState.value.copy(
                            currentTrack = updatedActive,
                            currentLyrics = parsed,
                            activeLyricIndex = LyricsParser.findActiveIndex(parsed, _uiState.value.currentPositionMs)
                        )
                    }
                } else if (updated.isNotEmpty()) {
                    val first = updated.first()
                    _uiState.value = _uiState.value.copy(
                        currentTrack = first,
                        durationMs = first.durationMs,
                        currentLyrics = LyricsParser.parse(first.rawLyrics)
                    )
                }
                startBackgroundLoudnessAnalysis(updated)
            }

            if (newlyImported.isNotEmpty() || matchedOrphanCount > 0 || duplicateMatches.isNotEmpty()) {
                val msg = buildString {
                    if (newlyImported.isNotEmpty()) {
                        append("Berhasil mengimpor ${newlyImported.size} lagu")
                        val matchedCount = newlyImported.count { LyricsParser.parse(it.rawLyrics).isNotEmpty() }
                        if (matchedCount > 0) {
                            append(" dengan $matchedCount lirik .LRC otomatis")
                        } else if (_uiState.value.grantedMusicFolders.none { it.state == LyricsAutoLoader.FolderAccessState.ACTIVE }) {
                            append(". Pilih Folder Musik agar lirik .LRC satu folder dapat dimuat otomatis")
                        }
                    }
                    if (matchedOrphanCount > 0) {
                        if (isNotEmpty()) append(". ")
                        append("$matchedOrphanCount file lirik .LRC terhubung!")
                    }
                    if (duplicateMatches.isNotEmpty()) {
                        if (isNotEmpty()) append("\n\n")
                        if (newlyImported.isEmpty() && matchedOrphanCount == 0) {
                            append("Tidak ada lagu baru yang ditambahkan. ")
                        }
                        append("${duplicateMatches.size} lagu duplikat dilewati karena audio sudah terdaftar (file asli tetap aman)")
                        val sample = duplicateMatches.first()
                        append(": \"${sample.first}\" identik dengan \"${sample.second}\".")
                    }
                }

                _uiState.value = _uiState.value.copy(
                    importStatusMessage = msg.ifEmpty { "Impor selesai!" }
                )
            }
        }
    }

    fun getLrcDiagnosticsSnapshot(): List<String> {
        return repository.lyricsAutoLoader.getRecentDiagnosticsSnapshot()
    }

    fun refreshFolderHealthAsync() {
        viewModelScope.launch {
            val healthList = repository.inspectGrantedMusicFolders()
            val broken = healthList.firstOrNull { it.state != LyricsAutoLoader.FolderAccessState.ACTIVE }
            _uiState.value = _uiState.value.copy(
                grantedMusicFolders = healthList,
                folderPermissionWarning = broken?.errorMessage
            )
        }
    }

    private fun hasValidParsedLyrics(track: Track): Boolean {
        val raw = track.rawLyrics
        return !raw.isNullOrBlank() && LyricsParser.parse(raw).isNotEmpty()
    }

    private fun findMetadataDuplicate(
        fileName: String?,
        durationMs: Long,
        existingTracks: List<Track>,
        batchTracks: List<Track> = emptyList()
    ): Track? {
        if (fileName.isNullOrBlank() || durationMs <= 0L) return null
        val targetBase = LyricsAutoLoader.extractNormalizedBaseName(fileName)
        if (targetBase.isBlank()) return null

        fun matches(candidate: Track): Boolean {
            if (candidate.durationMs <= 0L) return false
            if (kotlin.math.abs(candidate.durationMs - durationMs) > 1500L) return false
            return strictTrackBaseNameKey(candidate) == targetBase
        }

        return batchTracks.firstOrNull(::matches) ?: existingTracks.firstOrNull(::matches)
    }

    private fun strictTrackBaseNameKey(track: Track): String {
        val uriFileName = track.uri?.takeIf { it.isNotBlank() }?.let { uriStr ->
            runCatching { repository.getFileNameFromUri(android.net.Uri.parse(uriStr)) }.getOrNull()
        }?.takeIf { it.contains('.') || it.any(Char::isLetter) }

        val fileName = track.sourceFileName?.takeIf { it.isNotBlank() }
            ?: uriFileName
            ?: track.title
        return LyricsAutoLoader.extractNormalizedBaseName(fileName)
    }

    private fun refreshTrackLyricsAsync(track: Track, isVault: Boolean) {
        if (track.isManualLyrics && track.lyricsUri.isNullOrBlank()) return
        val requestToken = if (isVault) {
            vaultLyricLoadJob?.cancel()
            ++vaultLyricLoadToken
        } else {
            mainLyricLoadJob?.cancel()
            ++mainLyricLoadToken
        }

        val job = viewModelScope.launch(Dispatchers.IO) {
            if (track.isManualLyrics && !track.lyricsUri.isNullOrBlank()) {
                val uri = runCatching { android.net.Uri.parse(track.lyricsUri) }.getOrNull() ?: return@launch
                val refreshed = repository.lyricsAutoLoader.readLyricsFromUri(uri) ?: return@launch
                val parsed = LyricsParser.parse(refreshed)
                if (parsed.isEmpty()) {
                    repository.lyricsAutoLoader.recordDiagnostic(
                        "LRC_MANUAL_EMPTY_PARSED",
                        "trackId=${track.id} parsedLines=0",
                        isWarning = true
                    )
                    return@launch
                }
                val resolved = LyricsAutoLoader.ResolvedLyrics(refreshed, track.lyricsUri, "")
                repository.lyricsAutoLoader.recordDiagnostic(
                    "LRC_MANUAL_RELOAD",
                    "trackId=${track.id} lines=${parsed.size}"
                )
                withContext(Dispatchers.Main.immediate) {
                    val isLatest = if (isVault) requestToken == vaultLyricLoadToken else requestToken == mainLyricLoadToken
                    if (isLatest) {
                        applyResolvedLyricsIfEligible(track.id, resolved, isVault)
                    }
                }
                return@launch
            }

            when (val outcome = repository.resolveMatchingLrcOutcomeForTrack(track)) {
                is LyricsAutoLoader.LrcLookupOutcome.Found -> {
                    if (outcome.lineCount <= 0) {
                        repository.lyricsAutoLoader.recordDiagnostic(
                            "LRC_SKIP_EMPTY_PARSED",
                            "trackId=${track.id} lineCount=0",
                            isWarning = true
                        )
                        return@launch
                    }
                    withContext(Dispatchers.Main.immediate) {
                        val isLatest = if (isVault) requestToken == vaultLyricLoadToken else requestToken == mainLyricLoadToken
                        if (isLatest) {
                            applyResolvedLyricsIfEligible(
                                trackId = track.id,
                                resolved = outcome.resolved,
                                isVault = isVault
                            )
                        }
                    }
                }
                is LyricsAutoLoader.LrcLookupOutcome.FolderPermissionIssue -> {
                    val healthList = repository.inspectGrantedMusicFolders()
                    withContext(Dispatchers.Main.immediate) {
                        _uiState.value = _uiState.value.copy(
                            grantedMusicFolders = healthList,
                            folderPermissionWarning = outcome.health.errorMessage
                        )
                    }
                }
                is LyricsAutoLoader.LrcLookupOutcome.ReadFailed -> {
                    repository.lyricsAutoLoader.recordDiagnostic(
                        "LRC_SKIP_READ_FAIL",
                        "trackId=${track.id} lrcFile='${outcome.matchedFileName}'",
                        isWarning = true
                    )
                }
                is LyricsAutoLoader.LrcLookupOutcome.EmptyParsed -> {
                    repository.lyricsAutoLoader.recordDiagnostic(
                        "LRC_SKIP_EMPTY_PARSED",
                        "trackId=${track.id} lrcFile='${outcome.matchedFileName}' parsedLines=0",
                        isWarning = true
                    )
                }
                is LyricsAutoLoader.LrcLookupOutcome.Ambiguous -> {
                    repository.lyricsAutoLoader.recordDiagnostic(
                        "LRC_SKIP_AMBIGUOUS",
                        "trackId=${track.id} candidates=${outcome.candidateDisplayNames}",
                        isWarning = true
                    )
                }
                LyricsAutoLoader.LrcLookupOutcome.NotFound -> Unit
            }
        }
        if (isVault) {
            vaultLyricLoadJob = job
        } else {
            mainLyricLoadJob = job
        }
    }

    private fun applyResolvedLyricsIfEligible(
        trackId: String,
        resolved: LyricsAutoLoader.ResolvedLyrics,
        isVault: Boolean
    ) {
        val parsedLines = LyricsParser.parse(resolved.rawLyrics)
        if (parsedLines.isEmpty()) {
            repository.lyricsAutoLoader.recordDiagnostic(
                "UI_LYRICS_UPDATED",
                "trackId=$trackId isVault=$isVault updated=false reason=zero_parsed_lines",
                isWarning = true
            )
            return
        }
        if (isVault) {
            val latest = loadedVaultTracks.find { it.id == trackId } ?: return
            // Do not overwrite manually pasted/picked lyrics with another auto-found file
            if (latest.isManualLyrics && latest.lyricsUri != resolved.lyricsUri) return
            if (latest.rawLyrics == resolved.rawLyrics && latest.lyricsUri == resolved.lyricsUri) return

            val updatedVault = loadedVaultTracks.map { t ->
                if (t.id == trackId) {
                    t.copy(
                        rawLyrics = resolved.rawLyrics,
                        lyricsUri = resolved.lyricsUri.ifBlank { t.lyricsUri }
                    )
                } else t
            }
            loadedVaultTracks = updatedVault
            val currentVault = _uiState.value.activeVaultTrack
            val isCurrentVaultTrack = currentVault?.id == trackId || loadedVaultCurrentTrackId == trackId
            val updatedVaultLyrics = if (isCurrentVaultTrack) parsedLines else _uiState.value.vaultLyrics
            val updatedVaultPos = _uiState.value.vaultPositionMs

            _uiState.value = _uiState.value.copy(
                vaultTracks = if (_uiState.value.isVaultUnlocked) updatedVault else _uiState.value.vaultTracks,
                activeVaultTrack = if (currentVault?.id == trackId) {
                    currentVault.copy(rawLyrics = resolved.rawLyrics, lyricsUri = resolved.lyricsUri.ifBlank { currentVault.lyricsUri })
                } else currentVault,
                vaultLyrics = updatedVaultLyrics,
                vaultActiveLyricIndex = if (isCurrentVaultTrack) {
                    LyricsParser.findActiveIndex(updatedVaultLyrics, updatedVaultPos)
                } else {
                    _uiState.value.vaultActiveLyricIndex
                }
            )
            repository.lyricsAutoLoader.recordDiagnostic(
                "UI_LYRICS_UPDATED",
                "trackId=$trackId isVault=true updated=$isCurrentVaultTrack parsedLines=${parsedLines.size}"
            )
            viewModelScope.launch { vaultStorage.saveVaultTracks(updatedVault) }
        } else {
            val latest = _allTracks.value.find { it.id == trackId } ?: return
            if (latest.isManualLyrics && latest.lyricsUri != resolved.lyricsUri) return
            if (latest.rawLyrics == resolved.rawLyrics && latest.lyricsUri == resolved.lyricsUri) return

            val updatedMain = _allTracks.value.map { t ->
                if (t.id == trackId) {
                    t.copy(
                        rawLyrics = resolved.rawLyrics,
                        lyricsUri = resolved.lyricsUri.ifBlank { t.lyricsUri }
                    )
                } else t
            }
            _allTracks.value = updatedMain
            val current = _uiState.value.currentTrack
            val isCurrentMain = current?.id == trackId
            if (isCurrentMain) {
                _uiState.value = _uiState.value.copy(
                    currentTrack = current.copy(rawLyrics = resolved.rawLyrics, lyricsUri = resolved.lyricsUri.ifBlank { current.lyricsUri }),
                    currentLyrics = parsedLines,
                    activeLyricIndex = LyricsParser.findActiveIndex(parsedLines, _uiState.value.currentPositionMs)
                )
            }
            repository.lyricsAutoLoader.recordDiagnostic(
                "UI_LYRICS_UPDATED",
                "trackId=$trackId isVault=false updated=$isCurrentMain parsedLines=${parsedLines.size}"
            )
            viewModelScope.launch { repository.saveTracks(updatedMain) }
        }
    }

    fun importMusicFolder(treeUri: android.net.Uri?, forVault: Boolean = false) {
        onLrcFolderSelected(
            treeUri = treeUri,
            forVaultOnly = forVault,
            importAudioFromFolder = true
        )
    }

    fun onLrcFolderSelected(
        treeUri: android.net.Uri?,
        forVaultOnly: Boolean = false,
        importAudioFromFolder: Boolean = false
    ) {
        awaitingVaultDocumentPicker = false
        if (treeUri == null) return
        viewModelScope.launch {
            val trees = repository.saveGrantedLrcFolderUri(treeUri)
            val scanResult = repository.scanGrantedMusicFolder(treeUri)
            val healthList = repository.inspectGrantedMusicFolders()
            val firstBroken = healthList.firstOrNull { it.state != LyricsAutoLoader.FolderAccessState.ACTIVE }

            if (scanResult.health.state != LyricsAutoLoader.FolderAccessState.ACTIVE) {
                val isVaultContext = forVaultOnly || (_uiState.value.isVaultUnlocked && _uiState.value.isVaultScreenOpen)
                val errMsg = scanResult.health.errorMessage
                    ?: "Folder musik tidak dapat diakses atau izin penyimpanan dicabut."
                _uiState.value = _uiState.value.copy(
                    grantedMusicFolders = healthList,
                    folderPermissionWarning = errMsg,
                    importStatusMessage = if (!isVaultContext) errMsg else _uiState.value.importStatusMessage,
                    vaultStatusMessage = if (isVaultContext) errMsg else _uiState.value.vaultStatusMessage
                )
                return@launch
            }

            val lrcIndex = withContext(Dispatchers.IO) {
                val activeTreeUris = healthList
                    .filter { it.state == LyricsAutoLoader.FolderAccessState.ACTIVE }
                    .mapNotNull { runCatching { android.net.Uri.parse(it.uriString) }.getOrNull() }
                    .ifEmpty { trees }
                repository.lyricsAutoLoader.indexLrcFilesInTrees(activeTreeUris)
            }

            var importedAudioCount = 0
            var importedWithLrcCount = 0
            var skippedDuplicateAudioCount = 0
            var skippedExistingLrcCount = 0
            var ambiguousSkippedCount = 0

            if (importAudioFromFolder && scanResult.audioFiles.isNotEmpty()) {
                val lrcByBaseInFolder = scanResult.lrcFiles.groupBy { it.normalizedBase }
                if (forVaultOnly) {
                    if (_uiState.value.isVaultUnlocked) {
                        val existingVaultSnapshot = loadedVaultTracks
                        val existingVaultUris = existingVaultSnapshot.mapNotNull { it.uri }.toSet()
                        val acceptedVaultBatch = mutableListOf<Pair<Track, CandidateFingerprintDraft>>()
                        val acceptedVaultUris = mutableSetOf<String>()
                        for (audio in scanResult.audioFiles) {
                            val uriStr = audio.documentUri.toString()
                            if (uriStr in existingVaultUris || uriStr in acceptedVaultUris) {
                                skippedDuplicateAudioCount++
                                continue
                            }
                            when (val dupOutcome = vaultDuplicateDetector.checkUriForDuplicate(
                                candidateUri = audio.documentUri,
                                knownDurationMs = 0L,
                                existingTracks = existingVaultSnapshot,
                                batchTracks = acceptedVaultBatch
                            )) {
                                is DuplicateCheckOutcome.Duplicate -> {
                                    skippedDuplicateAudioCount++
                                }
                                is DuplicateCheckOutcome.Unique -> {
                                    val metadataDup = findMetadataDuplicate(
                                        fileName = audio.displayName,
                                        durationMs = dupOutcome.draft.durationMs,
                                        existingTracks = existingVaultSnapshot,
                                        batchTracks = acceptedVaultBatch.map { it.first }
                                    )
                                    if (metadataDup != null) {
                                        skippedDuplicateAudioCount++
                                        continue
                                    }
                                    val folderHint = audio.relativeFolderFromRoot.ifBlank { audio.relativeFolder }
                                    val matchingCandidates = lrcByBaseInFolder[audio.normalizedBase]
                                    val lrcOutcome = resolveBestLrcCandidateDetailed(folderHint, matchingCandidates)
                                    if (lrcOutcome is CandidateResolution.Ambiguous) ambiguousSkippedCount++
                                    val resolved = (lrcOutcome as? CandidateResolution.Resolved)?.lyrics
                                    val imported = repository.importAudioFromUri(
                                        uri = audio.documentUri,
                                        companionLyrics = resolved?.rawLyrics,
                                        companionLyricsUri = resolved?.lyricsUri,
                                        isVaultPrivate = true
                                    )
                                    if (imported != null) {
                                        acceptedVaultBatch.add(imported to dupOutcome.draft)
                                        acceptedVaultUris.add(uriStr)
                                        vaultDuplicateDetector.registerAcceptedTrack(imported, dupOutcome.draft)
                                        importedAudioCount++
                                        if (hasValidParsedLyrics(imported)) importedWithLrcCount++
                                    }
                                }
                            }
                        }
                        if (acceptedVaultBatch.isNotEmpty()) {
                            val newlyAddedVault = acceptedVaultBatch.map { it.first }
                            val updatedVault = (loadedVaultTracks + newlyAddedVault).distinctBy { it.id }
                            commitVaultTracksUpdate(updatedVault, ensureNotInMainLibrary = true)
                            startBackgroundVaultLoudnessAnalysis(updatedVault)
                        }
                    }
                } else {
                    val vaultUris = loadedVaultTracks.mapNotNull { it.uri }.toSet()
                    val existingTracksSnapshot = _allTracks.value
                    val existingMainUris = existingTracksSnapshot.mapNotNull { it.uri }.toSet()
                    val acceptedBatch = mutableListOf<Pair<Track, CandidateFingerprintDraft>>()
                    val acceptedMainUris = mutableSetOf<String>()
                    for (audio in scanResult.audioFiles) {
                        val uriStr = audio.documentUri.toString()
                        if (uriStr in vaultUris) continue
                        if (uriStr in existingMainUris || uriStr in acceptedMainUris) {
                            skippedDuplicateAudioCount++
                            continue
                        }
                        when (val dupOutcome = duplicateDetector.checkUriForDuplicate(
                            candidateUri = audio.documentUri,
                            knownDurationMs = 0L,
                            existingTracks = existingTracksSnapshot,
                            batchTracks = acceptedBatch
                        )) {
                            is DuplicateCheckOutcome.Unique -> {
                                val metadataDup = findMetadataDuplicate(
                                    fileName = audio.displayName,
                                    durationMs = dupOutcome.draft.durationMs,
                                    existingTracks = existingTracksSnapshot,
                                    batchTracks = acceptedBatch.map { it.first }
                                )
                                if (metadataDup != null) {
                                    skippedDuplicateAudioCount++
                                    continue
                                }
                                val folderHint = audio.relativeFolderFromRoot.ifBlank { audio.relativeFolder }
                                val matchingCandidates = lrcByBaseInFolder[audio.normalizedBase]
                                val lrcOutcome = resolveBestLrcCandidateDetailed(folderHint, matchingCandidates)
                                if (lrcOutcome is CandidateResolution.Ambiguous) ambiguousSkippedCount++
                                val resolved = (lrcOutcome as? CandidateResolution.Resolved)?.lyrics
                                val imported = repository.importAudioFromUri(
                                    uri = audio.documentUri,
                                    companionLyrics = resolved?.rawLyrics,
                                    companionLyricsUri = resolved?.lyricsUri,
                                    isVaultPrivate = false
                                )
                                if (imported != null) {
                                    acceptedBatch.add(imported to dupOutcome.draft)
                                    acceptedMainUris.add(uriStr)
                                    duplicateDetector.registerAcceptedTrack(imported, dupOutcome.draft)
                                    importedAudioCount++
                                    if (hasValidParsedLyrics(imported)) importedWithLrcCount++
                                }
                            }
                            is DuplicateCheckOutcome.Duplicate -> {
                                skippedDuplicateAudioCount++
                            }
                        }
                    }
                    duplicateDetector.flushCache()
                    if (acceptedBatch.isNotEmpty()) {
                        val newlyImported = acceptedBatch.map { it.first }
                        val updated = (_allTracks.value + newlyImported).distinctBy { it.id }
                        _allTracks.value = updated
                        repository.saveTracks(updated)
                        syncQueueWithFilteredTracks()
                        if (_uiState.value.currentTrack == null && updated.isNotEmpty()) {
                            val first = updated.first()
                            val parsed = LyricsParser.parse(first.rawLyrics)
                            _uiState.value = _uiState.value.copy(
                                currentTrack = first,
                                durationMs = first.durationMs,
                                currentLyrics = parsed,
                                activeLyricIndex = LyricsParser.findActiveIndex(parsed, 0L)
                            )
                        }
                        startBackgroundLoudnessAnalysis(updated)
                    }
                }
            }

            // Smart .LRC folder sync: skip already-loaded LRC files & manual lyrics, auto-attach missing ones by exact basename
            var mainMatchedCount = 0
            if (!forVaultOnly) {
                val updatedMain = _allTracks.value.map { track ->
                    val base = strictTrackBaseNameKey(track)
                    val candidates = lrcIndex[base]
                    if (track.isManualLyrics || hasValidParsedLyrics(track)) {
                        if (!candidates.isNullOrEmpty()) skippedExistingLrcCount++
                        track
                    } else if (!candidates.isNullOrEmpty()) {
                        val subHint = track.uri?.let { uriStr ->
                            runCatching { repository.lyricsAutoLoader.extractRelativeFolderHint(android.net.Uri.parse(uriStr)) }.getOrNull()
                        }
                        when (val outcome = resolveBestLrcCandidateDetailed(subHint, candidates)) {
                            is CandidateResolution.Resolved -> {
                                mainMatchedCount++
                                track.copy(
                                    rawLyrics = outcome.lyrics.rawLyrics,
                                    lyricsUri = outcome.lyrics.lyricsUri,
                                    isManualLyrics = false
                                )
                            }
                            is CandidateResolution.Ambiguous -> {
                                ambiguousSkippedCount++
                                track
                            }
                            CandidateResolution.None -> track
                        }
                    } else {
                        track
                    }
                }
                if (mainMatchedCount > 0) {
                    _allTracks.value = updatedMain
                    repository.saveTracks(updatedMain)
                    val activeMain = _uiState.value.currentTrack
                    if (activeMain != null) {
                        updatedMain.find { it.id == activeMain.id }?.let { updatedActive ->
                            if (updatedActive.rawLyrics != activeMain.rawLyrics) {
                                val parsed = LyricsParser.parse(updatedActive.rawLyrics)
                                _uiState.value = _uiState.value.copy(
                                    currentTrack = updatedActive,
                                    currentLyrics = parsed,
                                    activeLyricIndex = LyricsParser.findActiveIndex(parsed, _uiState.value.currentPositionMs)
                                )
                            }
                        }
                    }
                }
            }

            var vaultMatchedCount = 0
            if (loadedVaultTracks.isNotEmpty()) {
                val updatedVault = loadedVaultTracks.map { track ->
                    val base = strictTrackBaseNameKey(track)
                    val candidates = lrcIndex[base]
                    if (track.isManualLyrics || hasValidParsedLyrics(track)) {
                        if (!candidates.isNullOrEmpty()) skippedExistingLrcCount++
                        track
                    } else if (!candidates.isNullOrEmpty()) {
                        val subHint = track.uri?.let { uriStr ->
                            runCatching { repository.lyricsAutoLoader.extractRelativeFolderHint(android.net.Uri.parse(uriStr)) }.getOrNull()
                        }
                        when (val outcome = resolveBestLrcCandidateDetailed(subHint, candidates)) {
                            is CandidateResolution.Resolved -> {
                                vaultMatchedCount++
                                track.copy(
                                    rawLyrics = outcome.lyrics.rawLyrics,
                                    lyricsUri = outcome.lyrics.lyricsUri,
                                    isManualLyrics = false
                                )
                            }
                            is CandidateResolution.Ambiguous -> {
                                ambiguousSkippedCount++
                                track
                            }
                            CandidateResolution.None -> track
                        }
                    } else {
                        track
                    }
                }
                if (vaultMatchedCount > 0) {
                    loadedVaultTracks = updatedVault
                    vaultStorage.saveVaultTracks(updatedVault)
                    val currentVault = _uiState.value.activeVaultTrack
                    val parsedVaultLyrics = currentVault?.id?.let { cid ->
                        updatedVault.find { it.id == cid }?.rawLyrics
                    }?.let { LyricsParser.parse(it) }
                    _uiState.value = _uiState.value.copy(
                        vaultTracks = if (_uiState.value.isVaultUnlocked) updatedVault else _uiState.value.vaultTracks,
                        activeVaultTrack = currentVault?.id?.let { cid -> updatedVault.find { it.id == cid } } ?: currentVault,
                        vaultLyrics = parsedVaultLyrics ?: _uiState.value.vaultLyrics,
                        vaultActiveLyricIndex = if (parsedVaultLyrics != null) {
                            LyricsParser.findActiveIndex(parsedVaultLyrics, _uiState.value.vaultPositionMs)
                        } else _uiState.value.vaultActiveLyricIndex
                    )
                }
            }

            val totalMatchedExisting = mainMatchedCount + vaultMatchedCount
            val isVaultContext = forVaultOnly || (_uiState.value.isVaultUnlocked && _uiState.value.isVaultScreenOpen)
            val feedback = buildString {
                if (importedAudioCount > 0) {
                    append("Folder \"${scanResult.health.displayName}\" terhubung: $importedAudioCount lagu baru dimuat")
                    if (importedWithLrcCount > 0) {
                        append(" ($importedWithLrcCount dengan lirik .LRC otomatis)")
                    }
                    append(".")
                } else if (totalMatchedExisting > 0) {
                    append("Berhasil memasangkan $totalMatchedExisting file .LRC otomatis ke lagu yang sudah ada.")
                } else {
                    append("Folder musik \"${scanResult.health.displayName}\" dipindai.")
                }
                if (importedAudioCount > 0 && totalMatchedExisting > 0) {
                    append(" $totalMatchedExisting file .LRC otomatis terpasang ke lagu yang sudah ada.")
                }
                if (skippedDuplicateAudioCount > 0) {
                    append(" $skippedDuplicateAudioCount lagu duplikat dilewati karena sudah ada.")
                }
                if (skippedExistingLrcCount > 0) {
                    append(" $skippedExistingLrcCount lirik .LRC yang sudah terpasang dilewati.")
                }
                if (ambiguousSkippedCount > 0) {
                    append(" $ambiguousSkippedCount lagu dilewati pemadanan otomatis karena terdapat beberapa kandidat .LRC berbeda dengan nama sama.")
                }
            }
            _uiState.value = _uiState.value.copy(
                grantedMusicFolders = healthList,
                folderPermissionWarning = firstBroken?.errorMessage,
                importStatusMessage = if (!isVaultContext) feedback else _uiState.value.importStatusMessage,
                vaultStatusMessage = if (isVaultContext) feedback else _uiState.value.vaultStatusMessage
            )
        }
    }

    private sealed class CandidateResolution {
        data class Resolved(val lyrics: LyricsAutoLoader.ResolvedLyrics) : CandidateResolution()
        object Ambiguous : CandidateResolution()
        object None : CandidateResolution()
    }

    private suspend fun resolveBestLrcCandidate(
        track: Track,
        candidates: List<LyricsAutoLoader.LrcCandidate>?
    ): LyricsAutoLoader.ResolvedLyrics? {
        val subHint = track.uri?.let { uriStr ->
            runCatching { repository.lyricsAutoLoader.extractRelativeFolderHint(android.net.Uri.parse(uriStr)) }.getOrNull()
        }
        return when (val res = resolveBestLrcCandidateDetailed(subHint, candidates)) {
            is CandidateResolution.Resolved -> res.lyrics
            else -> null
        }
    }

    private suspend fun resolveBestLrcCandidateDetailed(
        folderHint: String?,
        candidates: List<LyricsAutoLoader.LrcCandidate>?
    ): CandidateResolution = withContext(Dispatchers.IO) {
        if (candidates.isNullOrEmpty()) return@withContext CandidateResolution.None

        val unique = candidates
            .distinctBy { it.documentUri.toString() }
            .distinctBy { "${it.relativeFolderFromRoot.lowercase()}/${it.displayName.lowercase()}" }

        val chosen = when {
            unique.size == 1 -> unique.first()
            !folderHint.isNullOrBlank() -> {
                val siblingMatches = unique.filter { candidate ->
                    repository.lyricsAutoLoader.matchesFolderHint(candidate, folderHint)
                }
                if (siblingMatches.size == 1) siblingMatches.first() else null
            }
            else -> null
        }

        if (chosen == null) {
            repository.lyricsAutoLoader.recordDiagnostic(
                "LRC_CANDIDATES_AMBIGUOUS",
                "hint=$folderHint candidates=${unique.map { it.relativeFolderFromRoot + "/" + it.displayName }}",
                isWarning = true
            )
            return@withContext CandidateResolution.Ambiguous
        }

        val text = repository.lyricsAutoLoader.readLyricsFromUri(chosen.documentUri)
            ?: return@withContext CandidateResolution.None
        if (LyricsParser.parse(text).isEmpty()) {
            repository.lyricsAutoLoader.recordDiagnostic(
                "LRC_EMPTY_PARSED",
                "lrcFile='${chosen.displayName}' parsedLines=0",
                isWarning = true
            )
            return@withContext CandidateResolution.None
        }
        repository.lyricsAutoLoader.takePersistableReadPermission(chosen.documentUri)
        CandidateResolution.Resolved(
            LyricsAutoLoader.ResolvedLyrics(
                rawLyrics = text,
                lyricsUri = chosen.documentUri.toString(),
                matchedFileName = chosen.displayName
            )
        )
    }

    fun clearImportStatusMessage() {
        _uiState.value = _uiState.value.copy(importStatusMessage = null)
    }

    // --- Lyrics Management (Manual Import & Paste) ---

    fun promptImportLyrics(track: Track) {
        _uiState.value = _uiState.value.copy(trackToImportLyrics = track)
    }

    fun cancelImportLyrics() {
        _uiState.value = _uiState.value.copy(trackToImportLyrics = null)
    }

    fun setShowPasteLyricsDialog(show: Boolean) {
        _uiState.value = _uiState.value.copy(showPasteLyricsDialog = show)
    }

    fun importLyricsFromUri(trackId: String, uri: android.net.Uri) {
        awaitingVaultDocumentPicker = false
        viewModelScope.launch(Dispatchers.IO) {
            val isVaultTarget = loadedVaultTracks.any { it.id == trackId } ||
                _uiState.value.activeVaultTrack?.id == trackId
            try {
                repository.lyricsAutoLoader.takePersistableReadPermission(uri)
                val content = repository.lyricsAutoLoader.readLyricsFromUri(uri) ?: ""
                val parsedCount = LyricsParser.parse(content).size
                withContext(Dispatchers.Main.immediate) {
                    if (content.isNotBlank() && parsedCount > 0) {
                        updateTrackLyrics(
                            trackId = trackId,
                            rawLyrics = content,
                            lyricsUri = uri.toString(),
                            isManual = true
                        )
                        repository.lyricsAutoLoader.recordDiagnostic(
                            "UI_LYRICS_UPDATED",
                            "trackId=$trackId isVault=$isVaultTarget updated=true parsedLines=$parsedCount source=manual"
                        )
                        _uiState.value = _uiState.value.copy(
                            importStatusMessage = if (isVaultTarget) null else "Berhasil memuat lirik ($parsedCount baris)!",
                            vaultStatusMessage = if (isVaultTarget) "Berhasil memuat lirik ($parsedCount baris) di Vault!" else _uiState.value.vaultStatusMessage,
                            trackToImportLyrics = null
                        )
                    } else {
                        val reasonMsg = if (content.isBlank()) {
                            "File lirik kosong atau tidak terbaca."
                        } else {
                            "File lirik tidak berisi baris lirik yang valid."
                        }
                        repository.lyricsAutoLoader.recordDiagnostic(
                            "UI_LYRICS_UPDATED",
                            "trackId=$trackId isVault=$isVaultTarget updated=false parsedLines=$parsedCount",
                            isWarning = true
                        )
                        _uiState.value = _uiState.value.copy(
                            importStatusMessage = if (isVaultTarget) null else reasonMsg,
                            vaultStatusMessage = if (isVaultTarget) reasonMsg else _uiState.value.vaultStatusMessage
                        )
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main.immediate) {
                    val errMsg = "Gagal membaca file lirik: ${e.localizedMessage}"
                    _uiState.value = _uiState.value.copy(
                        importStatusMessage = if (isVaultTarget) null else errMsg,
                        vaultStatusMessage = if (isVaultTarget) errMsg else _uiState.value.vaultStatusMessage
                    )
                }
            }
        }
    }

    fun updateTrackLyrics(
        trackId: String,
        rawLyrics: String,
        lyricsUri: String? = null,
        isManual: Boolean = true
    ) {
        val inMainLibrary = _allTracks.value.any { it.id == trackId }
        if (inMainLibrary) {
            val updatedTracks = _allTracks.value.map { track ->
                if (track.id == trackId) {
                    track.copy(
                        rawLyrics = rawLyrics,
                        lyricsUri = lyricsUri,
                        isManualLyrics = isManual
                    )
                } else track
            }
            _allTracks.value = updatedTracks

            val current = _uiState.value.currentTrack
            if (current?.id == trackId) {
                val parsed = LyricsParser.parse(rawLyrics)
                _uiState.value = _uiState.value.copy(
                    currentTrack = current.copy(
                        rawLyrics = rawLyrics,
                        lyricsUri = lyricsUri,
                        isManualLyrics = isManual
                    ),
                    currentLyrics = parsed,
                    activeLyricIndex = LyricsParser.findActiveIndex(parsed, _uiState.value.currentPositionMs)
                )
            }

            viewModelScope.launch {
                repository.saveTracks(updatedTracks)
            }
        }

        val inVault = loadedVaultTracks.any { it.id == trackId } ||
            _uiState.value.activeVaultTrack?.id == trackId
        if (inVault) {
            val updatedVault = loadedVaultTracks.map { track ->
                if (track.id == trackId) {
                    track.copy(
                        rawLyrics = rawLyrics,
                        lyricsUri = lyricsUri,
                        isManualLyrics = isManual
                    )
                } else track
            }
            loadedVaultTracks = updatedVault

            val currentVault = _uiState.value.activeVaultTrack
            val isCurrentVaultTrack = currentVault?.id == trackId || loadedVaultCurrentTrackId == trackId
            val parsedVaultLyrics = if (isCurrentVaultTrack) LyricsParser.parse(rawLyrics) else _uiState.value.vaultLyrics
            val updatedVaultPos = _uiState.value.vaultPositionMs

            _uiState.value = _uiState.value.copy(
                vaultTracks = if (_uiState.value.isVaultUnlocked) updatedVault else _uiState.value.vaultTracks,
                activeVaultTrack = if (currentVault?.id == trackId) {
                    currentVault.copy(
                        rawLyrics = rawLyrics,
                        lyricsUri = lyricsUri,
                        isManualLyrics = isManual
                    )
                } else currentVault,
                vaultLyrics = parsedVaultLyrics,
                vaultActiveLyricIndex = if (isCurrentVaultTrack) {
                    LyricsParser.findActiveIndex(parsedVaultLyrics, updatedVaultPos)
                } else {
                    _uiState.value.vaultActiveLyricIndex
                }
            )

            viewModelScope.launch {
                vaultStorage.saveVaultTracks(updatedVault)
            }
        }
    }

    // --- Delete / Remove Track ---
    fun promptDeleteTrack(track: Track) {
        _uiState.value = _uiState.value.copy(trackToDelete = track)
    }

    fun cancelDeleteTrack() {
        _uiState.value = _uiState.value.copy(trackToDelete = null)
    }

    fun confirmDeleteTrack() {
        val track = _uiState.value.trackToDelete ?: return
        val currentTrack = _uiState.value.currentTrack
        val isDeletingCurrent = currentTrack?.id == track.id

        val updatedList = _allTracks.value.filter { it.id != track.id }
        _allTracks.value = updatedList

        // Remove track ID from all playlists
        val updatedPlaylists = _uiState.value.playlists.map { pl ->
            pl.copy(trackIds = pl.trackIds.filter { it != track.id })
        }

        _uiState.value = _uiState.value.copy(
            trackToDelete = null,
            playlists = updatedPlaylists
        )

        viewModelScope.launch {
            repository.saveTracks(updatedList)
            repository.savePlaylists(updatedPlaylists)
            duplicateDetector.removeRecord(track.id)
        }

        if (isDeletingCurrent) {
            val remainingFiltered = getFilteredTracks()
            if (remainingFiltered.isNotEmpty()) {
                playNext()
            } else {
                audioEngine.clearTrackAndStop()
                _uiState.value = _uiState.value.copy(
                    currentTrack = null,
                    isPlaying = false,
                    currentPositionMs = 0L,
                    durationMs = 0L,
                    currentLyrics = emptyList(),
                    activeLyricIndex = -1,
                    isFullPlayerOpen = false,
                    showLyricsFullScreen = false
                )
                MusicPlaybackCoordinator.updatePlaybackState(
                    context = getApplication(),
                    track = null,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L
                )
            }
        }
        syncQueueWithFilteredTracks()
        persistPlaybackStateAsync()
    }

    // --- Delete All Tracks (Internal Collection Only, Never Physical Files) ---

    fun promptDeleteAllTracks() {
        _uiState.value = _uiState.value.copy(showDeleteAllTracksDialog = true)
    }

    fun cancelDeleteAllTracks() {
        _uiState.value = _uiState.value.copy(showDeleteAllTracksDialog = false)
    }

    fun confirmDeleteAllTracks() {
        // 1. Cancel any running background indexing/loudness tasks so old records cannot be re-flushed
        backgroundIndexJob?.cancel()
        backgroundIndexJob = null
        backgroundLoudnessJob?.cancel()
        backgroundLoudnessJob = null

        // 2. Safely stop playback, reset fade multiplier, and clear engine track state
        waitingForTrackToEndToSleep = false
        audioEngine.setFadeMultiplier(1.0f)
        audioEngine.clearTrackAndStop()

        // 3. Clear internal track list and empty track references inside playlists
        _allTracks.value = emptyList()
        val clearedPlaylists = _uiState.value.playlists.map { pl ->
            pl.copy(trackIds = emptyList())
        }

        // 4. Empty all per-tab shuffle queues while preserving user's shuffle preferences
        val currentShuffleStates = _uiState.value.tabShuffleStates
        tabShuffleQueues.forEach { (tabKey, queue) ->
            val shufflePref = currentShuffleStates[tabKey] ?: queue.isShuffleActive
            queue.setupQueue(emptyList(), shuffle = shufflePref, keepCurrentTrackId = null)
        }

        // 5. Clear active playback indices, lyrics, and Mini/Full player UI state
        _uiState.value = _uiState.value.copy(
            currentTrack = null,
            isPlaying = false,
            currentPositionMs = 0L,
            durationMs = 0L,
            currentLyrics = emptyList(),
            activeLyricIndex = -1,
            isFullPlayerOpen = false,
            showLyricsFullScreen = false,
            isWaitingForTrackEndToSleep = false,
            trackToDelete = null,
            trackToAddToPlaylist = null,
            trackToImportLyrics = null,
            showPasteLyricsDialog = false,
            showDeleteAllTracksDialog = false,
            playlists = clearedPlaylists,
            shuffleOrderMap = emptyMap(),
            tabShuffleOrderMaps = emptyMap(),
            shuffleVersion = _uiState.value.shuffleVersion + 1L,
            currentQueuePosition = 1,
            totalQueueCount = 0,
            isRideModeActive = false,
            importStatusMessage = "Semua lagu berhasil dihapus dari koleksi internal PlayLish Ride Mode.\n\nFile musik, cover, dan lirik asli di penyimpanan perangkat Anda tetap aman dan dapat dipindai kembali kapan saja."
        )

        // 6. Stop MediaPlaybackService and dismiss notification cleanly
        MusicPlaybackCoordinator.updatePlaybackState(
            context = getApplication(),
            track = null,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L
        )
        MusicPlaybackCoordinator.stopService(getApplication())

        // 7. Persist cleared internal database & fingerprint cache without touching DataStore settings
        val clearedSnapshot = buildPlaybackSnapshot().copy(
            currentTrackId = null,
            currentPositionMs = 0L
        )
        viewModelScope.launch {
            withContext(NonCancellable) {
                repository.saveTracks(emptyList())
                repository.savePlaylists(clearedPlaylists)
                repository.savePlaybackState(clearedSnapshot)
                duplicateDetector.clearAllRecords()
            }
        }
    }

    // --- Hidden Music Vault (Authentication, Storage, Isolated Playback & Shuffle) ---

    private fun findLoadedVaultTrack(trackId: String?): Track? {
        if (trackId == null) return null
        return loadedVaultTracks.find { it.id == trackId }
    }

    fun onLogoTripleTap() {
        viewModelScope.launch {
            val pinConfigured = vaultStorage.hasConfiguredPin()
            _uiState.value = _uiState.value.copy(
                showVaultAuthDialog = true,
                isVaultPinConfigured = pinConfigured,
                vaultAuthError = null
            )
        }
    }

    fun onVaultAuthCancelled() {
        _uiState.value = _uiState.value.copy(
            showVaultAuthDialog = false,
            vaultAuthError = null,
            isVaultUnlocked = false,
            isVaultScreenOpen = false
        )
    }

    fun onVaultBiometricSucceeded() {
        viewModelScope.launch {
            unlockVaultSession()
        }
    }

    fun setupVaultPin(pin: String, confirmPin: String) {
        val trimmedPin = pin.trim()
        val trimmedConfirm = confirmPin.trim()
        if (!vaultStorage.cryptoManager.isValidPinFormat(trimmedPin)) {
            _uiState.value = _uiState.value.copy(
                vaultAuthError = "PIN harus terdiri dari 4 hingga 8 digit angka."
            )
            return
        }
        if (trimmedPin != trimmedConfirm) {
            _uiState.value = _uiState.value.copy(
                vaultAuthError = "Konfirmasi PIN tidak cocok."
            )
            return
        }
        viewModelScope.launch {
            val record = withContext(Dispatchers.Default) {
                vaultStorage.cryptoManager.createPinRecord(trimmedPin)
            }
            vaultStorage.savePinRecord(record)
            _uiState.value = _uiState.value.copy(isVaultPinConfigured = true)
            unlockVaultSession()
        }
    }

    fun verifyVaultPin(candidatePin: String) {
        viewModelScope.launch {
            val stored = vaultStorage.loadPinRecord()
            if (stored == null) {
                _uiState.value = _uiState.value.copy(
                    isVaultPinConfigured = false,
                    vaultAuthError = "Silakan buat PIN Vault terlebih dahulu."
                )
                return@launch
            }
            val (result, updatedRecord) = withContext(Dispatchers.Default) {
                vaultStorage.cryptoManager.verifyPin(
                    candidatePin = candidatePin.trim(),
                    stored = stored
                )
            }
            if (updatedRecord != null) {
                vaultStorage.savePinRecord(updatedRecord)
            }
            when (result) {
                is VaultCryptoManager.PinVerificationResult.Success -> {
                    unlockVaultSession()
                }
                is VaultCryptoManager.PinVerificationResult.InvalidPin -> {
                    _uiState.value = _uiState.value.copy(
                        vaultAuthError = "PIN salah. Sisa percobaan: ${result.remainingAttempts}."
                    )
                }
                is VaultCryptoManager.PinVerificationResult.LockedOut -> {
                    _uiState.value = _uiState.value.copy(
                        vaultAuthError = "Terlalu banyak percobaan. Coba lagi dalam ${result.remainingSeconds} detik."
                    )
                }
                is VaultCryptoManager.PinVerificationResult.NotConfigured -> {
                    _uiState.value = _uiState.value.copy(
                        isVaultPinConfigured = false,
                        vaultAuthError = "PIN belum diatur."
                    )
                }
            }
        }
    }

    private suspend fun unlockVaultSession() {
        val tracks = withContext(Dispatchers.IO) {
            if (loadedVaultTracks.isEmpty()) {
                loadedVaultTracks = vaultStorage.loadVaultTracks()
            }
            loadedVaultTracks
        }
        val rawFavorites = withContext(Dispatchers.IO) {
            vaultStorage.loadVaultFavoriteTrackIds()
        }
        val validVaultIds = tracks.map { it.id }.toSet()
        val cleanedFavorites = rawFavorites.filter { it in validVaultIds }.distinct()
        if (cleanedFavorites.size != rawFavorites.size) {
            withContext(Dispatchers.IO) {
                vaultStorage.saveVaultFavoriteTrackIds(cleanedFavorites)
            }
        }
        loadedVaultFavoriteIds = cleanedFavorites

        val state = vaultStorage.loadVaultPlaybackState()
        val unavailable = withContext(Dispatchers.IO) {
            tracks.filter { !vaultStorage.isTrackSourceAccessible(it) }.map { it.id }.toSet()
        }

        val currentVaultTrack = findLoadedVaultTrack(loadedVaultCurrentTrackId ?: state.currentTrackId)
            ?: tracks.firstOrNull()
        loadedVaultCurrentTrackId = currentVaultTrack?.id

        if (vaultQueue.playbackSequence.isEmpty() && tracks.isNotEmpty()) {
            vaultQueue.setupQueue(tracks, state.isShuffleEnabled, currentVaultTrack?.id)
        } else {
            vaultQueue.reconcileTracks(tracks, currentVaultTrack?.id)
        }

        val queuePos = if (state.isShuffleEnabled && currentVaultTrack != null) {
            vaultQueue.getOrderBadge(currentVaultTrack.id)
        } else {
            val idx = tracks.indexOfFirst { it.id == currentVaultTrack?.id }
            if (idx != -1) idx + 1 else 1
        }

        val initialVaultPos = if (isEnginePlayingVaultTrack) {
            _uiState.value.vaultPositionMs
        } else {
            loadedVaultPositionMs
        }
        val parsedVaultLyrics = LyricsParser.parse(currentVaultTrack?.rawLyrics)
        val initialVaultLyricIndex = LyricsParser.findActiveIndex(parsedVaultLyrics, initialVaultPos)

        _uiState.value = _uiState.value.copy(
            showVaultAuthDialog = false,
            vaultAuthError = null,
            isVaultUnlocked = true,
            isVaultScreenOpen = true,
            vaultTracks = tracks,
            vaultFavoriteTrackIds = cleanedFavorites.toSet(),
            vaultUnavailableTrackIds = unavailable,
            activeVaultTrack = currentVaultTrack,
            vaultDurationMs = if (isEnginePlayingVaultTrack) {
                _uiState.value.vaultDurationMs
            } else {
                currentVaultTrack?.durationMs ?: 0L
            },
            vaultPositionMs = initialVaultPos,
            vaultLyrics = parsedVaultLyrics,
            vaultActiveLyricIndex = initialVaultLyricIndex,
            isVaultShuffleEnabled = vaultQueue.isShuffleActive,
            vaultShuffleOrderMap = vaultQueue.orderIndexMap.toMap(),
            vaultQueuePosition = queuePos,
            vaultTotalQueueCount = tracks.size
        )
        refreshFolderHealthAsync()
        currentVaultTrack?.let { refreshTrackLyricsAsync(it, isVault = true) }
    }

    fun lockVault() {
        awaitingVaultDocumentPicker = false
        val state = _uiState.value
        _uiState.value = state.copy(
            isVaultUnlocked = false,
            isVaultScreenOpen = false,
            showVaultAuthDialog = false,
            vaultAuthError = null,
            vaultTracks = emptyList(),
            vaultFavoriteTrackIds = emptySet(),
            isVaultFavoritesFilterActive = false,
            vaultLyrics = emptyList(),
            vaultActiveLyricIndex = -1,
            isFullPlayerOpen = false,
            showLyricsFullScreen = false
        )
    }

    fun beginVaultDocumentPicker() {
        if (_uiState.value.isVaultUnlocked) {
            awaitingVaultDocumentPicker = true
        }
    }

    fun onVaultDocumentPickerCancelled() {
        awaitingVaultDocumentPicker = false
    }

    fun onVaultDocumentPickerResult(uris: List<android.net.Uri>) {
        val wasAwaiting = awaitingVaultDocumentPicker
        awaitingVaultDocumentPicker = false
        if (uris.isEmpty()) return
        if (_uiState.value.isVaultUnlocked || wasAwaiting) {
            if (!_uiState.value.isVaultUnlocked) {
                viewModelScope.launch {
                    unlockVaultSession()
                    importVaultAudioFiles(uris)
                }
            } else {
                importVaultAudioFiles(uris)
            }
        }
    }

    fun refreshVaultMediaAvailability() {
        if (!_uiState.value.isVaultUnlocked) return
        viewModelScope.launch(Dispatchers.IO) {
            val unavailable = loadedVaultTracks
                .filter { !vaultStorage.isTrackSourceAccessible(it) }
                .map { it.id }
                .toSet()
            withContext(Dispatchers.Main.immediate) {
                _uiState.value = _uiState.value.copy(vaultUnavailableTrackIds = unavailable)
            }
        }
    }

    fun clearVaultStatusMessage() {
        _uiState.value = _uiState.value.copy(vaultStatusMessage = null)
    }

    fun importVaultAudioFiles(uris: List<android.net.Uri>) {
        if (uris.isEmpty() || !_uiState.value.isVaultUnlocked) return
        viewModelScope.launch {
            val parsedBatch = repository.prepareAudioAndLyricsBatch(uris)
            val orphanLyrics = parsedBatch.orphanLyricsMap
            val existingSnapshot = loadedVaultTracks
            val existingUris = existingSnapshot.mapNotNull { it.uri }.toSet()
            val acceptedBatch = mutableListOf<Pair<Track, CandidateFingerprintDraft>>()
            val acceptedUris = mutableSetOf<String>()
            var skippedDuplicateCount = 0

            for (entry in parsedBatch.audioEntries) {
                val audioUri = entry.audioUri
                val uriStr = audioUri.toString()
                if (uriStr in existingUris || uriStr in acceptedUris) {
                    skippedDuplicateCount++
                    continue
                }
                when (val outcome = vaultDuplicateDetector.checkUriForDuplicate(
                    candidateUri = audioUri,
                    knownDurationMs = 0L,
                    existingTracks = existingSnapshot,
                    batchTracks = acceptedBatch
                )) {
                    is DuplicateCheckOutcome.Duplicate -> {
                        skippedDuplicateCount++
                    }
                    is DuplicateCheckOutcome.Unique -> {
                        val candidateFileName = repository.getFileNameFromUri(audioUri)
                        val metadataDup = findMetadataDuplicate(
                            fileName = candidateFileName,
                            durationMs = outcome.draft.durationMs,
                            existingTracks = existingSnapshot,
                            batchTracks = acceptedBatch.map { it.first }
                        )
                        if (metadataDup != null) {
                            skippedDuplicateCount++
                            continue
                        }
                        val track = repository.importAudioFromUri(
                            uri = audioUri,
                            companionLyrics = entry.companionLyrics,
                            companionLyricsUri = entry.companionLyricsUri,
                            isVaultPrivate = true
                        )
                        if (track != null) {
                            acceptedBatch.add(track to outcome.draft)
                            acceptedUris.add(uriStr)
                            vaultDuplicateDetector.registerAcceptedTrack(track, outcome.draft)
                        }
                    }
                }
            }

            val newlyAdded = acceptedBatch.map { it.first }
            var currentVaultList = loadedVaultTracks
            var matchedOrphanCount = 0
            var skippedExistingLrcCount = 0
            if (orphanLyrics.isNotEmpty()) {
                currentVaultList = currentVaultList.map { track ->
                    val baseKey = strictTrackBaseNameKey(track)
                    val matchedLrc = orphanLyrics[baseKey]
                    if (track.isManualLyrics || hasValidParsedLyrics(track)) {
                        if (matchedLrc != null) skippedExistingLrcCount++
                        track
                    } else if (matchedLrc != null) {
                        matchedOrphanCount++
                        track.copy(
                            rawLyrics = matchedLrc.rawLyrics,
                            lyricsUri = matchedLrc.uriString,
                            isManualLyrics = false
                        )
                    } else {
                        track
                    }
                }
            }

            if (newlyAdded.isNotEmpty() || matchedOrphanCount > 0) {
                val updatedVault = (currentVaultList + newlyAdded).distinctBy { it.id }
                commitVaultTracksUpdate(updatedVault, ensureNotInMainLibrary = true)
                if (newlyAdded.isNotEmpty()) {
                    startBackgroundVaultLoudnessAnalysis(updatedVault)
                }
            }

            val autoMatchedNewCount = newlyAdded.count { hasValidParsedLyrics(it) }
            val hasActiveFolder = _uiState.value.grantedMusicFolders.any { it.state == LyricsAutoLoader.FolderAccessState.ACTIVE }
            val msg = buildString {
                when {
                    newlyAdded.isNotEmpty() && autoMatchedNewCount > 0 ->
                        append("Berhasil menambahkan ${newlyAdded.size} lagu ke Vault dengan $autoMatchedNewCount lirik .LRC otomatis.")
                    newlyAdded.isNotEmpty() && !hasActiveFolder ->
                        append("Berhasil menambahkan ${newlyAdded.size} lagu ke Vault. Pilih Folder Musik agar lirik .LRC satu folder dapat dimuat otomatis.")
                    newlyAdded.isNotEmpty() ->
                        append("Berhasil menambahkan ${newlyAdded.size} lagu ke Vault. Lagu tidak muncul di daftar utama.")
                    matchedOrphanCount > 0 ->
                        append("Berhasil menghubungkan $matchedOrphanCount file lirik .LRC ke lagu di Vault.")
                    skippedDuplicateCount > 0 ->
                        append("Lagu yang dipilih sudah ada di dalam Vault ($skippedDuplicateCount duplikat dilewati).")
                    skippedExistingLrcCount > 0 ->
                        append("Lirik .LRC yang dipilih sudah terpasang pada lagu di Vault.")
                    else ->
                        append("Tidak ada file audio yang dapat diimpor ke Vault.")
                }
                if (newlyAdded.isNotEmpty() && skippedDuplicateCount > 0) {
                    append(" $skippedDuplicateCount lagu duplikat dilewati karena sudah ada.")
                }
                if (matchedOrphanCount > 0 && skippedExistingLrcCount > 0) {
                    append(" $skippedExistingLrcCount lirik .LRC yang sudah ada dilewati.")
                }
            }
            _uiState.value = _uiState.value.copy(vaultStatusMessage = msg)
        }
    }

    fun addTrackToVaultFromMainLibrary(track: Track) {
        if (!_uiState.value.isVaultUnlocked) return
        viewModelScope.launch {
            val existingSnapshot = loadedVaultTracks
            val alreadyInVault = existingSnapshot.any {
                it.id == track.id || (!track.uri.isNullOrBlank() && it.uri == track.uri)
            }
            if (alreadyInVault) {
                _uiState.value = _uiState.value.copy(
                    vaultStatusMessage = "\"${track.title}\" sudah berada di Vault."
                )
                return@launch
            }

            if (!track.uri.isNullOrBlank()) {
                val uri = android.net.Uri.parse(track.uri)
                when (val dup = vaultDuplicateDetector.checkUriForDuplicate(
                    candidateUri = uri,
                    knownDurationMs = track.durationMs,
                    existingTracks = existingSnapshot,
                    batchTracks = emptyList()
                )) {
                    is DuplicateCheckOutcome.Duplicate -> {
                        _uiState.value = _uiState.value.copy(
                            vaultStatusMessage = "\"${track.title}\" identik dengan \"${dup.match.existingTrackTitle}\" yang sudah berada di Vault."
                        )
                        return@launch
                    }
                    is DuplicateCheckOutcome.Unique -> {
                        val metadataDup = findMetadataDuplicate(
                            fileName = track.sourceFileName ?: track.title,
                            durationMs = track.durationMs.takeIf { it > 0L } ?: dup.draft.durationMs,
                            existingTracks = existingSnapshot
                        )
                        if (metadataDup != null) {
                            _uiState.value = _uiState.value.copy(
                                vaultStatusMessage = "\"${track.title}\" identik dengan \"${metadataDup.title}\" yang sudah berada di Vault."
                            )
                            return@launch
                        }
                        val vaultTrack = track.copy(category = "Vault", accentColor = 0xFFFF6D00)
                        vaultDuplicateDetector.registerAcceptedTrack(vaultTrack, dup.draft)
                        val updatedVault = loadedVaultTracks + vaultTrack
                        commitVaultTracksUpdate(updatedVault, ensureNotInMainLibrary = true)
                        _uiState.value = _uiState.value.copy(
                            vaultStatusMessage = "\"${track.title}\" dipindahkan ke Vault (file asli tetap aman)."
                        )
                        return@launch
                    }
                }
            }

            val vaultTrack = track.copy(category = "Vault", accentColor = 0xFFFF6D00)
            val updatedVault = loadedVaultTracks + vaultTrack
            commitVaultTracksUpdate(updatedVault, ensureNotInMainLibrary = true)
            _uiState.value = _uiState.value.copy(
                vaultStatusMessage = "\"${track.title}\" dipindahkan ke Vault (file asli tetap aman)."
            )
        }
    }

    suspend fun addDirectTrackToVaultForTesting(track: Track) {
        val vaultTrack = track.copy(category = "Vault", accentColor = 0xFFFF6D00)
        val updatedVault = (loadedVaultTracks + vaultTrack).distinctBy { it.id }
        commitVaultTracksUpdate(updatedVault, ensureNotInMainLibrary = true)
    }

    private suspend fun commitVaultTracksUpdate(
        updatedVault: List<Track>,
        ensureNotInMainLibrary: Boolean
    ) {
        loadedVaultTracks = updatedVault
        vaultStorage.saveVaultTracks(updatedVault)

        if (ensureNotInMainLibrary) {
            val vaultIds = updatedVault.map { it.id }.toSet()
            val vaultUris = updatedVault.mapNotNull { it.uri }.toSet()
            val currentMain = _allTracks.value
            val filteredMain = currentMain.filter { t ->
                t.id !in vaultIds && (t.uri == null || t.uri !in vaultUris)
            }
            if (filteredMain.size != currentMain.size) {
                _allTracks.value = filteredMain
                repository.saveTracks(filteredMain)

                val cleanedPlaylists = _uiState.value.playlists.map { pl ->
                    pl.copy(trackIds = pl.trackIds.filter { id -> filteredMain.any { it.id == id } })
                }
                _uiState.value = _uiState.value.copy(playlists = cleanedPlaylists)
                repository.savePlaylists(cleanedPlaylists)

                val currentMainTrack = _uiState.value.currentTrack
                if (currentMainTrack != null && filteredMain.none { it.id == currentMainTrack.id }) {
                    if (!isEnginePlayingVaultTrack) {
                        audioEngine.clearTrackAndStop()
                    }
                    _uiState.value = _uiState.value.copy(
                        currentTrack = filteredMain.firstOrNull(),
                        isPlaying = false,
                        currentPositionMs = 0L,
                        durationMs = filteredMain.firstOrNull()?.durationMs ?: 0L
                    )
                    if (!isEnginePlayingVaultTrack) {
                        MusicPlaybackCoordinator.updatePlaybackState(
                            context = getApplication(),
                            track = _uiState.value.currentTrack,
                            isPlaying = false,
                            positionMs = 0L,
                            durationMs = _uiState.value.durationMs,
                            isPrivateVault = false
                        )
                    }
                }
                syncUiForCurrentTab()
            }
        }

        val favSet = loadedVaultFavoriteIds.toSet()
        val activeQueueTracks = if (_uiState.value.isVaultFavoritesFilterActive) {
            updatedVault.filter { it.id in favSet }
        } else {
            updatedVault
        }

        val currentVaultTrack = findLoadedVaultTrack(loadedVaultCurrentTrackId) ?: updatedVault.firstOrNull()
        loadedVaultCurrentTrackId = currentVaultTrack?.id
        vaultQueue.reconcileTracks(activeQueueTracks, currentVaultTrack?.id)

        val unavailable = withContext(Dispatchers.IO) {
            updatedVault.filter { !vaultStorage.isTrackSourceAccessible(it) }.map { it.id }.toSet()
        }

        val queuePos = if (vaultQueue.isShuffleActive && currentVaultTrack != null && activeQueueTracks.any { it.id == currentVaultTrack.id }) {
            vaultQueue.getOrderBadge(currentVaultTrack.id)
        } else {
            val idx = activeQueueTracks.indexOfFirst { it.id == currentVaultTrack?.id }
            if (idx != -1) idx + 1 else 1
        }

        val parsedVaultLyrics = if (_uiState.value.isVaultUnlocked) {
            LyricsParser.parse(currentVaultTrack?.rawLyrics)
        } else {
            _uiState.value.vaultLyrics
        }
        val vaultLyricIdx = if (_uiState.value.isVaultUnlocked) {
            LyricsParser.findActiveIndex(parsedVaultLyrics, _uiState.value.vaultPositionMs)
        } else {
            _uiState.value.vaultActiveLyricIndex
        }

        _uiState.value = _uiState.value.copy(
            vaultTracks = if (_uiState.value.isVaultUnlocked) updatedVault else emptyList(),
            vaultUnavailableTrackIds = unavailable,
            activeVaultTrack = if (_uiState.value.isVaultUnlocked) currentVaultTrack else _uiState.value.activeVaultTrack,
            vaultDurationMs = currentVaultTrack?.durationMs ?: 0L,
            vaultLyrics = parsedVaultLyrics,
            vaultActiveLyricIndex = vaultLyricIdx,
            vaultShuffleOrderMap = vaultQueue.orderIndexMap.toMap(),
            vaultQueuePosition = queuePos,
            vaultTotalQueueCount = activeQueueTracks.size
        )
        persistVaultPlaybackStateAsync()
    }

    private fun getActiveVaultQueueTracks(): List<Track> {
        return if (_uiState.value.isVaultFavoritesFilterActive) {
            val favSet = loadedVaultFavoriteIds.toSet()
            loadedVaultTracks.filter { it.id in favSet }
        } else {
            loadedVaultTracks
        }
    }

    fun setVaultFavoritesFilter(favoritesOnly: Boolean) {
        if (!_uiState.value.isVaultUnlocked) return
        val queueSource = if (favoritesOnly) {
            val favSet = loadedVaultFavoriteIds.toSet()
            loadedVaultTracks.filter { it.id in favSet }
        } else {
            loadedVaultTracks
        }
        val currentId = loadedVaultCurrentTrackId ?: _uiState.value.activeVaultTrack?.id
        val isShuffle = _uiState.value.isVaultShuffleEnabled
        if (queueSource.isNotEmpty()) {
            vaultQueue.setupQueue(queueSource, isShuffle, currentId)
        } else {
            vaultQueue.setupQueue(emptyList(), isShuffle, null)
        }
        val queuePos = if (isShuffle && currentId != null && queueSource.any { it.id == currentId }) {
            vaultQueue.getOrderBadge(currentId)
        } else {
            val idx = queueSource.indexOfFirst { it.id == currentId }
            if (idx != -1) idx + 1 else 1
        }

        _uiState.value = _uiState.value.copy(
            isVaultFavoritesFilterActive = favoritesOnly,
            vaultShuffleOrderMap = vaultQueue.orderIndexMap.toMap(),
            vaultQueuePosition = queuePos,
            vaultTotalQueueCount = queueSource.size
        )
    }

    fun toggleVaultFavorite(trackId: String) {
        if (!_uiState.value.isVaultUnlocked) return
        if (loadedVaultTracks.none { it.id == trackId }) return

        val updatedFavs = if (trackId in loadedVaultFavoriteIds) {
            loadedVaultFavoriteIds.filter { it != trackId }
        } else {
            loadedVaultFavoriteIds + trackId
        }
        loadedVaultFavoriteIds = updatedFavs

        val favSet = updatedFavs.toSet()
        val queueSource = if (_uiState.value.isVaultFavoritesFilterActive) {
            loadedVaultTracks.filter { it.id in favSet }
        } else {
            loadedVaultTracks
        }
        val currentId = loadedVaultCurrentTrackId ?: _uiState.value.activeVaultTrack?.id
        val isShuffle = _uiState.value.isVaultShuffleEnabled
        if (_uiState.value.isVaultFavoritesFilterActive) {
            vaultQueue.reconcileTracks(queueSource, currentId)
        }

        _uiState.value = _uiState.value.copy(
            vaultFavoriteTrackIds = favSet,
            vaultShuffleOrderMap = if (_uiState.value.isVaultFavoritesFilterActive) vaultQueue.orderIndexMap.toMap() else _uiState.value.vaultShuffleOrderMap,
            vaultTotalQueueCount = queueSource.size
        )

        viewModelScope.launch {
            vaultStorage.saveVaultFavoriteTrackIds(updatedFavs)
        }
    }

    fun removeTrackFromVault(trackId: String) {
        removeTracksFromVault(setOf(trackId))
    }

    fun removeTracksFromVault(trackIds: Set<String>) {
        if (!_uiState.value.isVaultUnlocked || trackIds.isEmpty()) return
        viewModelScope.launch {
            val removedCount = loadedVaultTracks.count { it.id in trackIds }
            if (removedCount == 0) {
                _uiState.value = _uiState.value.copy(
                    selectedVaultTrackIds = emptySet(),
                    isVaultSelectionMode = false,
                    showDeleteSelectedVaultDialog = false
                )
                return@launch
            }

            val isRemovingPlaying = isEnginePlayingVaultTrack &&
                ((_uiState.value.activeVaultTrack?.id in trackIds) || (loadedVaultCurrentTrackId in trackIds))
            val updatedVault = loadedVaultTracks.filter { it.id !in trackIds }

            // Clean favorite references so no orphan favorite ID remains when songs leave Vault
            val remainingFavs = loadedVaultFavoriteIds.filter { it !in trackIds }
            if (remainingFavs.size != loadedVaultFavoriteIds.size) {
                loadedVaultFavoriteIds = remainingFavs
                vaultStorage.saveVaultFavoriteTrackIds(remainingFavs)
                _uiState.value = _uiState.value.copy(vaultFavoriteTrackIds = remainingFavs.toSet())
            }

            // Clean in-memory Vault fingerprint records for removed tracks so they can be re-added later
            trackIds.forEach { vaultDuplicateDetector.removeRecord(it) }

            if (isRemovingPlaying) {
                audioEngine.clearTrackAndStop()
                isEnginePlayingVaultTrack = false
                loadedVaultPositionMs = 0L
                MusicPlaybackCoordinator.updatePlaybackState(
                    context = getApplication(),
                    track = null,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L,
                    isPrivateVault = true
                )
            }

            if (loadedVaultCurrentTrackId in trackIds) {
                loadedVaultCurrentTrackId = updatedVault.firstOrNull()?.id
                loadedVaultPositionMs = 0L
            }

            commitVaultTracksUpdate(updatedVault, ensureNotInMainLibrary = false)
            val statusMessage = if (removedCount == 1) {
                "Lagu dihapus dari Vault. File audio asli di perangkat tidak dihapus."
            } else {
                "$removedCount lagu dihapus dari Vault. File audio asli di perangkat tidak dihapus."
            }
            _uiState.value = _uiState.value.copy(
                isVaultPlaying = if (isRemovingPlaying) false else _uiState.value.isVaultPlaying,
                vaultPositionMs = if (isRemovingPlaying) 0L else _uiState.value.vaultPositionMs,
                selectedVaultTrackIds = emptySet(),
                isVaultSelectionMode = false,
                showDeleteSelectedVaultDialog = false,
                vaultStatusMessage = statusMessage
            )
        }
    }

    fun playVaultTrack(track: Track, bypassUnlockCheck: Boolean = false) {
        if (!bypassUnlockCheck && !_uiState.value.isVaultUnlocked) return

        val isSameTrack = isEnginePlayingVaultTrack && _uiState.value.activeVaultTrack?.id == track.id
        if (isSameTrack && _uiState.value.isVaultPlaying && audioEngine.isPreparingOrPlaying) {
            pause()
            return
        }

        if (!vaultStorage.isTrackSourceAccessible(track)) {
            _uiState.value = _uiState.value.copy(
                isVaultPlaying = false,
                vaultUnavailableTrackIds = _uiState.value.vaultUnavailableTrackIds + track.id,
                vaultStatusMessage = "File audio \"${track.title}\" tidak ditemukan, dipindahkan, atau izin penyimpanan dicabut."
            )
            return
        }

        isEnginePlayingVaultTrack = true
        waitingForTrackToEndToSleep = false
        clearSleepFadeTarget(restoreVolume = true)
        loadedVaultCurrentTrackId = track.id
        loadedVaultPositionMs = 0L

        audioEngine.playTrack(track, startPositionMs = 0L, allowSynthFallback = !track.isDeviceFile)

        val queueSource = getActiveVaultQueueTracks().ifEmpty { loadedVaultTracks }
        val isShuffle = _uiState.value.isVaultShuffleEnabled
        if (vaultQueue.playbackSequence.isEmpty() && queueSource.isNotEmpty()) {
            vaultQueue.setupQueue(queueSource, isShuffle, track.id)
        } else {
            if (vaultQueue.isShuffleActive != isShuffle) {
                vaultQueue.setupQueue(queueSource, isShuffle, track.id)
            } else {
                vaultQueue.reconcileTracks(queueSource, track.id)
            }
            vaultQueue.moveToTrack(track.id)
        }

        val queuePos = if (isShuffle) {
            vaultQueue.getOrderBadge(track.id)
        } else {
            val idx = queueSource.indexOfFirst { it.id == track.id }
            if (idx != -1) idx + 1 else 1
        }

        val parsedVaultLyrics = LyricsParser.parse(track.rawLyrics)

        _uiState.value = _uiState.value.copy(
            isPlaying = false,
            isVaultPlaying = true,
            activeVaultTrack = track,
            vaultPositionMs = 0L,
            vaultDurationMs = track.durationMs,
            vaultLyrics = parsedVaultLyrics,
            vaultActiveLyricIndex = LyricsParser.findActiveIndex(parsedVaultLyrics, 0L),
            vaultShuffleOrderMap = vaultQueue.orderIndexMap.toMap(),
            vaultQueuePosition = queuePos,
            vaultTotalQueueCount = queueSource.size
        )

        MusicPlaybackCoordinator.updatePlaybackState(
            context = getApplication(),
            track = track,
            isPlaying = true,
            positionMs = 0L,
            durationMs = track.durationMs,
            isPrivateVault = true
        )
        persistVaultPlaybackStateAsync()
        refreshTrackLyricsAsync(track, isVault = true)
    }

    fun toggleVaultPlayPause() {
        if (!_uiState.value.isVaultUnlocked && !isEnginePlayingVaultTrack) return
        if (isEnginePlayingVaultTrack && _uiState.value.isVaultPlaying) {
            pause()
        } else {
            val target = _uiState.value.activeVaultTrack
                ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
                ?: loadedVaultTracks.firstOrNull()
            if (target != null) {
                if (isEnginePlayingVaultTrack && audioEngine.currentTrack?.id == target.id) {
                    resume()
                } else {
                    playVaultTrack(target, bypassUnlockCheck = !isEnginePlayingVaultTrack)
                }
            }
        }
    }

    fun seekVaultTo(positionMs: Long) {
        if (!isEnginePlayingVaultTrack) return
        audioEngine.seekTo(positionMs)
        loadedVaultPositionMs = positionMs
        val vaultTrack = _uiState.value.activeVaultTrack ?: findLoadedVaultTrack(loadedVaultCurrentTrackId)
        val shouldStopForFade = evaluateSleepFadeForPosition(vaultTrack?.id ?: loadedVaultCurrentTrackId, isVault = true, positionMs = positionMs)
        if (shouldStopForFade) {
            stopAndSleep()
            return
        }
        val activeLyric = LyricsParser.findActiveIndex(_uiState.value.vaultLyrics, positionMs)
        _uiState.value = _uiState.value.copy(
            vaultPositionMs = positionMs,
            vaultActiveLyricIndex = activeLyric,
            effectiveVolumePercent = (audioEngine.effectiveVolume * 100).toInt(),
            currentDecibels = audioEngine.currentDecibels
        )
        MusicPlaybackCoordinator.updatePlaybackState(
            context = getApplication(),
            track = vaultTrack,
            isPlaying = _uiState.value.isVaultPlaying,
            positionMs = positionMs,
            durationMs = _uiState.value.vaultDurationMs,
            isPrivateVault = true
        )
        persistVaultPlaybackStateAsync()
    }

    fun playVaultNext() {
        val tracks = getActiveVaultQueueTracks().ifEmpty { loadedVaultTracks }
        if (tracks.isEmpty()) return
        val isShuffle = _uiState.value.isVaultShuffleEnabled
        val currentId = loadedVaultCurrentTrackId ?: _uiState.value.activeVaultTrack?.id
        if (vaultQueue.playbackSequence.isEmpty() || vaultQueue.isShuffleActive != isShuffle) {
            vaultQueue.setupQueue(tracks, isShuffle, currentId)
        } else {
            vaultQueue.reconcileTracks(tracks, currentId)
        }

        val repeatMode = _uiState.value.repeatMode
        val nextTrack = if (isShuffle) {
            val nextId = vaultQueue.moveToNext(repeatAll = repeatMode != PlaybackRepeatMode.OFF)
            tracks.find { it.id == nextId }
        } else {
            val currentIdx = tracks.indexOfFirst { it.id == currentId }
            if (currentIdx != -1) {
                val nextIdx = currentIdx + 1
                if (nextIdx < tracks.size) tracks[nextIdx]
                else if (repeatMode != PlaybackRepeatMode.OFF) tracks.firstOrNull()
                else null
            } else {
                tracks.firstOrNull()
            }
        }

        if (nextTrack != null) {
            playVaultTrack(nextTrack, bypassUnlockCheck = true)
        } else {
            pause()
            seekVaultTo(0L)
        }
    }

    fun playVaultPrevious() {
        if (_uiState.value.vaultPositionMs > 3000L) {
            seekVaultTo(0L)
            return
        }
        val tracks = getActiveVaultQueueTracks().ifEmpty { loadedVaultTracks }
        if (tracks.isEmpty()) return
        val isShuffle = _uiState.value.isVaultShuffleEnabled
        val currentId = loadedVaultCurrentTrackId ?: _uiState.value.activeVaultTrack?.id
        if (vaultQueue.playbackSequence.isEmpty() || vaultQueue.isShuffleActive != isShuffle) {
            vaultQueue.setupQueue(tracks, isShuffle, currentId)
        } else {
            vaultQueue.reconcileTracks(tracks, currentId)
        }

        val repeatMode = _uiState.value.repeatMode
        val prevTrack = if (isShuffle) {
            val prevId = vaultQueue.moveToPrevious(repeatAll = repeatMode != PlaybackRepeatMode.OFF)
            tracks.find { it.id == prevId }
        } else {
            val currentIdx = tracks.indexOfFirst { it.id == currentId }
            if (currentIdx != -1) {
                val prevIdx = currentIdx - 1
                if (prevIdx >= 0) tracks[prevIdx]
                else if (repeatMode != PlaybackRepeatMode.OFF) tracks.lastOrNull()
                else tracks.firstOrNull()
            } else {
                tracks.firstOrNull()
            }
        }

        if (prevTrack != null) {
            playVaultTrack(prevTrack, bypassUnlockCheck = true)
        }
    }

    fun toggleVaultShuffle(explicitState: Boolean? = null) {
        val newShuffle = explicitState ?: !_uiState.value.isVaultShuffleEnabled
        val tracks = getActiveVaultQueueTracks()
        val currentId = loadedVaultCurrentTrackId ?: _uiState.value.activeVaultTrack?.id
        vaultQueue.setupQueue(tracks, newShuffle, currentId)

        val queuePos = if (newShuffle && currentId != null) {
            vaultQueue.getOrderBadge(currentId)
        } else {
            val idx = tracks.indexOfFirst { it.id == currentId }
            if (idx != -1) idx + 1 else 1
        }

        _uiState.value = _uiState.value.copy(
            isVaultShuffleEnabled = newShuffle,
            vaultShuffleOrderMap = vaultQueue.orderIndexMap.toMap(),
            vaultQueuePosition = queuePos,
            vaultTotalQueueCount = tracks.size
        )
        persistVaultPlaybackStateAsync()
    }

    fun reshuffleVault() {
        val tracks = getActiveVaultQueueTracks()
        if (tracks.isEmpty()) return
        val currentId = loadedVaultCurrentTrackId ?: _uiState.value.activeVaultTrack?.id
        val prevFirstId = vaultQueue.playbackSequence.firstOrNull()
        vaultQueue.reshuffle(tracks, currentId, forceDifferentFromTrackId = prevFirstId)

        _uiState.value = _uiState.value.copy(
            isVaultShuffleEnabled = true,
            vaultShuffleOrderMap = vaultQueue.orderIndexMap.toMap(),
            vaultQueuePosition = if (currentId != null) vaultQueue.getOrderBadge(currentId) else 1,
            vaultTotalQueueCount = tracks.size
        )
        persistVaultPlaybackStateAsync()
    }

    private fun startBackgroundVaultLoudnessAnalysis(tracks: List<Track>) {
        val pending = tracks.filter { !it.loudnessAnalyzed && it.isDeviceFile && !it.uri.isNullOrBlank() }
        if (pending.isEmpty()) return
        backgroundVaultLoudnessJob?.cancel()
        backgroundVaultLoudnessJob = viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>()
            var anyUpdated = false
            for (candidate in pending) {
                if (!isActive) break
                val uriStr = candidate.uri ?: continue
                val result = try {
                    LoudnessAnalyzer.analyzeUriStreaming(
                        context = appContext,
                        uri = android.net.Uri.parse(uriStr),
                        knownDurationMs = candidate.durationMs
                    )
                } catch (_: Throwable) {
                    null
                }
                if (result != null) {
                    anyUpdated = true
                    val updatedTrack = candidate.copy(
                        integratedLufs = result.integratedLufs,
                        truePeakDbtp = result.truePeakDbtp,
                        replayGainDb = result.recommendedReplayGainDb,
                        loudnessAnalyzed = true
                    )
                    withContext(Dispatchers.Main.immediate) {
                        loadedVaultTracks = loadedVaultTracks.map { t ->
                            if (t.id == updatedTrack.id) updatedTrack else t
                        }
                        if (_uiState.value.isVaultUnlocked) {
                            _uiState.value = _uiState.value.copy(vaultTracks = loadedVaultTracks)
                        }
                        if (_uiState.value.activeVaultTrack?.id == updatedTrack.id) {
                            _uiState.value = _uiState.value.copy(activeVaultTrack = updatedTrack)
                            audioEngine.updateCurrentTrackLoudness(updatedTrack)
                        }
                    }
                }
            }
            if (anyUpdated && isActive) {
                vaultStorage.saveVaultTracks(loadedVaultTracks)
            }
        }
    }

    // --- Loudness Normalization / Automatic Volume Leveling ---
    fun toggleLoudnessNormalization(enabled: Boolean) {
        audioEngine.setLoudnessNormalization(enabled, userSettings.value.targetLoudnessLufs)
        _uiState.value = _uiState.value.copy(
            loudnessNormalizationActive = enabled,
            appliedNormalizationGainDb = audioEngine.appliedNormalizationGainDb
        )
        viewModelScope.launch {
            settingsDataStore.updateLoudnessNormalization(enabled, userSettings.value.targetLoudnessLufs)
        }
    }

    fun setTargetLoudnessLufs(targetLufs: Float) {
        audioEngine.setLoudnessNormalization(_uiState.value.loudnessNormalizationActive, targetLufs)
        viewModelScope.launch {
            settingsDataStore.updateLoudnessNormalization(_uiState.value.loudnessNormalizationActive, targetLufs)
        }
    }

    override fun onCleared() {
        val snapshot = buildPlaybackSnapshot()
        CoroutineScope(Dispatchers.IO).launch {
            repository.savePlaybackState(snapshot)
        }
        super.onCleared()
        backgroundIndexJob?.cancel()
        backgroundLoudnessJob?.cancel()
        backgroundVaultLoudnessJob?.cancel()
        audioEngine.stop()
        playbackProgressJob?.cancel()
        sleepTimerJob?.cancel()
        MusicPlaybackCoordinator.stopService(getApplication())
    }
}
