package com.travelinterpreter.app.ui

import com.travelinterpreter.app.model.ConversationSide
import com.travelinterpreter.app.model.MicrophonePermissionDialogState
import com.travelinterpreter.app.model.TranslationStatus
import com.travelinterpreter.app.model.TravelLanguage
import com.travelinterpreter.app.speech.SpeechErrorCategory
import com.travelinterpreter.app.speech.SpeechRecognitionEvent
import com.travelinterpreter.app.speech.SpeechRecognizerController
import com.travelinterpreter.app.translation.TranslationRepository
import com.travelinterpreter.app.translation.TranslationResult
import com.travelinterpreter.app.tts.TextToSpeechController
import com.travelinterpreter.app.tts.TtsPlaybackEvent
import com.travelinterpreter.app.tts.TtsSpeakOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var fakeSpeech: FakeSpeechRecognizerController
    private lateinit var fakeTranslation: FakeTranslationRepository
    private lateinit var fakeTts: FakeTextToSpeechController
    private lateinit var viewModel: ConversationViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeSpeech = FakeSpeechRecognizerController()
        fakeTranslation = FakeTranslationRepository()
        fakeTts = FakeTextToSpeechController()
        viewModel = ConversationViewModel(
            speechController = fakeSpeech,
            translationRepository = fakeTranslation,
            ttsController = fakeTts,
            clock = { 1_700_000_000_000L }
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `supports the exact 11 practical travel languages`() {
        val expectedNames = listOf(
            "English",
            "Spanish",
            "French",
            "German",
            "Italian",
            "Portuguese",
            "Japanese",
            "Korean",
            "Mandarin Chinese",
            "Arabic",
            "Hindi"
        )
        assertEquals(expectedNames, TravelLanguage.entries.map { it.englishName })
    }

    @Test
    fun `interim partial results update live preview only and never create transcript entries`() = runTest {
        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )

        val sessionId = fakeSpeech.lastStartedSessionId!!
        assertEquals("en-US", fakeSpeech.lastStartedLocaleTag)

        fakeSpeech.emit(SpeechRecognitionEvent.PartialResult(sessionId, "Where is"))
        assertEquals("Where is", viewModel.uiState.value.activeListening?.interimText)
        assertTrue(viewModel.uiState.value.transcript.isEmpty())

        fakeSpeech.emit(SpeechRecognitionEvent.PartialResult(sessionId, "Where is the train station"))
        assertEquals("Where is the train station", viewModel.uiState.value.activeListening?.interimText)
        assertTrue(viewModel.uiState.value.transcript.isEmpty())

        viewModel.cancelListening()
        assertNull(viewModel.uiState.value.activeListening)
        assertTrue(viewModel.uiState.value.transcript.isEmpty())
        assertEquals(0, fakeTranslation.calls.size)
    }

    @Test
    fun `duplicate finalized recognition callbacks are processed at most once`() = runTest {
        fakeTranslation.enqueue(TranslationResult.Success("¿Dónde está la estación de tren?"))

        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        val sessionId = fakeSpeech.lastStartedSessionId!!

        // Simulate an OEM SpeechRecognizer firing onResults twice for the same utterance
        fakeSpeech.emit(
            SpeechRecognitionEvent.FinalResult(sessionId, "Where is the train station?")
        )
        fakeSpeech.emit(
            SpeechRecognitionEvent.FinalResult(sessionId, "Where is the train station?")
        )

        val transcript = viewModel.uiState.value.transcript
        assertEquals(1, transcript.size)
        assertEquals(1, fakeTranslation.calls.size)
        assertEquals(1, fakeTts.spokenCalls.size)
        assertEquals(
            TranslationStatus.Translated("¿Dónde está la estación de tren?"),
            transcript.single().translationStatus
        )
    }

    @Test
    fun `swapping languages affects future utterances only and replay uses recorded target locale`() = runTest {
        viewModel.selectLanguageA(TravelLanguage.ENGLISH)
        viewModel.selectLanguageB(TravelLanguage.JAPANESE)

        fakeTranslation.enqueue(TranslationResult.Success("駅はどこですか？"))

        // First utterance: English -> Japanese
        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        val firstSession = fakeSpeech.lastStartedSessionId!!
        fakeSpeech.emit(SpeechRecognitionEvent.FinalResult(firstSession, "Where is the station?"))

        // Swap languages (now Japanese <-> English) and change Language B to French
        viewModel.swapLanguages()
        assertEquals(TravelLanguage.JAPANESE, viewModel.uiState.value.languageA)
        assertEquals(TravelLanguage.ENGLISH, viewModel.uiState.value.languageB)
        viewModel.selectLanguageB(TravelLanguage.FRENCH)

        // Verify historical entry preserved its original text, labels, and direction
        val firstEntry = viewModel.uiState.value.transcript.single()
        assertEquals("English", firstEntry.direction.sourceLanguageName)
        assertEquals("Japanese", firstEntry.direction.targetLanguageName)
        assertEquals("ja-JP", firstEntry.direction.targetLocaleTag)
        assertEquals("Where is the station?", firstEntry.originalText)

        // Replay historical entry: must use recorded ja-JP target locale, NOT French or Japanese-as-source
        fakeTts.spokenCalls.clear()
        viewModel.replayTranslation(firstEntry.id)
        assertEquals(1, fakeTts.spokenCalls.size)
        val replayCall = fakeTts.spokenCalls.single()
        assertEquals("駅はどこですか？", replayCall.text)
        assertEquals("Japanese", replayCall.targetLanguageName)
        assertEquals("ja-JP", replayCall.localeTag)

        // Next utterance on Side A now uses the new selection: Japanese -> French
        fakeTranslation.enqueue(TranslationResult.Success("Merci beaucoup"))
        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        assertEquals("ja-JP", fakeSpeech.lastStartedLocaleTag)
        val secondSession = fakeSpeech.lastStartedSessionId!!
        fakeSpeech.emit(SpeechRecognitionEvent.FinalResult(secondSession, "ありがとうございます"))

        assertEquals(2, viewModel.uiState.value.transcript.size)
        val secondEntry = viewModel.uiState.value.transcript[1]
        assertEquals("Japanese", secondEntry.direction.sourceLanguageName)
        assertEquals("French", secondEntry.direction.targetLanguageName)
    }

    @Test
    fun `retry after translation failure updates the same transcript entry in-place with original direction`() = runTest {
        viewModel.selectLanguageA(TravelLanguage.ENGLISH)
        viewModel.selectLanguageB(TravelLanguage.GERMAN)

        fakeTranslation.enqueue(
            TranslationResult.Failure(
                message = "Network timeout. Tap Retry.",
                errorCode = "NETWORK_TIMEOUT",
                retryable = true
            )
        )

        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        val sessionId = fakeSpeech.lastStartedSessionId!!
        fakeSpeech.emit(SpeechRecognitionEvent.FinalResult(sessionId, "One ticket to Berlin, please."))

        val failedEntry = viewModel.uiState.value.transcript.single()
        assertEquals("One ticket to Berlin, please.", failedEntry.originalText)
        assertTrue(failedEntry.translationStatus is TranslationStatus.Failed)

        // Swap languages before retrying to verify retry still uses the entry's recorded English -> German direction
        viewModel.swapLanguages()

        fakeTranslation.enqueue(
            TranslationResult.Success("Eine Fahrkarte nach Berlin, bitte.")
        )
        viewModel.retryTranslation(failedEntry.id)

        val updatedTranscript = viewModel.uiState.value.transcript
        assertEquals(1, updatedTranscript.size)
        val retriedEntry = updatedTranscript.single()
        assertEquals(failedEntry.id, retriedEntry.id)
        assertEquals(
            TranslationStatus.Translated("Eine Fahrkarte nach Berlin, bitte."),
            retriedEntry.translationStatus
        )
        assertEquals("English", fakeTranslation.calls.last().sourceLanguage)
        assertEquals("German", fakeTranslation.calls.last().targetLanguage)
        assertEquals("de-DE", fakeTts.spokenCalls.single().localeTag)
    }

    @Test
    fun `muting suppresses TTS playback and replay while keeping original and translated captions visible`() = runTest {
        viewModel.toggleMute()
        assertTrue(viewModel.uiState.value.isMuted)

        fakeTranslation.enqueue(TranslationResult.Success("Buongiorno, vorrei un caffè."))
        viewModel.selectLanguageB(TravelLanguage.ITALIAN)

        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        val sessionId = fakeSpeech.lastStartedSessionId!!
        fakeSpeech.emit(
            SpeechRecognitionEvent.FinalResult(sessionId, "Good morning, I would like a coffee.")
        )

        // Captions remain fully visible while TTS playback is suppressed
        val entry = viewModel.uiState.value.transcript.single()
        assertEquals("Good morning, I would like a coffee.", entry.originalText)
        assertEquals(
            TranslationStatus.Translated("Buongiorno, vorrei un caffè."),
            entry.translationStatus
        )
        assertTrue(fakeTts.spokenCalls.isEmpty())

        // Replay while muted also suppresses audio and posts an informational notice
        viewModel.replayTranslation(entry.id)
        assertTrue(fakeTts.spokenCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.statusBanner)

        // Unmuting enables replay in the recorded target locale
        viewModel.toggleMute()
        assertFalse(viewModel.uiState.value.isMuted)
        viewModel.replayTranslation(entry.id)
        assertEquals(1, fakeTts.spokenCalls.size)
        assertEquals("it-IT", fakeTts.spokenCalls.single().localeTag)
    }

    @Test
    fun `unavailable TTS voice preserves captions and records a clear warning`() = runTest {
        fakeTts.nextOutcome = TtsSpeakOutcome.Unavailable(
            "Voice data for Arabic is not installed on this device."
        )
        viewModel.selectLanguageB(TravelLanguage.ARABIC)
        fakeTranslation.enqueue(TranslationResult.Success("شكراً جزيلاً"))

        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        fakeSpeech.emit(
            SpeechRecognitionEvent.FinalResult(
                fakeSpeech.lastStartedSessionId!!,
                "Thank you very much"
            )
        )

        val entry = viewModel.uiState.value.transcript.single()
        assertEquals(TranslationStatus.Translated("شكراً جزيلاً"), entry.translationStatus)
        assertEquals("Voice data for Arabic is not installed on this device.", entry.ttsWarning)
    }

    @Test
    fun `requests microphone permission only on Speak tap and handles rationale, permanent denial, and speech errors`() = runTest {
        val requestedSides = mutableListOf<ConversationSide>()
        val collectJob = TestScope(testDispatcher).launch {
            viewModel.permissionRequests.collect { requestedSides.add(it) }
        }

        // No permission request at startup
        assertTrue(requestedSides.isEmpty())

        // Rationale shown when OS indicates rationale is needed
        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_B,
            hasRecordAudioPermission = false,
            shouldShowPermissionRationale = true
        )
        assertTrue(
            viewModel.uiState.value.permissionDialog is MicrophonePermissionDialogState.Rationale
        )
        assertTrue(requestedSides.isEmpty())

        // Confirming rationale emits permission request
        viewModel.onPermissionRationaleConfirmed()
        assertEquals(listOf(ConversationSide.SIDE_B), requestedSides)

        // Permanent denial opens PermanentlyDenied dialog without crashing
        viewModel.onRecordPermissionResult(
            granted = false,
            shouldShowPermissionRationaleAfterDenial = false
        )
        assertEquals(
            MicrophonePermissionDialogState.PermanentlyDenied,
            viewModel.uiState.value.permissionDialog
        )

        // Unsupported recognition service shows clear error banner without crashing
        fakeSpeech.available = false
        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        assertNull(viewModel.uiState.value.activeListening)
        assertTrue(
            viewModel.uiState.value.statusBanner?.message?.contains("not available") == true
        )

        // Recognition network error clears active listening and shows banner
        fakeSpeech.available = true
        viewModel.onSpeakClicked(
            side = ConversationSide.SIDE_A,
            hasRecordAudioPermission = true,
            shouldShowPermissionRationale = false
        )
        fakeSpeech.emit(
            SpeechRecognitionEvent.Error(
                sessionId = fakeSpeech.lastStartedSessionId!!,
                category = SpeechErrorCategory.NETWORK,
                message = "Network interruption during recognition."
            )
        )
        assertNull(viewModel.uiState.value.activeListening)
        assertEquals(
            "Network interruption during recognition.",
            viewModel.uiState.value.statusBanner?.message
        )

        collectJob.cancel()
    }
}

private class FakeSpeechRecognizerController : SpeechRecognizerController {
    private val _events = MutableSharedFlow<SpeechRecognitionEvent>(extraBufferCapacity = 16)
    override val events: Flow<SpeechRecognitionEvent> = _events

    var available: Boolean = true
    var lastStartedSessionId: String? = null
    var lastStartedLocaleTag: String? = null

    override fun isRecognitionAvailable(): Boolean = available

    override fun startListening(sessionId: String, localeTag: String) {
        lastStartedSessionId = sessionId
        lastStartedLocaleTag = localeTag
    }

    override fun stopListening(sessionId: String) = Unit

    override fun cancelListening(sessionId: String) = Unit

    override fun release() = Unit

    suspend fun emit(event: SpeechRecognitionEvent) {
        _events.emit(event)
    }
}

private class FakeTranslationRepository : TranslationRepository {
    data class Call(
        val text: String,
        val sourceLanguage: String,
        val targetLanguage: String
    )

    val calls = mutableListOf<Call>()
    private val queuedResults = ArrayDeque<TranslationResult>()

    fun enqueue(result: TranslationResult) {
        queuedResults.addLast(result)
    }

    override suspend fun translate(
        text: String,
        sourceLanguage: String,
        targetLanguage: String
    ): TranslationResult {
        calls.add(Call(text, sourceLanguage, targetLanguage))
        return if (queuedResults.isNotEmpty()) {
            queuedResults.removeFirst()
        } else {
            TranslationResult.Success("Translated: $text")
        }
    }
}

private class FakeTextToSpeechController : TextToSpeechController {
    data class SpokenCall(
        val text: String,
        val targetLanguageName: String,
        val localeTag: String,
        val isoLanguage: String,
        val utteranceId: String
    )

    private val _playbackEvents = MutableSharedFlow<TtsPlaybackEvent>(extraBufferCapacity = 16)
    override val playbackEvents: Flow<TtsPlaybackEvent> = _playbackEvents

    val spokenCalls = mutableListOf<SpokenCall>()
    var stopCount: Int = 0
    var nextOutcome: TtsSpeakOutcome = TtsSpeakOutcome.Speaking()

    override fun speak(
        text: String,
        targetLanguageName: String,
        localeTag: String,
        isoLanguage: String,
        utteranceId: String
    ): TtsSpeakOutcome {
        spokenCalls.add(
            SpokenCall(
                text = text,
                targetLanguageName = targetLanguageName,
                localeTag = localeTag,
                isoLanguage = isoLanguage,
                utteranceId = utteranceId
            )
        )
        return nextOutcome
    }

    override fun stop() {
        stopCount++
    }

    override fun release() = Unit
}
