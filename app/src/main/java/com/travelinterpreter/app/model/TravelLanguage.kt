package com.travelinterpreter.app.model

/**
 * Practical travel languages supported by Travel Interpreter.
 *
 * [englishName] matches the exact canonical language identifier accepted by the translation backend.
 * [bcp47Tag] configures Android SpeechRecognizer and primary TextToSpeech locale selection.
 * [isoLanguage] provides a language-level fallback when a device installs a different regional TTS voice.
 */
enum class TravelLanguage(
    val englishName: String,
    val nativeLabel: String,
    val bcp47Tag: String,
    val isoLanguage: String
) {
    ENGLISH("English", "English", "en-US", "en"),
    SPANISH("Spanish", "Español", "es-ES", "es"),
    FRENCH("French", "Français", "fr-FR", "fr"),
    GERMAN("German", "Deutsch", "de-DE", "de"),
    ITALIAN("Italian", "Italiano", "it-IT", "it"),
    PORTUGUESE("Portuguese", "Português", "pt-BR", "pt"),
    JAPANESE("Japanese", "日本語", "ja-JP", "ja"),
    KOREAN("Korean", "한국어", "ko-KR", "ko"),
    MANDARIN_CHINESE("Mandarin Chinese", "中文 (普通话)", "zh-CN", "zh"),
    ARABIC("Arabic", "العربية", "ar-SA", "ar"),
    HINDI("Hindi", "हिन्दी", "hi-IN", "hi");

    val selectorDisplayLabel: String
        get() = if (englishName == nativeLabel) {
            englishName
        } else {
            "$englishName ($nativeLabel)"
        }
}
