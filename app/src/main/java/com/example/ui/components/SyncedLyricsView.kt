package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.LyricLine
import com.example.data.model.LyricsParser
import com.example.data.model.Track
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.RajdhaniFontFamily

@Composable
fun SyncedLyricsView(
    track: Track,
    lyrics: List<LyricLine>,
    activeLyricIndex: Int,
    onSeekTo: (Long) -> Unit,
    onClose: () -> Unit,
    onImportLyrics: () -> Unit = {},
    onPickLyricsFolder: () -> Unit = {},
    onPasteLyrics: () -> Unit = {},
    folderPermissionWarning: String? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val isSynced = remember(lyrics) { LyricsParser.isSynced(lyrics) }
    var showAllLines by remember { mutableStateOf(false) }

    val screenPalette = remember(backgroundColor) {
        LyricsContrastPalette.forBackground(backgroundColor)
    }
    val lyricsCardColor = if (screenPalette.isDarkBackground) {
        LyricsContrastPalette.DefaultDarkLyricsSurface
    } else {
        LyricsContrastPalette.DefaultLightLyricsSurface
    }
    val headerCardColor = if (screenPalette.isDarkBackground) {
        Color(0xFF151923)
    } else {
        Color(0xFFEBEEF4)
    }
    val cardPalette = remember(lyricsCardColor) {
        LyricsContrastPalette.forBackground(lyricsCardColor)
    }

    val visibleRange = remember(lyrics.size, activeLyricIndex, isSynced, showAllLines) {
        if (showAllLines) {
            0 until lyrics.size
        } else {
            computeLyricsVisibleRange(
                totalCount = lyrics.size,
                activeIndex = activeLyricIndex,
                isSynced = isSynced,
                maxLines = 5
            )
        }
    }
    val visibleLines = remember(lyrics, visibleRange) {
        visibleRange.map { idx -> idx to lyrics[idx] }
    }

    // Smooth auto-scroll when full list is open and lyrics carry real timecodes
    LaunchedEffect(activeLyricIndex, isSynced, showAllLines) {
        if (showAllLines && isSynced && activeLyricIndex in lyrics.indices) {
            listState.animateScrollToItem(
                index = (activeLyricIndex - 2).coerceAtLeast(0),
                scrollOffset = 0
            )
        }
    }

    Surface(
        color = screenPalette.surfaceColor,
        modifier = modifier
            .fillMaxSize()
            .testTag("synced_lyrics_screen")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val isWideScreen = maxWidth >= 600.dp
            val isCompactHeight = maxHeight < 640.dp
            val horizontalPad = if (isWideScreen) 28.dp else 18.dp
            val activeFontSize = if (isWideScreen) 29.sp else if (isCompactHeight) 22.sp else 25.sp
            val activeLineHeight = if (isWideScreen) 40.sp else if (isCompactHeight) 31.sp else 35.sp
            val upcomingFontSize = if (isWideScreen) 23.sp else if (isCompactHeight) 18.sp else 20.sp
            val upcomingLineHeight = if (isWideScreen) 33.sp else if (isCompactHeight) 26.sp else 29.sp
            val pastFontSize = if (isWideScreen) 22.sp else if (isCompactHeight) 17.sp else 19.sp
            val pastLineHeight = if (isWideScreen) 32.sp else if (isCompactHeight) 25.sp else 28.sp
            val staticFontSize = if (isWideScreen) 24.sp else if (isCompactHeight) 19.sp else 21.sp
            val staticLineHeight = if (isWideScreen) 35.sp else if (isCompactHeight) 28.sp else 31.sp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .align(Alignment.TopCenter)
                    .padding(horizontal = horizontalPad, vertical = 12.dp)
            ) {
                // Header bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(screenPalette.chipBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FormatQuote,
                                contentDescription = null,
                                tint = screenPalette.titleText,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSynced) "LIRIK TERSINKRONISASI" else "TAMPILAN LIRIK",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = 0.6.sp,
                                color = screenPalette.activeText,
                                maxLines = 1
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (lyrics.isNotEmpty() && isSynced) {
                                        Icons.Default.CheckCircle
                                    } else {
                                        Icons.Default.Info
                                    },
                                    contentDescription = null,
                                    tint = if (lyrics.isNotEmpty() && isSynced) screenPalette.titleText else screenPalette.secondaryText,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = when {
                                        lyrics.isEmpty() -> "Lirik belum tersedia"
                                        isSynced -> "Sinkron (.LRC) • Ketuk baris untuk lompat"
                                        else -> "Lirik Teks • Tanpa sinkronisasi waktu"
                                    },
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 11.sp,
                                    color = if (lyrics.isNotEmpty() && isSynced) screenPalette.titleText else screenPalette.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = headerCardColor,
                            border = BorderStroke(1.dp, screenPalette.borderColor),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { onImportLyrics() }
                                .padding(end = 4.dp)
                                .testTag("lyrics_header_import_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Impor .LRC",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = screenPalette.chipText
                                )
                            }
                        }

                        IconButton(
                            onClick = onPasteLyrics,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_header_edit_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = "Tempel atau Edit Lirik",
                                tint = screenPalette.activeText
                            )
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_lyrics_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Tutup Lirik",
                                tint = screenPalette.activeText
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Track brief bar
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = headerCardColor,
                    border = BorderStroke(1.dp, screenPalette.borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = screenPalette.activeText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.sp,
                                color = screenPalette.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = track.audioSpecsBadge,
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = screenPalette.chipText,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(screenPalette.chipBg)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // High-Contrast Reading Area Container (default 4-5 lines, toggleable to full list)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cardPalette.surfaceColor,
                    border = BorderStroke(1.dp, cardPalette.borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (lyrics.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.widthIn(max = 420.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(62.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(cardPalette.chipBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FormatQuote,
                                        contentDescription = null,
                                        tint = cardPalette.titleText,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = "Lirik Belum Tersedia",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = cardPalette.activeText,
                                    textAlign = TextAlign.Center
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = folderPermissionWarning
                                        ?: "Tidak ditemukan file lirik untuk lagu ini. Pilih file .LRC / .TXT manual, pilih folder musik untuk pemuatan otomatis, atau tempel teks lirik.",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 14.sp,
                                    color = if (folderPermissionWarning != null) cardPalette.titleText else cardPalette.upcomingText,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 21.sp,
                                    modifier = Modifier.testTag("lyrics_empty_hint")
                                )

                                Spacer(modifier = Modifier.height(22.dp))

                                Button(
                                    onClick = onImportLyrics,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = cardPalette.activeBadgeBg,
                                        contentColor = cardPalette.activeBadgeText
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("import_lyrics_btn")
                                ) {
                                    Text(
                                        text = "Impor File Lirik (.LRC / .TXT)",
                                        fontFamily = RajdhaniFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedButton(
                                    onClick = onPickLyricsFolder,
                                    border = BorderStroke(1.dp, cardPalette.borderColor),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("lyrics_pick_folder_btn")
                                ) {
                                    Text(
                                        text = "Pilih Folder Musik",
                                        fontFamily = RajdhaniFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = cardPalette.activeText
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedButton(
                                    onClick = onPasteLyrics,
                                    border = BorderStroke(1.dp, cardPalette.activeBorder.copy(alpha = 0.7f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("paste_lyrics_btn")
                                ) {
                                    Text(
                                        text = "Tempel Teks Lirik",
                                        fontFamily = RajdhaniFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = cardPalette.titleText
                                    )
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (lyrics.size > 5) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (showAllLines) {
                                            "Menampilkan semua ${lyrics.size} baris"
                                        } else {
                                            "Baris ${visibleRange.first + 1}–${visibleRange.last + 1} dari ${lyrics.size}"
                                        },
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = cardPalette.secondaryText
                                    )

                                    Surface(
                                        onClick = { showAllLines = !showAllLines },
                                        shape = RoundedCornerShape(8.dp),
                                        color = cardPalette.chipBg,
                                        border = BorderStroke(1.dp, cardPalette.activeBorder.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("lyrics_window_mode_toggle_btn")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = if (showAllLines) "Mode 5 Baris" else "Semua Baris",
                                                fontFamily = RajdhaniFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = cardPalette.chipText
                                            )
                                        }
                                    }
                                }
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("lyrics_lazy_list"),
                                contentPadding = PaddingValues(
                                    horizontal = 16.dp,
                                    vertical = if (isCompactHeight) 16.dp else 28.dp
                                ),
                                verticalArrangement = if (showAllLines) {
                                    Arrangement.spacedBy(14.dp)
                                } else {
                                    Arrangement.spacedBy(18.dp, Alignment.CenterVertically)
                                }
                            ) {
                                itemsIndexed(
                                    items = visibleLines,
                                    key = { _, pair -> pair.first }
                                ) { _, (originalIndex, line) ->
                                    val isActive = isSynced && originalIndex == activeLyricIndex
                                    val animatedColor by animateColorAsState(
                                        targetValue = when {
                                            !isSynced -> cardPalette.staticText
                                            isActive -> cardPalette.activeText
                                            originalIndex < activeLyricIndex -> cardPalette.pastText
                                            else -> cardPalette.upcomingText
                                        },
                                        animationSpec = tween(220),
                                        label = "lyric_color_$originalIndex"
                                    )

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isActive) cardPalette.activeBg else Color.Transparent,
                                        border = if (isActive) BorderStroke(1.5.dp, cardPalette.activeBorder) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .then(
                                                if (isSynced && line.timestampMs >= 0L) {
                                                    Modifier.clickable { onSeekTo(line.timestampMs) }
                                                } else Modifier
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (isActive) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(cardPalette.activeIndicator)
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                            }

                                            Text(
                                                text = line.text,
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = when {
                                                    !isSynced -> FontWeight.SemiBold
                                                    isActive -> FontWeight.ExtraBold
                                                    originalIndex > activeLyricIndex -> FontWeight.SemiBold
                                                    else -> FontWeight.Medium
                                                },
                                                fontSize = when {
                                                    !isSynced -> staticFontSize
                                                    isActive -> activeFontSize
                                                    originalIndex > activeLyricIndex -> upcomingFontSize
                                                    else -> pastFontSize
                                                },
                                                lineHeight = when {
                                                    !isSynced -> staticLineHeight
                                                    isActive -> activeLineHeight
                                                    originalIndex > activeLyricIndex -> upcomingLineHeight
                                                    else -> pastLineHeight
                                                },
                                                color = animatedColor,
                                                textAlign = TextAlign.Start,
                                                modifier = Modifier.weight(1f)
                                            )

                                            if (isActive && line.timestampMs >= 0L) {
                                                Spacer(modifier = Modifier.width(10.dp))
                                                val mins = line.timestampMs / 60000
                                                val secs = (line.timestampMs % 60000) / 1000
                                                Text(
                                                    text = "%d:%02d".format(mins, secs),
                                                    fontFamily = RajdhaniFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = cardPalette.activeBadgeText,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(cardPalette.activeBadgeBg)
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
