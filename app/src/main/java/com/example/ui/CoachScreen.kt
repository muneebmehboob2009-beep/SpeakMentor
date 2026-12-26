package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ChatMessage
import com.example.data.CoachMode
import com.example.data.DataState
import com.example.data.GroundingSource
import com.example.data.MessageRole
import com.example.data.QaSource
import com.example.data.SavedQa

@Composable
fun CoachScreen(
    viewModel: CoachViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeMode by viewModel.activeMode.collectAsStateWithLifecycle()
    val messagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val savedQasState by viewModel.savedQasState.collectAsStateWithLifecycle()
    val inputDraft by viewModel.inputDraft.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    val recordingSeconds by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val isTranscribing by viewModel.isTranscribing.collectAsStateWithLifecycle()
    val quizQueue by viewModel.quizQueue.collectAsStateWithLifecycle()
    val quizIndex by viewModel.quizIndex.collectAsStateWithLifecycle()
    val speakingMessageId by viewModel.speakingMessageId.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val savedKeys = remember { mutableStateSetOf<String>() }
    val savedQaCount = (savedQasState as? DataState.Success)?.data?.size ?: 0
    val messages = (messagesState as? DataState.Success)?.data.orEmpty()
    val listState = rememberLazyListState()

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceRecording()
        } else {
            Toast.makeText(
                context,
                "Microphone permission is needed to record your voice answers.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(messages.size, streamingText.length, isGenerating) {
        if (messages.isNotEmpty() || streamingText.isNotEmpty() || isGenerating) {
            val targetIndex = (messages.size + if (streamingText.isNotEmpty() || isGenerating) 1 else 0)
                .coerceAtLeast(1) - 1
            listState.animateScrollToItem(targetIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        // Top Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 1.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MentorAvatar(size = 40.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "SpeakMentor",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = settings.teacherStyle.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // High Thinking toggle icon button
                    IconButton(
                        onClick = { viewModel.toggleHighThinking(!settings.highThinkingEnabled) },
                        modifier = Modifier.testTag("toggle_high_thinking_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = "Toggle High Thinking Mode",
                            tint = if (settings.highThinkingEnabled) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                        )
                    }

                    // Auto Voice Replies toggle icon button
                    IconButton(
                        onClick = { viewModel.toggleVoiceReplies(!settings.voiceRepliesEnabled) },
                        modifier = Modifier.testTag("toggle_voice_replies_button"),
                    ) {
                        Icon(
                            imageVector = if (settings.voiceRepliesEnabled) {
                                Icons.Default.VolumeUp
                            } else {
                                Icons.Default.VolumeOff
                            },
                            contentDescription = "Toggle automatic voice replies",
                            tint = if (settings.voiceRepliesEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                        )
                    }

                    IconButton(
                        onClick = { viewModel.startNewSession(activeMode) },
                        modifier = Modifier.testTag("new_session_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddComment,
                            contentDescription = stringResource(R.string.action_new_session),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("open_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Mode Switcher Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CoachMode.entries.forEach { mode ->
                        val icon = when (mode) {
                            CoachMode.MOCK_INTERVIEW -> Icons.Outlined.RecordVoiceOver
                            CoachMode.TOPIC_RESEARCH -> Icons.Outlined.TravelExplore
                            CoachMode.BEST_ANSWER -> Icons.Outlined.AutoAwesome
                            CoachMode.URDU_COACH -> Icons.Outlined.Translate
                            CoachMode.SAVED_QUIZ -> Icons.Outlined.Quiz
                        }
                        FilterChip(
                            selected = activeMode == mode,
                            onClick = { viewModel.selectMode(mode) },
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = if (mode == CoachMode.SAVED_QUIZ && savedQaCount > 0) {
                                        "${mode.label} ($savedQaCount)"
                                    } else {
                                        mode.label
                                    },
                                    maxLines = 1,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.testTag("mode_chip_${mode.name.lowercase()}"),
                        )
                    }
                }

                // Subtle status pill strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = activeMode.shortHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (settings.highThinkingEnabled) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = "High Thinking ON",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }

        // Saved Quiz progress bar when active
        AnimatedVisibility(visible = activeMode == CoachMode.SAVED_QUIZ && quizQueue.isNotEmpty()) {
            val total = quizQueue.size
            val current = (quizIndex + 1).coerceAtMost(total)
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Quiz Progress: Question $current of $total",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        if (quizIndex + 1 < total) {
                            TextButton(onClick = { viewModel.advanceQuizManually() }) {
                                Text("Skip / Next")
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { current.toFloat() / total.toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                    )
                }
            }
        }

        // Error Banner
        AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.clearError() }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss error",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Main Conversation Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (messagesState) {
                is DataState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                is DataState.Error -> {
                    EmptyStateCard(
                        icon = Icons.Outlined.ErrorOutline,
                        title = "Could not load chat",
                        tip = (messagesState as DataState.Error).message,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                is DataState.Success -> {
                    if (messages.isEmpty() && !isGenerating && streamingText.isEmpty()) {
                        CoachWelcomeStarters(
                            savedQaCount = savedQaCount,
                            onStarterClick = { mode, prompt ->
                                viewModel.sendQuickStarter(mode, prompt)
                            },
                            onQuizAll = {
                                val saved = (savedQasState as? DataState.Success)?.data.orEmpty()
                                viewModel.startSavedQuiz(saved)
                            },
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(
                                items = messages,
                                key = { index, item -> item.id.ifBlank { "msg_$index" } },
                            ) { index, message ->
                                val previousUserText = messages.subList(0, index)
                                    .lastOrNull { it.roleEnum == MessageRole.USER }?.text.orEmpty()
                                val previousTeacherQuestion = messages.subList(0, index)
                                    .lastOrNull { it.roleEnum == MessageRole.TEACHER && it.nextQuestion.isNotBlank() }
                                    ?.nextQuestion.orEmpty()
                                val saveQuestionCandidate = when (activeMode) {
                                    CoachMode.BEST_ANSWER, CoachMode.URDU_COACH -> previousUserText
                                    CoachMode.TOPIC_RESEARCH -> message.nextQuestion.ifBlank { previousUserText }
                                    else -> previousTeacherQuestion.ifBlank { message.nextQuestion.ifBlank { previousUserText } }
                                }
                                val saveAnswerCandidate = message.bestAnswer
                                    .ifBlank { message.correctedText }
                                    .ifBlank { message.text }
                                val isSaved = savedKeys.contains(saveQuestionCandidate.take(80))

                                if (message.roleEnum == MessageRole.USER) {
                                    UserBubble(message = message)
                                } else {
                                    TeacherFeedbackCard(
                                        message = message,
                                        isSpeaking = speakingMessageId == message.id,
                                        isSaved = isSaved,
                                        onListenClick = { viewModel.toggleSpeakMessage(message) },
                                        onSaveQaClick = {
                                            if (saveQuestionCandidate.isNotBlank()) {
                                                val source = when (activeMode) {
                                                    CoachMode.URDU_COACH -> QaSource.URDU_COACH
                                                    CoachMode.TOPIC_RESEARCH -> QaSource.TOPIC_RESEARCH
                                                    else -> QaSource.CHAT
                                                }
                                                viewModel.saveQa(
                                                    question = saveQuestionCandidate,
                                                    bestAnswer = saveAnswerCandidate,
                                                    topic = if (activeMode == CoachMode.TOPIC_RESEARCH) {
                                                        previousUserText.take(40).ifBlank { "Research" }
                                                    } else {
                                                        "Interview"
                                                    },
                                                    source = source,
                                                    notes = message.improvementTip,
                                                    urduSource = if (activeMode == CoachMode.URDU_COACH) {
                                                        previousUserText
                                                    } else {
                                                        message.urduTranslation
                                                    },
                                                )
                                                savedKeys.add(saveQuestionCandidate.take(80))
                                            }
                                        },
                                        onOpenSourceUrl = { url ->
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "Unable to open link.", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                    )
                                }
                            }

                            if (streamingText.isNotEmpty()) {
                                item(key = "streaming_bubble") {
                                    Card(
                                        shape = MaterialTheme.shapes.large,
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        ),
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                MentorAvatar(size = 24.dp)
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Researching with Google Search…",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = streamingText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            } else if (isGenerating) {
                                item(key = "thinking_indicator") {
                                    TeacherThinkingBubble(highThinking = settings.highThinkingEnabled)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Voice + Text Composer
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            when {
                isRecording -> {
                    RecordingComposerBar(
                        seconds = recordingSeconds,
                        onCancel = { viewModel.cancelVoiceRecording() },
                        onStopAndTranscribe = { viewModel.stopAndTranscribeRecording() },
                    )
                }

                isTranscribing -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.label_transcribing),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                else -> {
                    val hintRes = when (activeMode) {
                        CoachMode.MOCK_INTERVIEW -> R.string.hint_interview
                        CoachMode.TOPIC_RESEARCH -> R.string.hint_research
                        CoachMode.BEST_ANSWER -> R.string.hint_best_answer
                        CoachMode.URDU_COACH -> R.string.hint_urdu
                        CoachMode.SAVED_QUIZ -> R.string.hint_quiz
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.startVoiceRecording()
                                } else {
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = !isGenerating,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.testTag("record_voice_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = stringResource(R.string.action_mic),
                            )
                        }

                        OutlinedTextField(
                            value = inputDraft,
                            onValueChange = { viewModel.updateDraft(it) },
                            placeholder = {
                                Text(
                                    text = stringResource(hintRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            maxLines = 5,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("chat_input_field"),
                        )

                        FilledIconButton(
                            onClick = { viewModel.sendCurrentMessage() },
                            enabled = inputDraft.isNotBlank() && !isGenerating,
                            modifier = Modifier.testTag("send_message_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.action_send),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachWelcomeStarters(
    savedQaCount: Int,
    onStarterClick: (CoachMode, String) -> Unit,
    onQuizAll: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MentorAvatar(size = 76.dp)
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Ready to practice, student?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "I’m your English interview teacher. Choose a mode above, speak with the mic, or tap a starter below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (savedQaCount > 0) {
            item {
                Card(
                    onClick = onQuizAll,
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("starter_quiz_all_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Quiz,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Quiz All Saved Questions ($savedQaCount)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Text(
                                text = "Practice every question you saved and get live mistake feedback",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        item {
            StarterCard(
                icon = Icons.Outlined.TravelExplore,
                title = "Research Pakistan & Interview Me",
                subtitle = "Uses live Google Search facts and asks a practice question",
                onClick = {
                    onStarterClick(
                        CoachMode.TOPIC_RESEARCH,
                        "Pakistan: economy, culture, heritage, and current opportunities"
                    )
                },
            )
        }
        item {
            StarterCard(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Start a Mock English Interview",
                subtitle = "Normal spoken conversation with real-time mistake correction",
                onClick = {
                    onStarterClick(
                        CoachMode.MOCK_INTERVIEW,
                        "Hello teacher, please start a friendly English interview with me and ask me the first question."
                    )
                },
            )
        }
        item {
            StarterCard(
                icon = Icons.Outlined.AutoAwesome,
                title = "Craft the Best Answer",
                subtitle = "“Tell me about yourself” tailored with strong natural English",
                onClick = {
                    onStarterClick(
                        CoachMode.BEST_ANSWER,
                        "Tell me about yourself and your strengths."
                    )
                },
            )
        }
        item {
            StarterCard(
                icon = Icons.Outlined.Translate,
                title = "Convert Urdu → Interview English",
                subtitle = "Type or speak in Urdu / Roman Urdu to get fluent English",
                onClick = {
                    onStarterClick(
                        CoachMode.URDU_COACH,
                        "Mera naam Ali hai aur main mehnat se kaam karna aur naye skills seekhna pasand karta hoon."
                    )
                },
            )
        }
    }
}

@Composable
private fun StarterCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UserBubble(message: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 6.dp,
                bottomStart = 20.dp,
                bottomEnd = 20.dp,
            ),
            modifier = Modifier.widthIn(max = 310.dp),
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun TeacherFeedbackCard(
    message: ChatMessage,
    isSpeaking: Boolean,
    isSaved: Boolean,
    onListenClick: () -> Unit,
    onSaveQaClick: () -> Unit,
    onOpenSourceUrl: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Card(
        shape = RoundedCornerShape(
            topStart = 6.dp,
            topEnd = 22.dp,
            bottomStart = 22.dp,
            bottomEnd = 22.dp,
        ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MentorAvatar(size = 28.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Teacher",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (message.score > 0L) {
                    ScoreBadge(score = message.score)
                }
            }

            // Main Teacher Reply
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // Mistakes Found Section
            if (message.mistakes.isNotEmpty()) {
                FeedbackSectionBox(
                    icon = Icons.Outlined.Spellcheck,
                    title = stringResource(R.string.label_mistakes_found),
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    message.mistakes.forEach { mistake ->
                        Text(
                            text = "• $mistake",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            // Corrected English
            if (message.correctedText.isNotBlank() && message.correctedText != message.bestAnswer) {
                FeedbackSectionBox(
                    icon = Icons.Outlined.CheckCircle,
                    title = "Corrected Version",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Text(
                        text = message.correctedText,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }

            // Best Natural English Answer
            if (message.bestAnswer.isNotBlank()) {
                FeedbackSectionBox(
                    icon = Icons.Outlined.AutoAwesome,
                    title = stringResource(R.string.label_better_english),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Text(
                        text = message.bestAnswer,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }

            // Improvement Tip
            if (message.improvementTip.isNotBlank()) {
                FeedbackSectionBox(
                    icon = Icons.Outlined.Lightbulb,
                    title = stringResource(R.string.label_improvement_tip),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = message.improvementTip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            // Urdu explanation
            if (message.urduTranslation.isNotBlank()) {
                FeedbackSectionBox(
                    icon = Icons.Outlined.Translate,
                    title = stringResource(R.string.label_urdu_note),
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Text(
                        text = message.urduTranslation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // Google Search Grounding Sources
            val parsedSources = message.groundingSources.mapNotNull { GroundingSource.fromStorageString(it) }
            if (parsedSources.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.label_search_sources),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        parsedSources.forEach { source ->
                            AssistChip(
                                onClick = { onOpenSourceUrl(source.url) },
                                label = {
                                    Text(
                                        text = source.title.take(32),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // Next Interview Question highlight
            if (message.nextQuestion.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(R.string.label_next_question),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = message.nextQuestion,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            // Action Row: Listen, Save Q&A, Copy
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onListenClick) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                            contentDescription = if (isSpeaking) {
                                stringResource(R.string.action_stop_speaking)
                            } else {
                                stringResource(R.string.action_listen)
                            },
                            tint = if (isSpeaking) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            val copied = message.bestAnswer.ifBlank { message.correctedText }.ifBlank { message.text }
                            clipboard.setText(AnnotatedString(copied))
                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy answer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                TextButton(
                    onClick = onSaveQaClick,
                    enabled = !isSaved,
                    modifier = Modifier.testTag("save_qa_button"),
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSaved) {
                            stringResource(R.string.action_saved)
                        } else {
                            stringResource(R.string.action_save_qa)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedbackSectionBox(
    icon: ImageVector,
    title: String,
    containerColor: Color,
    contentColor: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                )
            }
            content()
        }
    }
}

@Composable
private fun TeacherThinkingBubble(highThinking: Boolean) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.widthIn(max = 280.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (highThinking) {
                    stringResource(R.string.label_thinking)
                } else {
                    "Teacher is replying…"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

@Composable
private fun RecordingComposerBar(
    seconds: Int,
    onCancel: () -> Unit,
    onStopAndTranscribe: () -> Unit,
) {
    val mins = seconds / 60
    val secs = seconds % 60
    val formatted = String.format("%d:%02d", mins, secs)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.action_cancel_recording),
                tint = MaterialTheme.colorScheme.error,
            )
        }

        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.label_recording),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatted,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }

        Button(
            onClick = onStopAndTranscribe,
            modifier = Modifier.testTag("stop_transcribe_button"),
        ) {
            Icon(
                imageVector = Icons.Default.Stop,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Done")
        }
    }
}
