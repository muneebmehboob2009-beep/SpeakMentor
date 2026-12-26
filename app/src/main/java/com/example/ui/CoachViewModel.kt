package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.CoachResponse
import com.example.ai.GeminiCoachService
import com.example.data.ChatMessage
import com.example.data.CoachMode
import com.example.data.CoachPreferencesStore
import com.example.data.CoachSettings
import com.example.data.DataState
import com.example.data.InterviewRepository
import com.example.data.InterviewSession
import com.example.data.MessageRole
import com.example.data.QaSource
import com.example.data.SavedQa
import com.example.data.TeacherStyle
import com.example.voice.TeacherSpeaker
import com.example.voice.VoiceRecorder
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "CoachViewModel"
private const val STOP_TIMEOUT_MS = 5000L

@OptIn(ExperimentalCoroutinesApi::class)
class CoachViewModel(
    private val repository: InterviewRepository,
    private val aiService: GeminiCoachService,
    private val prefsStore: CoachPreferencesStore,
    private val voiceRecorder: VoiceRecorder,
    private val teacherSpeaker: TeacherSpeaker,
    private val currentUserId: String,
) : ViewModel() {

    val settings: StateFlow<CoachSettings> = prefsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CoachSettings())

    val speakingMessageId: StateFlow<String?> = teacherSpeaker.speakingMessageId

    val savedQasState: StateFlow<DataState<List<SavedQa>>> = repository.observeSavedQas(currentUserId)
        .map<List<SavedQa>, DataState<List<SavedQa>>> { DataState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing saved Q&As", firestoreError ?: error)
            emit(DataState.Error((firestoreError ?: error).localizedMessage ?: "Failed to load saved Q&As."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataState.Loading)

    val sessionsState: StateFlow<DataState<List<InterviewSession>>> = repository.observeSessions(currentUserId)
        .map<List<InterviewSession>, DataState<List<InterviewSession>>> { DataState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing sessions", firestoreError ?: error)
            emit(DataState.Error((firestoreError ?: error).localizedMessage ?: "Failed to load history."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataState.Loading)

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    val activeMessagesState: StateFlow<DataState<List<ChatMessage>>> = _activeSessionId
        .flatMapLatest { sessionId ->
            if (sessionId.isNullOrBlank()) {
                flowOf<DataState<List<ChatMessage>>>(DataState.Success(emptyList()))
            } else {
                repository.observeMessages(currentUserId, sessionId)
                    .map<List<ChatMessage>, DataState<List<ChatMessage>>> { DataState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        Log.w(TAG, "Error observing session messages", firestoreError ?: error)
                        emit(
                            DataState.Error(
                                (firestoreError ?: error).localizedMessage ?: "Failed to load messages."
                            )
                        )
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataState.Success(emptyList()))

    private val _activeMode = MutableStateFlow(CoachMode.MOCK_INTERVIEW)
    val activeMode: StateFlow<CoachMode> = _activeMode.asStateFlow()

    private val _inputDraft = MutableStateFlow("")
    val inputDraft: StateFlow<String> = _inputDraft.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds: StateFlow<Int> = _recordingSeconds.asStateFlow()

    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    private val _quizQueue = MutableStateFlow<List<SavedQa>>(emptyList())
    val quizQueue: StateFlow<List<SavedQa>> = _quizQueue.asStateFlow()

    private val _quizIndex = MutableStateFlow(0)
    val quizIndex: StateFlow<Int> = _quizIndex.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var timerJob: Job? = null

    fun updateDraft(text: String) {
        _inputDraft.value = text
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun selectMode(mode: CoachMode) {
        _activeMode.value = mode
        _errorMessage.value = null
        if (mode == CoachMode.SAVED_QUIZ && _quizQueue.value.isEmpty()) {
            val saved = (savedQasState.value as? DataState.Success)?.data.orEmpty()
            if (saved.isNotEmpty()) {
                startSavedQuiz(saved)
            }
        }
    }

    fun startNewSession(mode: CoachMode = _activeMode.value) {
        teacherSpeaker.stop()
        _activeSessionId.value = null
        _activeMode.value = mode
        _quizQueue.value = emptyList()
        _quizIndex.value = 0
        _streamingText.value = ""
        _errorMessage.value = null
    }

    fun openSession(session: InterviewSession) {
        teacherSpeaker.stop()
        _activeMode.value = session.modeEnum
        _activeSessionId.value = session.id
        _quizQueue.value = emptyList()
        _quizIndex.value = 0
        _streamingText.value = ""
        _errorMessage.value = null
    }

    fun startSavedQuiz(questions: List<SavedQa>) {
        if (questions.isEmpty()) {
            _snackbarMessage.value = "Save a few questions first to start a quiz."
            return
        }
        teacherSpeaker.stop()
        _activeMode.value = CoachMode.SAVED_QUIZ
        _quizQueue.value = questions
        _quizIndex.value = 0
        _errorMessage.value = null

        viewModelScope.launch {
            _isGenerating.value = true
            try {
                val first = questions.first()
                val title = if (questions.size == 1) {
                    "Quiz: ${first.topic}"
                } else {
                    "Saved Q&A Quiz (${questions.size} questions)"
                }
                val sessionId = repository.createSession(
                    userId = currentUserId,
                    title = title,
                    mode = CoachMode.SAVED_QUIZ,
                    topic = first.topic,
                    summary = "Practicing ${questions.size} saved question(s) from your bank.",
                ).getOrThrow()
                _activeSessionId.value = sessionId

                val prompt = "Let's practice your saved questions! Here is Question 1 of ${questions.size}:\n\n\"${first.question}\"\n\nAnswer naturally in English using text or voice, and I will check your mistakes."
                val msgId = repository.addMessage(
                    userId = currentUserId,
                    sessionId = sessionId,
                    role = MessageRole.TEACHER,
                    text = prompt,
                    nextQuestion = first.question,
                ).getOrThrow()
                if (settings.value.voiceRepliesEnabled) {
                    teacherSpeaker.speak(msgId, first.question, settings.value.speechRate)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Unable to start quiz session."
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun advanceQuizManually() {
        val queue = _quizQueue.value
        val nextIdx = _quizIndex.value + 1
        val sessionId = _activeSessionId.value ?: return
        if (nextIdx >= queue.size) {
            _snackbarMessage.value = "You finished all saved questions in this quiz!"
            return
        }
        _quizIndex.value = nextIdx
        viewModelScope.launch {
            val nextQa = queue[nextIdx]
            val prompt = "Question ${nextIdx + 1} of ${queue.size}:\n\n\"${nextQa.question}\""
            val msgResult = repository.addMessage(
                userId = currentUserId,
                sessionId = sessionId,
                role = MessageRole.TEACHER,
                text = prompt,
                nextQuestion = nextQa.question,
            )
            msgResult.onSuccess { msgId ->
                if (settings.value.voiceRepliesEnabled) {
                    teacherSpeaker.speak(msgId, nextQa.question, settings.value.speechRate)
                }
            }
        }
    }

    fun sendQuickStarter(mode: CoachMode, prompt: String) {
        _activeMode.value = mode
        _inputDraft.value = prompt
        sendCurrentMessage()
    }

    fun sendCurrentMessage() {
        val text = _inputDraft.value.trim()
        if (text.isEmpty() || _isGenerating.value) return
        _inputDraft.value = ""
        _errorMessage.value = null
        teacherSpeaker.stop()

        val mode = _activeMode.value
        val currentSettings = settings.value

        // Check if user naturally asks to quiz all saved questions
        val lower = text.lowercase()
        val asksForSavedQuiz = (mode == CoachMode.MOCK_INTERVIEW) &&
            (lower.contains("saved question") || lower.contains("all the question") || lower.contains("quiz me"))
        if (asksForSavedQuiz) {
            val saved = (savedQasState.value as? DataState.Success)?.data.orEmpty()
            if (saved.isNotEmpty()) {
                startSavedQuiz(saved)
                return
            }
        }

        viewModelScope.launch {
            _isGenerating.value = true
            _streamingText.value = ""
            try {
                val existingMessages = (activeMessagesState.value as? DataState.Success)?.data.orEmpty()
                val sessionId = ensureActiveSession(mode, text)

                // Persist user message
                repository.addMessage(
                    userId = currentUserId,
                    sessionId = sessionId,
                    role = MessageRole.USER,
                    text = text,
                ).getOrThrow()

                val historyPairs = existingMessages.map { msg ->
                    val role = if (msg.roleEnum == MessageRole.USER) "user" else "model"
                    val summary = if (msg.nextQuestion.isNotBlank() && msg.roleEnum != MessageRole.USER) {
                        "${msg.text}\nQuestion asked: ${msg.nextQuestion}"
                    } else {
                        msg.text
                    }
                    role to summary
                }

                val response: CoachResponse = when (mode) {
                    CoachMode.TOPIC_RESEARCH -> {
                        aiService.researchTopicWithSearch(
                            topicPrompt = text,
                            teacherStyle = currentSettings.teacherStyle,
                            userInterests = currentSettings.userInterests,
                            highThinkingEnabled = currentSettings.highThinkingEnabled,
                            onStreamChunk = { partial -> _streamingText.value = partial },
                        )
                    }

                    CoachMode.SAVED_QUIZ -> {
                        val queue = _quizQueue.value
                        val idx = _quizIndex.value
                        val currentQa = queue.getOrNull(idx)
                        val quizPrompt = if (currentQa != null) {
                            buildString {
                                append("Saved Interview Question (${idx + 1}/${queue.size}): \"${currentQa.question}\"\n")
                                if (currentQa.bestAnswer.isNotBlank()) {
                                    append("Reference Model Answer: \"${currentQa.bestAnswer}\"\n")
                                }
                                append("Student's Answer: \"$text\"\n\n")
                                append("Evaluate the student's answer, list every English mistake, provide correctedText, improvementTip, bestAnswer, and score (1-10).")
                            }
                        } else {
                            text
                        }
                        val graded = aiService.generateStructuredCoaching(
                            mode = CoachMode.SAVED_QUIZ,
                            teacherStyle = currentSettings.teacherStyle,
                            userInterests = currentSettings.userInterests,
                            highThinkingEnabled = currentSettings.highThinkingEnabled,
                            history = historyPairs,
                            userPrompt = quizPrompt,
                        )
                        if (currentQa != null) {
                            repository.recordQaPractice(
                                userId = currentUserId,
                                qaId = currentQa.id,
                                newCount = currentQa.practiceCount + 1L,
                                score = graded.score,
                                updatedBestAnswer = currentQa.bestAnswer.ifBlank { graded.bestAnswer },
                            )
                            val nextIdx = idx + 1
                            if (nextIdx < queue.size) {
                                _quizIndex.value = nextIdx
                                graded.copy(nextQuestion = queue[nextIdx].question)
                            } else {
                                graded.copy(nextQuestion = "")
                            }
                        } else {
                            graded
                        }
                    }

                    else -> {
                        aiService.generateStructuredCoaching(
                            mode = mode,
                            teacherStyle = currentSettings.teacherStyle,
                            userInterests = currentSettings.userInterests,
                            highThinkingEnabled = currentSettings.highThinkingEnabled,
                            history = historyPairs,
                            userPrompt = text,
                        )
                    }
                }

                _streamingText.value = ""

                val savedMsgId = repository.addMessage(
                    userId = currentUserId,
                    sessionId = sessionId,
                    role = MessageRole.TEACHER,
                    text = response.replyText,
                    correctedText = response.correctedText,
                    mistakes = response.mistakes,
                    improvementTip = response.improvementTip,
                    bestAnswer = response.bestAnswer,
                    nextQuestion = response.nextQuestion,
                    urduTranslation = response.urduTranslation,
                    score = response.score,
                    groundingSources = response.groundingSources.map { it.toStorageString() },
                ).getOrThrow()

                // Update session summary & average score
                val allScores = buildList {
                    existingMessages.filter { it.score > 0L }.forEach { add(it.score) }
                    if (response.score > 0L) add(response.score)
                }
                val avgScore = if (allScores.isNotEmpty()) allScores.average().toLong().coerceIn(0L, 10L) else 0L
                val totalTurns = existingMessages.count { it.roleEnum == MessageRole.USER } + 1L
                val summarySnippet = response.nextQuestion.ifBlank { response.replyText }.take(180)
                val updatedTitle = if (existingMessages.isEmpty()) {
                    text.take(48).ifBlank { mode.label }
                } else {
                    null
                }
                repository.updateSessionProgress(
                    userId = currentUserId,
                    sessionId = sessionId,
                    title = updatedTitle,
                    topic = response.detectedTopic.takeIf { it != "General" },
                    questionCount = totalTurns,
                    averageScore = avgScore,
                    summary = summarySnippet,
                )

                // Auto-speak reply if Voice Replies enabled
                if (currentSettings.voiceRepliesEnabled) {
                    val spoken = buildString {
                        append(response.replyText)
                        if (response.nextQuestion.isNotBlank() && !response.replyText.contains(response.nextQuestion)) {
                            append(". Next question: ")
                            append(response.nextQuestion)
                        }
                    }
                    teacherSpeaker.speak(savedMsgId, spoken, currentSettings.speechRate)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI generation timed out", e)
                _errorMessage.value = "The teacher took too long to reply. Try again or toggle off High Thinking for faster responses."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error handling chat turn", e)
                _errorMessage.value = e.localizedMessage ?: "Something went wrong. Please try again."
            } finally {
                _streamingText.value = ""
                _isGenerating.value = false
            }
        }
    }

    private suspend fun ensureActiveSession(mode: CoachMode, firstPrompt: String): String {
        val current = _activeSessionId.value
        if (!current.isNullOrBlank()) return current
        val sessionId = repository.createSession(
            userId = currentUserId,
            title = firstPrompt.take(48).ifBlank { mode.label },
            mode = mode,
            topic = if (mode == CoachMode.TOPIC_RESEARCH) firstPrompt.take(40) else "General",
        ).getOrThrow()
        _activeSessionId.value = sessionId
        return sessionId
    }

    // --- Voice Recording & Audio Transcription ---

    fun startVoiceRecording() {
        if (_isRecording.value || _isTranscribing.value) return
        teacherSpeaker.stop()
        _errorMessage.value = null
        val result = voiceRecorder.startRecording()
        if (result.isSuccess) {
            _isRecording.value = true
            _recordingSeconds.value = 0
            timerJob?.cancel()
            timerJob = viewModelScope.launch {
                while (_isRecording.value) {
                    delay(1000L)
                    _recordingSeconds.value += 1
                    if (_recordingSeconds.value >= 120) {
                        stopAndTranscribeRecording()
                        break
                    }
                }
            }
        } else {
            _errorMessage.value = result.exceptionOrNull()?.localizedMessage
                ?: "Could not start microphone recording."
        }
    }

    fun cancelVoiceRecording() {
        timerJob?.cancel()
        timerJob = null
        voiceRecorder.cancelRecording()
        _isRecording.value = false
        _recordingSeconds.value = 0
    }

    fun stopAndTranscribeRecording() {
        if (!_isRecording.value) return
        timerJob?.cancel()
        timerJob = null
        _isRecording.value = false

        val bytesResult = voiceRecorder.stopAndReadBytes()
        val bytes = bytesResult.getOrElse { error ->
            _errorMessage.value = error.localizedMessage ?: "Recording could not be saved."
            return
        }

        viewModelScope.launch {
            _isTranscribing.value = true
            _errorMessage.value = null
            try {
                val transcript = aiService.transcribeAudioBytes(bytes, "audio/mp4")
                val existing = _inputDraft.value.trim()
                _inputDraft.value = if (existing.isEmpty()) transcript else "$existing $transcript"
                _snackbarMessage.value = "Voice transcribed! Review or tap Send."
            } catch (e: TimeoutCancellationException) {
                _errorMessage.value = "Audio transcription timed out. Please try a shorter recording."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio transcription failed", e)
                _errorMessage.value = e.localizedMessage ?: "Failed to transcribe your voice recording."
            } finally {
                _isTranscribing.value = false
                _recordingSeconds.value = 0
            }
        }
    }

    // --- TTS Playback ---

    fun toggleSpeakMessage(message: ChatMessage) {
        if (speakingMessageId.value == message.id) {
            teacherSpeaker.stop()
        } else {
            val textToSpeak = buildString {
                append(message.text)
                if (message.bestAnswer.isNotBlank() && message.roleEnum == MessageRole.TEACHER) {
                    append(". Best answer: ")
                    append(message.bestAnswer)
                }
                if (message.nextQuestion.isNotBlank()) {
                    append(". Next question: ")
                    append(message.nextQuestion)
                }
            }
            teacherSpeaker.speak(message.id, textToSpeak, settings.value.speechRate)
        }
    }

    fun stopSpeaking() {
        teacherSpeaker.stop()
    }

    // --- Saved Q&A Bank Actions ---

    fun saveQa(
        question: String,
        bestAnswer: String,
        topic: String,
        source: QaSource,
        notes: String = "",
        urduSource: String = "",
    ) {
        viewModelScope.launch {
            val result = repository.addSavedQa(
                userId = currentUserId,
                question = question,
                bestAnswer = bestAnswer,
                topic = topic,
                source = source,
                notes = notes,
                urduSource = urduSource,
            )
            result.onSuccess {
                _snackbarMessage.value = "Saved to your Q&A Bank!"
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Could not save Q&A."
            }
        }
    }

    fun updateQa(
        qaId: String,
        question: String,
        bestAnswer: String,
        topic: String,
        notes: String,
        urduSource: String,
    ) {
        viewModelScope.launch {
            repository.updateSavedQa(
                userId = currentUserId,
                qaId = qaId,
                question = question,
                bestAnswer = bestAnswer,
                topic = topic,
                notes = notes,
                urduSource = urduSource,
            ).onSuccess {
                _snackbarMessage.value = "Q&A updated."
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Could not update Q&A."
            }
        }
    }

    fun deleteQa(qaId: String) {
        viewModelScope.launch {
            repository.deleteSavedQa(currentUserId, qaId)
                .onSuccess { _snackbarMessage.value = "Deleted from Q&A Bank." }
                .onFailure { err -> _errorMessage.value = err.localizedMessage ?: "Could not delete Q&A." }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            if (_activeSessionId.value == sessionId) {
                startNewSession()
            }
            repository.deleteSession(currentUserId, sessionId)
                .onSuccess { _snackbarMessage.value = "Session deleted." }
                .onFailure { err -> _errorMessage.value = err.localizedMessage ?: "Could not delete session." }
        }
    }

    // --- Settings ---

    fun toggleHighThinking(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHighThinking(enabled) }
    }

    fun toggleVoiceReplies(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setVoiceReplies(enabled) }
        if (!enabled) teacherSpeaker.stop()
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { prefsStore.setSpeechRate(rate) }
    }

    fun setTeacherStyle(style: TeacherStyle) {
        viewModelScope.launch { prefsStore.setTeacherStyle(style) }
    }

    fun setUserInterests(interests: String) {
        viewModelScope.launch { prefsStore.setUserInterests(interests) }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        voiceRecorder.cancelRecording()
        teacherSpeaker.shutdown()
    }
}
