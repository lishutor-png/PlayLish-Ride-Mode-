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
    val hearingProtectionEnabled: Boolean = true,   // Batas aman telinga
    val maxSafeVolumePercent: Int = 75,             // 75% max cap
    val targetSafeDb: Float = -12.0f,               // target output in dB
    val equalizerPreset: String = "Balanced Plus",
    val bassBoostLevel: Int = 200,                  // 0 to 1000 (safe clamped)
    val hiResEngineEnabled: Boolean = true,
    val isShuffleEnabled: Boolean = false,
    val sortQueueByShuffleOrder: Boolean = false,
    val loudnessNormalizationEnabled: Boolean = true,  // EBU R128 Loudness Normalization
    val targetLoudnessLufs: Float = -16.0f,            // EBU R128 initial target (-16 LUFS)
    val audioProfileMode: String = AudioProfileMode.BALANCED_PLUS.id,
    val vocalClarityEnabled: Boolean = true,           // Toggleable light vocal EQ
    val dynamicControlEnabled: Boolean = true,         // Optional light dynamic control
    val truePeakLimiterEnabled: Boolean = true,        // -1.0 dBTP True Peak protection
    val truePeakCeilingDbtp: Float = -1.0f
)
