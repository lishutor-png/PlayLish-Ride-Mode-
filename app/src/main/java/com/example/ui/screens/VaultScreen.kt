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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
    audioProfileMode: AudioProfileMode,
    loudnessNormalizationActive: Boolean,
    mainLibraryTracks: List<Track>,
    vaultStatusMessage: String?,
    onClearStatusMessage: () -> Unit,
    onAddFromStorage: () -> Unit,
    onMoveFromMainLibrary: (Track) -> Unit,
    onRemoveFromVault: (String) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onReshuffle: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onLockVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddMenuDialog by remember { mutableStateOf(false) }
    var showMoveFromLibraryDialog by remember { mutableStateOf(false) }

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

                Spacer(modifier = Modifier.width(6.dp))

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = SportOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "HIDDEN MUSIC VAULT",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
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

        Spacer(modifier = Modifier.height(10.dp))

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
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(SportOrangeDim),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = SportOrange,
                            modifier = Modifier.size(30.dp)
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
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("vault_tracks_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(vaultTracks, key = { _, track -> track.id }) { index, track ->
                    val isUnavailable = track.id in unavailableTrackIds
                    val isCurrent = activeTrack?.id == track.id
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
                        isUnavailable = isUnavailable,
                        onPlayClick = { onPlayTrack(track) },
                        onRemoveClick = { onRemoveFromVault(track.id) }
                    )
                }
            }
        }

        // Dedicated Vault Mini/Playback Control Deck (Shared Single Audio Engine)
        if (activeTrack != null) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                color = SportCardSurface,
                border = BorderStroke(1.dp, SportCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_player_deck")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        VaultCoverThumbnail(
                            albumArtUri = activeTrack.albumArtUri,
                            sizeDp = 44
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeTrack.title,
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = TextWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeTrack.artist,
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.sp,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isSleepTimerActive) {
                            val mins = sleepTimerRemainingSeconds / 60
                            val secs = sleepTimerRemainingSeconds % 60
                            Text(
                                text = "%02d:%02d".format(mins, secs),
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = SportOrange
                            )
                        }
                    }

                    val safeDuration = durationMs.coerceAtLeast(activeTrack.durationMs).coerceAtLeast(1L)
                    Slider(
                        value = positionMs.coerceIn(0L, safeDuration).toFloat(),
                        onValueChange = { onSeekTo(it.toLong()) },
                        valueRange = 0f..safeDuration.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = SportOrange,
                            activeTrackColor = SportOrange,
                            inactiveTrackColor = SportCardSurfaceVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_scrubber")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatVaultDuration(positionMs),
                            fontFamily = OutfitFontFamily,
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                        Text(
                            text = formatVaultDuration(safeDuration),
                            fontFamily = OutfitFontFamily,
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onPlayPrevious,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("vault_prev_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = "Lagu Vault Sebelumnya",
                                tint = TextWhite,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Surface(
                            onClick = onTogglePlayPause,
                            shape = CircleShape,
                            color = SportOrange,
                            contentColor = Color.Black,
                            modifier = Modifier
                                .size(62.dp)
                                .testTag("vault_play_pause_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Jeda Vault" else "Putar Vault",
                                    tint = Color.Black,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onPlayNext,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("vault_next_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Lagu Vault Selanjutnya",
                                tint = TextWhite,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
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
    isUnavailable: Boolean,
    onPlayClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    Surface(
        onClick = onPlayClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isCurrent) SportOrangeDim else SportCardSurface,
        border = BorderStroke(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = when {
                isUnavailable -> SportRed.copy(alpha = 0.65f)
                isCurrent -> SportOrange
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "#$orderNumber",
                fontFamily = RajdhaniFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = if (isCurrent) SportOrange else TextMuted,
                modifier = Modifier.width(28.dp)
            )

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
