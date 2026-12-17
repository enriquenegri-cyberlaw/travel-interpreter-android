package com.travelinterpreter.app.translation

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject

/**
 * Calls the server-side Travel Interpreter HTTPS JSON translation endpoint.
 *
 * Never holds or transmits a Gemini API key; sends only the finalized utterance text and
 * explicit source/target language names.
 */
class BackendTranslationRepository(
    baseUrl: String,
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val requireHttps: Boolean = true
) : TranslationRepository {

    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')

    override suspend fun translate(
        text: String,
        sourceLanguage: String,
        targetLanguage: String
    ): TranslationResult = withContext(ioDispatcher) {
        val trimmedText = text.trim()
        if (trimmedText.isEmpty()) {
            return@withContext TranslationResult.Failure(
                message = "Nothing to translate because the recognized phrase was empty.",
                errorCode = "EMPTY_TEXT",
                retryable = false
            )
        }

        if (requireHttps && !normalizedBaseUrl.startsWith("https://")) {
            return@withContext TranslationResult.Failure(
                message = "Translation endpoint must use a secure HTTPS URL.",
                errorCode = "INSECURE_ENDPOINT",
                retryable = false
            )
        }

        val payloadJson = JSONObject().apply {
            put("text", trimmedText)
            put("sourceLanguage", sourceLanguage)
            put("targetLanguage", targetLanguage)
        }.toString()

        val request = try {
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/translate")
                .header("Accept", "application/json")
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()
        } catch (_: IllegalArgumentException) {
            return@withContext TranslationResult.Failure(
                message = "Invalid translation server URL configuration.",
                errorCode = "INVALID_ENDPOINT_URL",
                retryable = false
            )
        }

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    parseSuccessBody(rawBody)
                } else {
                    parseErrorBody(response.code, rawBody)
                }
            }
        } catch (_: SocketTimeoutException) {
            TranslationResult.Failure(
                message = "Translation timed out. Check your internet connection and tap Retry.",
                errorCode = "NETWORK_TIMEOUT",
                retryable = true
            )
        } catch (_: UnknownHostException) {
            TranslationResult.Failure(
                message = "Could not reach the translation server. Check your internet connection.",
                errorCode = "NETWORK_UNREACHABLE",
                retryable = true
            )
        } catch (_: ConnectException) {
            TranslationResult.Failure(
                message = "Could not connect to the translation server. Verify the backend is running and reachable.",
                errorCode = "CONNECTION_REFUSED",
                retryable = true
            )
        } catch (_: SSLException) {
            TranslationResult.Failure(
                message = "Secure HTTPS handshake with the translation server failed.",
                errorCode = "TLS_ERROR",
                retryable = true
            )
        } catch (_: IOException) {
            TranslationResult.Failure(
                message = "Network interruption while translating. Tap Retry to try again.",
                errorCode = "NETWORK_IO_ERROR",
                retryable = true
            )
        }
    }

    private fun parseSuccessBody(rawBody: String): TranslationResult {
        if (rawBody.isBlank()) {
            return TranslationResult.Failure(
                message = "Translation server returned an empty response.",
                errorCode = "EMPTY_RESPONSE",
                retryable = true
            )
        }
        return try {
            val json = JSONObject(rawBody)
            val translatedText = json.optString("translatedText", "").trim()
            if (translatedText.isEmpty()) {
                TranslationResult.Failure(
                    message = "No translation text was returned. Tap Retry to try again.",
                    errorCode = "EMPTY_TRANSLATION",
                    retryable = true
                )
            } else {
                TranslationResult.Success(translatedText)
            }
        } catch (_: JSONException) {
            TranslationResult.Failure(
                message = "Received an unreadable response from the translation server.",
                errorCode = "MALFORMED_SERVER_JSON",
                retryable = true
            )
        }
    }

    private fun parseErrorBody(statusCode: Int, rawBody: String): TranslationResult {
        try {
            if (rawBody.isNotBlank()) {
                val json = JSONObject(rawBody)
                val errorObj = json.optJSONObject("error")
                if (errorObj != null) {
                    val code = errorObj.optString("code", "").takeIf { it.isNotEmpty() }
                    val message = errorObj.optString("message", "").trim()
                    val retryable = errorObj.optBoolean("retryable", statusCode >= 500 || statusCode == 429)
                    if (message.isNotEmpty()) {
                        return TranslationResult.Failure(
                            message = message,
                            errorCode = code,
                            retryable = retryable
                        )
                    }
                }
            }
        } catch (_: JSONException) {
            // Fall through to status-code fallback below.
        }

        val fallbackMessage = when (statusCode) {
            429 -> "Translation rate limit reached. Wait a moment and tap Retry."
            503 -> "Translation service is currently unavailable or not configured on the server."
            504 -> "Translation server timed out. Tap Retry to try again."
            in 500..599 -> "Translation server encountered an error ($statusCode). Tap Retry."
            else -> "Translation request was rejected ($statusCode)."
        }

        return TranslationResult.Failure(
            message = fallbackMessage,
            errorCode = "HTTP_$statusCode",
            retryable = statusCode == 429 || statusCode >= 500
        )
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .callTimeout(22, TimeUnit.SECONDS)
                .build()
        }
    }
}
