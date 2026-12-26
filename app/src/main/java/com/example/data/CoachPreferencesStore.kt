package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.coachPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "speak_mentor_prefs"
)

class CoachPreferencesStore(private val context: Context) {
    private object Keys {
        val HIGH_THINKING = booleanPreferencesKey("high_thinking_enabled")
        val VOICE_REPLIES = booleanPreferencesKey("voice_replies_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val TEACHER_STYLE = stringPreferencesKey("teacher_style")
        val USER_INTERESTS = stringPreferencesKey("user_interests")
    }

    val settingsFlow: Flow<CoachSettings> = context.coachPrefsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            CoachSettings(
                highThinkingEnabled = prefs[Keys.HIGH_THINKING] ?: true,
                voiceRepliesEnabled = prefs[Keys.VOICE_REPLIES] ?: false,
                speechRate = (prefs[Keys.SPEECH_RATE] ?: 0.95f).coerceIn(0.6f, 1.4f),
                teacherStyle = TeacherStyle.fromRaw(prefs[Keys.TEACHER_STYLE].orEmpty()),
                userInterests = prefs[Keys.USER_INTERESTS].orEmpty(),
            )
        }

    suspend fun setHighThinking(enabled: Boolean) {
        context.coachPrefsDataStore.edit { it[Keys.HIGH_THINKING] = enabled }
    }

    suspend fun setVoiceReplies(enabled: Boolean) {
        context.coachPrefsDataStore.edit { it[Keys.VOICE_REPLIES] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.coachPrefsDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.4f) }
    }

    suspend fun setTeacherStyle(style: TeacherStyle) {
        context.coachPrefsDataStore.edit { it[Keys.TEACHER_STYLE] = style.name }
    }

    suspend fun setUserInterests(interests: String) {
        context.coachPrefsDataStore.edit { it[Keys.USER_INTERESTS] = interests.take(500) }
    }
}
