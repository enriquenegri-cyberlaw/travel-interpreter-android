package com.travelinterpreter.app.tts

import kotlinx.coroutines.flow.Flow

sealed interface TtsSpeakOutcome {
    data class Speaking(val warning: String? = null) : TtsSpeakOutcome
    data class Unavailable(val reason: String) : TtsSpeakOutcome
}

sealed interface TtsPlaybackEvent {
    val utteranceId: String

    data class Started(override val utteranceId: String) : TtsPlaybackEvent
    data class Finished(override val utteranceId: String) : TtsPlaybackEvent
    data class Error(
        override val utteranceId: String,
        val message: String
    ) : TtsPlaybackEvent
}

interface TextToSpeechController {
    val playbackEvents: Flow<TtsPlaybackEvent>

    fun speak(
        text: String,
        targetLanguageName: String,
        localeTag: String,
        isoLanguage: String,
        utteranceId: String
    ): TtsSpeakOutcome

    fun stop()

    fun release()
}
