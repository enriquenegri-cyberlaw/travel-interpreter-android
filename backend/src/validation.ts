import {
  MAX_UTTERANCE_LENGTH,
  SUPPORTED_LANGUAGE_SET,
  type SupportedLanguage
} from "./config.js";

export interface TranslationRequestPayload {
  text: string;
  sourceLanguage: SupportedLanguage;
  targetLanguage: SupportedLanguage;
}

export type ErrorCode =
  | "INVALID_JSON"
  | "PAYLOAD_TOO_LARGE"
  | "UNSUPPORTED_MEDIA_TYPE"
  | "INVALID_REQUEST"
  | "EMPTY_TEXT"
  | "TEXT_TOO_LONG"
  | "UNSUPPORTED_LANGUAGE"
  | "SAME_LANGUAGE"
  | "SERVER_MISCONFIGURED"
  | "RATE_LIMITED"
  | "TRANSLATION_TIMEOUT"
  | "EMPTY_TRANSLATION"
  | "UPSTREAM_ERROR"
  | "NOT_FOUND"
  | "INTERNAL_ERROR";

export interface ApiErrorBody {
  error: {
    code: ErrorCode;
    message: string;
    retryable: boolean;
  };
}

export class TranslationApiError extends Error {
  public readonly statusCode: number;
  public readonly code: ErrorCode;
  public readonly retryable: boolean;

  constructor(
    statusCode: number,
    code: ErrorCode,
    message: string,
    retryable: boolean
  ) {
    super(message);
    this.name = "TranslationApiError";
    this.statusCode = statusCode;
    this.code = code;
    this.retryable = retryable;
  }

  public toResponseBody(): ApiErrorBody {
    return {
      error: {
        code: this.code,
        message: this.message,
        retryable: this.retryable
      }
    };
  }
}

const ALLOWED_KEYS = new Set(["text", "sourceLanguage", "targetLanguage"]);

export function isSupportedLanguage(value: string): value is SupportedLanguage {
  return SUPPORTED_LANGUAGE_SET.has(value);
}

export function validateTranslationRequest(
  body: unknown
): TranslationRequestPayload {
  if (typeof body !== "object" || body === null || Array.isArray(body)) {
    throw new TranslationApiError(
      400,
      "INVALID_REQUEST",
      "Request body must be a JSON object with text, sourceLanguage, and targetLanguage.",
      false
    );
  }

  const record = body as Record<string, unknown>;
  const unexpectedKeys = Object.keys(record).filter(
    (key) => !ALLOWED_KEYS.has(key)
  );
  if (unexpectedKeys.length > 0) {
    throw new TranslationApiError(
      400,
      "INVALID_REQUEST",
      "Request body contains unexpected fields. Send only text, sourceLanguage, and targetLanguage.",
      false
    );
  }

  const rawText = record.text;
  const rawSource = record.sourceLanguage;
  const rawTarget = record.targetLanguage;

  if (typeof rawSource !== "string" || rawSource.trim().length === 0) {
    throw new TranslationApiError(
      400,
      "INVALID_REQUEST",
      "sourceLanguage is required and must be a string.",
      false
    );
  }

  if (typeof rawTarget !== "string" || rawTarget.trim().length === 0) {
    throw new TranslationApiError(
      400,
      "INVALID_REQUEST",
      "targetLanguage is required and must be a string.",
      false
    );
  }

  const sourceLanguage = rawSource.trim();
  const targetLanguage = rawTarget.trim();

  if (!isSupportedLanguage(sourceLanguage)) {
    throw new TranslationApiError(
      400,
      "UNSUPPORTED_LANGUAGE",
      `Unsupported sourceLanguage "${sourceLanguage}".`,
      false
    );
  }

  if (!isSupportedLanguage(targetLanguage)) {
    throw new TranslationApiError(
      400,
      "UNSUPPORTED_LANGUAGE",
      `Unsupported targetLanguage "${targetLanguage}".`,
      false
    );
  }

  if (sourceLanguage === targetLanguage) {
    throw new TranslationApiError(
      400,
      "SAME_LANGUAGE",
      "sourceLanguage and targetLanguage must be different.",
      false
    );
  }

  if (typeof rawText !== "string") {
    throw new TranslationApiError(
      400,
      "INVALID_REQUEST",
      "text is required and must be a string.",
      false
    );
  }

  const trimmedText = rawText.trim();
  if (trimmedText.length === 0) {
    throw new TranslationApiError(
      400,
      "EMPTY_TEXT",
      "Utterance text cannot be empty.",
      false
    );
  }

  if (trimmedText.length > MAX_UTTERANCE_LENGTH) {
    throw new TranslationApiError(
      400,
      "TEXT_TOO_LONG",
      `Utterance text exceeds the ${MAX_UTTERANCE_LENGTH}-character limit.`,
      false
    );
  }

  return {
    text: trimmedText,
    sourceLanguage,
    targetLanguage
  };
}
