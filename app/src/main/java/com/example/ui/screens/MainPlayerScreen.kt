package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.EqualizerModal
import com.example.ui.components.FullPlayerSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.MinimalistHeader
import com.example.ui.components.PasteLyricsDialog
import com.example.ui.components.PlaylistModal
import com.example.ui.components.SettingsModal
import com.example.ui.components.SleepTimerModal
import com.example.ui.components.SortTracksDialog
import com.example.ui.components.SyncedLyricsView
import com.example.ui.components.TrackCard
import com.example.ui.components.TrackSelectionBar
import com.example.ui.components.VaultAuthDialog
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.RajdhaniFontFamily
import com.example.ui.theme.SportCardSurface
import com.example.ui.theme.SportCyan
import com.example.ui.theme.SportOrange
import com.example.ui.theme.SportRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextWhite
import com.example.ui.viewmodel.MusicPlayerViewModel

@Composable
fun MainPlayerScreen(
    viewModel: MusicPlayerViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val userSettings by viewModel.userSettings.collectAsState()
    val allTracksList by viewModel.allTracks.collectAsState()
    val filteredTracks = remember(
        allTracksList,
        uiState.selectedCategory,
        uiState.searchQuery,
        uiState.selectedPlaylistId,
        uiState.trackSortOption,
        uiState.sortQueueByShuffleOrder,
        uiState.isShuffleEnabled,
        uiState.tabShuffleStates,
        uiState.shuffleOrderMap,
        uiState.shuffleVersion,
        uiState.playlists
    ) {
        viewModel.getFilteredTracks()
    }

    // File Picker for importing audio files directly
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenMultipleDocuments() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                return super.createIntent(context, input).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    )
                }
            }
        }
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAudioFiles(uris)
        }
    }

    // SAF File Picker (ACTION_OPEN_DOCUMENT + persistable permission) for Hidden Music Vault
    val vaultFilePickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenMultipleDocuments() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                return super.createIntent(context, input).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    )
                }
            }
        }
    ) { uris ->
        viewModel.onVaultDocumentPickerResult(uris)
    }

    // File Picker for importing LRC/TXT lyrics directly with persistable permission
    val lyricsFilePickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                return super.createIntent(context, input).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    )
                }
            }
        }
    ) { uri ->
        if (uri == null) {
            viewModel.onVaultDocumentPickerCancelled()
        } else {
            val activeFallbackTrack = if (uiState.isVaultUnlocked && uiState.isVaultScreenOpen) {
                uiState.activeVaultTrack
            } else {
                uiState.currentTrack
            }
            val targetTrack = uiState.trackToImportLyrics ?: activeFallbackTrack
            if (targetTrack != null) {
                viewModel.importLyricsFromUri(targetTrack.id, uri)
            } else {
                viewModel.onVaultDocumentPickerCancelled()
            }
        }
    }

    // SAF Folder Picker (ACTION_OPEN_DOCUMENT_TREE) for auto-matching .lrc files inside user-selected folder
    val lrcFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocumentTree() {
            override fun createIntent(context: Context, input: android.net.Uri?): Intent {
                return super.createIntent(context, input).apply {
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                    )
                }
            }
        }
    ) { treeUri ->
        if (treeUri == null) {
            viewModel.onVaultDocumentPickerCancelled()
        } else {
            viewModel.onLrcFolderSelected(
                treeUri = treeUri,
                forVaultOnly = uiState.isVaultUnlocked && uiState.isVaultScreenOpen
            )
        }
    }

    // SAF Music Folder Picker (ACTION_OPEN_DOCUMENT_TREE) to import audio files & auto-pair matching .lrc files
    val musicFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocumentTree() {
            override fun createIntent(context: Context, input: android.net.Uri?): Intent {
                return super.createIntent(context, input).apply {
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                    )
                }
            }
        }
    ) { treeUri ->
        if (treeUri == null) {
            viewModel.onVaultDocumentPickerCancelled()
        } else {
            viewModel.importMusicFolder(
                treeUri = treeUri,
                forVault = uiState.isVaultUnlocked && uiState.isVaultScreenOpen
            )
        }
    }

    // Permission launcher for scanning device audio
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.scanDeviceAudio()
        }
    }

    fun requestStoragePermissionAndScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            permissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Top Header Bar
                MinimalistHeader(
                    selectedCategory = uiState.selectedCategory,
                    onCategorySelected = { viewModel.selectCategory(it) },
                    searchQuery = uiState.searchQuery,
                    onSearchQueryChanged = { viewModel.setSearchQuery(it) },
                    isShuffleActive = uiState.isShuffleEnabled,
                    onToggleShuffle = { viewModel.toggleShuffle() },
                    onReshuffle = { viewModel.reshuffle() },
                    currentQueuePos = uiState.currentQueuePosition,
                    totalQueueCount = uiState.totalQueueCount,
                    sortByShuffle = uiState.sortQueueByShuffleOrder,
                    onToggleSortByShuffle = { viewModel.toggleSortQueueByShuffle() },
                    isSleepTimerActive = uiState.isSleepTimerActive,
                    sleepTimerSecondsRemaining = uiState.sleepTimerRemainingSeconds,
                    isWaitingForTrackEndToSleep = uiState.isWaitingForTrackEndToSleep,
                    loudnessNormalizationActive = uiState.loudnessNormalizationActive,
                    playlists = uiState.playlists,
                    selectedPlaylistId = uiState.selectedPlaylistId,
                    currentTrackSortOption = uiState.trackSortOption,
                    onOpenSortTracks = { viewModel.setShowSortDialog(true) },
                    onSelectPlaylist = { viewModel.selectPlaylist(it) },
                    onOpenPlaylistModal = { viewModel.setShowPlaylistModal(true) },
                    onCreatePlaylistClick = { viewModel.setShowCreatePlaylistDialog(true) },
                    onOpenSleepTimer = { viewModel.setShowSleepTimerDialog(true) },
                    onOpenEqualizer = { viewModel.setShowEqualizerDialog(true) },
                    onImportMusic = { filePickerLauncher.launch(arrayOf("*/*", "audio/*", "text/*", "application/octet-stream")) },
                    onOpenSettings = { viewModel.setShowSettingsDialog(true) },
                    onLogoTripleTap = { viewModel.onLogoTripleTap() }
                )

                // Track List
                if (filteredTracks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(SportOrange.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (uiState.selectedPlaylistId != null) Icons.AutoMirrored.Filled.QueueMusic else Icons.Default.MusicOff,
                                    contentDescription = null,
                                    tint = SportOrange,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = if (uiState.selectedPlaylistId != null) {
                                    val plName = uiState.playlists.find { it.id == uiState.selectedPlaylistId }?.name ?: "Playlist"
                                    "Playlist \"$plName\" Masih Kosong"
                                } else if (uiState.searchQuery.isNotBlank()) {
                                    "Tidak ada lagu cocok dengan \"${uiState.searchQuery}\""
                                } else {
                                    "Belum Ada Lagu di Perpustakaan"
                                },
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = TextWhite,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (uiState.selectedPlaylistId != null) {
                                    "Impor musik audio langsung ke playlist ini atau tambahkan dari daftar lagu Anda."
                                } else {
                                    "Semua musik bawaan telah dibersihkan. Impor file MP3/WAV/FLAC favoritmu atau pindai penyimpanan perangkat."
                                },
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.sp,
                                color = TextMuted,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { filePickerLauncher.launch(arrayOf("*/*", "audio/*", "text/*", "application/octet-stream")) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SportOrange,
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("empty_state_import_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Impor Lagu",
                                        fontFamily = RajdhaniFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }

                                if (uiState.selectedPlaylistId != null) {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { viewModel.selectPlaylist(null) },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = "Semua Lagu",
                                            fontFamily = RajdhaniFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = TextWhite,
                                            fontSize = 13.sp
                                        )
                                    }
                                } else {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { requestStoragePermissionAndScan() },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("empty_state_scan_btn")
                                    ) {
                                        Text(
                                            text = "Pindai File HP",
                                            fontFamily = RajdhaniFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = TextWhite,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                            if (uiState.selectedPlaylistId == null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { musicFolderPickerLauncher.launch(null) },
                                    border = androidx.compose.foundation.BorderStroke(1.dp, SportOrange.copy(alpha = 0.7f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("empty_state_pick_folder_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FolderOpen,
                                        contentDescription = null,
                                        tint = SportOrange,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Pilih Folder Musik",
                                        fontFamily = RajdhaniFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = SportOrange,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("tracks_lazy_list"),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = 90.dp // Leave room for floating MiniPlayerBar
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "collection_summary_header") {
                            var showCollectionMenu by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (filteredTracks.size == allTracksList.size) {
                                        "KOLEKSI MUSIK • ${allTracksList.size} LAGU"
                                    } else {
                                        "${filteredTracks.size} LAGU • TOTAL ${allTracksList.size} DI KOLEKSI"
                                    },
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 0.8.sp,
                                    color = TextMuted,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            if (uiState.isMainSelectionMode) {
                                                viewModel.clearMainSelection()
                                            } else {
                                                viewModel.enterMainSelectionMode()
                                            }
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("main_enter_selection_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckBoxOutlineBlank,
                                            contentDescription = if (uiState.isMainSelectionMode) "Tutup mode pilih lagu" else "Pilih beberapa lagu",
                                            tint = if (uiState.isMainSelectionMode) SportOrange else TextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { showCollectionMenu = true },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("collection_options_menu_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "Menu koleksi musik",
                                                tint = TextMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    DropdownMenu(
                                        expanded = showCollectionMenu,
                                        onDismissRequest = { showCollectionMenu = false },
                                        containerColor = SportCardSurface
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Pilih Folder Musik (.MP3 & .LRC)",
                                                    fontFamily = OutfitFontFamily,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 13.sp,
                                                    color = SportOrange
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.FolderOpen,
                                                    contentDescription = "Pilih Folder Musik",
                                                    tint = SportOrange
                                                )
                                            },
                                            onClick = {
                                                showCollectionMenu = false
                                                musicFolderPickerLauncher.launch(null)
                                            },
                                            modifier = Modifier.testTag("menu_pick_music_folder_btn")
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Muat Lirik .LRC dari Folder",
                                                    fontFamily = OutfitFontFamily,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 13.sp,
                                                    color = TextWhite
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.FolderOpen,
                                                    contentDescription = "Muat Lirik .LRC dari Folder",
                                                    tint = TextWhite
                                                )
                                            },
                                            onClick = {
                                                showCollectionMenu = false
                                                lrcFolderPickerLauncher.launch(null)
                                            },
                                            modifier = Modifier.testTag("menu_sync_lrc_folder_btn")
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Hapus Semua Lagu (${allTracksList.size})",
                                                    fontFamily = OutfitFontFamily,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 13.sp,
                                                    color = SportRed
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteSweep,
                                                    contentDescription = "Hapus Semua Lagu",
                                                    tint = SportRed
                                                )
                                            },
                                            onClick = {
                                                showCollectionMenu = false
                                                viewModel.promptDeleteAllTracks()
                                            },
                                            modifier = Modifier.testTag("delete_all_tracks_menu_item")
                                        )
                                    }
                                }
                                }
                            }
                            if (uiState.isMainSelectionMode) {
                                val visibleSelectedCount = filteredTracks.count { it.id in uiState.selectedMainTrackIds }
                                val allVisibleSelected = filteredTracks.isNotEmpty() && visibleSelectedCount == filteredTracks.size
                                TrackSelectionBar(
                                    selectedCount = uiState.selectedMainTrackIds.size,
                                    totalVisibleCount = filteredTracks.size,
                                    isAllSelected = allVisibleSelected,
                                    tagPrefix = "main",
                                    onSelectAllToggle = { viewModel.selectAllVisibleMainTracks() },
                                    onClearSelection = { viewModel.clearMainSelection() },
                                    onDeleteSelected = { viewModel.promptDeleteSelectedMainTracks() },
                                    deleteContentDescription = "Hapus lagu terpilih dari daftar",
                                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                                )
                            }
                        }

                        itemsIndexed(filteredTracks, key = { _, track -> track.id }) { index, track ->
                            val orderNum = if (uiState.isShuffleEnabled) {
                                uiState.shuffleOrderMap[track.id] ?: (index + 1)
                            } else {
                                index + 1
                            }
                            val isPlaying = uiState.isPlaying && uiState.currentTrack?.id == track.id

                            TrackCard(
                                track = track,
                                orderNumber = orderNum,
                                isShuffleActive = uiState.isShuffleEnabled,
                                isCurrentlyPlaying = isPlaying,
                                onTrackClick = { viewModel.playTrack(track) },
                                isFavorite = viewModel.isTrackFavorite(track.id),
                                onFavoriteToggle = { viewModel.toggleFavoriteTrack(track.id) },
                                onAddToPlaylistClick = { viewModel.promptAddToPlaylist(track) },
                                onDeleteClick = { viewModel.promptDeleteTrack(track) },
                                isSelectionMode = uiState.isMainSelectionMode,
                                isSelected = track.id in uiState.selectedMainTrackIds,
                                onSelectionToggle = { viewModel.toggleMainTrackSelection(track.id) }
                            )
                        }
                    }
                }
            }

            // Docked MiniPlayerBar at bottom
            if (uiState.currentTrack != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    MiniPlayerBar(
                        currentTrack = uiState.currentTrack,
                        isPlaying = uiState.isPlaying,
                        currentPositionMs = uiState.currentPositionMs,
                        durationMs = uiState.durationMs,
                        orderBadge = uiState.currentQueuePosition,
                        isShuffleActive = uiState.isShuffleEnabled,
                        isSleepTimerActive = uiState.isSleepTimerActive,
                        sleepTimerSecondsRemaining = uiState.sleepTimerRemainingSeconds,
                        isWaitingForTrackEndToSleep = uiState.isWaitingForTrackEndToSleep,
                        currentDecibels = uiState.currentDecibels,
                        isFavorite = uiState.currentTrack?.let { viewModel.isTrackFavorite(it.id) } ?: false,
                        onFavoriteToggle = {
                            uiState.currentTrack?.let { viewModel.toggleFavoriteTrack(it.id) }
                        },
                        onTogglePlayPause = { viewModel.togglePlayPause() },
                        onPlayNext = { viewModel.playNext() },
                        onBarClick = { viewModel.openFullPlayer() }
                    )
                }
            }

            // Hidden Music Vault Overlay (Rendered ONLY after biometric/PIN unlock)
            AnimatedVisibility(
                visible = uiState.isVaultUnlocked && uiState.isVaultScreenOpen,
                enter = slideInVertically(initialOffsetY = { it / 6 }),
                exit = slideOutVertically(targetOffsetY = { it / 6 })
            ) {
                VaultScreen(
                    vaultTracks = uiState.vaultTracks,
                    favoriteTrackIds = uiState.vaultFavoriteTrackIds,
                    isFavoritesFilterActive = uiState.isVaultFavoritesFilterActive,
                    unavailableTrackIds = uiState.vaultUnavailableTrackIds,
                    activeTrack = uiState.activeVaultTrack,
                    isPlaying = uiState.isVaultPlaying,
                    positionMs = uiState.vaultPositionMs,
                    durationMs = uiState.vaultDurationMs,
                    isShuffleEnabled = uiState.isVaultShuffleEnabled,
                    shuffleOrderMap = uiState.vaultShuffleOrderMap,
                    queuePosition = uiState.vaultQueuePosition,
                    totalQueueCount = uiState.vaultTotalQueueCount,
                    isSleepTimerActive = uiState.isSleepTimerActive,
                    sleepTimerRemainingSeconds = uiState.sleepTimerRemainingSeconds,
                    isWaitingForTrackEndToSleep = uiState.isWaitingForTrackEndToSleep,
                    currentDecibels = uiState.currentDecibels,
                    audioProfileMode = uiState.audioProfileMode,
                    loudnessNormalizationActive = uiState.loudnessNormalizationActive,
                    mainLibraryTracks = allTracksList,
                    vaultStatusMessage = uiState.vaultStatusMessage,
                    folderPermissionWarning = uiState.folderPermissionWarning,
                    onClearStatusMessage = { viewModel.clearVaultStatusMessage() },
                    onAddFromStorage = {
                        viewModel.beginVaultDocumentPicker()
                        vaultFilePickerLauncher.launch(arrayOf("audio/*", "*/*"))
                    },
                    onPickMusicFolder = {
                        viewModel.beginVaultDocumentPicker()
                        musicFolderPickerLauncher.launch(null)
                    },
                    onMoveFromMainLibrary = { track ->
                        viewModel.addTrackToVaultFromMainLibrary(track)
                    },
                    onRemoveFromVault = { trackId ->
                        viewModel.removeTrackFromVault(trackId)
                    },
                    onToggleFavorite = { trackId ->
                        viewModel.toggleVaultFavorite(trackId)
                    },
                    onSelectFavoritesFilter = { onlyFavorites ->
                        viewModel.setVaultFavoritesFilter(onlyFavorites)
                    },
                    sortOption = uiState.vaultSortOption,
                    isSelectionMode = uiState.isVaultSelectionMode,
                    selectedTrackIds = uiState.selectedVaultTrackIds,
                    showDeleteSelectedDialog = uiState.showDeleteSelectedVaultDialog,
                    onOpenSort = { viewModel.setShowVaultSortDialog(true) },
                    onEnterSelectionMode = { viewModel.enterVaultSelectionMode() },
                    onToggleTrackSelection = { id -> viewModel.toggleVaultTrackSelection(id) },
                    onSelectAllToggle = { viewModel.selectAllVisibleVaultTracks() },
                    onClearSelection = { viewModel.clearVaultSelection() },
                    onDeleteSelectedClick = { viewModel.promptDeleteSelectedVaultTracks() },
                    onConfirmDeleteSelected = { viewModel.confirmDeleteSelectedVaultTracks() },
                    onCancelDeleteSelected = { viewModel.cancelDeleteSelectedVaultTracks() },
                    onSyncLrcFolder = {
                        viewModel.beginVaultDocumentPicker()
                        lrcFolderPickerLauncher.launch(null)
                    },
                    onPlayTrack = { track ->
                        viewModel.playVaultTrack(track)
                    },
                    onTogglePlayPause = { viewModel.toggleVaultPlayPause() },
                    onPlayNext = { viewModel.playVaultNext() },
                    onPlayPrevious = { viewModel.playVaultPrevious() },
                    onSeekTo = { pos -> viewModel.seekVaultTo(pos) },
                    onToggleShuffle = { viewModel.toggleVaultShuffle() },
                    onReshuffle = { viewModel.reshuffleVault() },
                    onOpenSleepTimer = { viewModel.setShowSleepTimerDialog(true) },
                    onOpenAudioSettings = { viewModel.setShowEqualizerDialog(true) },
                    onOpenFullPlayer = { viewModel.openFullPlayer() },
                    onLockVault = { viewModel.lockVault() }
                )
            }

            val isViewingVault = uiState.isVaultUnlocked && uiState.isVaultScreenOpen
            val activePlayerTrack = if (isViewingVault) uiState.activeVaultTrack else uiState.currentTrack
            val activePlayerPlaying = if (isViewingVault) uiState.isVaultPlaying else uiState.isPlaying
            val activePlayerPositionMs = if (isViewingVault) uiState.vaultPositionMs else uiState.currentPositionMs
            val activePlayerDurationMs = if (isViewingVault) uiState.vaultDurationMs else uiState.durationMs
            val activePlayerQueuePos = if (isViewingVault) uiState.vaultQueuePosition else uiState.currentQueuePosition
            val activePlayerTotalQueue = if (isViewingVault) uiState.vaultTotalQueueCount else uiState.totalQueueCount
            val activePlayerShuffle = if (isViewingVault) uiState.isVaultShuffleEnabled else uiState.isShuffleEnabled

            // Single Main Full Player Modal Screen (shared across Main Library and Vault)
            AnimatedVisibility(
                visible = uiState.isFullPlayerOpen,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                FullPlayerSheet(
                    track = activePlayerTrack,
                    isPlaying = activePlayerPlaying,
                    currentPositionMs = activePlayerPositionMs,
                    durationMs = activePlayerDurationMs,
                    orderBadge = activePlayerQueuePos,
                    totalQueueCount = activePlayerTotalQueue,
                    isShuffleActive = activePlayerShuffle,
                    repeatMode = uiState.repeatMode,
                    currentDecibels = uiState.currentDecibels,
                    isSleepTimerActive = uiState.isSleepTimerActive,
                    sleepTimerRemainingSeconds = uiState.sleepTimerRemainingSeconds,
                    isWaitingForTrackEndToSleep = uiState.isWaitingForTrackEndToSleep,
                    loudnessNormalizationActive = uiState.loudnessNormalizationActive,
                    appliedGainDb = uiState.appliedNormalizationGainDb,
                    audioProfileMode = uiState.audioProfileMode,
                    truePeakLimiterEnabled = uiState.truePeakLimiterEnabled,
                    currentLyrics = if (isViewingVault) uiState.vaultLyrics else uiState.currentLyrics,
                    activeLyricIndex = if (isViewingVault) uiState.vaultActiveLyricIndex else uiState.activeLyricIndex,
                    onTogglePlayPause = {
                        if (isViewingVault) viewModel.toggleVaultPlayPause() else viewModel.togglePlayPause()
                    },
                    onPlayNext = {
                        if (isViewingVault) viewModel.playVaultNext() else viewModel.playNext()
                    },
                    onPlayPrevious = {
                        if (isViewingVault) viewModel.playVaultPrevious() else viewModel.playPrevious()
                    },
                    onSeekTo = { pos ->
                        if (isViewingVault) viewModel.seekVaultTo(pos) else viewModel.seekTo(pos)
                    },
                    onToggleShuffle = {
                        if (isViewingVault) viewModel.toggleVaultShuffle() else viewModel.toggleShuffle()
                    },
                    onReshuffle = {
                        if (isViewingVault) viewModel.reshuffleVault() else viewModel.reshuffle()
                    },
                    onCycleRepeat = { viewModel.cycleRepeatMode() },
                    onOpenSleepTimer = { viewModel.setShowSleepTimerDialog(true) },
                    onOpenEqualizer = { viewModel.setShowEqualizerDialog(true) },
                    onOpenLyrics = { viewModel.setShowLyricsFullScreen(true) },
                    onImportLyrics = {
                        activePlayerTrack?.let {
                            viewModel.promptImportLyrics(it)
                            if (isViewingVault) {
                                viewModel.beginVaultDocumentPicker()
                            }
                            lyricsFilePickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                        }
                    },
                    onPickLyricsFolder = {
                        if (isViewingVault) {
                            viewModel.beginVaultDocumentPicker()
                        }
                        lrcFolderPickerLauncher.launch(null)
                    },
                    onPasteLyrics = {
                        activePlayerTrack?.let {
                            viewModel.promptImportLyrics(it)
                            viewModel.setShowPasteLyricsDialog(true)
                        }
                    },
                    folderPermissionWarning = uiState.folderPermissionWarning,
                    isFavorite = if (isViewingVault) {
                        activePlayerTrack?.id in uiState.vaultFavoriteTrackIds
                    } else {
                        activePlayerTrack?.let { viewModel.isTrackFavorite(it.id) } ?: false
                    },
                    onToggleFavorite = {
                        activePlayerTrack?.let {
                            if (isViewingVault) viewModel.toggleVaultFavorite(it.id)
                            else viewModel.toggleFavoriteTrack(it.id)
                        }
                    },
                    onClose = { viewModel.closeFullPlayer() }
                )
            }

            // Full Lyrics View
            AnimatedVisibility(
                visible = uiState.showLyricsFullScreen && activePlayerTrack != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                activePlayerTrack?.let { currentTrack ->
                    SyncedLyricsView(
                        track = currentTrack,
                        lyrics = if (isViewingVault) uiState.vaultLyrics else uiState.currentLyrics,
                        activeLyricIndex = if (isViewingVault) uiState.vaultActiveLyricIndex else uiState.activeLyricIndex,
                        onSeekTo = { pos ->
                            if (isViewingVault) viewModel.seekVaultTo(pos) else viewModel.seekTo(pos)
                        },
                        onClose = { viewModel.setShowLyricsFullScreen(false) },
                        onImportLyrics = {
                            viewModel.promptImportLyrics(currentTrack)
                            if (isViewingVault) {
                                viewModel.beginVaultDocumentPicker()
                            }
                            lyricsFilePickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                        },
                        onPickLyricsFolder = {
                            if (isViewingVault) {
                                viewModel.beginVaultDocumentPicker()
                            }
                            lrcFolderPickerLauncher.launch(null)
                        },
                        onPasteLyrics = {
                            viewModel.promptImportLyrics(currentTrack)
                            viewModel.setShowPasteLyricsDialog(true)
                        },
                        folderPermissionWarning = uiState.folderPermissionWarning
                    )
                }
            }

            // Hardware Back Button Handling (placed after VaultScreen so FullPlayer/Lyrics close before Vault locks)
            BackHandler(enabled = uiState.isFullPlayerOpen || uiState.showLyricsFullScreen) {
                if (uiState.showLyricsFullScreen) {
                    viewModel.setShowLyricsFullScreen(false)
                } else if (uiState.isFullPlayerOpen) {
                    viewModel.closeFullPlayer()
                }
            }
        }

        // Hidden Music Vault Biometric / PIN Auth Dialog
        if (uiState.showVaultAuthDialog) {
            VaultAuthDialog(
                isPinConfigured = uiState.isVaultPinConfigured,
                authError = uiState.vaultAuthError,
                onBiometricSucceeded = { viewModel.onVaultBiometricSucceeded() },
                onSetupPin = { pin, confirm -> viewModel.setupVaultPin(pin, confirm) },
                onVerifyPin = { pin -> viewModel.verifyVaultPin(pin) },
                onCancel = { viewModel.onVaultAuthCancelled() }
            )
        }

        // Dialogs
        if (uiState.showSleepTimerDialog) {
            SleepTimerModal(
                currentSettings = userSettings,
                isTimerActive = uiState.isSleepTimerActive,
                remainingSeconds = uiState.sleepTimerRemainingSeconds,
                currentDecibels = uiState.currentDecibels,
                onStartTimer = { mins, finishSong, fadeVolume, fadeDuration ->
                    viewModel.startSleepTimer(mins, finishSong, fadeVolume, fadeDuration)
                },
                onCancelTimer = { viewModel.cancelSleepTimer() },
                onUpdateHearingProtection = { enabled, maxVol, targetDb ->
                    viewModel.updateHearingProtection(enabled, maxVol, targetDb)
                },
                onExtendTimer = { extraMinutes ->
                    viewModel.extendSleepTimer(extraMinutes)
                },
                onDismiss = { viewModel.setShowSleepTimerDialog(false) }
            )
        }

        if (uiState.showEqualizerDialog) {
            EqualizerModal(
                currentSettings = userSettings,
                loudnessNormalizationActive = uiState.loudnessNormalizationActive,
                targetLoudnessLufs = userSettings.targetLoudnessLufs,
                appliedGainDb = uiState.appliedNormalizationGainDb,
                onApplyPreset = { preset, bassBoost ->
                    viewModel.setEqualizerPreset(preset, bassBoost)
                },
                onToggleHiRes = { viewModel.toggleHiResEngine(it) },
                onToggleLoudnessNormalization = { viewModel.toggleLoudnessNormalization(it) },
                onSetTargetLoudness = { viewModel.setTargetLoudnessLufs(it) },
                onSelectAudioProfile = { viewModel.setAudioProfileMode(it) },
                onToggleVocalClarity = { viewModel.toggleVocalClarity(it) },
                onToggleDynamicControl = { viewModel.toggleDynamicControl(it) },
                onToggleTruePeakLimiter = { viewModel.toggleTruePeakLimiter(it) },
                onDismiss = { viewModel.setShowEqualizerDialog(false) }
            )
        }

        if (uiState.showSettingsDialog) {
            SettingsModal(
                userSettings = userSettings,
                isScanningDevice = uiState.isScanningDevice,
                totalTracksCount = allTracksList.size,
                onScanDevice = { requestStoragePermissionAndScan() },
                onPickLyricsFolder = { musicFolderPickerLauncher.launch(null) },
                grantedMusicFolders = uiState.grantedMusicFolders,
                folderPermissionWarning = uiState.folderPermissionWarning,
                onPromptDeleteAllTracks = { viewModel.promptDeleteAllTracks() },
                onDismiss = { viewModel.setShowSettingsDialog(false) }
            )
        }

        // Delete Track Confirmation Dialog
        if (uiState.trackToDelete != null) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.cancelDeleteTrack() },
                title = {
                    Text(
                        text = "Hapus Lagu?",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = TextWhite
                    )
                },
                text = {
                    Text(
                        text = "Hapus \"${uiState.trackToDelete?.title}\" oleh ${uiState.trackToDelete?.artist} dari daftar putar?",
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.sp,
                        color = TextMuted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.confirmDeleteTrack() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = com.example.ui.theme.SportRed,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Hapus", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.cancelDeleteTrack() },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Batal", fontFamily = RajdhaniFontFamily, color = TextWhite)
                    }
                },
                containerColor = com.example.ui.theme.SportCardSurface,
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Delete Selected Main Tracks Confirmation Dialog
        if (uiState.showDeleteSelectedMainDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.cancelDeleteSelectedMainTracks() },
                modifier = Modifier.testTag("main_confirm_delete_selected_dialog"),
                title = {
                    Text(
                        text = "Hapus ${uiState.selectedMainTrackIds.size} Lagu dari Daftar?",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = TextWhite
                    )
                },
                text = {
                    Text(
                        text = "Tindakan ini hanya menghapus lagu yang dipilih dari daftar putar PlayLish Ride Mode. File audio asli dan lirik di penyimpanan perangkat Anda tetap aman dan tidak dihapus.",
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.sp,
                        color = TextMuted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.confirmDeleteSelectedMainTracks() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SportRed,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("main_confirm_delete_selected_btn")
                    ) {
                        Text("Hapus", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.cancelDeleteSelectedMainTracks() },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("main_cancel_delete_selected_btn")
                    ) {
                        Text("Batal", fontFamily = RajdhaniFontFamily, color = TextWhite)
                    }
                },
                containerColor = SportCardSurface,
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Delete All Tracks Confirmation Dialog
        if (uiState.showDeleteAllTracksDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.cancelDeleteAllTracks() },
                modifier = Modifier.testTag("confirm_delete_all_dialog"),
                title = {
                    Text(
                        text = "Hapus Semua Lagu?",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = TextWhite
                    )
                },
                text = {
                    Text(
                        text = "Tindakan ini hanya menghapus seluruh daftar lagu (${allTracksList.size} lagu) dari koleksi internal PlayLish Ride Mode. File audio asli (MP3/WAV/FLAC), gambar cover, dan lirik (.lrc) di penyimpanan HP tetap aman dan dapat dipindai atau diimpor kembali kapan saja.",
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.sp,
                        color = TextMuted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.confirmDeleteAllTracks() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SportRed,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("confirm_delete_all_btn")
                    ) {
                        Text("Hapus Semua", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.cancelDeleteAllTracks() },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("cancel_delete_all_btn")
                    ) {
                        Text("Batal", fontFamily = RajdhaniFontFamily, color = TextWhite)
                    }
                },
                containerColor = SportCardSurface,
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Import Status Alert Dialog
        if (uiState.importStatusMessage != null) {
            val statusText = uiState.importStatusMessage ?: ""
            val isDuplicateNotice = statusText.startsWith("Tidak ada lagu baru") ||
                statusText.startsWith("Lagu yang identik")
            val isNoFilesNotice = statusText.startsWith("Tidak ditemukan")
            val isCollectionClearedNotice = statusText.startsWith("Semua lagu berhasil dihapus")
            val isFolderPermissionNotice = statusText.contains("dicabut") ||
                statusText.contains("tidak lagi tersedia") ||
                statusText.contains("tidak dapat diakses") ||
                statusText.contains("tidak ditemukan")
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.clearImportStatusMessage() },
                title = {
                    Text(
                        text = when {
                            isFolderPermissionNotice -> "Izin Folder Musik"
                            isCollectionClearedNotice -> "Koleksi Dikosongkan"
                            isDuplicateNotice -> "Lagu Duplikat Terdeteksi"
                            isNoFilesNotice -> "Info Pemindaian"
                            else -> "Impor Lagu Berhasil"
                        },
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isFolderPermissionNotice -> SportOrange
                            isCollectionClearedNotice -> SportOrange
                            isDuplicateNotice -> SportOrange
                            isNoFilesNotice -> SportCyan
                            else -> com.example.ui.theme.SportLime
                        }
                    )
                },
                text = {
                    Text(
                        text = uiState.importStatusMessage ?: "",
                        fontFamily = OutfitFontFamily,
                        color = TextWhite
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.clearImportStatusMessage() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SportOrange,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("OK", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                    }
                },
                containerColor = com.example.ui.theme.SportCardSurface,
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Playlist Overview Modal
        if (uiState.showPlaylistModal) {
            val allTracksList by viewModel.allTracks.collectAsState()
            PlaylistModal(
                playlists = viewModel.getSortedPlaylists(),
                selectedPlaylistId = uiState.selectedPlaylistId,
                totalAllTracksCount = allTracksList.size,
                playlistSortOption = uiState.playlistSortOption,
                onPlaylistSortOptionChanged = { viewModel.setPlaylistSortOption(it) },
                onSelectPlaylist = { viewModel.selectPlaylist(it) },
                onCreatePlaylistClick = {
                    viewModel.setShowPlaylistModal(false)
                    viewModel.setShowCreatePlaylistDialog(true)
                },
                onPromptDeletePlaylist = { viewModel.promptDeletePlaylist(it) },
                onDismiss = { viewModel.setShowPlaylistModal(false) }
            )
        }

        // Sort Tracks Dialog (reused for both Normal Mode & Hidden Music Vault)
        if (uiState.showSortDialog) {
            SortTracksDialog(
                currentSortOption = uiState.trackSortOption,
                onSortOptionSelected = { viewModel.setTrackSortOption(it) },
                onDismiss = { viewModel.setShowSortDialog(false) }
            )
        }
        if (uiState.showVaultSortDialog) {
            SortTracksDialog(
                currentSortOption = uiState.vaultSortOption,
                onSortOptionSelected = { viewModel.setVaultSortOption(it) },
                onDismiss = { viewModel.setShowVaultSortDialog(false) }
            )
        }

        // Delete Playlist Confirmation Dialog
        if (uiState.playlistToDelete != null) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.cancelDeletePlaylist() },
                title = {
                    Text(
                        text = "Hapus Playlist?",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = TextWhite
                    )
                },
                text = {
                    Text(
                        text = "Apakah Anda yakin ingin menghapus playlist \"${uiState.playlistToDelete?.name}\"? Lagu-lagu di dalamnya tetap aman di perpustakaan musik Anda.",
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.sp,
                        color = TextMuted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.confirmDeletePlaylist() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = com.example.ui.theme.SportRed,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Hapus", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.cancelDeletePlaylist() },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Batal", fontFamily = RajdhaniFontFamily, color = TextWhite)
                    }
                },
                containerColor = com.example.ui.theme.SportCardSurface,
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Create Playlist Dialog
        if (uiState.showCreatePlaylistDialog) {
            CreatePlaylistDialog(
                onConfirm = { name, desc ->
                    viewModel.createPlaylist(name, desc)
                },
                onDismiss = { viewModel.setShowCreatePlaylistDialog(false) }
            )
        }

        // Add Track To Playlist Dialog
        uiState.trackToAddToPlaylist?.let { track ->
            AddToPlaylistDialog(
                track = track,
                playlists = uiState.playlists,
                onAddToPlaylist = { playlistId ->
                    viewModel.addTrackToPlaylist(track.id, playlistId)
                },
                onRemoveFromPlaylist = { playlistId ->
                    viewModel.removeTrackFromPlaylist(track.id, playlistId)
                },
                onCreateNewPlaylist = {
                    viewModel.cancelAddToPlaylist()
                    viewModel.setShowCreatePlaylistDialog(true)
                },
                onDismiss = { viewModel.cancelAddToPlaylist() }
            )
        }

        // Paste / Edit Lyrics Dialog
        if (uiState.showPasteLyricsDialog) {
            val fallbackTrack = if (uiState.isVaultUnlocked && uiState.isVaultScreenOpen) {
                uiState.activeVaultTrack
            } else {
                uiState.currentTrack
            }
            val targetTrack = uiState.trackToImportLyrics ?: fallbackTrack
            if (targetTrack != null) {
                PasteLyricsDialog(
                    track = targetTrack,
                    onSaveLyrics = { rawText ->
                        viewModel.updateTrackLyrics(targetTrack.id, rawText)
                        viewModel.setShowPasteLyricsDialog(false)
                        viewModel.cancelImportLyrics()
                    },
                    onDismiss = {
                        viewModel.setShowPasteLyricsDialog(false)
                        viewModel.cancelImportLyrics()
                    }
                )
            }
        }
    }
}
