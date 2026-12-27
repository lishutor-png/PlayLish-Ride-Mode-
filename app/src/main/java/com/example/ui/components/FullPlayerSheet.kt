package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.AudioProfileMode
import com.example.data.model.LyricLine
import com.example.data.model.LyricsParser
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
import com.example.ui.viewmodel.PlaybackRepeatMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerSheet(
    track: Track?,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    orderBadge: Int,
    totalQueueCount: Int,
    isShuffleActive: Boolean,
    repeatMode: PlaybackRepeatMode,
    currentDecibels: Float,
    isSleepTimerActive: Boolean,
    sleepTimerRemainingSeconds: Long,
    isWaitingForTrackEndToSleep: Boolean = false,
    loudnessNormalizationActive: Boolean = false,
    appliedGainDb: Float = 0.0f,
    audioProfileMode: AudioProfileMode = AudioProfileMode.BALANCED,
    truePeakLimiterEnabled: Boolean = false,
    currentLyrics: List<LyricLine> = emptyList(),
    activeLyricIndex: Int = -1,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onReshuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onEnterRideMode: () -> Unit = {},
    onOpenLyrics: () -> Unit,
    onImportLyrics: () -> Unit = {},
    onPickLyricsFolder: () -> Unit = {},
    onPasteLyrics: () -> Unit = {},
    folderPermissionWarning: String? = null,
    lyricsContainerColor: Color = LyricsContrastPalette.DefaultDarkLyricsSurface,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (track == null) return

    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val currentMs = if (isDraggingSlider) {
        (dragPosition * safeDuration).toLong()
    } else currentPositionMs

    val progress = if (durationMs > 0L) {
        (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompactHeight = maxHeight < 680.dp
            val artworkSize = if (isCompactHeight) 204.dp else 252.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .align(Alignment.TopCenter)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Clean Top Header Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_player_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Tutup Pemutar Penuh",
                            tint = TextWhite,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    // Playback Mode Indicator
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isPlaying) "SEDANG MEMUTAR" else "PEMUTARAN DIJEDA",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = SportOrange,
                            letterSpacing = 1.sp,
                            maxLines = 1
                        )
                        Text(
                            text = "${audioProfileMode.displayName} • #$orderBadge / ${totalQueueCount.coerceAtLeast(1)}",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isSleepTimerActive || isWaitingForTrackEndToSleep) {
                            val hours = sleepTimerRemainingSeconds / 3600
                            val mins = (sleepTimerRemainingSeconds % 3600) / 60
                            val secs = sleepTimerRemainingSeconds % 60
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
                                    .height(36.dp)
                                    .testTag("full_player_sleep_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp)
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
                                    .testTag("full_player_sleep_btn")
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
                                .testTag("full_player_eq_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Equalizer,
                                contentDescription = "Pengaturan Audio",
                                tint = TextWhite
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 18.dp))

                // 2. Large Hero Album Cover Art
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .clip(RoundedCornerShape(24.dp))
                        .background(SportCardSurface)
                        .border(
                            width = if (isPlaying) 2.dp else 1.5.dp,
                            color = if (isPlaying) SportOrange.copy(alpha = 0.85f) else SportCardBorder,
                            shape = RoundedCornerShape(24.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (!track.albumArtUri.isNullOrBlank()) {
                        AsyncImage(
                            model = track.albumArtUri,
                            contentDescription = "Cover Album ${track.title}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(24.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        listOf(SportOrange.copy(alpha = 0.22f), SportCardSurface)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(88.dp)
                                    .clip(CircleShape)
                                    .background(SportOrange)
                                    .border(3.dp, Color.Black, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = "Cover Default ${track.title}",
                                    tint = Color.Black,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 3. Track Title, Artist & Favorite
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            lineHeight = 25.sp,
                            color = TextWhite,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("full_player_track_title")
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (track.album.isNotBlank()) "${track.artist} — ${track.album}" else track.artist,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("full_player_track_artist")
                        )
                    }

                    if (onToggleFavorite != null) {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_fav_btn")
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (isFavorite) "Hapus dari Favorit" else "Tambah ke Favorit",
                                tint = if (isFavorite) SportRed else TextMuted,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4. Progress Bar & Duration
                Slider(
                    value = if (isDraggingSlider) dragPosition else progress,
                    onValueChange = {
                        isDraggingSlider = true
                        dragPosition = it
                    },
                    onValueChangeFinished = {
                        isDraggingSlider = false
                        onSeekTo((dragPosition * safeDuration).toLong())
                    },
                    thumb = {
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(SportOrange)
                                .border(2.dp, TextWhite, CircleShape)
                        )
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = SportOrange,
                        activeTrackColor = SportOrange,
                        inactiveTrackColor = SportCardBorder,
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("full_player_scrubber")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val elapsedSec = (currentMs / 1000L).coerceAtLeast(0L)
                    Text(
                        text = "%d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = TextWhite
                    )
                    Text(
                        text = track.durationFormatted,
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = TextMuted
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 5. Main Transport Controls (Play/Pause largest Racing Orange centerpiece)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_player_shuffle_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Mode Acak",
                            tint = if (isShuffleActive) SportOrange else TextMuted,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = onPlayPrevious,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("full_player_prev_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Lagu Sebelumnya",
                            tint = TextWhite,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Surface(
                        onClick = onTogglePlayPause,
                        shape = CircleShape,
                        color = SportOrange,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(76.dp)
                            .testTag("full_player_play_pause_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Jeda" else "Putar",
                                tint = Color.Black,
                                modifier = Modifier.size(42.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onPlayNext,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("full_player_next_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Lagu Berikutnya",
                            tint = TextWhite,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_player_repeat_btn")
                    ) {
                        Icon(
                            imageVector = if (repeatMode == PlaybackRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            contentDescription = "Mode Ulang",
                            tint = if (repeatMode != PlaybackRepeatMode.OFF) SportOrange else TextMuted,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 6. Audio Engine Telemetry Strip (Balanced Plus + Hi-Res + True Peak)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SportCardSurface,
                    border = BorderStroke(1.dp, SportCardBorder),
                    modifier = Modifier.fillMaxWidth()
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = track.audioSpecsBadge,
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = SportOrange
                            )
                            Text("•", fontSize = 10.sp, color = TextMuted)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Hearing,
                                    contentDescription = null,
                                    tint = if (currentDecibels <= -10f) SportLime else SportOrange,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "%.1f dB".format(currentDecibels),
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = if (currentDecibels <= -10f) SportLime else SportOrange
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (loudnessNormalizationActive) {
                                Text(
                                    text = "R128 %+.1f dB".format(appliedGainDb),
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
                            if (truePeakLimiterEnabled) {
                                Text(
                                    text = "-1dBTP",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = SportOrange,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(SportOrangeDim)
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                if (isWaitingForTrackEndToSleep) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SportOrangeDim,
                        border = BorderStroke(1.dp, SportOrange),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = null,
                                tint = SportOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Timer habis: Berhenti otomatis setelah lagu ini selesai",
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SportOrange
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 7. Ordered Shuffle & Queue Info Card
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = SportCardSurfaceVariant),
                    border = BorderStroke(1.dp, SportCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isShuffleActive) SportOrange else SportCardBorder),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isShuffleActive) "#$orderBadge" else "%02d".format(orderBadge),
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (isShuffleActive) Color.Black else TextMuted
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column {
                                Text(
                                    text = if (isShuffleActive) "MODE ACAK BERURUTAN" else "URUTAN NORMAL",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = if (isShuffleActive) SportOrange else TextMuted
                                )
                                Text(
                                    text = "Lagu #$orderBadge dari $totalQueueCount lagu",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 12.sp,
                                    color = TextWhite
                                )
                            }
                        }

                        if (isShuffleActive) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SportOrangeDim)
                                    .clickable { onReshuffle() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("reshuffle_full_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Acak Ulang",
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

                Spacer(modifier = Modifier.height(12.dp))

                // 8. High-Contrast 4-5 Line Lyrics Window & Full Lyrics Trigger
                val hasSyncedLyrics = remember(currentLyrics) { LyricsParser.isSynced(currentLyrics) }
                val lyricsPalette = remember(lyricsContainerColor) {
                    LyricsContrastPalette.forBackground(lyricsContainerColor)
                }
                val visibleRange = remember(currentLyrics.size, activeLyricIndex, hasSyncedLyrics) {
                    computeLyricsVisibleRange(
                        totalCount = currentLyrics.size,
                        activeIndex = activeLyricIndex,
                        isSynced = hasSyncedLyrics,
                        maxLines = 5
                    )
                }
                val visibleLines = remember(currentLyrics, visibleRange) {
                    visibleRange.map { idx -> idx to currentLyrics[idx] }
                }
                val miniLyricsListState = rememberLazyListState()
                LaunchedEffect(visibleRange.first, activeLyricIndex, hasSyncedLyrics, track.id) {
                    if (hasSyncedLyrics && visibleLines.isNotEmpty()) {
                        val relIdx = visibleLines.indexOfFirst { it.first == activeLyricIndex }
                        if (relIdx >= 0) {
                            miniLyricsListState.animateScrollToItem(index = (relIdx - 1).coerceAtLeast(0))
                        }
                    } else if (!hasSyncedLyrics && visibleLines.isNotEmpty()) {
                        miniLyricsListState.scrollToItem(0)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = lyricsPalette.surfaceColor,
                    border = BorderStroke(
                        width = if (currentLyrics.isNotEmpty()) 1.5.dp else 1.dp,
                        color = if (currentLyrics.isNotEmpty()) lyricsPalette.activeBorder.copy(alpha = 0.65f) else lyricsPalette.borderColor
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenLyrics() }
                        .testTag("mini_lyrics_window")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FormatQuote,
                                    contentDescription = null,
                                    tint = lyricsPalette.titleText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = when {
                                                currentLyrics.isEmpty() -> "LIRIK LAGU"
                                                hasSyncedLyrics -> "LIRIK TERSINKRONISASI"
                                                else -> "LIRIK LAGU (STATIS)"
                                            },
                                            fontFamily = RajdhaniFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = lyricsPalette.titleText,
                                            letterSpacing = 0.8.sp,
                                            maxLines = 1
                                        )
                                        if (currentLyrics.size > 5) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${visibleRange.first + 1}–${visibleRange.last + 1}/${currentLyrics.size}",
                                                fontFamily = RajdhaniFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = lyricsPalette.secondaryText,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (currentLyrics.isNotEmpty() && !hasSyncedLyrics) {
                                        Text(
                                            text = "Teks lirik biasa tanpa timestamp",
                                            fontFamily = OutfitFontFamily,
                                            fontSize = 11.sp,
                                            color = lyricsPalette.secondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(lyricsPalette.chipBg)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("view_lyrics_btn")
                            ) {
                                Text(
                                    text = "Layar Penuh",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = lyricsPalette.chipText
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Buka Lirik Layar Penuh",
                                    tint = lyricsPalette.chipText,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (visibleLines.isNotEmpty()) {
                            val panelHeight = if (isCompactHeight) 256.dp else 296.dp
                            LazyColumn(
                                state = miniLyricsListState,
                                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(panelHeight)
                                    .testTag("full_player_lyrics_list")
                            ) {
                                itemsIndexed(
                                    items = visibleLines,
                                    key = { _, pair -> pair.first }
                                ) { _, (originalIndex, line) ->
                                    val isActive = hasSyncedLyrics && originalIndex == activeLyricIndex
                                    val lineColor = when {
                                        !hasSyncedLyrics -> lyricsPalette.staticText
                                        isActive -> lyricsPalette.activeText
                                        originalIndex < activeLyricIndex -> lyricsPalette.pastText
                                        else -> lyricsPalette.upcomingText
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (isActive) {
                                                    Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(lyricsPalette.activeBg)
                                                        .border(
                                                            width = 1.dp,
                                                            color = lyricsPalette.activeBorder,
                                                            shape = RoundedCornerShape(10.dp)
                                                        )
                                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                                } else {
                                                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                }
                                            )
                                    ) {
                                        if (isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(lyricsPalette.activeIndicator)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                        }
                                        Text(
                                            text = line.text,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = when {
                                                !hasSyncedLyrics -> FontWeight.SemiBold
                                                isActive -> FontWeight.ExtraBold
                                                else -> FontWeight.Medium
                                            },
                                            fontSize = when {
                                                isActive -> if (isCompactHeight) 19.sp else 21.sp
                                                !hasSyncedLyrics -> 17.sp
                                                else -> 16.sp
                                            },
                                            lineHeight = when {
                                                isActive -> if (isCompactHeight) 27.sp else 29.sp
                                                !hasSyncedLyrics -> 25.sp
                                                else -> 23.sp
                                            },
                                            color = lineColor,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Lirik belum tersedia",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    color = lyricsPalette.upcomingText,
                                    modifier = Modifier.testTag("full_player_lyrics_empty_status")
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = folderPermissionWarning
                                        ?: "Pilih file .LRC secara manual, pilih folder musik untuk pemuatan otomatis, atau tempel teks lirik.",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = if (folderPermissionWarning != null) lyricsPalette.titleText else lyricsPalette.secondaryText,
                                    modifier = Modifier.testTag("full_player_lyrics_folder_hint")
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = lyricsPalette.chipBg,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clickable { onImportLyrics() }
                                            .testTag("full_player_import_lyrics_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = lyricsPalette.chipText,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Pilih File .LRC",
                                                fontFamily = RajdhaniFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = lyricsPalette.chipText,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.Transparent,
                                        border = BorderStroke(1.dp, lyricsPalette.borderColor),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clickable { onPasteLyrics() }
                                            .testTag("full_player_paste_lyrics_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = "Tempel Lirik",
                                                fontFamily = RajdhaniFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = lyricsPalette.activeText,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Transparent,
                                    border = BorderStroke(1.dp, lyricsPalette.activeBorder.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable { onPickLyricsFolder() }
                                        .testTag("full_player_pick_lyrics_folder_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "Pilih Folder Musik",
                                            fontFamily = RajdhaniFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = lyricsPalette.titleText,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}
