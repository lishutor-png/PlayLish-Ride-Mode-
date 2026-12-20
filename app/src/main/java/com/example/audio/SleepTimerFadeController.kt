package com.example.audio

import kotlin.math.abs

/**
 * Single source of truth for Sleep Timer position-based fade-out options and calculation.
 *
 * Stage A (timer running): volume stays normal (multiplier = 1.0f).
 * Stage B (timer hits 0): computes `fadeStartPositionMs = durationMs - selectedFadeMs`
 *   (or `currentPositionMs` with `effectiveFadeDurationMs = remainingMs` when remaining < selectedFadeMs).
 * Stage C (playback position >= fadeStartPositionMs):
 *   `fadeProgress = clamp((currentPositionMs - fadeStartPositionMs) / effectiveFadeDurationMs, 0f, 1f)`
 *   `multiplier = 1f - fadeProgress`
 *   When `fadeProgress >= 1f`, playback stops safely at 0% volume.
 */
object SleepTimerFadeController {
    val VALID_FADE_DURATION_SECONDS: List<Int> = listOf(5, 10, 15, 20, 25)
    const val DEFAULT_FADE_DURATION_SECONDS: Int = 15

    data class SleepFadeTarget(
        val trackId: String,
        val isVault: Boolean,
        val fadeStartPositionMs: Long,
        val effectiveFadeDurationMs: Long,
        val originalVolume: Float
    )

    data class FadeEvaluation(
        val multiplier: Float,
        val progress: Float,
        val shouldStop: Boolean,
        val isFading: Boolean
    )

    fun normalizeFadeDurationSeconds(seconds: Int): Int {
        if (seconds in VALID_FADE_DURATION_SECONDS) return seconds
        if (seconds <= VALID_FADE_DURATION_SECONDS.first()) return VALID_FADE_DURATION_SECONDS.first()
        if (seconds >= VALID_FADE_DURATION_SECONDS.last()) return VALID_FADE_DURATION_SECONDS.last()
        return VALID_FADE_DURATION_SECONDS.minByOrNull { abs(it - seconds) } ?: DEFAULT_FADE_DURATION_SECONDS
    }

    fun prepareTarget(
        trackId: String,
        isVault: Boolean,
        currentPositionMs: Long,
        durationMs: Long,
        selectedFadeDurationSec: Int,
        originalVolume: Float
    ): SleepFadeTarget? {
        if (trackId.isBlank() || durationMs <= 0L) return null
        val safePos = currentPositionMs.coerceIn(0L, durationMs)
        val remainingMs = (durationMs - safePos).coerceAtLeast(0L)
        if (remainingMs <= 0L) return null

        val normalizedSec = normalizeFadeDurationSeconds(selectedFadeDurationSec)
        val requestedFadeMs = normalizedSec.toLong() * 1000L

        val (fadeStartMs, effectiveFadeMs) = if (remainingMs < requestedFadeMs) {
            safePos to remainingMs
        } else {
            (durationMs - requestedFadeMs).coerceAtLeast(0L) to requestedFadeMs
        }

        return SleepFadeTarget(
            trackId = trackId,
            isVault = isVault,
            fadeStartPositionMs = fadeStartMs,
            effectiveFadeDurationMs = effectiveFadeMs.coerceAtLeast(1L),
            originalVolume = originalVolume.coerceIn(0f, 1f)
        )
    }

    fun evaluate(
        target: SleepFadeTarget?,
        currentTrackId: String?,
        isVault: Boolean,
        currentPositionMs: Long
    ): FadeEvaluation {
        if (target == null || currentTrackId == null ||
            target.trackId != currentTrackId || target.isVault != isVault
        ) {
            return FadeEvaluation(
                multiplier = 1.0f,
                progress = 0.0f,
                shouldStop = false,
                isFading = false
            )
        }

        val safePos = currentPositionMs.coerceAtLeast(0L)
        if (safePos < target.fadeStartPositionMs) {
            return FadeEvaluation(
                multiplier = 1.0f,
                progress = 0.0f,
                shouldStop = false,
                isFading = false
            )
        }

        val elapsedInFade = (safePos - target.fadeStartPositionMs).toFloat()
        val progress = (elapsedInFade / target.effectiveFadeDurationMs.coerceAtLeast(1L).toFloat())
            .coerceIn(0f, 1f)
        val multiplier = (1f - progress).coerceIn(0f, 1f)
        return FadeEvaluation(
            multiplier = multiplier,
            progress = progress,
            shouldStop = progress >= 1.0f,
            isFading = true
        )
    }
}
