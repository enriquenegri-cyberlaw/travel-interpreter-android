package com.travelinterpreter.app.translation

sealed interface TranslationResult {
    data class Success(val translatedText: String) : TranslationResult

    data class Failure(
        val message: String,
        val errorCode: String? = null,
        val retryable: Boolean = true
    ) : TranslationResult
}

interface TranslationRepository {
    suspend fun translate(
        text: String,
        sourceLanguage: String,
        targetLanguage: String
    ): TranslationResult
}
