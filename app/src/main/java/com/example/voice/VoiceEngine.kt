package com.example.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceEngine"

class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var recordingActive = false

    fun startRecording(): Result<File> {
        return try {
            stopAndReleaseInternal(deleteFile = true)
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(16_000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            currentFile = file
            recordingActive = true
            Result.success(file)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaRecorder", e)
            stopAndReleaseInternal(deleteFile = true)
            Result.failure(e)
        }
    }

    fun stopAndReadBytes(): Result<ByteArray> {
        val file = currentFile
        if (!recordingActive || recorder == null || file == null) {
            stopAndReleaseInternal(deleteFile = true)
            return Result.failure(IllegalStateException("No active voice recording found."))
        }
        return try {
            recorder?.stop()
            val bytes = if (file.exists()) file.readBytes() else ByteArray(0)
            stopAndReleaseInternal(deleteFile = true)
            if (bytes.isEmpty()) {
                Result.failure(IllegalStateException("Recording was too short. Please try again."))
            } else {
                Result.success(bytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed stopping MediaRecorder", e)
            stopAndReleaseInternal(deleteFile = true)
            Result.failure(IllegalStateException("Recording was too short or interrupted. Please try again."))
        }
    }

    fun cancelRecording() {
        stopAndReleaseInternal(deleteFile = true)
    }

    private fun stopAndReleaseInternal(deleteFile: Boolean) {
        try {
            recorder?.reset()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        recordingActive = false
        if (deleteFile) {
            currentFile?.let {
                if (it.exists()) it.delete()
            }
            currentFile = null
        }
    }
}

class TeacherSpeaker(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.ENGLISH)
            }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    _speakingMessageId.value = null
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _speakingMessageId.value = null
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _speakingMessageId.value = null
                }
            })
            ready = true
        } else {
            Log.w(TAG, "TextToSpeech init failed with status=$status")
        }
    }

    fun speak(messageId: String, text: String, speechRate: Float = 0.95f) {
        if (!ready || text.isBlank()) return
        val cleanText = text
            .replace("**", "")
            .replace("*", "")
            .replace("#", "")
            .take(3500)
        tts?.setSpeechRate(speechRate.coerceIn(0.6f, 1.4f))
        val utteranceId = "${messageId}_${UUID.randomUUID()}"
        _speakingMessageId.value = messageId
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _speakingMessageId.value = null
    }

    fun shutdown() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ready = false
    }
}
