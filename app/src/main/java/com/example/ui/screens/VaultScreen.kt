package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.data.model.TrackSortOption
import com.example.data.model.sortTracksList
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.PlayLishBrandLogo
import com.example.ui.components.PlayLishLogoVariant
import com.example.ui.components.TrackSelectionBar
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.RajdhaniFontFamily
import com.example.ui.theme.SportCardBorder
import com.example.ui.theme.SportCardSurface
import com.example.ui.theme.SportCardSurfaceVariant
import com.example.ui.theme.SportLime
import com.example.ui.theme.SportOrange
import com.example.ui.theme.SportOrangeDim
import com.example.ui.theme.SportRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextWhite

@Composable
fun VaultScreen(
    vaultTracks: List<Track>,
    favoriteTrackIds: Set<String> = emptySet(),
    isFavoritesFilterActive: Boolean = false,
    unavailableTrackIds: Set<String>,
    activeTrack: Track?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    isShuffleEnabled: Boolean,
    shuffleOrderMap: Map<String, Int>,
    queuePosition: Int,
    totalQueueCount: Int,
    isSleepTimerActive: Boolean,
    sleepTimerRemainingSeconds: Long,
    isWaitingForTrackEndToSleep: Boolean = false,
    currentDecibels: Float = 0.0f,
    audioProfileMode: AudioProfileMode,
    loudnessNormalizationActive: Boolean,
    mainLibraryTracks: List<Track>,
    vaultStatusMessage: String?,
    folderPermissionWarning: String? = null,
    onClearStatusMessage: () -> Unit,
    onAddFromStorage: () -> Unit,
    onPickMusicFolder: () -> Unit = {},
    onMoveFromMainLibrary: (Track) -> Unit,
    onRemoveFromVault: (String) -> Unit,
    onToggleFavorite: (String) -> Unit = {},
    onSelectFavoritesFilter: (Boolean) -> Unit = {},
    sortOption: TrackSortOption = TrackSortOption.DEFAULT,
    isSelectionMode: Boolean = false,
    selectedTrackIds: Set<String> = emptySet(),
    showDeleteSelectedDialog: Boolean = false,
    onOpenSort: () -> Unit = {},
    onEnterSelectionMode: () -> Unit = {},
    onToggleTrackSelection: (String) -> Unit = {},
    onSelectAllToggle: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onDeleteSelectedClick: () -> Unit = {},
    onConfirmDeleteSelected: () -> Unit = {},
    onCancelDeleteSelected: () -> Unit = {},
    onSyncLrcFolder: () -> Unit = {},
    onPlayTrack: (Track) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onReshuffle: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onOpenFullPlayer: () -> Unit = {},
    onLockVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddMenuDialog by remember { mutableStateOf(false) }
    var showMoveFromLibraryDialog by remember { mutableStateOf(false) }
    val displayedTracks = remember(
        vaultTracks,
        favoriteTrackIds,
        isFavoritesFilterActive,
        sortOption,
        isShuffleEnabled,
        shuffleOrderMap
    ) {
        val base = if (isFavoritesFilterActive) {
            vaultTracks.filter { it.id in favoriteTrackIds }
        } else {
            vaultTracks
        }
        sortTracksList(
            tracks = base,
            sortOption = sortOption,
            isShuffleEnabled = isShuffleEnabled,
            shuffleOrderMap = shuffleOrderMap
        )
    }
    val visibleSelectedCount = remember(displayedTracks, selectedTrackIds) {
        displayedTracks.count { it.id in selectedTrackIds }
    }
    val isAllVisibleSelected = displayedTracks.isNotEmpty() && visibleSelectedCount == displayedTracks.size

    BackHandler(onBack = onLockVault)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("vault_screen")
    ) {
        // Minimalist Vault Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onLockVault,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vault_lock_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kunci dan Keluar Vault",
                        tint = TextWhite
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                PlayLishBrandLogo(
                    variant = PlayLishLogoVariant.ROUNDED_ICON,
                    iconSize = 28.dp,
                    iconModifier = Modifier.testTag("vault_brand_logo")
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = SportOrange,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "HIDDEN MUSIC VAULT",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            letterSpacing = 0.8.sp,
                            color = TextWhite,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "${audioProfileMode.displayName} • Terkunci otomatis saat keluar",
                        fontFamily = OutfitFontFamily,
                        fontSize = 11.sp,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onOpenSleepTimer,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vault_sleep_timer_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Bedtime,
                        contentDescription = "Sleep Timer",
                        tint = if (isSleepTimerActive) SportOrange else TextMuted
                    )
                }

                IconButton(
                    onClick = onOpenAudioSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vault_audio_settings_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Equalizer,
                        contentDescription = "Pengaturan Audio",
                        tint = TextWhite
                    )
                }

                IconButton(
                    onClick = { showAddMenuDialog = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vault_add_track_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Tambah Lagu ke Vault",
                        tint = SportOrange
                    )
                }
            }
        }

        // Vault Queue & Shuffle Strip
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SportCardSurface,
            border = BorderStroke(1.dp, SportCardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onToggleShuffle)
                        .testTag("vault_shuffle_btn")
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (isShuffleEnabled) SportOrange else SportCardBorder),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Shuffle Vault",
                            tint = if (isShuffleEnabled) Color.Black else TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (isShuffleEnabled) "SHUFFLE VAULT AKTIF" else "URUTAN VAULT",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (isShuffleEnabled) SportOrange else TextWhite
                        )
                        Text(
                            text = if (totalQueueCount > 0) "Trek #$queuePosition dari $totalQueueCount" else "Vault kosong",
                            fontFamily = OutfitFontFamily,
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (loudnessNormalizationActive) {
                        Text(
                            text = "R128",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = SportLime,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(SportLime.copy(alpha = 0.14f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }

                    if (isShuffleEnabled && totalQueueCount > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SportOrangeDim)
                                .clickable(onClick = onReshuffle)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("vault_reshuffle_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Acak Ulang Vault",
                                tint = SportOrange,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Acak Ulang",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = SportOrange
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Isolated Vault Playlist Tabs: Semua vs Favorit
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !isFavoritesFilterActive,
                onClick = { onSelectFavoritesFilter(false) },
                label = {
                    Text(
                        text = "Semua (${vaultTracks.size})",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = if (!isFavoritesFilterActive) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SportOrange,
                    selectedLabelColor = Color.Black,
                    containerColor = SportCardSurface,
                    labelColor = TextMuted
                ),
                border = FilterChipDefaults.filterChipBorder(
                    borderColor = if (!isFavoritesFilterActive) SportOrange else SportCardBorder,
                    selectedBorderColor = SportOrange,
                    enabled = true,
                    selected = !isFavoritesFilterActive
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.testTag("vault_tab_all")
            )

            FilterChip(
                selected = isFavoritesFilterActive,
                onClick = { onSelectFavoritesFilter(true) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = if (isFavoritesFilterActive) Color.Black else SportRed,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = {
                    Text(
                        text = "Favorit (${favoriteTrackIds.size})",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = if (isFavoritesFilterActive) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SportOrange,
                    selectedLabelColor = Color.Black,
                    containerColor = SportCardSurface,
                    labelColor = TextWhite
                ),
                border = FilterChipDefaults.filterChipBorder(
                    borderColor = if (isFavoritesFilterActive) SportOrange else SportCardBorder,
                    selectedBorderColor = SportOrange,
                    enabled = true,
                    selected = isFavoritesFilterActive
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.testTag("vault_tab_favorites")
            )

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = onOpenSort,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("vault_sort_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = "Urutkan lagu Vault",
                    tint = if (sortOption != TrackSortOption.DEFAULT) SportOrange else TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = {
                    if (isSelectionMode) onClearSelection() else onEnterSelectionMode()
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("vault_enter_selection_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.CheckBoxOutlineBlank,
                    contentDescription = if (isSelectionMode) "Tutup mode pilih Vault" else "Pilih beberapa lagu Vault",
                    tint = if (isSelectionMode) SportOrange else TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (isSelectionMode) {
            TrackSelectionBar(
                selectedCount = selectedTrackIds.size,
                totalVisibleCount = displayedTracks.size,
                isAllSelected = isAllVisibleSelected,
                tagPrefix = "vault",
                onSelectAllToggle = onSelectAllToggle,
                onClearSelection = onClearSelection,
                onDeleteSelected = onDeleteSelectedClick,
                deleteContentDescription = "Keluarkan lagu terpilih dari Vault",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (folderPermissionWarning != null) {
            Surface(
                onClick = onPickMusicFolder,
                shape = RoundedCornerShape(10.dp),
                color = SportOrangeDim,
                border = BorderStroke(1.dp, SportOrange.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("vault_folder_warning_banner")
            ) {
                Text(
                    text = folderPermissionWarning,
                    fontFamily = OutfitFontFamily,
                    fontSize = 11.sp,
                    color = SportOrange,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Secret Track List
        if (vaultTracks.isEmpty()) {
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
                            .size(56.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        PlayLishBrandLogo(
                            variant = PlayLishLogoVariant.SYMBOL_ONLY,
                            iconSize = 36.dp
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Vault Masih Kosong",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = TextWhite
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Lagu di Vault disimpan secara privat dan tidak akan tampil di daftar musik utama.",
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = { showAddMenuDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SportOrange,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("vault_empty_add_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Tambah Lagu ke Vault",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        } else if (displayedTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("vault_favorites_empty_state"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = SportOrange,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Belum Ada Favorit di Vault",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = TextWhite
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ketuk ikon hati pada lagu di Hidden Music Vault untuk menyimpannya ke daftar Favorit.",
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = { onSelectFavoritesFilter(false) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("vault_back_to_all_btn")
                    ) {
                        Text(
                            text = "Lihat Semua Lagu Vault",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = SportOrange
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("vault_tracks_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(displayedTracks, key = { _, track -> track.id }) { index, track ->
                    val isUnavailable = track.id in unavailableTrackIds
                    val isCurrent = activeTrack?.id == track.id
                    val isFavorite = track.id in favoriteTrackIds
                    val badgeNum = if (isShuffleEnabled) {
                        shuffleOrderMap[track.id] ?: (index + 1)
                    } else {
                        index + 1
                    }

                    VaultTrackRow(
                        track = track,
                        orderNumber = badgeNum,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && isPlaying,
                        isFavorite = isFavorite,
                        isUnavailable = isUnavailable,
                        isSelectionMode = isSelectionMode,
                        isSelected = track.id in selectedTrackIds,
                        onSelectionToggle = { onToggleTrackSelection(track.id) },
                        onPlayClick = { onPlayTrack(track) },
                        onFavoriteClick = { onToggleFavorite(track.id) },
                        onRemoveClick = { onRemoveFromVault(track.id) }
                    )
                }
            }
        }

        // Unified Single Main Player (MiniPlayerBar -> expands into FullPlayerSheet)
        if (activeTrack != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                MiniPlayerBar(
                    currentTrack = activeTrack,
                    isPlaying = isPlaying,
                    currentPositionMs = positionMs,
                    durationMs = durationMs,
                    orderBadge = queuePosition,
                    isShuffleActive = isShuffleEnabled,
                    isSleepTimerActive = isSleepTimerActive,
                    sleepTimerSecondsRemaining = sleepTimerRemainingSeconds,
                    isWaitingForTrackEndToSleep = isWaitingForTrackEndToSleep,
                    currentDecibels = currentDecibels,
                    isFavorite = activeTrack.id in favoriteTrackIds,
                    onFavoriteToggle = { onToggleFavorite(activeTrack.id) },
                    onTogglePlayPause = onTogglePlayPause,
                    onPlayNext = onPlayNext,
                    onBarClick = onOpenFullPlayer
                )
            }
        }
    }

    if (showAddMenuDialog) {
        AlertDialog(
            onDismissRequest = { showAddMenuDialog = false },
            title = {
                Text(
                    text = "Tambah ke Vault",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = TextWhite
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pilih sumber lagu tanpa menggandakan file audio di penyimpanan perangkat.",
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                    Button(
                        onClick = {
                            showAddMenuDialog = false
                            onAddFromStorage()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SportOrange,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("vault_pick_file_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pilih File Audio dari HP", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            showAddMenuDialog = false
                            onPickMusicFolder()
                        },
                        border = BorderStroke(1.dp, SportOrange),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("vault_pick_music_folder_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = SportOrange, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Pilih Folder Musik (.MP3 & .LRC)",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = SportOrange
                        )
                    }

                    if (vaultTracks.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                showAddMenuDialog = false
                                onSyncLrcFolder()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("vault_sync_lrc_folder_btn")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Muat Lirik .LRC dari Folder",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = TextWhite
                            )
                        }
                    }

                    if (mainLibraryTracks.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                showAddMenuDialog = false
                                showMoveFromLibraryDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("vault_move_from_library_btn")
                        ) {
                            Text(
                                text = "Pindahkan dari Koleksi Utama (${mainLibraryTracks.size})",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = TextWhite
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(onClick = { showAddMenuDialog = false }) {
                    Text("Tutup", fontFamily = RajdhaniFontFamily, color = TextWhite)
                }
            },
            containerColor = SportCardSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    if (showMoveFromLibraryDialog) {
        AlertDialog(
            onDismissRequest = { showMoveFromLibraryDialog = false },
            title = {
                Text(
                    text = "Pindahkan ke Vault",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = TextWhite
                )
            },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(mainLibraryTracks, key = { _, t -> t.id }) { _, track ->
                        Surface(
                            onClick = {
                                onMoveFromMainLibrary(track)
                                showMoveFromLibraryDialog = false
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = SportCardSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = track.title,
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = TextWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 11.sp,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(onClick = { showMoveFromLibraryDialog = false }) {
                    Text("Batal", fontFamily = RajdhaniFontFamily, color = TextWhite)
                }
            },
            containerColor = SportCardSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    if (showDeleteSelectedDialog) {
        AlertDialog(
            onDismissRequest = onCancelDeleteSelected,
            modifier = Modifier.testTag("vault_confirm_delete_selected_dialog"),
            title = {
                Text(
                    text = "Keluarkan ${selectedTrackIds.size} Lagu dari Vault?",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = TextWhite
                )
            },
            text = {
                Text(
                    text = "Lagu yang dipilih hanya dihapus dari daftar Hidden Music Vault. File audio asli dan lirik di penyimpanan perangkat Anda tetap aman dan tidak dihapus.",
                    fontFamily = OutfitFontFamily,
                    fontSize = 13.sp,
                    color = TextMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmDeleteSelected,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SportRed,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vault_confirm_delete_selected_btn")
                ) {
                    Text("Hapus dari Vault", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = onCancelDeleteSelected,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vault_cancel_delete_selected_btn")
                ) {
                    Text("Batal", fontFamily = RajdhaniFontFamily, color = TextWhite)
                }
            },
            containerColor = SportCardSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    if (vaultStatusMessage != null) {
        AlertDialog(
            onDismissRequest = onClearStatusMessage,
            title = {
                Text(
                    text = "Info Music Vault",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = SportOrange
                )
            },
            text = {
                Text(
                    text = vaultStatusMessage,
                    fontFamily = OutfitFontFamily,
                    fontSize = 13.sp,
                    color = TextWhite
                )
            },
            confirmButton = {
                Button(
                    onClick = onClearStatusMessage,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SportOrange,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("OK", fontFamily = RajdhaniFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = SportCardSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }
}

@Composable
private fun VaultTrackRow(
    track: Track,
    orderNumber: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    isUnavailable: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onSelectionToggle: () -> Unit = {},
    onPlayClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    Surface(
        onClick = {
            if (isSelectionMode) onSelectionToggle() else onPlayClick()
        },
        shape = RoundedCornerShape(12.dp),
        color = if (isCurrent || (isSelectionMode && isSelected)) SportOrangeDim else SportCardSurface,
        border = BorderStroke(
            width = if (isCurrent || (isSelectionMode && isSelected)) 1.5.dp else 1.dp,
            color = when {
                isUnavailable -> SportRed.copy(alpha = 0.65f)
                isCurrent || (isSelectionMode && isSelected) -> SportOrange
                else -> SportCardBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vault_track_row_${track.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onSelectionToggle() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = SportOrange,
                        checkmarkColor = Color.Black,
                        uncheckedColor = TextMuted
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vault_select_checkbox_${track.id}")
                )
            } else {
                Text(
                    text = "#$orderNumber",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (isCurrent) SportOrange else TextMuted,
                    modifier = Modifier.width(28.dp)
                )
            }

            VaultCoverThumbnail(albumArtUri = track.albumArtUri, sizeDp = 44)

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = if (isUnavailable) SportRed else TextWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isUnavailable) {
                            "File tidak tersedia / izin dicabut"
                        } else {
                            "${track.artist} • ${formatVaultDuration(track.durationMs)}"
                        },
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        color = if (isUnavailable) SportRed else TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isUnavailable) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "File tidak tersedia",
                    tint = SportRed,
                    modifier = Modifier.size(20.dp)
                )
            } else if (isPlaying) {
                Text(
                    text = "MEMUTAR",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = Color.Black,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(SportOrange)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            IconButton(
                onClick = onFavoriteClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("vault_fav_btn_${track.id}")
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (isFavorite) "Hapus dari Favorit Vault" else "Tambah ke Favorit Vault",
                    tint = if (isFavorite) SportRed else TextMuted,
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = onRemoveClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("vault_remove_btn_${track.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Keluarkan dari Vault",
                    tint = TextMuted
                )
            }
        }
    }
}

@Composable
private fun VaultCoverThumbnail(albumArtUri: String?, sizeDp: Int) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SportCardSurfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (!albumArtUri.isNullOrBlank()) {
            AsyncImage(
                model = Uri.parse(albumArtUri),
                contentDescription = "Cover Lagu Vault",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = SportOrange,
                modifier = Modifier.size((sizeDp / 2).dp)
            )
        }
    }
}

private fun formatVaultDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}
