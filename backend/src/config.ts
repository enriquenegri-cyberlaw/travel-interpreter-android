/**
 * Server-side configuration for the Travel Interpreter translation backend.
 *
 * GEMINI_TRANSLATION_MODEL is the single authoritative Gemini model identifier
 * used for server-side translation requests via the official @google/genai SDK.
 */
export const DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite";

export function getConfiguredGeminiModel(
  env: NodeJS.ProcessEnv = process.env
): string {
  const override = env.GEMINI_MODEL?.trim();
  return override && override.length > 0 ? override : DEFAULT_GEMINI_MODEL;
}

export const SUPPORTED_LANGUAGES = [
  "English",
  "Spanish",
  "French",
  "German",
  "Italian",
  "Portuguese",
  "Japanese",
  "Korean",
  "Mandarin Chinese",
  "Arabic",
  "Hindi"
] as const;

export type SupportedLanguage = (typeof SUPPORTED_LANGUAGES)[number];

export const SUPPORTED_LANGUAGE_SET: ReadonlySet<string> = new Set<string>(
  SUPPORTED_LANGUAGES
);

export const MAX_UTTERANCE_LENGTH = 1000;
export const JSON_BODY_LIMIT = "16kb";
export const DEFAULT_TRANSLATION_TIMEOUT_MS = 30_000;

export function getTranslationTimeoutMs(
  env: NodeJS.ProcessEnv = process.env
): number {
  const raw = env.TRANSLATION_TIMEOUT_MS;
  if (!raw) {
    return DEFAULT_TRANSLATION_TIMEOUT_MS;
  }
  const parsed = Number.parseInt(raw, 10);
  if (!Number.isFinite(parsed) || parsed < 1000 || parsed > 60_000) {
    return DEFAULT_TRANSLATION_TIMEOUT_MS;
  }
  return parsed;
}
