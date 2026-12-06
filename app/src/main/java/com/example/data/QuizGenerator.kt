package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class QuizQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

class QuizGenerator {

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = quizResponseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    /**
     * Generates exactly 5 multiple-choice active-recall questions for the study topic.
     * Uses structured JSON schema output and a 15-second total timeout budget with automatic
     * transient failover to Gemini 3.5 Flash-Lite. Never throws; returns Result.failure on error.
     */
    suspend fun generateQuiz(
        subject: String,
        taskTitle: String?,
        studiedNotes: String
    ): Result<List<QuizQuestion>> {
        val cleanSubject = subject.trim().ifEmpty { "General Study" }
        val cleanNotes = studiedNotes.trim().ifEmpty { cleanSubject }
        val cleanTask = taskTitle?.trim()?.takeIf { it.isNotEmpty() }

        val prompt = buildString {
            appendLine("Create an active-recall quiz with exactly $REQUIRED_QUESTION_COUNT multiple-choice questions for a student who just finished a study session.")
            appendLine("Subject: $cleanSubject")
            if (cleanTask != null) {
                appendLine("Study goal: $cleanTask")
            }
            appendLine("What the student studied: $cleanNotes")
            appendLine("Rules:")
            appendLine("- Return exactly $REQUIRED_QUESTION_COUNT questions in the 'questions' JSON array.")
            appendLine("- Each question must have exactly 4 distinct, concise options.")
            appendLine("- 'correctIndex' must be an integer 0, 1, 2, or 3 matching the correct option.")
            appendLine("- 'explanation' must be a single clear one-line explanation.")
            appendLine("- Test conceptual recall and understanding, not trick wording.")
        }

        return try {
            val rawJson = withTimeout(TOTAL_TIMEOUT_MS) {
                runWithTransientFallback { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                        }
                    }
                    buffer.toString()
                }
            }
            parseQuizJson(rawJson)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Recall quiz generation timed out after ${TOTAL_TIMEOUT_MS}ms", e)
            Result.failure(Exception("Quiz generation timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Recall quiz generation failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Could not generate quiz. Please retry.", e))
        }
    }

    private suspend fun <T> runWithTransientFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary quiz model timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary quiz model hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    companion object {
        private const val TAG = "QuizGenerator"
        private const val PRIMARY_MODEL = "gemini-3.8-flash"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val TOTAL_TIMEOUT_MS = 15_000L
        private const val PRIMARY_TIMEOUT_MS = 8_500L
        private const val FALLBACK_TIMEOUT_MS = 6_500L
        const val REQUIRED_QUESTION_COUNT = 5

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        private val quizQuestionSchema = Schema.obj(
            properties = mapOf(
                "question" to Schema.string(description = "A concise active-recall question"),
                "options" to Schema.array(
                    items = Schema.string(),
                    description = "Exactly 4 concise multiple-choice options"
                ),
                "correctIndex" to Schema.integer(description = "Zero-based index (0 to 3) of the right option"),
                "explanation" to Schema.string(description = "One-line explanation of the right answer")
            )
        )

        private val quizResponseSchema = Schema.obj(
            properties = mapOf(
                "questions" to Schema.array(
                    items = quizQuestionSchema,
                    description = "Exactly 5 multiple-choice questions"
                )
            )
        )

        internal fun parseQuizJson(rawJson: String): Result<List<QuizQuestion>> {
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("The AI returned an empty quiz response."))
            }
            return try {
                val root = JSONObject(rawJson)
                val questionsArray = root.optJSONArray("questions")
                    ?: return Result.failure(IllegalStateException("Quiz response is missing questions."))

                val parsed = ArrayList<QuizQuestion>(REQUIRED_QUESTION_COUNT)
                for (i in 0 until questionsArray.length()) {
                    val item = questionsArray.optJSONObject(i) ?: continue
                    val questionText = item.optString("question", "").trim()
                    val explanationText = item.optString("explanation", "").trim()
                    val optionsArray = item.optJSONArray("options") ?: continue
                    if (optionsArray.length() != 4) continue

                    val options = (0 until 4).map { idx ->
                        optionsArray.optString(idx, "").trim()
                    }
                    if (questionText.isEmpty() || explanationText.isEmpty() || options.any { it.isEmpty() }) {
                        continue
                    }

                    val correctIndex = item.optInt("correctIndex", -1)
                    if (correctIndex !in 0..3) continue

                    parsed.add(
                        QuizQuestion(
                            question = questionText,
                            options = options,
                            correctIndex = correctIndex,
                            explanation = explanationText
                        )
                    )
                }

                if (parsed.size < REQUIRED_QUESTION_COUNT) {
                    Result.failure(
                        IllegalStateException("Could not build all $REQUIRED_QUESTION_COUNT recall questions. Please retry.")
                    )
                } else {
                    Result.success(parsed.take(REQUIRED_QUESTION_COUNT))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed parsing quiz JSON", e)
                Result.failure(Exception("Could not read quiz questions. Please retry.", e))
            }
        }
    }
}
