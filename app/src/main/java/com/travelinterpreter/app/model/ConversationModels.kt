package com.travelinterpreter.app.model

enum class ConversationSide {
    SIDE_A,
    SIDE_B
}

/**
 * Immutable snapshot of the active source and target languages captured when an utterance starts.
 * Stored on each [TranscriptEntry] so subsequent selector changes or swaps never alter historical
 * labels, retry translation direction, or TTS replay locale.
 */
data class LanguageDirection(
    val side: ConversationSide,
    val sourceLanguageName: String,
    val sourceLocaleTag: String,
    val targetLanguageName: String,
    val targetLocaleTag: String,
    val targetIsoLanguage: String
) {
    val summaryLabel: String
        get() = "$sourceLanguageName → $targetLanguageName"

    companion object {
        fun forSide(
            side: ConversationSide,
            languageA: TravelLanguage,
            languageB: TravelLanguage
        ): LanguageDirection {
            val source = if (side == ConversationSide.SIDE_A) languageA else languageB
            val target = if (side == ConversationSide.SIDE_A) languageB else languageA
            return LanguageDirection(
                side = side,
                sourceLanguageName = source.englishName,
                sourceLocaleTag = source.bcp47Tag,
                targetLanguageName = target.englishName,
                targetLocaleTag = target.bcp47Tag,
                targetIsoLanguage = target.isoLanguage
            )
        }
    }
}

sealed interface TranslationStatus {
    data object Translating : TranslationStatus
    data class Translated(val translatedText: String) : TranslationStatus
    data class Failed(
        val errorMessage: String,
        val retryable: Boolean = true
    ) : TranslationStatus
}

data class TranscriptEntry(
    val id: String,
    val sessionId: String,
    val originalText: String,
    val direction: LanguageDirection,
    val translationStatus: TranslationStatus,
    val ttsWarning: String? = null,
    val createdAtMillis: Long
)

data class ActiveListeningState(
    val sessionId: String,
    val direction: LanguageDirection,
    val interimText: String = "",
    val isReadyForSpeech: Boolean = false,
    val isFinishing: Boolean = false
)

enum class BannerSeverity {
    INFO,
    WARNING,
    ERROR
}

data class StatusBanner(
    val id: Long,
    val message: String,
    val severity: BannerSeverity
)

data class AccessibilityAnnouncement(
    val id: Long,
    val message: String,
    val assertive: Boolean = false
)

sealed interface MicrophonePermissionDialogState {
    data object Hidden : MicrophonePermissionDialogState
    data class Rationale(val pendingSide: ConversationSide) : MicrophonePermissionDialogState
    data object PermanentlyDenied : MicrophonePermissionDialogState
}

data class ConversationUiState(
    val languageA: TravelLanguage = TravelLanguage.ENGLISH,
    val languageB: TravelLanguage = TravelLanguage.SPANISH,
    val activeListening: ActiveListeningState? = null,
    val transcript: List<TranscriptEntry> = emptyList(),
    val isMuted: Boolean = false,
    val speakingEntryId: String? = null,
    val permissionDialog: MicrophonePermissionDialogState = MicrophonePermissionDialogState.Hidden,
    val statusBanner: StatusBanner? = null,
    val accessibilityAnnouncement: AccessibilityAnnouncement? = null
) {
    val isListening: Boolean
        get() = activeListening != null
}
