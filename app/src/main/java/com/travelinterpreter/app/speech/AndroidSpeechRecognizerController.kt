package com.travelinterpreter.app.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Lifecycle-safe wrapper around Android's native [SpeechRecognizer] API.
 *
 * Enforces main-thread execution, explicit source locale configuration, partial result reporting,
 * and strict per-session callback fencing so duplicate final results or late callbacks after
 * cancellation are ignored.
 */
class AndroidSpeechRecognizerController(
    context: Context
) : SpeechRecognizerController {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _events = MutableSharedFlow<SpeechRecognitionEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val events: Flow<SpeechRecognitionEvent> = _events.asSharedFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var activeSessionId: String? = null
    private var isActiveSessionTerminated: Boolean = false

    override fun isRecognitionAvailable(): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(appContext)
        } catch (_: Throwable) {
            false
        }
    }

    override fun startListening(sessionId: String, localeTag: String) {
        runOnMain {
            if (!isRecognitionAvailable()) {
                _events.tryEmit(
                    SpeechRecognitionEvent.Error(
                        sessionId = sessionId,
                        category = SpeechErrorCategory.UNAVAILABLE,
                        message = "Speech recognition is not available on this device. Ensure a speech recognition service (such as Speech Recognition & Synthesis from Google) is installed and enabled."
                    )
                )
                return@runOnMain
            }

            destroyRecognizerOnMain()

            activeSessionId = sessionId
            isActiveSessionTerminated = false

            val recognizer = try {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            } catch (_: SecurityException) {
                isActiveSessionTerminated = true
                _events.tryEmit(
                    SpeechRecognitionEvent.Error(
                        sessionId = sessionId,
                        category = SpeechErrorCategory.PERMISSION_DENIED,
                        message = "Microphone permission is required for speech recognition."
                    )
                )
                return@runOnMain
            } catch (_: Throwable) {
                isActiveSessionTerminated = true
                _events.tryEmit(
                    SpeechRecognitionEvent.Error(
                        sessionId = sessionId,
                        category = SpeechErrorCategory.UNAVAILABLE,
                        message = "Unable to initialize the Android speech recognition service on this device."
                    )
                )
                return@runOnMain
            }

            speechRecognizer = recognizer
            recognizer.setRecognitionListener(createListenerForSession(sessionId))

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }

            try {
                recognizer.startListening(intent)
            } catch (_: SecurityException) {
                isActiveSessionTerminated = true
                destroyRecognizerOnMain()
                _events.tryEmit(
                    SpeechRecognitionEvent.Error(
                        sessionId = sessionId,
                        category = SpeechErrorCategory.PERMISSION_DENIED,
                        message = "Microphone permission was denied or revoked."
                    )
                )
            } catch (_: Throwable) {
                isActiveSessionTerminated = true
                destroyRecognizerOnMain()
                _events.tryEmit(
                    SpeechRecognitionEvent.Error(
                        sessionId = sessionId,
                        category = SpeechErrorCategory.SERVICE_ERROR,
                        message = "Failed to start speech recognition. Check that a speech service is enabled."
                    )
                )
            }
        }
    }

    override fun stopListening(sessionId: String) {
        runOnMain {
            if (activeSessionId != sessionId || isActiveSessionTerminated) return@runOnMain
            try {
                speechRecognizer?.stopListening()
            } catch (_: Throwable) {
                isActiveSessionTerminated = true
                destroyRecognizerOnMain()
                _events.tryEmit(
                    SpeechRecognitionEvent.Error(
                        sessionId = sessionId,
                        category = SpeechErrorCategory.SERVICE_ERROR,
                        message = "Speech recognizer stopped unexpectedly. Please try again."
                    )
                )
            }
        }
    }

    override fun cancelListening(sessionId: String) {
        runOnMain {
            if (activeSessionId != sessionId) return@runOnMain
            isActiveSessionTerminated = true
            activeSessionId = null
            destroyRecognizerOnMain()
        }
    }

    override fun release() {
        runOnMain {
            isActiveSessionTerminated = true
            activeSessionId = null
            destroyRecognizerOnMain()
        }
    }

    private fun destroyRecognizerOnMain() {
        val existing = speechRecognizer ?: return
        speechRecognizer = null
        try {
            existing.cancel()
        } catch (_: Throwable) {
            // Ignore cleanup exceptions from OEM recognition services.
        }
        try {
            existing.destroy()
        } catch (_: Throwable) {
            // Ignore cleanup exceptions from OEM recognition services.
        }
    }

    private fun createListenerForSession(sessionId: String): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!isCurrentActiveSession(sessionId)) return
                _events.tryEmit(SpeechRecognitionEvent.ReadyForSpeech(sessionId))
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isCurrentActiveSession(sessionId)) return
                val text = extractBestUtterance(partialResults)
                if (text.isNotEmpty()) {
                    _events.tryEmit(SpeechRecognitionEvent.PartialResult(sessionId, text))
                }
            }

            override fun onResults(results: Bundle?) {
                if (!isCurrentActiveSession(sessionId)) return
                isActiveSessionTerminated = true
                activeSessionId = null

                val finalText = extractBestUtterance(results)
                destroyRecognizerOnMain()

                if (finalText.isEmpty()) {
                    _events.tryEmit(
                        SpeechRecognitionEvent.Error(
                            sessionId = sessionId,
                            category = SpeechErrorCategory.NO_SPEECH,
                            message = "No clear speech was detected. Tap Speak and talk clearly near the microphone."
                        )
                    )
                } else {
                    _events.tryEmit(SpeechRecognitionEvent.FinalResult(sessionId, finalText))
                }
            }

            override fun onError(error: Int) {
                if (!isCurrentActiveSession(sessionId)) return
                isActiveSessionTerminated = true
                activeSessionId = null
                destroyRecognizerOnMain()

                val (category, message) = mapSpeechError(error)
                _events.tryEmit(
                    SpeechRecognitionEvent.Error(
                        sessionId = sessionId,
                        category = category,
                        message = message
                    )
                )
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
    }

    private fun isCurrentActiveSession(sessionId: String): Boolean {
        return activeSessionId == sessionId && !isActiveSessionTerminated
    }

    private fun extractBestUtterance(bundle: Bundle?): String {
        val matches = bundle
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            .orEmpty()
        return matches.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    }

    private fun mapSpeechError(errorCode: Int): Pair<SpeechErrorCategory, String> {
        return when (errorCode) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                SpeechErrorCategory.PERMISSION_DENIED to
                    "Microphone permission is denied or was revoked. Grant microphone access to speak."

            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                SpeechErrorCategory.NETWORK to
                    "Speech recognition encountered a network interruption. Check your internet connection and try again."

            SpeechRecognizer.ERROR_NO_MATCH ->
                SpeechErrorCategory.NO_SPEECH to
                    "No speech was recognized. Try speaking slightly louder and closer to the microphone."

            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                SpeechErrorCategory.TIMEOUT to
                    "Listening timed out before speech was heard. Tap Speak when you are ready."

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                SpeechErrorCategory.BUSY to
                    "The device speech recognition service is busy. Wait a moment and tap Speak again."

            SpeechRecognizer.ERROR_AUDIO ->
                SpeechErrorCategory.AUDIO to
                    "Could not capture audio from the microphone. Check that no other app is recording."

            // API 31+ language availability codes (12 = ERROR_LANGUAGE_NOT_SUPPORTED, 13 = ERROR_LANGUAGE_UNAVAILABLE)
            12, 13 ->
                SpeechErrorCategory.LANGUAGE_UNSUPPORTED to
                    "Speech recognition for the selected language is not supported or downloaded on this device."

            SpeechRecognizer.ERROR_SERVER,
            11 -> // ERROR_SERVER_DISCONNECTED (API 31+)
                SpeechErrorCategory.SERVICE_ERROR to
                    "The speech recognition service encountered an error. Check your connection and try again."

            else ->
                SpeechErrorCategory.SERVICE_ERROR to
                    "Speech recognition stopped unexpectedly (code $errorCode). Tap Speak to try again."
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
