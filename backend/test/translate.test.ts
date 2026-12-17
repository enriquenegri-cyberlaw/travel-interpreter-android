import request from "supertest";
import { describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app.js";
import {
  DEFAULT_GEMINI_MODEL,
  MAX_UTTERANCE_LENGTH,
  SUPPORTED_LANGUAGES
} from "../src/config.js";
import {
  GeminiTranslationProvider,
  type TranslationProvider
} from "../src/translator.js";

describe("Travel Interpreter Backend API", () => {
  it("exposes health status and the 11 supported travel languages without exposing secrets", async () => {
    const provider = new GeminiTranslationProvider({
      getApiKey: () => "secret-test-api-key-never-leak"
    });
    const app = createApp({ translationProvider: provider });

    const response = await request(app).get("/api/v1/health");

    expect(response.status).toBe(200);
    expect(response.body).toEqual({
      status: "ok",
      configured: true,
      supportedLanguages: SUPPORTED_LANGUAGES
    });
    expect(JSON.stringify(response.body)).not.toContain(
      "secret-test-api-key-never-leak"
    );
  });

  it("translates a valid spoken utterance using the configured Gemini model and strict spoken-travel instructions", async () => {
    const generateContentMock = vi.fn().mockResolvedValue({
      text: "  すみません、京都行きの電車の4番ホームはどこですか？  "
    });

    const provider = new GeminiTranslationProvider({
      getApiKey: () => "test-gemini-key",
      createClient: () =>
        ({
          models: {
            generateContent: generateContentMock
          }
        }) as never
    });
    const app = createApp({ translationProvider: provider });

    const response = await request(app)
      .post("/api/v1/translate")
      .set("Content-Type", "application/json")
      .send({
        text: "  Excuse me, where is platform 4 for the train to Kyoto? ",
        sourceLanguage: "English",
        targetLanguage: "Japanese"
      });

    expect(response.status).toBe(200);
    expect(response.body).toEqual({
      translatedText: "すみません、京都行きの電車の4番ホームはどこですか？",
      sourceLanguage: "English",
      targetLanguage: "Japanese"
    });

    expect(generateContentMock).toHaveBeenCalledTimes(1);
    const callArg = generateContentMock.mock.calls[0]?.[0];
    expect(callArg.model).toBe(DEFAULT_GEMINI_MODEL);
    expect(callArg.contents).toContain("English");
    expect(callArg.contents).toContain("Japanese");
    expect(callArg.contents).toContain(
      "Excuse me, where is platform 4 for the train to Kyoto?"
    );
    expect(callArg.config.systemInstruction).toContain("English");
    expect(callArg.config.systemInstruction).toContain("Japanese");
    expect(callArg.config.systemInstruction).toContain(
      "no surrounding quotation marks, no transliteration or romanization, and no language labels"
    );
    expect(callArg.config.abortSignal).toBeInstanceOf(AbortSignal);
  });

  it("accepts all 11 required travel languages", async () => {
    const mockProvider: TranslationProvider = {
      isConfigured: () => true,
      translate: async (input) => ({
        translatedText: `[${input.targetLanguage}] ${input.text}`,
        sourceLanguage: input.sourceLanguage,
        targetLanguage: input.targetLanguage
      })
    };
    const app = createApp({ translationProvider: mockProvider });

    for (let i = 0; i < SUPPORTED_LANGUAGES.length; i++) {
      const sourceLanguage = SUPPORTED_LANGUAGES[i]!;
      const targetLanguage =
        SUPPORTED_LANGUAGES[(i + 1) % SUPPORTED_LANGUAGES.length]!;

      const res = await request(app).post("/api/v1/translate").send({
        text: "Hello, thank you!",
        sourceLanguage,
        targetLanguage
      });

      expect(res.status).toBe(200);
      expect(res.body.sourceLanguage).toBe(sourceLanguage);
      expect(res.body.targetLanguage).toBe(targetLanguage);
    }
  });

  it("rejects unsupported languages, same-language pairs, empty text, oversized text, and unexpected fields", async () => {
    const mockProvider: TranslationProvider = {
      isConfigured: () => true,
      translate: vi.fn()
    };
    const app = createApp({ translationProvider: mockProvider });

    const unsupportedRes = await request(app).post("/api/v1/translate").send({
      text: "Hello",
      sourceLanguage: "Klingon",
      targetLanguage: "Spanish"
    });
    expect(unsupportedRes.status).toBe(400);
    expect(unsupportedRes.body.error.code).toBe("UNSUPPORTED_LANGUAGE");
    expect(unsupportedRes.body.error.retryable).toBe(false);

    const sameLangRes = await request(app).post("/api/v1/translate").send({
      text: "Hola",
      sourceLanguage: "Spanish",
      targetLanguage: "Spanish"
    });
    expect(sameLangRes.status).toBe(400);
    expect(sameLangRes.body.error.code).toBe("SAME_LANGUAGE");

    const emptyTextRes = await request(app).post("/api/v1/translate").send({
      text: "    ",
      sourceLanguage: "English",
      targetLanguage: "French"
    });
    expect(emptyTextRes.status).toBe(400);
    expect(emptyTextRes.body.error.code).toBe("EMPTY_TEXT");

    const longTextRes = await request(app)
      .post("/api/v1/translate")
      .send({
        text: "a".repeat(MAX_UTTERANCE_LENGTH + 1),
        sourceLanguage: "English",
        targetLanguage: "German"
      });
    expect(longTextRes.status).toBe(400);
    expect(longTextRes.body.error.code).toBe("TEXT_TOO_LONG");

    const extraFieldRes = await request(app).post("/api/v1/translate").send({
      text: "Bonjour",
      sourceLanguage: "French",
      targetLanguage: "Italian",
      apiKey: "should-not-be-accepted"
    });
    expect(extraFieldRes.status).toBe(400);
    expect(extraFieldRes.body.error.code).toBe("INVALID_REQUEST");

    expect(mockProvider.translate).not.toHaveBeenCalled();
  });

  it("handles malformed JSON, unsupported Content-Type, and oversized JSON bodies safely", async () => {
    const app = createApp({
      translationProvider: {
        isConfigured: () => true,
        translate: vi.fn()
      }
    });

    const malformedRes = await request(app)
      .post("/api/v1/translate")
      .set("Content-Type", "application/json")
      .send('{"text": "Hello", ');
    expect(malformedRes.status).toBe(400);
    expect(malformedRes.body.error.code).toBe("INVALID_JSON");

    const textPlainRes = await request(app)
      .post("/api/v1/translate")
      .set("Content-Type", "text/plain")
      .send("Hello");
    expect(textPlainRes.status).toBe(415);
    expect(textPlainRes.body.error.code).toBe("UNSUPPORTED_MEDIA_TYPE");

    const hugePayloadRes = await request(app)
      .post("/api/v1/translate")
      .set("Content-Type", "application/json")
      .send(
        JSON.stringify({
          text: "x".repeat(25_000),
          sourceLanguage: "English",
          targetLanguage: "Spanish"
        })
      );
    expect(hugePayloadRes.status).toBe(413);
    expect(hugePayloadRes.body.error.code).toBe("PAYLOAD_TOO_LARGE");
  });

  it("returns 503 SERVER_MISCONFIGURED when GEMINI_API_KEY is missing", async () => {
    const provider = new GeminiTranslationProvider({
      getApiKey: () => undefined
    });
    const app = createApp({ translationProvider: provider });

    const res = await request(app).post("/api/v1/translate").send({
      text: "Where is the pharmacy?",
      sourceLanguage: "English",
      targetLanguage: "Portuguese"
    });

    expect(res.status).toBe(503);
    expect(res.body).toEqual({
      error: {
        code: "SERVER_MISCONFIGURED",
        message: "Translation service is not configured on the server.",
        retryable: false
      }
    });
  });

  it("maps empty model responses, rate limits, timeouts, and upstream errors without leaking secrets or stack traces", async () => {
    const secretKey = "mock-gemini-key-do-not-leak-12345";

    // 1. Empty model response
    const emptyApp = createApp({
      translationProvider: new GeminiTranslationProvider({
        getApiKey: () => secretKey,
        createClient: () =>
          ({
            models: {
              generateContent: vi.fn().mockResolvedValue({ text: "   " })
            }
          }) as never
      })
    });
    const emptyRes = await request(emptyApp).post("/api/v1/translate").send({
      text: "Hello",
      sourceLanguage: "English",
      targetLanguage: "Korean"
    });
    expect(emptyRes.status).toBe(502);
    expect(emptyRes.body.error.code).toBe("EMPTY_TRANSLATION");
    expect(emptyRes.body.error.retryable).toBe(true);

    // 2. Rate limit (429)
    const rateLimitedApp = createApp({
      translationProvider: new GeminiTranslationProvider({
        getApiKey: () => secretKey,
        createClient: () =>
          ({
            models: {
              generateContent: vi
                .fn()
                .mockRejectedValue(
                  Object.assign(new Error(`Quota exceeded for ${secretKey}`), {
                    status: 429
                  })
                )
            }
          }) as never
      })
    });
    const rateLimitRes = await request(rateLimitedApp)
      .post("/api/v1/translate")
      .send({
        text: "Hello",
        sourceLanguage: "English",
        targetLanguage: "Arabic"
      });
    expect(rateLimitRes.status).toBe(429);
    expect(rateLimitRes.body.error.code).toBe("RATE_LIMITED");
    expect(rateLimitRes.body.error.retryable).toBe(true);
    expect(JSON.stringify(rateLimitRes.body)).not.toContain(secretKey);

    // 3. Timeout
    const timeoutApp = createApp({
      translationProvider: new GeminiTranslationProvider({
        getApiKey: () => secretKey,
        timeoutMs: 25,
        createClient: () =>
          ({
            models: {
              generateContent: vi.fn(
                ({ config }: { config?: { abortSignal?: AbortSignal } }) =>
                  new Promise((_resolve, reject) => {
                    config?.abortSignal?.addEventListener("abort", () => {
                      const abortErr = new Error("Request aborted");
                      abortErr.name = "AbortError";
                      reject(abortErr);
                    });
                  })
              )
            }
          }) as never
      })
    });
    const timeoutRes = await request(timeoutApp)
      .post("/api/v1/translate")
      .send({
        text: "Can you help me find my hotel?",
        sourceLanguage: "English",
        targetLanguage: "Hindi"
      });
    expect(timeoutRes.status).toBe(504);
    expect(timeoutRes.body.error.code).toBe("TRANSLATION_TIMEOUT");
    expect(timeoutRes.body.error.retryable).toBe(true);

    // 4. Generic upstream failure containing sensitive details
    const upstreamApp = createApp({
      translationProvider: new GeminiTranslationProvider({
        getApiKey: () => secretKey,
        createClient: () =>
          ({
            models: {
              generateContent: vi
                .fn()
                .mockRejectedValue(
                  new Error(`Upstream socket reset with key=${secretKey}`)
                )
            }
          }) as never
      })
    });
    const upstreamRes = await request(upstreamApp)
      .post("/api/v1/translate")
      .send({
        text: "Good morning",
        sourceLanguage: "English",
        targetLanguage: "Mandarin Chinese"
      });
    expect(upstreamRes.status).toBe(502);
    expect(upstreamRes.body.error.code).toBe("UPSTREAM_ERROR");
    expect(JSON.stringify(upstreamRes.body)).not.toContain(secretKey);
    expect(JSON.stringify(upstreamRes.body)).not.toContain("socket reset");
  });
});
