package com.example.data

import java.security.SecureRandom

/**
 * Generates and validates 6-character Group Study Room codes using an unambiguous
 * alphabet (A-Z and 2-9, excluding confusing characters 0, O, 1, I, L) and provides
 * shared timing/offline calculation helpers.
 */
object RoomCodeGenerator {
    const val CODE_LENGTH = 6
    const val MAX_MEMBERS = 20
    const val MIN_FOCUS_MINUTES = 5
    const val MAX_FOCUS_MINUTES = 180
    const val HEARTBEAT_INTERVAL_MS = 30_000L
    const val OFFLINE_THRESHOLD_MS = 120_000L

    // 31 unambiguous characters: A-Z minus I, L, O; 2-9 minus 0, 1
    const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private val CODE_REGEX = Regex("^[A-HJ-KM-NP-Z2-9]{6}$")
    private val random = SecureRandom()

    fun generate(): String {
        val chars = CharArray(CODE_LENGTH)
        for (i in 0 until CODE_LENGTH) {
            chars[i] = ALPHABET[random.nextInt(ALPHABET.length)]
        }
        return String(chars)
    }

    fun normalizeCode(raw: String): String {
        return raw.trim()
            .uppercase()
            .replace(" ", "")
            .replace("-", "")
    }

    fun isValidCode(code: String): Boolean = CODE_REGEX.matches(code)

    /**
     * Computes remaining seconds for a RUNNING room given [focusMinutes] and [startAtMillis].
     * Clamps to 0..totalSeconds so slight client/server clock skew never produces values
     * larger than the planned session duration or negative numbers.
     */
    fun calculateRemainingSeconds(
        focusMinutes: Int,
        startAtMillis: Long?,
        nowMillis: Long
    ): Int {
        val totalSeconds = focusMinutes.coerceIn(MIN_FOCUS_MINUTES, MAX_FOCUS_MINUTES) * 60
        if (startAtMillis == null) return totalSeconds
        val elapsedSeconds = ((nowMillis - startAtMillis) / 1000L).toInt().coerceAtLeast(0)
        return (totalSeconds - elapsedSeconds).coerceIn(0, totalSeconds)
    }

    /**
     * Returns true when a member's lastSeen timestamp is strictly older than [thresholdMs]
     * (default 2 minutes = 120,000 ms).
     */
    fun isMemberOffline(
        lastSeenMillis: Long?,
        nowMillis: Long,
        thresholdMs: Long = OFFLINE_THRESHOLD_MS
    ): Boolean {
        if (lastSeenMillis == null) return false
        return (nowMillis - lastSeenMillis) > thresholdMs
    }
}
