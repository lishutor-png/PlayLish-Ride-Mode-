package com.example.data.model

enum class AudioProfileMode(
    val id: String,
    val displayName: String,
    val shortDescription: String
) {
    BALANCED(
        id = "BALANCED",
        displayName = "Balanced",
        shortDescription = "Karakter suara natural tanpa pewarnaan EQ berlebih"
    ),
    VOCAL(
        id = "VOCAL",
        displayName = "Vocal",
        shortDescription = "Penekanan EQ ringan untuk kejernihan vokal (dapat dinonaktifkan)"
    ),
    BALANCED_PLUS(
        id = "BALANCED_PLUS",
        displayName = "Balanced Plus",
        shortDescription = "Karakter seimbang dengan vokal jelas & kontrol dinamika terkontrol"
    );

    companion object {
        fun fromId(id: String?): AudioProfileMode {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BALANCED_PLUS
        }
    }
}

data class UserSettings(
    val sleepTimerMinutes: Int = 30,
    val sleepModeFinishSong: Boolean = false,       // false: langsung mati; true: tunggu lagu selesai
    val sleepVolumeFade: Boolean = true,            // true: bertahap (fade-out); false: mendadak
    val sleepFadeDurationSeconds: Int = 30,         // Fade-out melembutkan suara 30 detik sebelum mati
    val hearingProtectionEnabled: Boolean = false,  // Nonaktif secara default agar volume normal tidak terpotong
    val maxSafeVolumePercent: Int = 100,            // 100% default (tidak memangkas volume pengguna)
    val targetSafeDb: Float = 0.0f,                 // target output in dB
    val equalizerPreset: String = "Flat",
    val bassBoostLevel: Int = 0,                    // 0 (nonaktif) hingga 600
    val hiResEngineEnabled: Boolean = true,
    val isShuffleEnabled: Boolean = false,
    val sortQueueByShuffleOrder: Boolean = false,
    val loudnessNormalizationEnabled: Boolean = false, // Dinonaktifkan sementara agar volume normal pulih
    val targetLoudnessLufs: Float = -16.0f,            // EBU R128 initial target (-16 LUFS)
    val audioProfileMode: String = AudioProfileMode.BALANCED.id,
    val vocalClarityEnabled: Boolean = false,          // Nonaktif secara default
    val dynamicControlEnabled: Boolean = false,        // Nonaktif secara default
    val truePeakLimiterEnabled: Boolean = false,       // Nonaktif secara default
    val truePeakCeilingDbtp: Float = -1.0f
)
