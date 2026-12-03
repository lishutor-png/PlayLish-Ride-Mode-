package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.Playlist
import com.example.data.model.TrackSortOption
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.RajdhaniFontFamily
import com.example.ui.theme.SportCardBorder
import com.example.ui.theme.SportCardSurface
import com.example.ui.theme.SportCardSurfaceVariant
import com.example.ui.theme.SportLime
import com.example.ui.theme.SportOrange
import com.example.ui.theme.SportOrangeDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextWhite
import com.example.vault.TripleTapDetector

@Composable
fun MinimalistHeader(
    selectedCategory: String,
    onCategorySelected: (String) -> Unit,
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    isShuffleActive: Boolean,
    onToggleShuffle: () -> Unit,
    onReshuffle: () -> Unit,
    currentQueuePos: Int,
    totalQueueCount: Int,
    sortByShuffle: Boolean,
    onToggleSortByShuffle: () -> Unit,
    isSleepTimerActive: Boolean,
    sleepTimerSecondsRemaining: Long,
    isWaitingForTrackEndToSleep: Boolean = false,
    loudnessNormalizationActive: Boolean,
    playlists: List<Playlist> = emptyList(),
    selectedPlaylistId: String? = null,
    currentTrackSortOption: TrackSortOption = TrackSortOption.DEFAULT,
    onOpenSortTracks: () -> Unit = {},
    onSelectPlaylist: (String?) -> Unit,
    onOpenPlaylistModal: () -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onImportMusic: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterRideMode: () -> Unit = {},
    onLogoTripleTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isSearchExpanded by remember { mutableStateOf(false) }
    val logoTripleTapDetector = remember { TripleTapDetector(timeoutWindowMs = 900L) }
    val logoInteractionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // 1. Clean Top Row: PlayLish Ride Mode Identity + Essential 4 Actions (zero crowding on 320dp screens)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_playlish_ride_logo),
                    contentDescription = "PlayLish Ride Mode Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = logoInteractionSource,
                            indication = null
                        ) {
                            if (logoTripleTapDetector.registerTap()) {
                                onLogoTripleTap()
                            }
                        }
                        .testTag("app_logo_image")
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "PLAYLISH",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            letterSpacing = 0.6.sp,
                            color = TextWhite,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "RIDE",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color.Black,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(SportOrange)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = "Your Music, Your Ride.",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = SportOrange,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right utility icons (max 4 compact buttons so nothing clips on small screens)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (isSleepTimerActive || isWaitingForTrackEndToSleep) {
                    val hours = sleepTimerSecondsRemaining / 3600
                    val mins = (sleepTimerSecondsRemaining % 3600) / 60
                    val secs = sleepTimerSecondsRemaining % 60
                    val badgeText = if (isWaitingForTrackEndToSleep) {
                        "Akhir"
                    } else if (hours > 0) {
                        "%d:%02d:%02d".format(hours, mins, secs)
                    } else {
                        "%02d:%02d".format(mins, secs)
                    }
                    Surface(
                        onClick = onOpenSleepTimer,
                        shape = RoundedCornerShape(18.dp),
                        color = SportOrange,
                        contentColor = Color.Black,
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .testTag("sleep_timer_top_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "Sleep Timer Aktif",
                                tint = Color.Black,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = badgeText,
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color.Black
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onOpenSleepTimer,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("sleep_timer_top_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = "Sleep Timer",
                            tint = TextMuted
                        )
                    }
                }

                IconButton(
                    onClick = onOpenEqualizer,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("equalizer_top_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Equalizer,
                        contentDescription = "Pengaturan Audio",
                        tint = TextWhite
                    )
                }

                IconButton(
                    onClick = { isSearchExpanded = !isSearchExpanded },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("search_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (isSearchExpanded) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = "Cari Lagu",
                        tint = if (isSearchExpanded) SportOrange else TextWhite
                    )
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("settings_top_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Pengaturan",
                        tint = TextWhite
                    )
                }
            }
        }

        // Expandable search bar
        AnimatedVisibility(visible = isSearchExpanded) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChanged,
                placeholder = { Text("Cari judul lagu, artis, atau album...", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .testTag("search_input_field"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SportOrange,
                    unfocusedBorderColor = SportCardBorder,
                    focusedTextColor = TextWhite,
                    unfocusedTextColor = TextWhite,
                    focusedContainerColor = SportCardSurface,
                    unfocusedContainerColor = SportCardSurface
                ),
                shape = RoundedCornerShape(12.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 2. Ride Mode Quick Launch + Library Quick Actions Row (clean, never cramped)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Ride Mode Hero Pill
            Surface(
                onClick = onEnterRideMode,
                shape = RoundedCornerShape(12.dp),
                color = SportOrangeDim,
                border = BorderStroke(1.dp, SportOrange.copy(alpha = 0.85f)),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("enter_ride_mode_btn")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                            contentDescription = "Buka Ride Mode",
                            tint = SportOrange,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "RIDE MODE",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = TextWhite,
                                letterSpacing = 0.7.sp,
                                maxLines = 1
                            )
                            Text(
                                text = "Atur sebelum berkendara",
                                fontFamily = OutfitFontFamily,
                                fontSize = 11.sp,
                                color = SportOrange,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Text(
                        text = "BUKA",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color.Black,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(SportOrange)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Playlist Modal Quick Button
            Surface(
                onClick = onOpenPlaylistModal,
                shape = RoundedCornerShape(12.dp),
                color = SportCardSurface,
                border = BorderStroke(
                    1.dp,
                    if (selectedPlaylistId != null) SportOrange else SportCardBorder
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("playlist_top_btn")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (selectedPlaylistId != null) {
                        BadgedBox(
                            badge = {
                                Badge(
                                    containerColor = SportOrange,
                                    contentColor = Color.Black
                                )
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Daftar Playlist",
                                tint = SportOrange,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Daftar Playlist",
                            tint = TextWhite,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Import Music Quick Button
            Surface(
                onClick = onImportMusic,
                shape = RoundedCornerShape(12.dp),
                color = SportCardSurface,
                border = BorderStroke(1.dp, SportCardBorder),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("import_music_top_btn")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Impor Lagu",
                        tint = SportOrange,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val activePlaylist = playlists.find { it.id == selectedPlaylistId }

        // 3. Playlist & Category Filter Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            val isAllSelected = selectedPlaylistId == null && selectedCategory == "Semua"
            item {
                FilterChip(
                    selected = isAllSelected,
                    onClick = {
                        onSelectPlaylist(null)
                        onCategorySelected("Semua")
                    },
                    label = {
                        Text(
                            text = "Semua Lagu",
                            fontSize = 12.sp,
                            fontWeight = if (isAllSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SportOrange,
                        selectedLabelColor = Color.Black,
                        containerColor = SportCardSurface,
                        labelColor = TextMuted
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        borderColor = if (isAllSelected) SportOrange else SportCardBorder,
                        selectedBorderColor = SportOrange,
                        enabled = true,
                        selected = isAllSelected
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("chip_all_tracks")
                )
            }

            items(playlists, key = { it.id }) { playlist ->
                val isSelected = selectedPlaylistId == playlist.id
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectPlaylist(playlist.id) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = if (isSelected) Color.Black else SportOrange,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "${playlist.name} (${playlist.trackIds.size})",
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SportOrange,
                        selectedLabelColor = Color.Black,
                        containerColor = SportCardSurface,
                        labelColor = TextWhite
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        borderColor = if (isSelected) SportOrange else SportCardBorder,
                        selectedBorderColor = SportOrange,
                        enabled = true,
                        selected = isSelected
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("chip_playlist_${playlist.id}")
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, SportOrange.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .clickable { onCreatePlaylistClick() }
                        .testTag("chip_create_playlist")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Buat Playlist",
                            tint = SportOrange,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Playlist",
                            fontSize = 12.sp,
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = SportOrange
                        )
                    }
                }
            }

            listOf("Hi-Res", "Perangkat").forEach { category ->
                val isSelected = selectedPlaylistId == null && selectedCategory == category
                item {
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onSelectPlaylist(null)
                            onCategorySelected(category)
                        },
                        label = {
                            Text(
                                text = category,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SportOrange,
                            selectedLabelColor = Color.Black,
                            containerColor = SportCardSurface,
                            labelColor = TextMuted
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) SportOrange else SportCardBorder,
                            selectedBorderColor = SportOrange,
                            enabled = true,
                            selected = isSelected
                        ),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("category_chip_$category")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 4. Compact Queue & Shuffle Bar
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SportCardSurface,
            border = BorderStroke(1.dp, SportCardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onToggleShuffle() }
                        .padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (isShuffleActive) SportOrange else SportCardBorder),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Mode Acak",
                            tint = if (isShuffleActive) Color.Black else TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column {
                        val headerLabel = when {
                            activePlaylist != null -> "PLAYLIST: ${activePlaylist.name.uppercase()}"
                            isShuffleActive -> "ACAK BERURUTAN"
                            else -> "URUTAN NORMAL"
                        }
                        Text(
                            text = headerLabel,
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (isShuffleActive || activePlaylist != null) SportOrange else TextWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (totalQueueCount > 0) "Trek #$currentQueuePos dari $totalQueueCount" else "Antrean kosong",
                            fontFamily = OutfitFontFamily,
                            fontSize = 11.sp,
                            color = TextMuted,
                            maxLines = 1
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

                    if (isShuffleActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SportOrangeDim)
                                .clickable { onReshuffle() }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                .testTag("reshuffle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Acak Ulang",
                                tint = SportOrange,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Acak Ulang",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = SportOrange
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (currentTrackSortOption != TrackSortOption.DEFAULT) SportOrangeDim
                                else SportCardSurfaceVariant
                            )
                            .clickable { onOpenSortTracks() }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("sort_tracks_top_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Urutkan Lagu",
                            tint = if (currentTrackSortOption != TrackSortOption.DEFAULT) SportOrange else TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (currentTrackSortOption != TrackSortOption.DEFAULT) {
                                currentTrackSortOption.displayName
                            } else {
                                "Sortir"
                            },
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (currentTrackSortOption != TrackSortOption.DEFAULT) SportOrange else TextWhite
                        )
                    }
                }
            }
        }
    }
}
