package com.travelinterpreter.app.speech

import kotlinx.coroutines.flow.Flow

enum class SpeechErrorCategory {
    UNAVAILABLE,
    PERMISSION_DENIED,
    NETWORK,
    NO_SPEECH,
    TIMEOUT,
    BUSY,
    AUDIO,
    LANGUAGE_UNSUPPORTED,
    SERVICE_ERROR
}

sealed interface SpeechRecognitionEvent {
    val sessionId: String

    data class ReadyForSpeech(override val sessionId: String) : SpeechRecognitionEvent
    data class PartialResult(
        override val sessionId: String,
        val text: String
    ) : SpeechRecognitionEvent

    data class FinalResult(
        override val sessionId: String,
        val text: String
    ) : SpeechRecognitionEvent

    data class Error(
        override val sessionId: String,
        val category: SpeechErrorCategory,
        val message: String
    ) : SpeechRecognitionEvent
}

interface SpeechRecognizerController {
    val events: Flow<SpeechRecognitionEvent>

    fun isRecognitionAvailable(): Boolean

    fun startListening(sessionId: String, localeTag: String)

    fun stopListening(sessionId: String)

    fun cancelListening(sessionId: String)

    fun release()
}
