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
import androidx.compose.runtime.remember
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
import com.example.ui.theme.SportCardBorder
import com.example.ui.theme.SportCardSurface
import com.example.ui.theme.SportOrange
import com.example.ui.theme.SportOrangeDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextWhite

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
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val isSynced = remember(lyrics) { LyricsParser.isSynced(lyrics) }

    // Smooth auto-scroll only when lyrics carry real timecodes
    LaunchedEffect(activeLyricIndex, isSynced) {
        if (isSynced && activeLyricIndex in lyrics.indices) {
            listState.animateScrollToItem(
                index = (activeLyricIndex - 2).coerceAtLeast(0),
                scrollOffset = 0
            )
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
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
            val activeFontSize = if (isWideScreen) 24.sp else 21.sp
            val activeLineHeight = if (isWideScreen) 34.sp else 30.sp
            val regularFontSize = if (isWideScreen) 19.sp else 17.sp
            val regularLineHeight = if (isWideScreen) 29.sp else 26.sp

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
                                .background(SportOrangeDim),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FormatQuote,
                                contentDescription = null,
                                tint = SportOrange,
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
                                color = TextWhite,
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
                                    tint = if (lyrics.isNotEmpty() && isSynced) SportOrange else TextMuted,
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
                                    color = if (lyrics.isNotEmpty() && isSynced) SportOrange else TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SportCardSurface,
                            border = BorderStroke(1.dp, SportCardBorder),
                            modifier = Modifier
                                .clickable { onImportLyrics() }
                                .padding(end = 6.dp)
                                .testTag("lyrics_header_import_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Impor .LRC",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = SportOrange
                                )
                            }
                        }

                        IconButton(
                            onClick = onPasteLyrics,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("lyrics_header_edit_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = "Tempel atau Edit Lirik",
                                tint = TextWhite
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
                                tint = TextWhite
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Track brief bar
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SportCardSurface,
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = TextWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.sp,
                                color = TextMuted,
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
                            color = SportOrange,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SportOrangeDim)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Enlarged Reading Area Container
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF101218),
                    border = BorderStroke(1.dp, SportCardBorder),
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
                                        .background(SportOrangeDim),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FormatQuote,
                                        contentDescription = null,
                                        tint = SportOrange,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = "Lirik Belum Tersedia",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = TextWhite,
                                    textAlign = TextAlign.Center
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = folderPermissionWarning
                                        ?: "Tidak ditemukan file lirik untuk lagu ini. Pilih file .LRC / .TXT manual, pilih folder musik untuk pemuatan otomatis, atau tempel teks lirik.",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 14.sp,
                                    color = if (folderPermissionWarning != null) SportOrange else Color(0xFFD1D5DB),
                                    textAlign = TextAlign.Center,
                                    lineHeight = 21.sp,
                                    modifier = Modifier.testTag("lyrics_empty_hint")
                                )

                                Spacer(modifier = Modifier.height(22.dp))

                                Button(
                                    onClick = onImportLyrics,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SportOrange,
                                        contentColor = Color.Black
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
                                        color = TextWhite
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedButton(
                                    onClick = onPasteLyrics,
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
                                        color = SportOrange
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("lyrics_lazy_list"),
                            contentPadding = PaddingValues(
                                horizontal = 16.dp,
                                vertical = if (isCompactHeight) 24.dp else 44.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            itemsIndexed(lyrics) { index, line ->
                                val isActive = isSynced && index == activeLyricIndex
                                val animatedColor by animateColorAsState(
                                    targetValue = when {
                                        !isSynced -> Color(0xFFF3F4F6)
                                        isActive -> SportOrange
                                        index < activeLyricIndex -> Color(0xFF9CA3AF)
                                        else -> Color(0xFFE5E7EB)
                                    },
                                    animationSpec = tween(220),
                                    label = "lyric_color_$index"
                                )

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isActive) SportOrangeDim.copy(alpha = 0.72f) else Color.Transparent,
                                    border = if (isActive) BorderStroke(1.dp, SportOrange.copy(alpha = 0.45f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(
                                            if (isSynced && line.timestampMs >= 0L) {
                                                Modifier.clickable { onSeekTo(line.timestampMs) }
                                            } else Modifier
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(SportOrange)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                        }

                                        Text(
                                            text = line.text,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = when {
                                                !isSynced -> FontWeight.Medium
                                                isActive -> FontWeight.Bold
                                                else -> FontWeight.Normal
                                            },
                                            fontSize = if (isActive) activeFontSize else regularFontSize,
                                            lineHeight = if (isActive) activeLineHeight else regularLineHeight,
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
                                                color = SportOrange,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xFF0D0E12))
                                                    .padding(horizontal = 8.dp, vertical = 3.dp)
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
