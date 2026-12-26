package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.DataState
import com.example.data.QaSource
import com.example.data.SavedQa

@Composable
fun QaBankScreen(
    viewModel: CoachViewModel,
    onNavigateToCoach: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val savedQasState by viewModel.savedQasState.collectAsStateWithLifecycle()
    var searchQuery by remember { mutableStateOf("") }
    var selectedTopic by remember { mutableStateOf("All") }
    var editingQa by remember { mutableStateOf<SavedQa?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var deletingQa by remember { mutableStateOf<SavedQa?>(null) }

    val allQas = (savedQasState as? DataState.Success)?.data.orEmpty()
    val topics = remember(allQas) {
        listOf("All") + allQas.map { it.topic.ifBlank { "General" } }.distinct().sorted()
    }
    val filteredQas = remember(allQas, searchQuery, selectedTopic) {
        allQas.filter { qa ->
            val matchesTopic = selectedTopic == "All" || qa.topic.equals(selectedTopic, ignoreCase = true)
            val matchesQuery = searchQuery.isBlank() ||
                qa.question.contains(searchQuery, ignoreCase = true) ||
                qa.bestAnswer.contains(searchQuery, ignoreCase = true) ||
                qa.topic.contains(searchQuery, ignoreCase = true) ||
                qa.urduSource.contains(searchQuery, ignoreCase = true)
            matchesTopic && matchesQuery
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_qa_fab"),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.action_add_qa),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            // Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Saved Q&A Bank",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Every question you save stays ready — get quizzed anytime, even months later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search questions, answers, topics…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qa_search_field"),
                )

                if (topics.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        topics.forEach { topic ->
                            FilterChip(
                                selected = selectedTopic == topic,
                                onClick = { selectedTopic = topic },
                                label = { Text(topic, maxLines = 1) },
                            )
                        }
                    }
                }
            }

            when (savedQasState) {
                is DataState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                is DataState.Error -> {
                    EmptyStateCard(
                        icon = Icons.Outlined.ErrorOutline,
                        title = "Unable to load Q&A Bank",
                        tip = (savedQasState as DataState.Error).message,
                    )
                }

                is DataState.Success -> {
                    if (allQas.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Outlined.BookmarkBorder,
                            title = stringResource(R.string.bank_empty_title),
                            tip = stringResource(R.string.bank_empty_tip),
                            action = {
                                Button(onClick = { showAddDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add First Question")
                                }
                            },
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 14.dp,
                                bottom = 92.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Quiz All CTA Banner
                            item(key = "quiz_all_banner") {
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Quiz,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(30.dp),
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${filteredQas.size} Saved Question${if (filteredQas.size == 1) "" else "s"}",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                            )
                                            Text(
                                                text = if (selectedTopic == "All") "Ready for full mock quiz" else "Filtered by $selectedTopic",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = {
                                                viewModel.startSavedQuiz(filteredQas)
                                                onNavigateToCoach()
                                            },
                                            enabled = filteredQas.isNotEmpty(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            ),
                                            modifier = Modifier.testTag("quiz_all_bank_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Quiz")
                                        }
                                    }
                                }
                            }

                            items(
                                items = filteredQas,
                                key = { it.id },
                            ) { qa ->
                                SavedQaCard(
                                    qa = qa,
                                    onPractice = {
                                        viewModel.startSavedQuiz(listOf(qa))
                                        onNavigateToCoach()
                                    },
                                    onEdit = { editingQa = qa },
                                    onDelete = { deletingQa = qa },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editingQa != null) {
        val current = editingQa
        QaEditorDialog(
            initial = current,
            onDismiss = {
                showAddDialog = false
                editingQa = null
            },
            onSave = { question, answer, topic, notes, urdu ->
                if (current == null) {
                    viewModel.saveQa(
                        question = question,
                        bestAnswer = answer,
                        topic = topic,
                        source = QaSource.MANUAL,
                        notes = notes,
                        urduSource = urdu,
                    )
                } else {
                    viewModel.updateQa(
                        qaId = current.id,
                        question = question,
                        bestAnswer = answer,
                        topic = topic,
                        notes = notes,
                        urduSource = urdu,
                    )
                }
                showAddDialog = false
                editingQa = null
            },
        )
    }

    deletingQa?.let { qa ->
        AlertDialog(
            onDismissRequest = { deletingQa = null },
            title = { Text("Delete saved question?") },
            text = { Text("This will remove \"${qa.question.take(80)}\" from your Q&A Bank.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteQa(qa.id)
                        deletingQa = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingQa = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun SavedQaCard(
    qa: SavedQa,
    onPractice: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    OutlinedCard(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = qa.topic.ifBlank { "General" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        maxLines = 1,
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = qa.sourceEnum.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (qa.lastScore > 0L) {
                    ScoreBadge(score = qa.lastScore)
                }
            }

            Text(
                text = qa.question,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (qa.bestAnswer.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = qa.bestAnswer,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (qa.urduSource.isNotBlank()) {
                Text(
                    text = "Urdu: ${qa.urduSource}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Practiced ${qa.practiceCount}×",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.action_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
                TextButton(onClick = onPractice) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_practice))
                }
            }
        }
    }
}

@Composable
private fun QaEditorDialog(
    initial: SavedQa?,
    onDismiss: () -> Unit,
    onSave: (question: String, answer: String, topic: String, notes: String, urdu: String) -> Unit,
) {
    var question by remember { mutableStateOf(initial?.question.orEmpty()) }
    var bestAnswer by remember { mutableStateOf(initial?.bestAnswer.orEmpty()) }
    var topic by remember { mutableStateOf(initial?.topic ?: "Pakistan") }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var urdu by remember { mutableStateOf(initial?.urduSource.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Question & Answer" else "Edit Question & Answer") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it.take(1000) },
                    label = { Text("Interview Question *") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qa_dialog_question_input"),
                )
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it.take(100) },
                    label = { Text("Topic (e.g. Pakistan, Career)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = bestAnswer,
                    onValueChange = { bestAnswer = it.take(4000) },
                    label = { Text("Model English Answer (optional)") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qa_dialog_answer_input"),
                )
                OutlinedTextField(
                    value = urdu,
                    onValueChange = { urdu = it.take(1000) },
                    label = { Text("Urdu / Roman Urdu Note (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(1000) },
                    label = { Text("Improvement Tips (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(question, bestAnswer, topic, notes, urdu) },
                enabled = question.isNotBlank(),
                modifier = Modifier.testTag("qa_dialog_save_button"),
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
