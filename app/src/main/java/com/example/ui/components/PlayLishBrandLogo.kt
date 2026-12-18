package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.RajdhaniFontFamily
import com.example.ui.theme.SportOrange
import com.example.ui.theme.TextWhite

enum class PlayLishLogoVariant {
    PRIMARY_LOCKUP,
    ROUNDED_ICON,
    SYMBOL_ONLY,
    MONOCHROME
}

@Composable
fun PlayLishBrandLogo(
    variant: PlayLishLogoVariant = PlayLishLogoVariant.PRIMARY_LOCKUP,
    iconSize: Dp = 32.dp,
    showTagline: Boolean = true,
    compactBadge: Boolean = false,
    monochromeTint: Color = TextWhite,
    iconModifier: Modifier = Modifier,
    modifier: Modifier = Modifier
) {
    when (variant) {
        PlayLishLogoVariant.ROUNDED_ICON -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .size(iconSize)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.Black)
                    .then(iconModifier)
                    .padding(3.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_playlish_symbol_bitmap),
                    contentDescription = "PlayLish Ride Mode Icon",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        PlayLishLogoVariant.SYMBOL_ONLY -> {
            Image(
                painter = painterResource(id = R.drawable.ic_playlish_symbol_bitmap),
                contentDescription = "PlayLish Ride Mode Symbol",
                contentScale = ContentScale.Fit,
                modifier = modifier
                    .size(iconSize)
                    .aspectRatio(1f)
                    .then(iconModifier)
                    .padding(2.dp)
            )
        }

        PlayLishLogoVariant.MONOCHROME -> {
            Image(
                painter = painterResource(id = R.drawable.ic_playlish_monochrome),
                contentDescription = "PlayLish Ride Mode Monochrome Symbol",
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(monochromeTint),
                modifier = modifier
                    .size(iconSize)
                    .aspectRatio(1f)
                    .padding(2.dp)
                    .then(iconModifier)
            )
        }

        PlayLishLogoVariant.PRIMARY_LOCKUP -> {
            BoxWithConstraints(modifier = modifier) {
                val isNarrow = maxWidth < 195.dp
                val showFullModeLabel = !compactBadge || !isNarrow
                val responsiveIconSize = if (isNarrow) {
                    minOf(iconSize, 30.dp)
                } else {
                    iconSize
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(responsiveIconSize)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color.Black)
                            .then(iconModifier)
                            .padding(3.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_playlish_symbol_bitmap),
                            contentDescription = "PlayLish Ride Mode Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(modifier = Modifier.width(9.dp))

                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "PLAYLISH",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (showFullModeLabel) 17.sp else 16.sp,
                                letterSpacing = 0.7.sp,
                                color = TextWhite,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (showFullModeLabel) "RIDE MODE" else "RIDE",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                letterSpacing = 0.4.sp,
                                color = Color.Black,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(SportOrange)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        if (showTagline) {
                            Text(
                                text = stringResource(id = R.string.app_tagline),
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = SportOrange,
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

@Composable
fun PlayLishSplashScreen(
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0D0E12))
            .testTag("playlish_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        val responsiveSplashSize = when {
            maxWidth >= 600.dp -> 82.dp
            maxWidth < 360.dp -> 64.dp
            else -> 72.dp
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(28.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(responsiveSplashSize)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black)
                    .padding(8.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_playlish_symbol_bitmap),
                    contentDescription = "PlayLish Ride Mode Splash Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("splash_logo_image")
                )
            }
            Spacer(modifier = Modifier.size(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "PLAYLISH",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 25.sp,
                    letterSpacing = 1.3.sp,
                    color = TextWhite
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "RIDE MODE",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = Color.Black,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(SportOrange)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = stringResource(id = R.string.app_tagline),
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = SportOrange
            )
        }
    }
}
