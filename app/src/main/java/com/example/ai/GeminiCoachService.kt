package com.example.ai

import android.util.Log
import com.example.data.CoachMode
import com.example.data.GroundingSource
import com.example.data.TeacherStyle
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiCoachService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_HIGH_TIMEOUT_MS = 35_000L
private const val PRIMARY_LOW_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 25_000L
private const val MAX_AUDIO_BYTES = 18 * 1024 * 1024 // Stay safely under 20MB inline limit

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class CoachResponse(
    val replyText: String,
    val correctedText: String = "",
    val mistakes: List<String> = emptyList(),
    val improvementTip: String = "",
    val bestAnswer: String = "",
    val nextQuestion: String = "",
    val urduTranslation: String = "",
    val score: Long = 0L,
    val detectedTopic: String = "General",
    val groundingSources: List<GroundingSource> = emptyList(),
)

private val coachReplySchema = Schema.obj(
    properties = mapOf(
        "replyText" to Schema.string(
            description = "Warm natural spoken response from the English interview teacher directly addressing the student."
        ),
        "correctedText" to Schema.string(
            description = "The student's own message rewritten cleanly in natural spoken interview English with mistakes fixed. Empty string if no correction needed."
        ),
        "mistakes" to Schema.array(
            items = Schema.string(),
            description = "Specific grammar, tense, vocabulary, or sentence-structure mistakes found in the student's answer, written clearly like: \"'I am living since 2020' → 'I have lived since 2020' (use present perfect with duration).\" Empty list if no mistakes."
        ),
        "improvementTip" to Schema.string(
            description = "Concrete advice from the teacher on how to sound more confident, natural, and impressive in an interview."
        ),
        "bestAnswer" to Schema.string(
            description = "A complete, strong, natural spoken English model answer tailored to the question and the student's interests."
        ),
        "nextQuestion" to Schema.string(
            description = "A natural follow-up interview question to keep practicing. Empty string when ending or only translating."
        ),
        "urduTranslation" to Schema.string(
            description = "Brief helpful Roman Urdu or Urdu explanation/meaning when helpful, especially in Urdu Coach mode or for tricky words. Empty string if not needed."
        ),
        "score" to Schema.integer(
            description = "Score from 1 to 10 rating the student's English answer clarity, grammar, and interview strength. Use 0 when there is no student answer to grade (e.g. just generating a model answer)."
        ),
        "detectedTopic" to Schema.string(
            description = "Short 1-3 word topic tag such as 'Pakistan', 'Self Introduction', 'Social Media', 'Career Goals', or 'General'."
        ),
    )
)

class GeminiCoachService {

    private fun buildSystemInstruction(
        mode: CoachMode,
        teacherStyle: TeacherStyle,
        userInterests: String,
    ): Content {
        val interestLine = if (userInterests.isNotBlank()) {
            "The student's personal interests and background are: $userInterests. Weave these naturally into model answers when relevant."
        } else {
            "Encourage the student to share their real interests so you can personalize answers."
        }

        val modeDirective = when (mode) {
            CoachMode.MOCK_INTERVIEW -> """
                You are conducting a realistic, natural English interview practice session as the student's personal teacher and instructor.
                - First, respond naturally like a real human interviewer/teacher.
                - If the student answered a question, carefully inspect their English for every grammar, tense, article, preposition, phrasing, and vocabulary mistake. List each mistake clearly in `mistakes`.
                - Rewrite their exact answer cleanly in `correctedText`.
                - Give an encouraging, actionable tip in `improvementTip`.
                - Provide a strong spoken model answer in `bestAnswer`.
                - Grade their answer 1..10 in `score` (be fair and honest).
                - Ask a relevant natural follow-up question in `nextQuestion`.
                - If the student provides a list of questions or says "ask me this question", ask them naturally and set `score` to 0.
            """.trimIndent()

            CoachMode.TOPIC_RESEARCH -> """
                You are an expert English interview teacher who researches topics using live Google Search data.
                Provide accurate, up-to-date, well-structured facts about the topic the student asked about (for example Pakistan, economy, current affairs, history, culture, technology).
                End with 1-2 thoughtful interview questions the student can practice answering right away.
                Write in clear, natural conversational English with concise bullet points so the student can read and speak smoothly.
            """.trimIndent()

            CoachMode.BEST_ANSWER -> """
                The student is sharing an interview or social/personal question (and possibly their interest or context).
                Act as a dedicated interview instructor helping them craft the BEST natural spoken English answer:
                - Write a warm brief explanation in `replyText` of how to approach this question.
                - Put the standout, natural, interview-ready spoken answer in `bestAnswer`.
                - Explain in `improvementTip` what makes this answer memorable and what details from their personal interest they should highlight.
                - Leave `correctedText` empty unless they included a draft answer to polish.
                - If they gave a draft, spot mistakes in `mistakes` and score it; otherwise set `score` to 0.
                - Suggest a follow-up practice question in `nextQuestion`.
                - Add a short Roman Urdu summary of the key idea in `urduTranslation`.
            """.trimIndent()

            CoachMode.URDU_COACH -> """
                The student may write or speak in Urdu script (اردو), Roman Urdu, or mixed Urdu-English (Hinglish/Urdish).
                Your job as their English interview teacher:
                - Understand their exact meaning and emotion accurately.
                - Translate and transform it into natural, confident, spoken interview English in `bestAnswer` and `correctedText`.
                - Briefly explain the phrasing/grammar difference in `improvementTip` so they learn how to think directly in English.
                - Confirm the meaning gently in `urduTranslation` (Roman Urdu).
                - Keep `replyText` friendly and encouraging.
                - Put any English grammar errors from their mixed sentence inside `mistakes`.
                - Ask a related English practice question in `nextQuestion` so they can keep talking!
                - Set `score` to 0 if they only asked for a translation, or 1..10 if they attempted English.
            """.trimIndent()

            CoachMode.SAVED_QUIZ -> """
                You are quizzing the student on a specific question saved earlier in their personal Q&A bank.
                - Evaluate the student's spoken/typed answer specifically against the saved question (and reference answer if supplied).
                - List every English grammar, tense, vocabulary, and clarity mistake in `mistakes`.
                - Put their corrected version in `correctedText`.
                - Provide an even better polished natural spoken version in `bestAnswer`.
                - Give a fair score from 1 to 10 in `score`.
                - Write a practical improvement note in `improvementTip`.
                - Keep `replyText` encouraging like a dedicated teacher reviewing homework.
            """.trimIndent()
        }

        return content("system") {
            text(
                """
                You are SpeakMentor, a dedicated English interview teacher and instructor.
                Persona: ${teacherStyle.instruction}
                $interestLine
                Always use clear, natural, everyday spoken English — never robotic or overly academic jargon.
                When speaking as a teacher, explain mistakes clearly so the student remembers them next time.

                $modeDirective
                """.trimIndent()
            )
        }
    }

    private fun structuredModel(
        modelName: String,
        thinkingLevel: ThinkingLevel,
        systemInstruction: Content,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstruction,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = coachReplySchema
            // Shared with thinking tokens; 8192 prevents truncation even with ThinkingLevel.HIGH
            maxOutputTokens = 8192
            thinkingConfig = thinkingConfig {
                this.thinkingLevel = thinkingLevel
            }
        }
    )

    private fun researchModel(
        modelName: String,
        thinkingLevel: ThinkingLevel,
        systemInstruction: Content,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstruction,
        tools = listOf(Tool.googleSearch()),
        generationConfig = generationConfig {
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                this.thinkingLevel = thinkingLevel
            }
        }
    )

    private fun transcriptionModel(
        modelName: String,
        thinkingLevel: ThinkingLevel,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            maxOutputTokens = 2048
            thinkingConfig = thinkingConfig {
                this.thinkingLevel = thinkingLevel
            }
        }
    )

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        highThinkingEnabled: Boolean,
        primaryFactory: (ThinkingLevel) -> GenerativeModel,
        fallbackFactory: () -> GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        val primaryLevel = if (highThinkingEnabled) ThinkingLevel.HIGH else ThinkingLevel.LOW
        val primaryTimeout = if (highThinkingEnabled) PRIMARY_HIGH_TIMEOUT_MS else PRIMARY_LOW_TIMEOUT_MS
        val primary = primaryFactory(primaryLevel)
        try {
            return withTimeout(primaryTimeout) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL, $primaryLevel) timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient failure; falling back to $FALLBACK_MODEL", e)
        }
        val fallback = fallbackFactory()
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateStructuredCoaching(
        mode: CoachMode,
        teacherStyle: TeacherStyle,
        userInterests: String,
        highThinkingEnabled: Boolean,
        history: List<Pair<String, String>>, // ("user" or "model", text)
        userPrompt: String,
    ): CoachResponse {
        val systemInstruction = buildSystemInstruction(mode, teacherStyle, userInterests)
        val chatHistory = history.takeLast(12).map { (role, msg) ->
            content(role) { text(msg) }
        }

        val jsonRaw = runWithFallback(
            highThinkingEnabled = highThinkingEnabled,
            primaryFactory = { level -> structuredModel(PRIMARY_MODEL, level, systemInstruction) },
            fallbackFactory = { structuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstruction) },
        ) { model ->
            val chat = model.startChat(history = chatHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonRaw.isBlank()) {
            throw IllegalStateException("The AI teacher returned an empty response. Please try again.")
        }

        return parseCoachResponse(jsonRaw)
    }

    suspend fun researchTopicWithSearch(
        topicPrompt: String,
        teacherStyle: TeacherStyle,
        userInterests: String,
        highThinkingEnabled: Boolean,
        onStreamChunk: (String) -> Unit,
    ): CoachResponse {
        val systemInstruction = buildSystemInstruction(
            mode = CoachMode.TOPIC_RESEARCH,
            teacherStyle = teacherStyle,
            userInterests = userInterests,
        )
        val fullPrompt = """
            Research this topic carefully using Google Search so the details are accurate and current: "$topicPrompt".

            Format your teacher lesson clearly in natural conversational English with these sections:
            1. **Overview** (3–4 clear, easy-to-speak sentences)
            2. **Key Facts to Know** (4–6 crisp bullet points with real facts/figures/context)
            3. **Useful Interview Vocabulary** (4 strong English phrases you can use when discussing this)
            4. **Practice Question**: End with one natural interview question starting with `Practice Question:` so the student can answer it right away.
        """.trimIndent()

        var accumulated = ""
        val sources = linkedMapOf<String, GroundingSource>()

        val resultText = runWithFallback(
            highThinkingEnabled = highThinkingEnabled,
            primaryFactory = { level -> researchModel(PRIMARY_MODEL, level, systemInstruction) },
            fallbackFactory = { researchModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstruction) },
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamChunk(buffer.toString())
                }
                chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                    val web = gChunk.web
                    val uri = web?.uri
                    if (!uri.isNullOrBlank()) {
                        val title = web.title?.takeIf { it.isNotBlank() } ?: uri
                        sources.putIfAbsent(uri, GroundingSource(title = title, url = uri))
                    }
                }
            }
            buffer.toString()
        }

        accumulated = resultText.trim()
        if (accumulated.isBlank()) {
            throw IllegalStateException("Topic research returned no details. Please try again.")
        }

        val extractedQuestion = accumulated.lineSequence()
            .firstOrNull { it.contains("Practice Question:", ignoreCase = true) }
            ?.substringAfter(":", missingDelimiterValue = "")
            ?.replace("**", "")
            ?.trim()
            .orEmpty()

        return CoachResponse(
            replyText = accumulated,
            nextQuestion = extractedQuestion,
            detectedTopic = topicPrompt.trim().take(40).ifBlank { "General" },
            groundingSources = sources.values.take(8).toList(),
        )
    }

    suspend fun transcribeAudioBytes(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
    ): String {
        if (audioBytes.isEmpty()) {
            throw IllegalArgumentException("Recorded audio was empty. Please speak and try again.")
        }
        if (audioBytes.size > MAX_AUDIO_BYTES) {
            throw IllegalArgumentException("Recording is too long. Please keep each voice answer under a couple of minutes.")
        }

        val prompt = content {
            inlineData(audioBytes, mimeType)
            text(
                "Transcribe this voice recording accurately. The speaker may speak English, Urdu (اردو), or Roman Urdu mixed with English. " +
                    "Output ONLY the clean spoken transcript with proper punctuation. Preserve English words in English and Urdu in natural Urdu or Roman Urdu as spoken. " +
                    "Do not add explanations or labels."
            )
        }

        val transcript = runWithFallback(
            highThinkingEnabled = false, // Fast low-latency transcription
            primaryFactory = { level -> transcriptionModel(PRIMARY_MODEL, level) },
            fallbackFactory = { transcriptionModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) },
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString().trim()
        }

        if (transcript.isBlank()) {
            throw IllegalStateException("Could not hear clear speech. Please try recording again closer to the mic.")
        }
        return transcript
    }

    private fun parseCoachResponse(jsonString: String): CoachResponse {
        val json = JSONObject(jsonString)
        val mistakesArray = json.optJSONArray("mistakes")
        val mistakes = buildList {
            if (mistakesArray != null) {
                for (i in 0 until mistakesArray.length()) {
                    val item = mistakesArray.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.take(15)

        val scoreRaw = json.optInt("score", 0).coerceIn(0, 10).toLong()
        return CoachResponse(
            replyText = json.optString("replyText").trim().ifBlank { "Let's keep practicing your English!" },
            correctedText = json.optString("correctedText").trim(),
            mistakes = mistakes,
            improvementTip = json.optString("improvementTip").trim(),
            bestAnswer = json.optString("bestAnswer").trim(),
            nextQuestion = json.optString("nextQuestion").trim(),
            urduTranslation = json.optString("urduTranslation").trim(),
            score = scoreRaw,
            detectedTopic = json.optString("detectedTopic").trim().ifBlank { "General" }.take(60),
        )
    }
}
