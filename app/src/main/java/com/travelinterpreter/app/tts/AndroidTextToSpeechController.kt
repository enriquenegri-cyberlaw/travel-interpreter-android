package com.travelinterpreter.app.tts

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Lifecycle-safe wrapper around Android's native [TextToSpeech] engine.
 *
 * Selects an installed target-language locale/voice when available, falls back to a compatible
 * regional voice for the same language when needed, prevents overlapping speech via QUEUE_FLUSH,
 * and reports clear unavailable notices when voice data is missing while keeping captions visible.
 */
class AndroidTextToSpeechController(
    context: Context
) : TextToSpeechController {

    private enum class EngineState {
        UNINITIALIZED,
        INITIALIZING,
        READY,
        FAILED
    }

    private data class PendingUtterance(
        val text: String,
        val targetLanguageName: String,
        val localeTag: String,
        val isoLanguage: String,
        val utteranceId: String
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _playbackEvents = MutableSharedFlow<TtsPlaybackEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val playbackEvents: Flow<TtsPlaybackEvent> = _playbackEvents.asSharedFlow()

    private var tts: TextToSpeech? = null
    private var engineState: EngineState = EngineState.UNINITIALIZED
    private var pendingUtterance: PendingUtterance? = null
    private var currentUtteranceId: String? = null

    init {
        initializeEngine()
    }

    private fun initializeEngine() {
        if (engineState == EngineState.INITIALIZING || engineState == EngineState.READY) return
        engineState = EngineState.INITIALIZING
        try {
            tts = TextToSpeech(appContext) { status ->
                runOnMain {
                    if (status == TextToSpeech.SUCCESS) {
                        engineState = EngineState.READY
                        configureProgressListener()
                        val queued = pendingUtterance
                        pendingUtterance = null
                        if (queued != null) {
                            val outcome = speakNow(
                                text = queued.text,
                                targetLanguageName = queued.targetLanguageName,
                                localeTag = queued.localeTag,
                                isoLanguage = queued.isoLanguage,
                                utteranceId = queued.utteranceId
                            )
                            if (outcome is TtsSpeakOutcome.Unavailable) {
                                _playbackEvents.tryEmit(
                                    TtsPlaybackEvent.Error(queued.utteranceId, outcome.reason)
                                )
                            }
                        }
                    } else {
                        engineState = EngineState.FAILED
                        val queued = pendingUtterance
                        pendingUtterance = null
                        if (queued != null) {
                            _playbackEvents.tryEmit(
                                TtsPlaybackEvent.Error(
                                    queued.utteranceId,
                                    "Text-to-speech engine could not be initialized on this device. Captions remain visible."
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            engineState = EngineState.FAILED
        }
    }

    private fun configureProgressListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val id = utteranceId ?: return
                currentUtteranceId = id
                _playbackEvents.tryEmit(TtsPlaybackEvent.Started(id))
            }

            override fun onDone(utteranceId: String?) {
                val id = utteranceId ?: return
                if (currentUtteranceId == id) {
                    currentUtteranceId = null
                }
                _playbackEvents.tryEmit(TtsPlaybackEvent.Finished(id))
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                val id = utteranceId ?: return
                if (currentUtteranceId == id) {
                    currentUtteranceId = null
                }
                _playbackEvents.tryEmit(TtsPlaybackEvent.Finished(id))
            }

            @Deprecated("Deprecated in Android SDK, kept for compatibility across TTS engines")
            override fun onError(utteranceId: String?) {
                val id = utteranceId ?: return
                if (currentUtteranceId == id) {
                    currentUtteranceId = null
                }
                _playbackEvents.tryEmit(
                    TtsPlaybackEvent.Error(
                        id,
                        "Audio playback failed for this translation. Captions remain visible."
                    )
                )
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                val id = utteranceId ?: return
                if (currentUtteranceId == id) {
                    currentUtteranceId = null
                }
                _playbackEvents.tryEmit(
                    TtsPlaybackEvent.Error(
                        id,
                        "Audio playback failed (code $errorCode). Captions remain visible."
                    )
                )
            }
        })
    }

    override fun speak(
        text: String,
        targetLanguageName: String,
        localeTag: String,
        isoLanguage: String,
        utteranceId: String
    ): TtsSpeakOutcome {
        if (text.isBlank()) {
            return TtsSpeakOutcome.Unavailable("No translated text to speak.")
        }

        // Always stop any active or queued utterance so speech never overlaps.
        stop()

        return when (engineState) {
            EngineState.UNINITIALIZED,
            EngineState.FAILED -> {
                pendingUtterance = PendingUtterance(
                    text = text,
                    targetLanguageName = targetLanguageName,
                    localeTag = localeTag,
                    isoLanguage = isoLanguage,
                    utteranceId = utteranceId
                )
                initializeEngine()
                if (engineState == EngineState.FAILED) {
                    pendingUtterance = null
                    TtsSpeakOutcome.Unavailable(
                        "Text-to-speech is unavailable on this device. Captions remain visible."
                    )
                } else {
                    TtsSpeakOutcome.Speaking()
                }
            }

            EngineState.INITIALIZING -> {
                pendingUtterance = PendingUtterance(
                    text = text,
                    targetLanguageName = targetLanguageName,
                    localeTag = localeTag,
                    isoLanguage = isoLanguage,
                    utteranceId = utteranceId
                )
                TtsSpeakOutcome.Speaking()
            }

            EngineState.READY -> speakNow(
                text = text,
                targetLanguageName = targetLanguageName,
                localeTag = localeTag,
                isoLanguage = isoLanguage,
                utteranceId = utteranceId
            )
        }
    }

    private fun speakNow(
        text: String,
        targetLanguageName: String,
        localeTag: String,
        isoLanguage: String,
        utteranceId: String
    ): TtsSpeakOutcome {
        val engine = tts ?: return TtsSpeakOutcome.Unavailable(
            "Text-to-speech engine is not initialized. Captions remain visible."
        )

        val preferredLocale = Locale.forLanguageTag(localeTag)
        val selectionOutcome = selectLocaleAndVoice(engine, preferredLocale, isoLanguage, targetLanguageName)
        if (selectionOutcome is LocaleSelection.Unsupported) {
            return TtsSpeakOutcome.Unavailable(selectionOutcome.reason)
        }

        val warning = (selectionOutcome as? LocaleSelection.Selected)?.warning

        val result = try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (_: Throwable) {
            TextToSpeech.ERROR
        }

        return if (result == TextToSpeech.ERROR) {
            TtsSpeakOutcome.Unavailable(
                "Could not play spoken audio for $targetLanguageName. Captions remain visible."
            )
        } else {
            currentUtteranceId = utteranceId
            TtsSpeakOutcome.Speaking(warning = warning)
        }
    }

    private sealed interface LocaleSelection {
        data class Selected(val warning: String? = null) : LocaleSelection
        data class Unsupported(val reason: String) : LocaleSelection
    }

    private fun selectLocaleAndVoice(
        engine: TextToSpeech,
        preferredLocale: Locale,
        isoLanguage: String,
        targetLanguageName: String
    ): LocaleSelection {
        val matchingLanguages = equivalentLanguageCodes(isoLanguage)

        val exactAvailability = try {
            engine.isLanguageAvailable(preferredLocale)
        } catch (_: Throwable) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }

        if (exactAvailability >= TextToSpeech.LANG_AVAILABLE) {
            val setResult = engine.setLanguage(preferredLocale)
            if (setResult != TextToSpeech.LANG_MISSING_DATA &&
                setResult != TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                selectBestInstalledVoice(engine, preferredLocale, matchingLanguages)
                return LocaleSelection.Selected()
            }
        }

        // Try finding any installed regional fallback locale for the same language (e.g. es-MX, ar, cmn-CN).
        val fallbackLocale = findFallbackLocale(engine, matchingLanguages)
        if (fallbackLocale != null) {
            val fallbackResult = engine.setLanguage(fallbackLocale)
            if (fallbackResult != TextToSpeech.LANG_MISSING_DATA &&
                fallbackResult != TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                selectBestInstalledVoice(engine, fallbackLocale, matchingLanguages)
                return LocaleSelection.Selected(
                    warning = "Using available ${fallbackLocale.displayName} voice on this device."
                )
            }
        }

        val reason = if (exactAvailability == TextToSpeech.LANG_MISSING_DATA) {
            "Voice data for $targetLanguageName is not installed on this device. Install it in Android Text-to-speech settings to hear audio."
        } else {
            "Spoken output for $targetLanguageName is not supported by this device's TTS engine. Captions remain visible."
        }
        return LocaleSelection.Unsupported(reason)
    }

    private fun selectBestInstalledVoice(
        engine: TextToSpeech,
        targetLocale: Locale,
        matchingLanguages: Set<String>
    ) {
        val voices: Set<Voice> = try {
            engine.voices ?: return
        } catch (_: Throwable) {
            return
        }

        val candidate = voices
            .asSequence()
            .filter { voice ->
                val locale = voice.locale ?: return@filter false
                locale.language.lowercase(Locale.ROOT) in matchingLanguages &&
                    !voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            .sortedWith(
                compareByDescending<Voice> {
                    it.locale.country.equals(targetLocale.country, ignoreCase = true)
                }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
            )
            .firstOrNull()

        if (candidate != null) {
            try {
                engine.voice = candidate
            } catch (_: Throwable) {
                // Keep locale selection if setting a specific Voice object fails on OEM engines.
            }
        }
    }

    private fun findFallbackLocale(
        engine: TextToSpeech,
        matchingLanguages: Set<String>
    ): Locale? {
        val available: Set<Locale> = try {
            engine.availableLanguages.orEmpty()
        } catch (_: Throwable) {
            emptySet()
        }

        val fromAvailable = available.firstOrNull { locale ->
            locale.language.lowercase(Locale.ROOT) in matchingLanguages &&
                engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE
        }
        if (fromAvailable != null) {
            return fromAvailable
        }

        for (code in matchingLanguages) {
            val genericLocale = Locale.forLanguageTag(code)
            val status = try {
                engine.isLanguageAvailable(genericLocale)
            } catch (_: Throwable) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (status >= TextToSpeech.LANG_AVAILABLE) {
                return genericLocale
            }
        }
        return null
    }

    private fun equivalentLanguageCodes(isoLanguage: String): Set<String> {
        val normalized = isoLanguage.lowercase(Locale.ROOT)
        return if (normalized == "zh" || normalized == "cmn") {
            setOf("zh", "cmn")
        } else {
            setOf(normalized)
        }
    }

    override fun stop() {
        pendingUtterance = null
        val finishedId = currentUtteranceId
        currentUtteranceId = null
        try {
            tts?.stop()
        } catch (_: Throwable) {
            // Ignore OEM stop exceptions.
        }
        if (finishedId != null) {
            _playbackEvents.tryEmit(TtsPlaybackEvent.Finished(finishedId))
        }
    }

    override fun release() {
        pendingUtterance = null
        currentUtteranceId = null
        engineState = EngineState.UNINITIALIZED
        val engine = tts
        tts = null
        try {
            engine?.stop()
        } catch (_: Throwable) {
            // Ignore cleanup exceptions.
        }
        try {
            engine?.shutdown()
        } catch (_: Throwable) {
            // Ignore cleanup exceptions.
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
