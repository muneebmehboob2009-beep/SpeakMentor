package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.GeminiCoachService
import com.example.auth.signOutUser
import com.example.data.CoachPreferencesStore
import com.example.data.InterviewRepository
import com.example.voice.TeacherSpeaker
import com.example.voice.VoiceRecorder
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    COACH(R.string.nav_coach, Icons.Filled.Forum, Icons.Outlined.Forum, "tab_coach"),
    BANK(R.string.nav_bank, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, "tab_bank"),
    HISTORY(R.string.nav_history, Icons.Filled.History, Icons.Outlined.History, "tab_history"),
}

@Composable
fun SpeakMentorApp(
    user: FirebaseUser,
    onSignedOut: () -> Unit,
) {
    val currentUserId = user.uid
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val viewModel: CoachViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                CoachViewModel(
                    repository = InterviewRepository(db),
                    aiService = GeminiCoachService(),
                    prefsStore = CoachPreferencesStore(app),
                    voiceRecorder = VoiceRecorder(app),
                    teacherSpeaker = TeacherSpeaker(app),
                    currentUserId = currentUserId,
                )
            }
        }
    )

    var currentTab by remember { mutableStateOf(AppTab.COACH) }
    var showSettings by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Secondary tabs return cleanly to Coach on system back press
    BackHandler(enabled = currentTab != AppTab.COACH) {
        currentTab = AppTab.COACH
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        AppTab.COACH -> CoachScreen(
                            viewModel = viewModel,
                            onOpenSettings = { showSettings = true },
                        )

                        AppTab.BANK -> QaBankScreen(
                            viewModel = viewModel,
                            onNavigateToCoach = { currentTab = AppTab.COACH },
                        )

                        AppTab.HISTORY -> HistoryScreen(
                            viewModel = viewModel,
                            onOpenSession = { session ->
                                viewModel.openSession(session)
                                currentTab = AppTab.COACH
                            },
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsBottomSheet(
            user = user,
            settings = settings,
            onDismiss = { showSettings = false },
            onToggleHighThinking = viewModel::toggleHighThinking,
            onToggleVoiceReplies = viewModel::toggleVoiceReplies,
            onSpeechRateChange = viewModel::setSpeechRate,
            onTeacherStyleChange = viewModel::setTeacherStyle,
            onInterestsSave = viewModel::setUserInterests,
            onSignOut = {
                viewModel.stopSpeaking()
                signOutUser(context, scope, onSignOutComplete = onSignedOut)
            },
        )
    }
}
