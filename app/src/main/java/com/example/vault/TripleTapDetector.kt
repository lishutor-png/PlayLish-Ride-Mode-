package com.example.vault

/**
 * Detects rapid triple-tap gestures within a configurable timeout window.
 * Used as the discreet entry trigger on the PlayLish Ride Mode logo.
 */
class TripleTapDetector(
    private val timeoutWindowMs: Long = 900L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val tapTimestamps = mutableListOf<Long>()

    fun registerTap(): Boolean {
        val now = clock()
        tapTimestamps.removeAll { now - it > timeoutWindowMs }
        tapTimestamps.add(now)
        return if (tapTimestamps.size >= 3) {
            tapTimestamps.clear()
            true
        } else {
            false
        }
    }

    fun reset() {
        tapTimestamps.clear()
    }
}
