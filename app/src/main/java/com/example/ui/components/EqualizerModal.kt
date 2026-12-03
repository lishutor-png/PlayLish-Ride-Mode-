package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.BalancedPlusDspPipeline
import com.example.data.model.AudioProfileMode
import com.example.data.model.UserSettings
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
import kotlin.math.roundToInt

@Composable
fun EqualizerModal(
    currentSettings: UserSettings,
    loudnessNormalizationActive: Boolean,
    targetLoudnessLufs: Float,
    appliedGainDb: Float,
    onApplyPreset: (preset: String, bassBoost: Int) -> Unit,
    onToggleHiRes: (Boolean) -> Unit,
    onToggleLoudnessNormalization: (Boolean) -> Unit,
    onSetTargetLoudness: (Float) -> Unit,
    onSelectAudioProfile: (AudioProfileMode) -> Unit = {},
    onToggleVocalClarity: (Boolean) -> Unit = {},
    onToggleDynamicControl: (Boolean) -> Unit = {},
    onToggleTruePeakLimiter: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    var selectedProfile by remember { mutableStateOf(AudioProfileMode.fromId(currentSettings.audioProfileMode)) }
    var vocalClarityEnabled by remember { mutableStateOf(currentSettings.vocalClarityEnabled) }
    var dynamicControlEnabled by remember { mutableStateOf(currentSettings.dynamicControlEnabled) }
    var truePeakLimiterEnabled by remember { mutableStateOf(currentSettings.truePeakLimiterEnabled) }

    var selectedPreset by remember { mutableStateOf(currentSettings.equalizerPreset) }
    var bassBoost by remember { mutableIntStateOf(currentSettings.bassBoostLevel.coerceIn(0, 600)) }
    var hiResEnabled by remember { mutableStateOf(currentSettings.hiResEngineEnabled) }
    var avlEnabled by remember { mutableStateOf(loudnessNormalizationActive) }
    var currentLufs by remember { mutableFloatStateOf(targetLoudnessLufs) }

    val initialConfig = remember(currentSettings) {
        BalancedPlusDspPipeline.buildSafeConfig(
            profileMode = AudioProfileMode.fromId(currentSettings.audioProfileMode),
            vocalClarityEnabled = currentSettings.vocalClarityEnabled,
            dynamicControlEnabled = currentSettings.dynamicControlEnabled,
            truePeakLimiterEnabled = currentSettings.truePeakLimiterEnabled,
            customPresetName = currentSettings.equalizerPreset,
            bassBoostLevel = currentSettings.bassBoostLevel
        )
    }

    var band60Hz by remember { mutableFloatStateOf(initialConfig.eqBandsDb[0]) }
    var band230Hz by remember { mutableFloatStateOf(initialConfig.eqBandsDb[1]) }
    var band910Hz by remember { mutableFloatStateOf(initialConfig.eqBandsDb[2]) }
    var band3k6Hz by remember { mutableFloatStateOf(initialConfig.eqBandsDb[3]) }
    var band14kHz by remember { mutableFloatStateOf(initialConfig.eqBandsDb[4]) }

    val presets = listOf("Balanced Plus", "Vocal Focus", "Sport Dynamic", "Bass Boost", "Sleep Soft", "Flat")

    fun syncBandsFromProfile(mode: AudioProfileMode, presetName: String, vocalOn: Boolean) {
        val cfg = BalancedPlusDspPipeline.buildSafeConfig(
            profileMode = mode,
            vocalClarityEnabled = vocalOn,
            dynamicControlEnabled = dynamicControlEnabled,
            truePeakLimiterEnabled = truePeakLimiterEnabled,
            customPresetName = presetName,
            bassBoostLevel = bassBoost
        )
        band60Hz = cfg.eqBandsDb[0]
        band230Hz = cfg.eqBandsDb[1]
        band910Hz = cfg.eqBandsDb[2]
        band3k6Hz = cfg.eqBandsDb[3]
        band14kHz = cfg.eqBandsDb[4]
        bassBoost = cfg.bassBoostLevel
    }

    fun applyPresetValues(preset: String) {
        selectedPreset = preset
        val targetMode = when (preset) {
            "Flat" -> AudioProfileMode.BALANCED
            "Vocal Focus" -> AudioProfileMode.VOCAL
            else -> AudioProfileMode.BALANCED_PLUS
        }
        selectedProfile = targetMode
        onSelectAudioProfile(targetMode)
        syncBandsFromProfile(targetMode, preset, vocalClarityEnabled)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SportCardSurface,
            border = BorderStroke(1.dp, SportCardBorder),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
                .clip(RoundedCornerShape(24.dp))
                .testTag("audio_settings_modal")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SportOrangeDim),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Equalizer,
                                contentDescription = null,
                                tint = SportOrange,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column {
                            Text(
                                text = "PENGATURAN AUDIO",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = TextWhite
                            )
                            Text(
                                text = "Balanced Plus DSP • EBU R128 • -1 dBTP",
                                fontFamily = OutfitFontFamily,
                                fontSize = 11.sp,
                                color = SportOrange
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup",
                            tint = TextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 1. Primary Audio Mode Cards: Balanced, Balanced Plus, Vocal Mode (with clear descriptions)
                Text(
                    text = "PILIH KARAKTER AUDIO",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = 0.8.sp,
                    color = SportOrange
                )

                Spacer(modifier = Modifier.height(8.dp))

                val orderedModes = listOf(
                    AudioProfileMode.BALANCED,
                    AudioProfileMode.BALANCED_PLUS,
                    AudioProfileMode.VOCAL
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    orderedModes.forEach { mode ->
                        val active = selectedProfile == mode
                        val modeTitle = if (mode == AudioProfileMode.VOCAL) "Vocal Mode" else mode.displayName
                        val modeDesc = when (mode) {
                            AudioProfileMode.BALANCED ->
                                "Karakter suara natural dan jernih tanpa penguatan berlebih."
                            AudioProfileMode.BALANCED_PLUS ->
                                "Karakter seimbang dengan vokal jelas, dinamika terjaga, dan batas puncak aman."
                            AudioProfileMode.VOCAL ->
                                "Penekanan EQ ringan pada rentang vokal agar lebih jelas tanpa memisahkan instrumen."
                        }

                        Surface(
                            onClick = {
                                selectedProfile = mode
                                selectedPreset = when (mode) {
                                    AudioProfileMode.BALANCED -> "Flat"
                                    AudioProfileMode.VOCAL -> "Vocal Focus"
                                    AudioProfileMode.BALANCED_PLUS -> "Balanced Plus"
                                }
                                onSelectAudioProfile(mode)
                                syncBandsFromProfile(mode, selectedPreset, vocalClarityEnabled)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) SportOrangeDim else SportCardSurfaceVariant,
                            border = BorderStroke(
                                if (active) 1.5.dp else 1.dp,
                                if (active) SportOrange else SportCardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("eq_audio_profile_${mode.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = modeTitle,
                                            fontFamily = RajdhaniFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = if (active) SportOrange else TextWhite
                                        )
                                        if (mode == AudioProfileMode.BALANCED_PLUS) {
                                            Text(
                                                text = "UTAMA",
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
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = modeDesc,
                                        fontFamily = OutfitFontFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = TextMuted
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (active) SportOrange else SportCardSurface)
                                        .border(1.dp, if (active) SportOrange else SportCardBorder, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (active) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Aktif",
                                            tint = Color.Black,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 2. Audio Protection & Clarity Controls
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SportCardSurfaceVariant),
                    border = BorderStroke(1.dp, SportCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Kejernihan Vokal (EQ Ringan)",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = TextWhite
                                )
                                Text(
                                    text = "Bantu vokal terdengar jelas tanpa treble berlebih.",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 11.sp,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = vocalClarityEnabled,
                                onCheckedChange = {
                                    vocalClarityEnabled = it
                                    onToggleVocalClarity(it)
                                    syncBandsFromProfile(selectedProfile, selectedPreset, it)
                                },
                                modifier = Modifier.testTag("toggle_vocal_clarity"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = SportOrange,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SportCardBorder
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Kontrol Dinamika Ringan",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = TextWhite
                                )
                                Text(
                                    text = "Kompresi lembut untuk menjaga kestabilan suara.",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 11.sp,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = dynamicControlEnabled,
                                onCheckedChange = {
                                    dynamicControlEnabled = it
                                    onToggleDynamicControl(it)
                                },
                                modifier = Modifier.testTag("toggle_dynamic_control"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = SportOrange,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SportCardBorder
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Proteksi True Peak (-1.0 dBTP)",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = TextWhite
                                )
                                Text(
                                    text = "Limiter transparan untuk mencegah distorsi & clipping.",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 11.sp,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = truePeakLimiterEnabled,
                                onCheckedChange = {
                                    truePeakLimiterEnabled = it
                                    onToggleTruePeakLimiter(it)
                                },
                                modifier = Modifier.testTag("toggle_true_peak_limiter"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = SportLime,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SportCardBorder
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 3. Loudness Normalization (EBU R128 AVL)
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SportCardSurfaceVariant),
                    border = BorderStroke(1.dp, SportCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Normalisasi Loudness (EBU R128)",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = TextWhite
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    if (avlEnabled) {
                                        Text(
                                            text = "%+.1f dB".format(appliedGainDb),
                                            fontFamily = RajdhaniFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            color = SportLime,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(SportLime.copy(alpha = 0.15f))
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Menyamakan level kenyaringan antar lagu secara real-time.",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 11.sp,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = avlEnabled,
                                onCheckedChange = {
                                    avlEnabled = it
                                    onToggleLoudnessNormalization(it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = SportLime,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SportCardBorder
                                )
                            )
                        }

                        if (avlEnabled) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Target Loudness: ${currentLufs.toInt()} LUFS",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = SportLime
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(-18f to "-18", -16f to "-16", -14f to "-14", -11f to "-11").forEach { (lufs, label) ->
                                    val isSelected = currentLufs == lufs
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) SportLime.copy(alpha = 0.2f) else SportCardSurface)
                                            .border(1.dp, if (isSelected) SportLime else SportCardBorder, RoundedCornerShape(8.dp))
                                            .clickable {
                                                currentLufs = lufs
                                                onSetTargetLoudness(lufs)
                                            }
                                            .padding(vertical = 7.dp)
                                            .testTag("lufs_preset_${lufs.toInt()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "$label LUFS",
                                            fontFamily = RajdhaniFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = if (isSelected) SportLime else TextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 4. Equalizer Presets & 5-Band Tunings
                Text(
                    text = "PRESET EQUALIZER AMAN",
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = TextMuted
                )

                Spacer(modifier = Modifier.height(8.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(presets) { preset ->
                        val isSelected = selectedPreset == preset
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isSelected) SportOrange else SportCardSurfaceVariant)
                                .border(
                                    1.dp,
                                    if (isSelected) SportOrange else SportCardBorder,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { applyPresetValues(preset) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("eq_preset_$preset")
                        ) {
                            Text(
                                text = preset,
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (isSelected) Color.Black else TextWhite
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SportCardSurfaceVariant),
                    border = BorderStroke(1.dp, SportCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "PITA FREKUENSI GRAFIS (dB)",
                            fontFamily = RajdhaniFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = SportOrange
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        val bands = listOf(
                            Triple("60 Hz", band60Hz) { v: Float -> band60Hz = v },
                            Triple("230 Hz", band230Hz) { v: Float -> band230Hz = v },
                            Triple("910 Hz", band910Hz) { v: Float -> band910Hz = v },
                            Triple("3.6 kHz", band3k6Hz) { v: Float -> band3k6Hz = v },
                            Triple("14 kHz", band14kHz) { v: Float -> band14kHz = v }
                        )

                        bands.forEach { (label, value, onValueChange) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = TextWhite,
                                    modifier = Modifier.width(56.dp)
                                )

                                Slider(
                                    value = value,
                                    onValueChange = onValueChange,
                                    valueRange = BalancedPlusDspPipeline.MIN_SAFE_EQ_BAND_DB..BalancedPlusDspPipeline.MAX_SAFE_EQ_BAND_DB,
                                    colors = SliderDefaults.colors(
                                        thumbColor = SportOrange,
                                        activeTrackColor = SportOrange,
                                        inactiveTrackColor = SportCardBorder
                                    ),
                                    modifier = Modifier.weight(1f)
                                )

                                Text(
                                    text = "%+.1f dB".format(value),
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (value >= 0f) SportOrange else TextMuted,
                                    modifier = Modifier.width(54.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = null,
                                    tint = SportOrange,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "BASS BOOST",
                                    fontFamily = RajdhaniFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = TextWhite
                                )
                            }
                            Text(
                                text = "${bassBoost / 10}%",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = SportOrange
                            )
                        }

                        Slider(
                            value = bassBoost.toFloat(),
                            onValueChange = { bassBoost = it.roundToInt().coerceIn(0, 600) },
                            valueRange = 0f..600f,
                            colors = SliderDefaults.colors(
                                thumbColor = SportOrange,
                                activeTrackColor = SportOrange,
                                inactiveTrackColor = SportCardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bass_boost_slider")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 5. Hi-Res Audio Engine Toggle
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SportCardSurfaceVariant),
                    border = BorderStroke(1.dp, SportCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Engine Audio Hi-Res 32-Bit",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = TextWhite
                            )
                            Text(
                                text = "Pemrosesan float 32-bit untuk FLAC/WAV/ALAC.",
                                fontFamily = OutfitFontFamily,
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                        Switch(
                            checked = hiResEnabled,
                            onCheckedChange = {
                                hiResEnabled = it
                                onToggleHiRes(it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = SportOrange,
                                uncheckedThumbColor = TextMuted,
                                uncheckedTrackColor = SportCardBorder
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = {
                        onApplyPreset(selectedPreset, bassBoost)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SportOrange,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("apply_eq_btn")
                ) {
                    Text(
                        text = "Simpan Pengaturan Audio",
                        fontFamily = RajdhaniFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
