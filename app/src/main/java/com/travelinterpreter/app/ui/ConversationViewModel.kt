package com.travelinterpreter.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.travelinterpreter.app.BuildConfig
import com.travelinterpreter.app.model.AccessibilityAnnouncement
import com.travelinterpreter.app.model.ActiveListeningState
import com.travelinterpreter.app.model.BannerSeverity
import com.travelinterpreter.app.model.ConversationSide
import com.travelinterpreter.app.model.ConversationUiState
import com.travelinterpreter.app.model.LanguageDirection
import com.travelinterpreter.app.model.MicrophonePermissionDialogState
import com.travelinterpreter.app.model.StatusBanner
import com.travelinterpreter.app.model.TranscriptEntry
import com.travelinterpreter.app.model.TranslationStatus
import com.travelinterpreter.app.model.TravelLanguage
import com.travelinterpreter.app.speech.AndroidSpeechRecognizerController
import com.travelinterpreter.app.speech.SpeechErrorCategory
import com.travelinterpreter.app.speech.SpeechRecognitionEvent
import com.travelinterpreter.app.speech.SpeechRecognizerController
import com.travelinterpreter.app.translation.BackendTranslationRepository
import com.travelinterpreter.app.translation.TranslationRepository
import com.travelinterpreter.app.translation.TranslationResult
import com.travelinterpreter.app.tts.AndroidTextToSpeechController
import com.travelinterpreter.app.tts.TextToSpeechController
import com.travelinterpreter.app.tts.TtsPlaybackEvent
import com.travelinterpreter.app.tts.TtsSpeakOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates two-way spoken conversation state, native speech recognition, server-side
 * translation requests, and Android Text-to-Speech playback.
 *
 * Conversation entries live strictly in memory for the active session.
 */
class ConversationViewModel(
    private val speechController: SpeechRecognizerController,
    private val translationRepository: TranslationRepository,
    private val ttsController: TextToSpeechController,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConversationUiState())
    val uiState: StateFlow<ConversationUiState> = _uiState.asStateFlow()

    private val _permissionRequests = MutableSharedFlow<ConversationSide>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val permissionRequests: SharedFlow<ConversationSide> = _permissionRequests.asSharedFlow()

    private var pendingPermissionSide: ConversationSide? = null
    private var nextSessionNumber = 1L
    private var nextEntryNumber = 1L
    private var nextBannerId = 1L
    private var nextAnnouncementId = 1L

    private val sessionDirections = mutableMapOf<String, LanguageDirection>()
    private val finalizedSessionIds = mutableSetOf<String>()
    private val cancelledSessionIds = mutableSetOf<String>()
    private val translationJobs = mutableMapOf<String, Job>()

    init {
        observeSpeechEvents()
        observeTtsEvents()
    }

    private fun observeSpeechEvents() {
        viewModelScope.launch {
            speechController.events.collect { event ->
                handleSpeechEvent(event)
            }
        }
    }

    private fun observeTtsEvents() {
        viewModelScope.launch {
            ttsController.playbackEvents.collect { event ->
                when (event) {
                    is TtsPlaybackEvent.Started -> {
                        _uiState.update { it.copy(speakingEntryId = event.utteranceId) }
                    }

                    is TtsPlaybackEvent.Finished -> {
                        _uiState.update { state ->
                            if (state.speakingEntryId == event.utteranceId) {
                                state.copy(speakingEntryId = null)
                            } else {
                                state
                            }
                        }
                    }

                    is TtsPlaybackEvent.Error -> {
                        _uiState.update { state ->
                            val updatedTranscript = state.transcript.map { entry ->
                                if (entry.id == event.utteranceId) {
                                    entry.copy(ttsWarning = event.message)
                                } else {
                                    entry
                                }
                            }
                            state.copy(
                                speakingEntryId = if (state.speakingEntryId == event.utteranceId) {
                                    null
                                } else {
                                    state.speakingEntryId
                                },
                                transcript = updatedTranscript
                            )
                        }
                    }
                }
            }
        }
    }

    fun selectLanguageA(newLanguage: TravelLanguage) {
        if (_uiState.value.isListening) return
        _uiState.update { current ->
            if (newLanguage == current.languageA) return@update current
            if (newLanguage == current.languageB) {
                current.copy(
                    languageA = current.languageB,
                    languageB = current.languageA,
                    accessibilityAnnouncement = announcement(
                        "Swapped languages: first language is now ${current.languageB.englishName}, second language is ${current.languageA.englishName}."
                    )
                )
            } else {
                current.copy(
                    languageA = newLanguage,
                    accessibilityAnnouncement = announcement(
                        "First language set to ${newLanguage.englishName}."
                    )
                )
            }
        }
    }

    fun selectLanguageB(newLanguage: TravelLanguage) {
        if (_uiState.value.isListening) return
        _uiState.update { current ->
            if (newLanguage == current.languageB) return@update current
            if (newLanguage == current.languageA) {
                current.copy(
                    languageA = current.languageB,
                    languageB = current.languageA,
                    accessibilityAnnouncement = announcement(
                        "Swapped languages: first language is now ${current.languageB.englishName}, second language is ${current.languageA.englishName}."
                    )
                )
            } else {
                current.copy(
                    languageB = newLanguage,
                    accessibilityAnnouncement = announcement(
                        "Second language set to ${newLanguage.englishName}."
                    )
                )
            }
        }
    }

    fun swapLanguages() {
        if (_uiState.value.isListening) return
        _uiState.update { current ->
            val swappedA = current.languageB
            val swappedB = current.languageA
            current.copy(
                languageA = swappedA,
                languageB = swappedB,
                accessibilityAnnouncement = announcement(
                    "Swapped languages for future speech: ${swappedA.englishName} and ${swappedB.englishName}."
                )
            )
        }
    }

    fun onSpeakClicked(
        side: ConversationSide,
        hasRecordAudioPermission: Boolean,
        shouldShowPermissionRationale: Boolean
    ) {
        if (hasRecordAudioPermission) {
            startListeningSession(side)
            return
        }

        pendingPermissionSide = side
        if (shouldShowPermissionRationale) {
            _uiState.update { current ->
                current.copy(
                    permissionDialog = MicrophonePermissionDialogState.Rationale(side),
                    accessibilityAnnouncement = announcement(
                        "Microphone permission is needed to listen and translate your speech."
                    )
                )
            }
        } else {
            _permissionRequests.tryEmit(side)
        }
    }

    fun onPermissionRationaleConfirmed() {
        val dialog = _uiState.value.permissionDialog
        val side = (dialog as? MicrophonePermissionDialogState.Rationale)?.pendingSide
            ?: pendingPermissionSide
            ?: ConversationSide.SIDE_A
        pendingPermissionSide = side
        _uiState.update { it.copy(permissionDialog = MicrophonePermissionDialogState.Hidden) }
        _permissionRequests.tryEmit(side)
    }

    fun dismissPermissionDialog() {
        pendingPermissionSide = null
        _uiState.update { it.copy(permissionDialog = MicrophonePermissionDialogState.Hidden) }
    }

    fun onRecordPermissionResult(
        granted: Boolean,
        shouldShowPermissionRationaleAfterDenial: Boolean
    ) {
        val targetSide = pendingPermissionSide
        pendingPermissionSide = null

        if (granted) {
            _uiState.update {
                it.copy(
                    permissionDialog = MicrophonePermissionDialogState.Hidden,
                    statusBanner = null
                )
            }
            if (targetSide != null) {
                startListeningSession(targetSide)
            }
            return
        }

        if (shouldShowPermissionRationaleAfterDenial) {
            _uiState.update { current ->
                current.copy(
                    permissionDialog = MicrophonePermissionDialogState.Hidden,
                    statusBanner = banner(
                        "Microphone permission was denied. Tap Speak to allow microphone access when you are ready.",
                        BannerSeverity.WARNING
                    ),
                    accessibilityAnnouncement = announcement(
                        "Microphone permission denied.",
                        assertive = true
                    )
                )
            }
        } else {
            _uiState.update { current ->
                current.copy(
                    permissionDialog = MicrophonePermissionDialogState.PermanentlyDenied,
                    statusBanner = banner(
                        "Microphone access is blocked. Enable Microphone permission in App Settings to use speech recognition.",
                        BannerSeverity.ERROR
                    ),
                    accessibilityAnnouncement = announcement(
                        "Microphone permission is permanently denied. Open App Settings to enable it.",
                        assertive = true
                    )
                )
            }
        }
    }

    private fun startListeningSession(side: ConversationSide) {
        // Cancel any prior active session cleanly before starting a new one.
        _uiState.value.activeListening?.let { existing ->
            cancelledSessionIds.add(existing.sessionId)
            speechController.cancelListening(existing.sessionId)
        }

        // Stop active TTS playback so spoken translation does not bleed into the microphone.
        ttsController.stop()

        if (!speechController.isRecognitionAvailable()) {
            val unavailableMessage =
                "Speech recognition is not available on this device. Install or enable a compatible Android recognition service."
            _uiState.update { current ->
                current.copy(
                    activeListening = null,
                    speakingEntryId = null,
                    statusBanner = banner(unavailableMessage, BannerSeverity.ERROR),
                    accessibilityAnnouncement = announcement(unavailableMessage, assertive = true)
                )
            }
            return
        }

        val currentState = _uiState.value
        val direction = LanguageDirection.forSide(
            side = side,
            languageA = currentState.languageA,
            languageB = currentState.languageB
        )
        val sessionId = "session-${nextSessionNumber++}"
        sessionDirections[sessionId] = direction

        _uiState.update { current ->
            current.copy(
                speakingEntryId = null,
                statusBanner = null,
                activeListening = ActiveListeningState(
                    sessionId = sessionId,
                    direction = direction
                ),
                accessibilityAnnouncement = announcement(
                    "Listening in ${direction.sourceLanguageName}, translating to ${direction.targetLanguageName}."
                )
            )
        }

        speechController.startListening(
            sessionId = sessionId,
            localeTag = direction.sourceLocaleTag
        )
    }

    fun finishListening() {
        val active = _uiState.value.activeListening ?: return
        if (active.isFinishing) return
        _uiState.update { current ->
            current.copy(
                activeListening = current.activeListening?.copy(isFinishing = true),
                accessibilityAnnouncement = announcement("Processing speech.")
            )
        }
        speechController.stopListening(active.sessionId)
    }

    fun cancelListening() {
        val active = _uiState.value.activeListening ?: return
        cancelledSessionIds.add(active.sessionId)
        sessionDirections.remove(active.sessionId)
        speechController.cancelListening(active.sessionId)

        _uiState.update { current ->
            current.copy(
                activeListening = null,
                statusBanner = banner("Listening cancelled.", BannerSeverity.INFO),
                accessibilityAnnouncement = announcement("Listening cancelled.")
            )
        }
    }

    private fun handleSpeechEvent(event: SpeechRecognitionEvent) {
        if (cancelledSessionIds.contains(event.sessionId)) return

        when (event) {
            is SpeechRecognitionEvent.ReadyForSpeech -> {
                _uiState.update { current ->
                    val active = current.activeListening
                    if (active?.sessionId == event.sessionId) {
                        current.copy(activeListening = active.copy(isReadyForSpeech = true))
                    } else {
                        current
                    }
                }
            }

            is SpeechRecognitionEvent.PartialResult -> {
                if (finalizedSessionIds.contains(event.sessionId)) return
                val partial = event.text.trim()
                if (partial.isEmpty()) return

                // Interim recognition updates only the live preview; it NEVER creates a transcript entry.
                _uiState.update { current ->
                    val active = current.activeListening
                    if (active?.sessionId == event.sessionId) {
                        current.copy(activeListening = active.copy(interimText = partial))
                    } else {
                        current
                    }
                }
            }

            is SpeechRecognitionEvent.FinalResult -> {
                // Process each finalized recognition session at most once.
                val direction = sessionDirections.remove(event.sessionId) ?: return
                if (!finalizedSessionIds.add(event.sessionId)) return

                val recognizedText = event.text.trim()
                if (recognizedText.isEmpty()) {
                    _uiState.update { current ->
                        current.copy(
                            activeListening = if (current.activeListening?.sessionId == event.sessionId) {
                                null
                            } else {
                                current.activeListening
                            },
                            statusBanner = banner(
                                "No speech was detected. Tap Speak and talk clearly near the microphone.",
                                BannerSeverity.WARNING
                            ),
                            accessibilityAnnouncement = announcement(
                                "No speech detected.",
                                assertive = true
                            )
                        )
                    }
                    return
                }

                val entryId = "entry-${nextEntryNumber++}"
                val newEntry = TranscriptEntry(
                    id = entryId,
                    sessionId = event.sessionId,
                    originalText = recognizedText,
                    direction = direction,
                    translationStatus = TranslationStatus.Translating,
                    createdAtMillis = clock()
                )

                _uiState.update { current ->
                    current.copy(
                        activeListening = if (current.activeListening?.sessionId == event.sessionId) {
                            null
                        } else {
                            current.activeListening
                        },
                        statusBanner = null,
                        transcript = current.transcript + newEntry,
                        accessibilityAnnouncement = announcement(
                            "Recognized ${direction.sourceLanguageName}. Translating to ${direction.targetLanguageName}."
                        )
                    )
                }

                translateEntry(entryId = entryId, text = recognizedText, direction = direction)
            }

            is SpeechRecognitionEvent.Error -> {
                if (finalizedSessionIds.contains(event.sessionId)) return
                sessionDirections.remove(event.sessionId)

                val severity = when (event.category) {
                    SpeechErrorCategory.NO_SPEECH,
                    SpeechErrorCategory.TIMEOUT,
                    SpeechErrorCategory.BUSY -> BannerSeverity.WARNING
                    else -> BannerSeverity.ERROR
                }

                _uiState.update { current ->
                    current.copy(
                        activeListening = if (current.activeListening?.sessionId == event.sessionId) {
                            null
                        } else {
                            current.activeListening
                        },
                        statusBanner = banner(event.message, severity),
                        accessibilityAnnouncement = announcement(event.message, assertive = true)
                    )
                }
            }
        }
    }

    private fun translateEntry(
        entryId: String,
        text: String,
        direction: LanguageDirection
    ) {
        translationJobs.remove(entryId)?.cancel()

        val job = viewModelScope.launch {
            val result = translationRepository.translate(
                text = text,
                sourceLanguage = direction.sourceLanguageName,
                targetLanguage = direction.targetLanguageName
            )

            // Ensure the entry still exists (e.g. conversation wasn't cleared while translating).
            val entryStillPresent = _uiState.value.transcript.any { it.id == entryId }
            if (!entryStillPresent) return@launch

            when (result) {
                is TranslationResult.Success -> {
                    val isCurrentlyMuted = _uiState.value.isMuted
                    var ttsWarning: String? = null
                    if (!isCurrentlyMuted) {
                        when (
                            val speakOutcome = ttsController.speak(
                                text = result.translatedText,
                                targetLanguageName = direction.targetLanguageName,
                                localeTag = direction.targetLocaleTag,
                                isoLanguage = direction.targetIsoLanguage,
                                utteranceId = entryId
                            )
                        ) {
                            is TtsSpeakOutcome.Speaking -> {
                                ttsWarning = speakOutcome.warning
                            }

                            is TtsSpeakOutcome.Unavailable -> {
                                ttsWarning = speakOutcome.reason
                            }
                        }
                    }

                    _uiState.update { current ->
                        current.copy(
                            transcript = current.transcript.map { entry ->
                                if (entry.id == entryId) {
                                    entry.copy(
                                        translationStatus = TranslationStatus.Translated(result.translatedText),
                                        ttsWarning = ttsWarning
                                    )
                                } else {
                                    entry
                                }
                            },
                            accessibilityAnnouncement = announcement(
                                "${direction.targetLanguageName} translation: ${result.translatedText}"
                            )
                        )
                    }
                }

                is TranslationResult.Failure -> {
                    _uiState.update { current ->
                        current.copy(
                            transcript = current.transcript.map { entry ->
                                if (entry.id == entryId) {
                                    entry.copy(
                                        translationStatus = TranslationStatus.Failed(
                                            errorMessage = result.message,
                                            retryable = result.retryable
                                        ),
                                        ttsWarning = null
                                    )
                                } else {
                                    entry
                                }
                            },
                            accessibilityAnnouncement = announcement(
                                "Translation failed: ${result.message}",
                                assertive = true
                            )
                        )
                    }
                }
            }
        }

        translationJobs[entryId] = job
    }

    fun retryTranslation(entryId: String) {
        val entry = _uiState.value.transcript.firstOrNull { it.id == entryId } ?: return
        if (entry.translationStatus is TranslationStatus.Translating) return

        // Update the existing entry in-place without duplicating it, preserving its recorded direction.
        _uiState.update { current ->
            current.copy(
                transcript = current.transcript.map { candidate ->
                    if (candidate.id == entryId) {
                        candidate.copy(
                            translationStatus = TranslationStatus.Translating,
                            ttsWarning = null
                        )
                    } else {
                        candidate
                    }
                },
                accessibilityAnnouncement = announcement(
                    "Retrying translation from ${entry.direction.sourceLanguageName} to ${entry.direction.targetLanguageName}."
                )
            )
        }

        translateEntry(
            entryId = entry.id,
            text = entry.originalText,
            direction = entry.direction
        )
    }

    fun toggleMute() {
        val newMuted = !_uiState.value.isMuted
        if (newMuted) {
            ttsController.stop()
        }

        _uiState.update { current ->
            current.copy(
                isMuted = newMuted,
                speakingEntryId = if (newMuted) null else current.speakingEntryId,
                accessibilityAnnouncement = announcement(
                    if (newMuted) {
                        "Translated speech muted. Captions remain visible."
                    } else {
                        "Translated speech unmuted."
                    }
                )
            )
        }
    }

    fun stopSpeaking() {
        ttsController.stop()
        _uiState.update {
            it.copy(
                speakingEntryId = null,
                accessibilityAnnouncement = announcement("Stopped audio playback.")
            )
        }
    }

    fun replayTranslation(entryId: String) {
        val currentState = _uiState.value
        val entry = currentState.transcript.firstOrNull { it.id == entryId } ?: return
        val translated = entry.translationStatus as? TranslationStatus.Translated ?: return

        if (currentState.isMuted) {
            val mutedNotice = "Translated speech is muted. Unmute audio to replay aloud."
            _uiState.update {
                it.copy(
                    statusBanner = banner(mutedNotice, BannerSeverity.INFO),
                    accessibilityAnnouncement = announcement(mutedNotice)
                )
            }
            return
        }

        // Always replay using the entry's recorded target locale, regardless of later language swaps.
        val outcome = ttsController.speak(
            text = translated.translatedText,
            targetLanguageName = entry.direction.targetLanguageName,
            localeTag = entry.direction.targetLocaleTag,
            isoLanguage = entry.direction.targetIsoLanguage,
            utteranceId = entry.id
        )

        when (outcome) {
            is TtsSpeakOutcome.Speaking -> {
                _uiState.update { state ->
                    state.copy(
                        transcript = state.transcript.map { candidate ->
                            if (candidate.id == entry.id) {
                                candidate.copy(ttsWarning = outcome.warning)
                            } else {
                                candidate
                            }
                        },
                        accessibilityAnnouncement = announcement(
                            "Replaying ${entry.direction.targetLanguageName} translation."
                        )
                    )
                }
            }

            is TtsSpeakOutcome.Unavailable -> {
                _uiState.update { state ->
                    state.copy(
                        speakingEntryId = null,
                        transcript = state.transcript.map { candidate ->
                            if (candidate.id == entry.id) {
                                candidate.copy(ttsWarning = outcome.reason)
                            } else {
                                candidate
                            }
                        },
                        accessibilityAnnouncement = announcement(outcome.reason, assertive = true)
                    )
                }
            }
        }
    }

    fun clearConversation() {
        translationJobs.values.forEach { it.cancel() }
        translationJobs.clear()
        ttsController.stop()

        _uiState.update { current ->
            current.copy(
                transcript = emptyList(),
                speakingEntryId = null,
                statusBanner = null,
                accessibilityAnnouncement = announcement("Conversation cleared.")
            )
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun onAppBackgrounded() {
        ttsController.stop()
        val active = _uiState.value.activeListening
        if (active != null) {
            cancelledSessionIds.add(active.sessionId)
            sessionDirections.remove(active.sessionId)
            speechController.cancelListening(active.sessionId)
            _uiState.update { current ->
                current.copy(
                    activeListening = null,
                    speakingEntryId = null,
                    statusBanner = banner(
                        "Listening stopped because the app moved to the background.",
                        BannerSeverity.INFO
                    )
                )
            }
        } else if (_uiState.value.speakingEntryId != null) {
            _uiState.update { it.copy(speakingEntryId = null) }
        }
    }

    override fun onCleared() {
        translationJobs.values.forEach { it.cancel() }
        translationJobs.clear()
        speechController.release()
        ttsController.release()
        super.onCleared()
    }

    private fun banner(message: String, severity: BannerSeverity): StatusBanner {
        return StatusBanner(
            id = nextBannerId++,
            message = message,
            severity = severity
        )
    }

    private fun announcement(message: String, assertive: Boolean = false): AccessibilityAnnouncement {
        return AccessibilityAnnouncement(
            id = nextAnnouncementId++,
            message = message,
            assertive = assertive
        )
    }

    class Factory(
        private val appContext: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(ConversationViewModel::class.java)) {
                "Unsupported ViewModel class: ${modelClass.name}"
            }
            return ConversationViewModel(
                speechController = AndroidSpeechRecognizerController(appContext),
                translationRepository = BackendTranslationRepository(
                    baseUrl = BuildConfig.TRANSLATION_BASE_URL
                ),
                ttsController = AndroidTextToSpeechController(appContext)
            ) as T
        }
    }
}
