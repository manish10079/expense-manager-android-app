package com.mknlabs.expensetracker.voice

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctionsException
import com.mknlabs.expensetracker.BuildConfig
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.ai.AiUsageTracker
import com.mknlabs.expensetracker.ai.aiUsageDataStore
import com.mknlabs.expensetracker.ai.cloud.AiParseApiService
import com.mknlabs.expensetracker.ai.cloud.AiParseRequest
import com.mknlabs.expensetracker.ai.cloud.AiParsedReviewItem
import com.mknlabs.expensetracker.ai.cloud.UserContextProvider
import com.mknlabs.expensetracker.ai.offline.OfflineVoiceParser
import com.mknlabs.expensetracker.core.ui.components.VoiceSheetState
import com.mknlabs.expensetracker.data.constants.DEFAULT_PAYMENT_TYPE_ID
import com.mknlabs.expensetracker.data.local.room.dao.CategoryDao
import com.mknlabs.expensetracker.data.local.room.dao.PaymentMethodDao
import com.mknlabs.expensetracker.domain.models.ParsedVoiceTransaction
import com.mknlabs.expensetracker.domain.repository.MonetizationRepository
import com.mknlabs.expensetracker.domain.repository.VoiceParseResult
import com.mknlabs.expensetracker.domain.repository.VoiceParserType
import com.mknlabs.expensetracker.models.UserTier
import com.mknlabs.expensetracker.utils.toMajorUnits
import com.mknlabs.expensetracker.utils.toMinorUnits
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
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
    private val offlineParser: OfflineVoiceParser,
    private val aiParseApiService: AiParseApiService,
    private val userContextProvider: UserContextProvider,
    private val categoryDao: CategoryDao,
    private val paymentMethodDao: PaymentMethodDao,
    private val monetizationRepository: MonetizationRepository,
    private val voiceRecognitionManager: VoiceRecognitionManager,
) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "VoiceAddViewModel"
    }

    private val aiUsageTracker by lazy {
        AiUsageTracker(getApplication<Application>().aiUsageDataStore)
    }

    private val _uiState = MutableStateFlow(VoiceInputUiState())
    val uiState: StateFlow<VoiceInputUiState> = _uiState.asStateFlow()

    private var amplitudeObservationJob: Job? = null
    private var errorObservationJob: Job? = null

    /**
     * Start streaming voice recognition via Android's built-in SpeechRecognizer.
     */
    fun startVoiceInput() {
        amplitudeObservationJob?.cancel()
        amplitudeObservationJob = null
        errorObservationJob?.cancel()
        errorObservationJob = null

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
                        _uiState.value = _uiState.value.copy(
                            sheetState = VoiceSheetState.ERROR,
                            errorMessageResId = errResId,
                        )
                    }
                }
            }
        }

        voiceRecognitionManager.startListening(getApplication())
    }

    /**
     * Stop listening and parse the captured transcript.
     */
    fun stopAndProcess() {
        amplitudeObservationJob?.cancel()
        amplitudeObservationJob = null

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

    fun onSpeechResult(text: String) {
        val trimmed = text.trim().ifBlank { _uiState.value.transcript.trim() }
        if (trimmed.isBlank()) {
            _uiState.value = _uiState.value.copy(
                sheetState = VoiceSheetState.ERROR,
                errorMessageResId = R.string.msg_voice_error_empty_input,
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            sheetState = VoiceSheetState.PROCESSING,
            transcript = trimmed,
        )

        viewModelScope.launch {
            val isOnline = isInternetAvailable()
            val isPro = monetizationRepository.userTier.first() == UserTier.PREMIUM
            if (!BuildConfig.DEBUG && !aiUsageTracker.hasRemainingParses(isPro).first()) {
                _uiState.value = _uiState.value.copy(
                    sheetState = VoiceSheetState.ERROR,
                    errorMessageResId = R.string.msg_ai_daily_limit,
                )
                return@launch
            }
            if (isOnline) {
                try {
                    val ctx = userContextProvider.getUserContext()
                    val response = aiParseApiService.parseExpenseText(
                        AiParseRequest(
                            text = text,
                            locale = ctx.locale,
                            currency = ctx.currency,
                            expenseCategories = ctx.allExpenseCategories,
                            incomeCategories = ctx.allIncomeCategories,
                            paymentMethods = ctx.allPaymentMethods,
                        )
                    )
                    val items = mapCloudResponse(response.transactions)
                    aiUsageTracker.recordUsage(isPro)
                    _uiState.value = _uiState.value.copy(
                        sheetState = VoiceSheetState.RESULT,
                        parsedTransaction = null,
                        reviewItems = items,
                        parserType = VoiceParserType.GEMINI,
                        totalDetected = response.totalDetected,
                        isPro = response.isPro,
                    )
                    return@launch
                } catch (e: FirebaseFunctionsException) {
                    if (e.code == FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED) {
                        aiUsageTracker.markLimitReached(isPro)
                        _uiState.value = _uiState.value.copy(
                            sheetState = VoiceSheetState.ERROR,
                            errorMessageResId = R.string.msg_ai_daily_limit,
                        )
                        return@launch
                    }
                    Log.e(TAG, "cloud parse failed, using offline", e)
                } catch (e: Exception) {
                    Log.e(TAG, "cloud parse failed, using offline", e)
                }
            }

            val offlineResult = offlineParser.parse(text)
            when (offlineResult) {
                is VoiceParseResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        sheetState = VoiceSheetState.RESULT,
                        parsedTransaction = offlineResult.transaction,
                        reviewItems = listOf(fromOffline(offlineResult.transaction)),
                        parserType = VoiceParserType.OFFLINE,
                    )
                }
                is VoiceParseResult.Failed -> {
                    _uiState.value = _uiState.value.copy(
                        sheetState = VoiceSheetState.ERROR,
                        errorMessageResId = offlineResult.errorMessageResId,
                    )
                }
            }
        }
    }

    private suspend fun mapCloudResponse(
        rows: List<com.mknlabs.expensetracker.ai.cloud.AiParsedTransaction>,
    ): List<AiParsedReviewItem> {
        val categories = categoryDao.getActiveCategories()
        val payments = paymentMethodDao.getActivePaymentMethods()
        val defaultPaymentId = payments.firstOrNull { it.id == DEFAULT_PAYMENT_TYPE_ID }?.id
            ?: payments.firstOrNull()?.id
            ?: DEFAULT_PAYMENT_TYPE_ID
        return rows.map { row ->
            val category = categories.firstOrNull {
                it.transactionTypeId == row.typeId && it.name.equals(row.category, ignoreCase = true)
            }
            val payment = payments.firstOrNull {
                it.name.equals(row.paymentMethod, ignoreCase = true)
            }
            AiParsedReviewItem(
                id = UUID.randomUUID().toString(),
                amount = row.amount,
                amountMinor = row.amount.toMinorUnits(),
                categoryName = category?.name ?: row.category,
                categoryId = category?.id ?: 0,
                paymentName = payment?.name ?: row.paymentMethod,
                paymentTypeId = payment?.id ?: defaultPaymentId,
                note = row.note,
                typeId = row.typeId,
                createdAt = row.createdAt ?: System.currentTimeMillis(),
                fundId = null,
                fundName = "",
                tagIds = emptyList(),
            )
        }
    }

    private fun fromOffline(parsed: ParsedVoiceTransaction): AiParsedReviewItem {
        return AiParsedReviewItem(
            id = UUID.randomUUID().toString(),
            amount = parsed.amountMinor.toMajorUnits(),
            amountMinor = parsed.amountMinor,
            categoryName = "",
            categoryId = parsed.categoryId,
            paymentName = "",
            paymentTypeId = parsed.paymentTypeId ?: DEFAULT_PAYMENT_TYPE_ID,
            note = parsed.note,
            typeId = parsed.transactionTypeId,
            createdAt = System.currentTimeMillis(),
            fundId = null,
            fundName = "",
            tagIds = emptyList(),
        )
    }

    private fun isInternetAvailable(): Boolean {
        val app = getApplication<Application>()
        val connectivityManager =
            app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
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
