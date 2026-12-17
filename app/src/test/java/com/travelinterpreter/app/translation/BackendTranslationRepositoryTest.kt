package com.travelinterpreter.app.translation

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BackendTranslationRepositoryTest {

    private lateinit var mockWebServer: MockWebServer

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun `enforces HTTPS endpoint URL when requireHttps is true`() = runTest {
        val repository = BackendTranslationRepository(
            baseUrl = "http://example.com",
            requireHttps = true
        )

        val result = repository.translate(
            text = "Hello",
            sourceLanguage = "English",
            targetLanguage = "Spanish"
        )

        assertTrue(result is TranslationResult.Failure)
        val failure = result as TranslationResult.Failure
        assertEquals("INSECURE_ENDPOINT", failure.errorCode)
        assertFalse(failure.retryable)
    }

    @Test
    fun `sends only utterance and explicit language direction and parses translatedText`() = runTest {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "translatedText": "Bonjour, où est l'hôtel ?",
                      "sourceLanguage": "English",
                      "targetLanguage": "French"
                    }
                    """.trimIndent()
                )
        )

        val repository = BackendTranslationRepository(
            baseUrl = mockWebServer.url("/").toString(),
            requireHttps = false
        )

        val result = repository.translate(
            text = "  Hello, where is the hotel?  ",
            sourceLanguage = "English",
            targetLanguage = "French"
        )

        assertEquals(TranslationResult.Success("Bonjour, où est l'hôtel ?"), result)

        val recorded = mockWebServer.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/v1/translate", recorded.path)
        val bodyJson = JSONObject(recorded.body.readUtf8())
        assertEquals(3, bodyJson.length())
        assertEquals("Hello, where is the hotel?", bodyJson.getString("text"))
        assertEquals("English", bodyJson.getString("sourceLanguage"))
        assertEquals("French", bodyJson.getString("targetLanguage"))
    }

    @Test
    fun `parses structured server error codes and retryable flag safely`() = runTest {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(429)
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "error": {
                        "code": "RATE_LIMITED",
                        "message": "Translation service rate limit reached. Please wait a moment and retry.",
                        "retryable": true
                      }
                    }
                    """.trimIndent()
                )
        )

        val repository = BackendTranslationRepository(
            baseUrl = mockWebServer.url("/").toString(),
            requireHttps = false
        )

        val result = repository.translate(
            text = "Thank you",
            sourceLanguage = "English",
            targetLanguage = "Korean"
        )

        assertTrue(result is TranslationResult.Failure)
        val failure = result as TranslationResult.Failure
        assertEquals("RATE_LIMITED", failure.errorCode)
        assertTrue(failure.retryable)
        assertTrue(failure.message.contains("rate limit"))
    }
}
