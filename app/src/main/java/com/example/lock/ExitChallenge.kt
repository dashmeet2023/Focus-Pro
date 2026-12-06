package com.example.lock

import kotlin.random.Random

enum class PuzzleKind(val label: String) {
    ARITHMETIC("Arithmetic"),
    SEQUENCE("Number Sequence"),
    FIVE_NUM_SUM("Five-Number Sum")
}

data class ExitPuzzle(
    val kind: PuzzleKind,
    val prompt: String,
    val answer: Int
)

data class ExitChallengeState(
    val elapsedSeconds: Int = 0,
    val solvedCount: Int = 0,
    val requiredCount: Int = ExitChallengeEngine.INITIAL_REQUIRED_PUZZLES,
    val wrongCount: Int = 0,
    val currentPuzzle: ExitPuzzle,
    val lastAttemptFailed: Boolean = false
) {
    val remainingTimeSeconds: Int
        get() = (ExitChallengeEngine.MIN_TIME_SECONDS - elapsedSeconds).coerceAtLeast(0)

    val isTimeGatePassed: Boolean
        get() = elapsedSeconds >= ExitChallengeEngine.MIN_TIME_SECONDS

    val isWorkGatePassed: Boolean
        get() = solvedCount >= requiredCount

    val canExit: Boolean
        get() = isTimeGatePassed && isWorkGatePassed

    val timeProgress: Float
        get() = (elapsedSeconds.toFloat() / ExitChallengeEngine.MIN_TIME_SECONDS.toFloat())
            .coerceIn(0f, 1f)

    val workProgress: Float
        get() = if (requiredCount <= 0) 1f
        else (solvedCount.toFloat() / requiredCount.toFloat()).coerceIn(0f, 1f)

    val formattedRemainingTime: String
        get() {
            val rem = remainingTimeSeconds
            val mins = rem / 60
            val secs = rem % 60
            return "$mins:${secs.toString().padStart(2, '0')}"
        }
}

object ExitChallengeEngine {
    const val MIN_TIME_SECONDS = 420
    const val INITIAL_REQUIRED_PUZZLES = 14
    const val WRONG_ANSWER_PENALTY = 2
    const val MAX_REQUIRED_PUZZLES = 24

    fun createInitialState(random: Random = Random.Default): ExitChallengeState {
        return ExitChallengeState(
            elapsedSeconds = 0,
            solvedCount = 0,
            requiredCount = INITIAL_REQUIRED_PUZZLES,
            wrongCount = 0,
            currentPuzzle = generatePuzzle(random),
            lastAttemptFailed = false
        )
    }

    fun tickSecond(state: ExitChallengeState): ExitChallengeState {
        return state.copy(elapsedSeconds = state.elapsedSeconds + 1)
    }

    fun submitAnswer(
        state: ExitChallengeState,
        rawInput: String,
        random: Random = Random.Default
    ): ExitChallengeState {
        val normalized = rawInput.trim().replace('−', '-')
        val parsed = normalized.toIntOrNull()
        val isCorrect = parsed != null && parsed == state.currentPuzzle.answer

        val nextPuzzle = generateNextDistinctPuzzle(state.currentPuzzle, random)

        return if (isCorrect) {
            state.copy(
                solvedCount = state.solvedCount + 1,
                currentPuzzle = nextPuzzle,
                lastAttemptFailed = false
            )
        } else {
            val penalizedRequired = (state.requiredCount + WRONG_ANSWER_PENALTY)
                .coerceAtMost(MAX_REQUIRED_PUZZLES)
            state.copy(
                requiredCount = penalizedRequired,
                wrongCount = state.wrongCount + 1,
                currentPuzzle = nextPuzzle,
                lastAttemptFailed = true
            )
        }
    }

    private fun generateNextDistinctPuzzle(previous: ExitPuzzle, random: Random): ExitPuzzle {
        repeat(4) {
            val candidate = generatePuzzle(random)
            if (candidate.prompt != previous.prompt) return candidate
        }
        return generatePuzzle(random)
    }

    fun generatePuzzle(
        random: Random = Random.Default,
        forcedKind: PuzzleKind? = null
    ): ExitPuzzle {
        val kind = forcedKind ?: PuzzleKind.entries[random.nextInt(PuzzleKind.entries.size)]
        return when (kind) {
            PuzzleKind.ARITHMETIC -> generateArithmeticPuzzle(random)
            PuzzleKind.SEQUENCE -> generateSequencePuzzle(random)
            PuzzleKind.FIVE_NUM_SUM -> generateFiveNumSumPuzzle(random)
        }
    }

    internal fun generateArithmeticPuzzle(random: Random): ExitPuzzle {
        val a = random.nextInt(14, 65)
        val b = random.nextInt(3, 10)
        val product = a * b
        val subtractFirst = random.nextBoolean()

        return if (subtractFirst) {
            // (a × b) − c + d, keeping intermediate positive
            val maxC = (product - 10).coerceAtLeast(15).coerceAtMost(99)
            val c = random.nextInt(12, maxC + 1)
            val d = random.nextInt(11, 89)
            val answer = product - c + d
            ExitPuzzle(
                kind = PuzzleKind.ARITHMETIC,
                prompt = "($a × $b) − $c + $d",
                answer = answer
            )
        } else {
            // (a × b) + c − d, keeping result positive
            val c = random.nextInt(12, 89)
            val maxD = (product + c - 10).coerceAtMost(99)
            val d = random.nextInt(11, maxD + 1)
            val answer = product + c - d
            ExitPuzzle(
                kind = PuzzleKind.ARITHMETIC,
                prompt = "($a × $b) + $c − $d",
                answer = answer
            )
        }
    }

    internal fun generateSequencePuzzle(
        random: Random,
        forcedVariant: Int? = null
    ): ExitPuzzle {
        val variant = forcedVariant ?: random.nextInt(4)
        val terms = IntArray(6)

        when (variant) {
            0 -> {
                // Constant step: a, a+d, a+2d, ...
                val start = random.nextInt(4, 45)
                val step = random.nextInt(7, 29)
                for (i in 0 until 6) {
                    terms[i] = start + i * step
                }
            }
            1 -> {
                // Growing step: +d, +(d+inc), +(d+2*inc), ...
                var current = random.nextInt(3, 25)
                var step = random.nextInt(3, 12)
                val inc = random.nextInt(2, 8)
                terms[0] = current
                for (i in 1 until 6) {
                    current += step
                    terms[i] = current
                    step += inc
                }
            }
            2 -> {
                // ×2 + c (e.g. 3, 7, 15, 31, 63, ?)
                var current = random.nextInt(2, 8)
                val c = random.nextInt(1, 6)
                terms[0] = current
                for (i in 1 until 6) {
                    current = current * 2 + c
                    terms[i] = current
                }
            }
            else -> {
                // Alternating +a / −b (with a > b so sequence rises cleanly)
                val b = random.nextInt(3, 14)
                val a = b + random.nextInt(5, 19)
                var current = random.nextInt(12, 40)
                terms[0] = current
                for (i in 1 until 6) {
                    current = if (i % 2 == 1) current + a else current - b
                    terms[i] = current
                }
            }
        }

        val prompt = "${terms[0]}, ${terms[1]}, ${terms[2]}, ${terms[3]}, ${terms[4]}, ?"
        return ExitPuzzle(
            kind = PuzzleKind.SEQUENCE,
            prompt = prompt,
            answer = terms[5]
        )
    }

    internal fun generateFiveNumSumPuzzle(random: Random): ExitPuzzle {
        val nums = List(5) { random.nextInt(11, 100) }
        return ExitPuzzle(
            kind = PuzzleKind.FIVE_NUM_SUM,
            prompt = nums.joinToString(" + "),
            answer = nums.sum()
        )
    }
}
