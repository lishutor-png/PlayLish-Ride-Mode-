package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.RajdhaniFontFamily
import com.example.ui.theme.RideModeBlackBg
import com.example.ui.theme.RideModeSurface
import com.example.ui.theme.RideModeWarningBg
import com.example.ui.theme.SportCardBorder
import com.example.ui.theme.SportLime
import com.example.ui.theme.SportOrange
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextWhite
import kotlin.math.roundToInt

/**
 * Ride Mode: High-contrast, distraction-free pre-ride interface.
 *
 * - Large transport controls with wide spacing (>= 48dp touch targets; 96dp Play/Pause centerpiece).
 * - Clear song title, artist, album art, and playback indicator (no micro-text < 12sp).
 * - Direct manual volume control (never auto-boosted by ambient noise).
 * - Direct Sleep Timer access.
 * - Mandatory pre-ride safety reminder against operating the screen while moving.
 */
@Composable
fun RideModeScreen(
    track: Track?,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    queuePosition: Int,
    totalQueueCount: Int,
    userVolumePercent: Int,
    effectiveVolumePercent: Int,
    hearingProtectionEnabled: Boolean,
    maxSafeVolumePercent: Int,
    currentDecibels: Float,
    isSleepTimerActive: Boolean,
    sleepTimerSecondsRemaining: Long,
    isWaitingForTrackEndToSleep: Boolean,
    audioProfileMode: AudioProfileMode,
    loudnessNormalizationEnabled: Boolean,
    appliedGainDb: Float,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSelectAudioProfile: (AudioProfileMode) -> Unit,
    onExitRideMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onExitRideMode()
    }

    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val progress = if (durationMs > 0L) {
        (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val displayPosMs = if (isDraggingSlider) (dragProgress * safeDuration).toLong() else currentPositionMs

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(RideModeBlackBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("ride_mode_screen")
    ) {
        val isCompactHeight = maxHeight < 640.dp
        val isNarrowWidth = maxWidth < 350.dp
        val artworkSize = if (isCompactHeight) 112.dp else 160.dp
        val sideBtnSize = if (isNarrowWidth) 64.dp else 72.dp
        val centerBtnSize = if (isNarrowWidth) 88.dp else 96.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Minimal Top Bar: Brand + Sleep Timer + Exit
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    com.example.ui.components.PlayLishBrandLogo(
                        variant = com.example.ui.components.PlayLishLogoVariant.ROUNDED_ICON,
                        iconSize = 32.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                                contentDescription = null,
                                tint = SportOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "RIDE MODE",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = SportOrange,
                                letterSpacing = 0.8.sp,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "Your Music, Your Ride.",
                            fontFamily = OutfitFontFamily,
                            fontSize = 12.sp,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val timerText = when {
                        isWaitingForTrackEndToSleep -> "Akhir"
                        isSleepTimerActive -> {
                            val mins = sleepTimerSecondsRemaining / 60
                            val secs = sleepTimerSecondsRemaining % 60
                            "%02d:%02d".format(mins, secs)
                        }
                        else -> "Timer"
                    }
                    Surface(
                        onClick = onOpenSleepTimer,
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSleepTimerActive || isWaitingForTrackEndToSleep) SportOrange else RideModeSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isSleepTimerActive || isWaitingForTrackEndToSleep) SportOrange else SportCardBorder
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("ride_sleep_timer_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (isSleepTimerActive || isWaitingForTrackEndToSleep) Color.Black else SportOrange,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = timerText,
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (isSleepTimerActive || isWaitingForTrackEndToSleep) Color.Black else TextWhite,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        onClick = onExitRideMode,
                        shape = RoundedCornerShape(12.dp),
                        color = RideModeSurface,
                        border = BorderStroke(1.dp, SportCardBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("exit_ride_mode_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Keluar Ride Mode",
                                tint = TextWhite,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Keluar",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = TextWhite,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Clear Pre-Ride Safety Reminder Banner
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RideModeWarningBg,
                border = BorderStroke(1.dp, SportOrange),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ride_mode_safety_warning")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = "Peringatan Keselamatan",
                        tint = SportOrange,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Atur musik sebelum kendaraan berjalan. Jangan mengoperasikan aplikasi saat berkendara.",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = TextWhite
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 16.dp))

            // 3. Album Art + High-Contrast Status Strip
            Box(
                modifier = Modifier
                    .size(artworkSize)
                    .clip(RoundedCornerShape(22.dp))
                    .background(RideModeSurface)
                    .border(2.dp, if (isPlaying) SportOrange else SportCardBorder, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (track != null && !track.albumArtUri.isNullOrBlank()) {
                    AsyncImage(
                        model = track.albumArtUri,
                        contentDescription = "Cover Album ${track.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_playlish_symbol_bitmap),
                            contentDescription = "PlayLish Ride Mode Artwork",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isPlaying) SportOrange else RideModeSurface)
                        .border(1.dp, if (isPlaying) SportOrange else SportCardBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isPlaying) "MEMUTAR" else "DIJEDA",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isPlaying) Color.Black else TextMuted,
                        modifier = Modifier.testTag("ride_playback_status_badge")
                    )
                }

                if (totalQueueCount > 0) {
                    Text(
                        text = "Trek #$queuePosition / $totalQueueCount",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = TextWhite
                    )
                }

                if (loudnessNormalizationEnabled) {
                    Text(
                        text = "R128 %+.1f dB".format(appliedGainDb),
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = SportLime,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(SportLime.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4. Prominent Readable Title & Artist
            Text(
                text = track?.title ?: "Belum Ada Lagu Dipilih",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 27.sp,
                color = TextWhite,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ride_track_title")
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = track?.artist ?: "Pilih lagu sebelum memulai perjalanan",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = TextMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ride_track_artist")
            )

            Spacer(modifier = Modifier.height(8.dp))

            // 5. Progress Bar & Large Timestamps
            Slider(
                value = if (isDraggingSlider) dragProgress else progress,
                onValueChange = {
                    isDraggingSlider = true
                    dragProgress = it
                },
                onValueChangeFinished = {
                    isDraggingSlider = false
                    onSeekTo((dragProgress * safeDuration).toLong())
                },
                enabled = track != null,
                colors = SliderDefaults.colors(
                    thumbColor = SportOrange,
                    activeTrackColor = SportOrange,
                    inactiveTrackColor = SportCardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ride_progress_slider")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val elapsedSec = (displayPosMs / 1000L).coerceAtLeast(0L)
                Text(
                    text = "%d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextWhite
                )
                Text(
                    text = track?.durationFormatted ?: "0:00",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 6. Extra-Large High-Contrast Transport Controls with Wide Spacing
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onPlayPrevious,
                    shape = CircleShape,
                    color = RideModeSurface,
                    border = BorderStroke(2.dp, SportCardBorder),
                    modifier = Modifier
                        .size(sideBtnSize)
                        .testTag("ride_prev_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Lagu Sebelumnya",
                            tint = TextWhite,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = SportOrange,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .size(centerBtnSize)
                        .testTag("ride_play_pause_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Jeda Musik" else "Putar Musik",
                            tint = Color.Black,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                }

                Surface(
                    onClick = onPlayNext,
                    shape = CircleShape,
                    color = RideModeSurface,
                    border = BorderStroke(2.dp, SportCardBorder),
                    modifier = Modifier
                        .size(sideBtnSize)
                        .testTag("ride_next_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Lagu Berikutnya",
                            tint = TextWhite,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 7. Manual Volume Control Card (never auto-adjusted)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = RideModeSurface,
                border = BorderStroke(1.dp, SportCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "VOLUME MANUAL",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = TextMuted,
                            letterSpacing = 0.8.sp
                        )
                        val dbText = "%.1f".format(currentDecibels)
                        Text(
                            text = if (hearingProtectionEnabled && userVolumePercent > maxSafeVolumePercent) {
                                "$userVolumePercent% (Aman $maxSafeVolumePercent% • $dbText dB)"
                            } else {
                                "$userVolumePercent% (Output $effectiveVolumePercent% • $dbText dB)"
                            },
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = SportOrange
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onVolumeChange((userVolumePercent - 5).coerceIn(0, 100)) },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(RideModeBlackBg)
                                .testTag("ride_vol_down_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeDown,
                                contentDescription = "Turunkan Volume",
                                tint = TextWhite,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Slider(
                            value = userVolumePercent.toFloat(),
                            onValueChange = { onVolumeChange(it.roundToInt().coerceIn(0, 100)) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = SportOrange,
                                activeTrackColor = SportOrange,
                                inactiveTrackColor = SportCardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                                .testTag("ride_volume_slider")
                        )

                        IconButton(
                            onClick = { onVolumeChange((userVolumePercent + 5).coerceIn(0, 100)) },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(RideModeBlackBg)
                                .testTag("ride_vol_up_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Naikkan Volume",
                                tint = SportOrange,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 8. Quick Audio Mode Selector (Balanced / Vocal / Balanced Plus)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioProfileMode.entries.forEach { mode ->
                    val selected = audioProfileMode == mode
                    Surface(
                        onClick = { onSelectAudioProfile(mode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) SportOrange else RideModeSurface,
                        border = BorderStroke(1.dp, if (selected) SportOrange else SportCardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ride_mode_profile_${mode.id}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(
                                text = mode.displayName,
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (selected) Color.Black else TextWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
