package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomCodeGeneratorTest {

    @Test
    fun generatedCodesAlwaysMatchLengthAndExcludeConfusingChars() {
        val forbidden = setOf('0', '1', 'O', 'I', 'L')
        repeat(200) {
            val code = RoomCodeGenerator.generate()
            assertEquals(6, code.length)
            assertTrue("Expected valid code: $code", RoomCodeGenerator.isValidCode(code))
            assertTrue(code.none { it in forbidden })
        }
    }

    @Test
    fun normalizeAndValidateHandlesSpacesDashesAndCase() {
        assertEquals("K7M4PQ", RoomCodeGenerator.normalizeCode("  k7m-4pq "))
        assertTrue(RoomCodeGenerator.isValidCode(RoomCodeGenerator.normalizeCode("k7m 4pq")))
        assertFalse(RoomCodeGenerator.isValidCode("ABC01O"))
        assertFalse(RoomCodeGenerator.isValidCode("ABCIL2"))
        assertFalse(RoomCodeGenerator.isValidCode("SHORT"))
    }

    @Test
    fun calculateRemainingSecondsHandlesLateJoinAndClamping() {
        val startMs = 1_000_000L
        // 25 min room, joined 10 min late -> 15 min (900s) left
        val remLate = RoomCodeGenerator.calculateRemainingSeconds(
            focusMinutes = 25,
            startAtMillis = startMs,
            nowMillis = startMs + 600_000L
        )
        assertEquals(900, remLate)

        // Joined after end -> 0s left
        val remExpired = RoomCodeGenerator.calculateRemainingSeconds(
            focusMinutes = 25,
            startAtMillis = startMs,
            nowMillis = startMs + 2_000_000L
        )
        assertEquals(0, remExpired)

        // Slight negative clock skew (client behind server by 2s) -> clamped to totalSeconds
        val remSkew = RoomCodeGenerator.calculateRemainingSeconds(
            focusMinutes = 25,
            startAtMillis = startMs,
            nowMillis = startMs - 2_000L
        )
        assertEquals(1500, remSkew)
    }

    @Test
    fun offlineDetectionTriggersStrictlyAfterTwoMinutes() {
        val now = 500_000L
        assertFalse(RoomCodeGenerator.isMemberOffline(now - 30_000L, now))
        assertFalse(RoomCodeGenerator.isMemberOffline(now - 120_000L, now))
        assertTrue(RoomCodeGenerator.isMemberOffline(now - 120_001L, now))
        assertFalse(RoomCodeGenerator.isMemberOffline(null, now))
    }
}
