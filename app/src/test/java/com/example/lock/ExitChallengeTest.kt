package com.example.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ExitChallengeTest {

    @Test
    fun arithmeticPuzzlesHaveExactAnswers() {
        val rng = Random(42)
        val regex = Regex("""\((\d+) × (\d+)\) ([+−]) (\d+) ([+−]) (\d+)""")
        repeat(100) {
            val puzzle = ExitChallengeEngine.generatePuzzle(rng, PuzzleKind.ARITHMETIC)
            val match = regex.matchEntire(puzzle.prompt)
            assertTrue("Unexpected arithmetic prompt format: ${puzzle.prompt}", match != null)
            val (aStr, bStr, op1, cStr, op2, dStr) = match!!.destructured
            val base = aStr.toInt() * bStr.toInt()
            val mid = if (op1 == "+") base + cStr.toInt() else base - cStr.toInt()
            val expected = if (op2 == "+") mid + dStr.toInt() else mid - dStr.toInt()
            assertEquals("Mismatch for ${puzzle.prompt}", expected, puzzle.answer)
            assertTrue("Answer should be positive: ${puzzle.prompt}", puzzle.answer > 0)
        }
    }

    @Test
    fun sequencePuzzlesHaveExactAnswersAcrossAllVariants() {
        val rng = Random(123)
        for (variant in 0..3) {
            repeat(40) {
                val puzzle = ExitChallengeEngine.generateSequencePuzzle(rng, forcedVariant = variant)
                val parts = puzzle.prompt.removeSuffix(", ?").split(", ").map { it.toInt() }
                assertEquals(5, parts.size)
                val expected = when (variant) {
                    0 -> {
                        val step = parts[1] - parts[0]
                        parts[4] + step
                    }
                    1 -> {
                        val d0 = parts[1] - parts[0]
                        val d1 = parts[2] - parts[1]
                        val inc = d1 - d0
                        val nextStep = (parts[4] - parts[3]) + inc
                        parts[4] + nextStep
                    }
                    2 -> {
                        val c = parts[1] - parts[0] * 2
                        parts[4] * 2 + c
                    }
                    else -> {
                        val plusA = parts[1] - parts[0]
                        parts[4] + plusA
                    }
                }
                assertEquals("Variant $variant mismatch for ${puzzle.prompt}", expected, puzzle.answer)
            }
        }
    }

    @Test
    fun fiveNumberSumPuzzlesHaveExactAnswers() {
        val rng = Random(999)
        repeat(100) {
            val puzzle = ExitChallengeEngine.generatePuzzle(rng, PuzzleKind.FIVE_NUM_SUM)
            val nums = puzzle.prompt.split(" + ").map { it.toInt() }
            assertEquals(5, nums.size)
            assertTrue(nums.all { it in 10..99 })
            assertEquals(nums.sum(), puzzle.answer)
        }
    }

    @Test
    fun wrongAnswerAddsPenaltyAndGeneratesNewPuzzle() {
        val rng = Random(7)
        val initial = ExitChallengeEngine.createInitialState(rng)
        assertEquals(14, initial.requiredCount)
        assertEquals(0, initial.solvedCount)

        val wrongInput = (initial.currentPuzzle.answer + 1).toString()
        val afterWrong = ExitChallengeEngine.submitAnswer(initial, wrongInput, rng)

        assertEquals(0, afterWrong.solvedCount)
        assertEquals(16, afterWrong.requiredCount)
        assertEquals(1, afterWrong.wrongCount)
        assertTrue(afterWrong.lastAttemptFailed)
        assertTrue(afterWrong.currentPuzzle.prompt != initial.currentPuzzle.prompt)
    }

    @Test
    fun penaltyCapsAtTwentyFourPuzzles() {
        val rng = Random(11)
        var state = ExitChallengeEngine.createInitialState(rng)

        repeat(20) {
            val wrong = (state.currentPuzzle.answer + 999).toString()
            state = ExitChallengeEngine.submitAnswer(state, wrong, rng)
        }

        assertEquals(ExitChallengeEngine.MAX_REQUIRED_PUZZLES, state.requiredCount)
        assertEquals(24, state.requiredCount)
    }

    @Test
    fun canExitRequiresBothTimeGateAndWorkGate() {
        val rng = Random(55)
        var state = ExitChallengeEngine.createInitialState(rng)

        // 1. Complete all 14 puzzles immediately, time = 0 -> cannot exit yet
        repeat(14) {
            state = ExitChallengeEngine.submitAnswer(state, state.currentPuzzle.answer.toString(), rng)
        }
        assertTrue(state.isWorkGatePassed)
        assertFalse(state.isTimeGatePassed)
        assertFalse(state.canExit)

        // 2. Advance to 419 seconds -> still cannot exit
        repeat(419) {
            state = ExitChallengeEngine.tickSecond(state)
        }
        assertEquals("0:01", state.formattedRemainingTime)
        assertFalse(state.canExit)

        // 3. Advance 1 more second (420s total) -> both gates pass -> canExit is true!
        state = ExitChallengeEngine.tickSecond(state)
        assertEquals("0:00", state.formattedRemainingTime)
        assertTrue(state.isTimeGatePassed)
        assertTrue(state.isWorkGatePassed)
        assertTrue(state.canExit)

        // 4. Verify time-only without work cannot exit
        var timeOnlyState = ExitChallengeEngine.createInitialState(rng)
        repeat(420) {
            timeOnlyState = ExitChallengeEngine.tickSecond(timeOnlyState)
        }
        assertTrue(timeOnlyState.isTimeGatePassed)
        assertFalse(timeOnlyState.isWorkGatePassed)
        assertFalse(timeOnlyState.canExit)
    }
}
