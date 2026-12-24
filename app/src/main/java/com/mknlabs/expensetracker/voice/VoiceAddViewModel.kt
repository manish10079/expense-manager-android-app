package com.mknlabs.expensetracker.voice

import android.app.Application
import android.util.Base64
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.ai.AiRepository
import com.mknlabs.expensetracker.ai.cloud.AiParsedReviewItem
import com.mknlabs.expensetracker.core.ui.components.VoiceSheetState
import com.mknlabs.expensetracker.domain.models.ParsedVoiceTransaction
import com.mknlabs.expensetracker.domain.repository.VoiceParserType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VoiceInputUiState(
    val sheetState: VoiceSheetState = VoiceSheetState.LISTENING,
    val transcript: String = "",
    val audioAmplitude: Float = 0f,
    val parsedTransaction: ParsedVoiceTransaction? = null,
    val reviewItems: List<AiParsedReviewItem> = emptyList(),
    val errorMessageResId: Int? = null,
    val parserType: VoiceParserType? = null,
    val remainingAiParses: Int? = null,
    val totalDetected: Int = 0,
    val isPro: Boolean = false,
)

@HiltViewModel
class VoiceAddViewModel @Inject constructor(
    application: Application,
    private val aiRepository: AiRepository,
    private val voiceAudioRecorder: VoiceAudioRecorder,
    private val voiceRecognitionManager: VoiceRecognitionManager,
) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "VoiceAddViewModel"
    }

    private val _uiState = MutableStateFlow(VoiceInputUiState())
    val uiState: StateFlow<VoiceInputUiState> = _uiState.asStateFlow()

    private var amplitudeObservationJob: Job? = null
    private var errorObservationJob: Job? = null
    private var fallbackRecording: Boolean = false

    /**
     * Start streaming voice recognition via Android's built-in SpeechRecognizer.
     */
    fun startVoiceInput() {
        amplitudeObservationJob?.cancel()
        amplitudeObservationJob = null
        errorObservationJob?.cancel()
        errorObservationJob = null
        fallbackRecording = false
        voiceAudioRecorder.cancel()

        _uiState.value = _uiState.value.copy(
            sheetState = VoiceSheetState.LISTENING,
            transcript = "",
            audioAmplitude = 0f,
            errorMessageResId = null,
        )

        voiceRecognitionManager.onPartialResultListener = { partialText ->
            onPartialResult(partialText)
        }

        voiceRecognitionManager.onResultListener = { finalText ->
            onSpeechResult(finalText)
        }

        // Live amplitude reactive visualizer in bottom sheet
        amplitudeObservationJob = viewModelScope.launch {
            voiceRecognitionManager.audioAmplitude.collect { amp ->
                _uiState.value = _uiState.value.copy(audioAmplitude = amp)
            }
        }

        // Error observation
        errorObservationJob = viewModelScope.launch {
            voiceRecognitionManager.errorResId.collect { errResId ->
                if (errResId != null) {
                    val currentTranscript = _uiState.value.transcript.trim().ifBlank {
                        voiceRecognitionManager.recognizedText.value.trim()
                    }
                    if (currentTranscript.isNotBlank()) {
                        Log.d(TAG, "Error received ($errResId) but transcript is available ('$currentTranscript'). Processing...")
                        onSpeechResult(currentTranscript)
                    } else if (_uiState.value.sheetState == VoiceSheetState.LISTENING || _uiState.value.sheetState == VoiceSheetState.PROCESSING) {
                        // SpeechRecognizer failed: fall back to recording audio for the
                        // Groq Whisper transcription callable on our backend.
                        if (!startFallbackRecording()) {
                            _uiState.value = _uiState.value.copy(
                                sheetState = VoiceSheetState.ERROR,
                                errorMessageResId = errResId,
                            )
                        }
                    }
                }
            }
        }

        voiceRecognitionManager.startListening(getApplication())
    }

    /**
     * Stop listening and deliver the captured transcript.
     */
    fun stopAndProcess() {
        amplitudeObservationJob?.cancel()
        amplitudeObservationJob = null

        if (fallbackRecording) {
            fallbackRecording = false
            val audioFile = voiceAudioRecorder.stop()
            processRecordedAudio(audioFile)
            return
        }

        val capturedTranscript = _uiState.value.transcript.trim().ifBlank {
            voiceRecognitionManager.recognizedText.value.trim()
        }
        voiceRecognitionManager.stopListening()

        if (capturedTranscript.isNotBlank()) {
            Log.d(TAG, "stopAndProcess: Processing captured transcript '$capturedTranscript'")
            onSpeechResult(capturedTranscript)
        } else {
            _uiState.value = _uiState.value.copy(
                sheetState = VoiceSheetState.PROCESSING,
                audioAmplitude = 0f,
            )
        }
    }

    fun onPartialResult(text: String) {
        _uiState.value = _uiState.value.copy(transcript = text)
    }

    /** Starts recording audio for the Whisper fallback. Returns false when it cannot start. */
    private fun startFallbackRecording(): Boolean {
        if (fallbackRecording) return true
        voiceRecognitionManager.cancel()
        if (!voiceAudioRecorder.start()) return false
        fallbackRecording = true
        _uiState.value = _uiState.value.copy(
            sheetState = VoiceSheetState.LISTENING,
            transcript = "",
            audioAmplitude = 0f,
            errorMessageResId = null,
        )
        return true
    }

    private fun processRecordedAudio(audioFile: java.io.File?) {
        if (audioFile == null) {
            _uiState.value = _uiState.value.copy(
                sheetState = VoiceSheetState.ERROR,
                errorMessageResId = R.string.msg_voice_error_audio,
            )
            return
        }
        _uiState.value = _uiState.value.copy(
            sheetState = VoiceSheetState.PROCESSING,
            audioAmplitude = 0f,
        )
        viewModelScope.launch {
            val transcribed = runCatching {
                val bytes = audioFile.readBytes()
                val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                aiRepository.transcribeAudio(base64, "audio/mp4")
            }.getOrNull()?.trim().orEmpty()
            runCatching { audioFile.delete() }
            if (transcribed.isNotBlank()) {
                onSpeechResult(transcribed)
            } else {
                _uiState.value = _uiState.value.copy(
                    sheetState = VoiceSheetState.ERROR,
                    errorMessageResId = R.string.msg_voice_error_audio,
                )
            }
        }
    }

    fun onSpeechResult(text: String) {
        val trimmed = text.trim().ifBlank { _uiState.value.transcript.trim() }
        if (trimmed.isBlank()) {
            _uiState.value = _uiState.value.copy(
                sheetState = VoiceSheetState.ERROR,
                errorMessageResId = R.string.msg_voice_error_empty_input,
            )
            return
        }

        // Deliver the transcript only. The caller puts it in the add input box and the
        // user sends it to start the normal parse flow. No parse and no quota use here.
        _uiState.value = _uiState.value.copy(
            sheetState = VoiceSheetState.RESULT,
            transcript = trimmed,
            parsedTransaction = null,
            reviewItems = emptyList(),
            errorMessageResId = null,
            parserType = null,
        )
    }

    fun onRecognizerError(errorResId: Int) {
        _uiState.value = _uiState.value.copy(
            sheetState = VoiceSheetState.ERROR,
            errorMessageResId = errorResId,
        )
    }

    fun resetToListening() {
        startVoiceInput()
    }

    fun cancelVoiceInput() {
        amplitudeObservationJob?.cancel()
        amplitudeObservationJob = null
        errorObservationJob?.cancel()
        errorObservationJob = null
        fallbackRecording = false
        voiceAudioRecorder.cancel()
        voiceRecognitionManager.cancel()
        _uiState.value = VoiceInputUiState()
    }

    fun dismiss() {
        cancelVoiceInput()
    }

    override fun onCleared() {
        super.onCleared()
        cancelVoiceInput()
    }
}
