import express, {
  type Express,
  type NextFunction,
  type Request,
  type Response
} from "express";
import { JSON_BODY_LIMIT, SUPPORTED_LANGUAGES } from "./config.js";
import {
  GeminiTranslationProvider,
  type TranslationProvider
} from "./translator.js";
import {
  TranslationApiError,
  validateTranslationRequest
} from "./validation.js";

export interface AppOptions {
  translationProvider?: TranslationProvider;
}

export function createApp(options: AppOptions = {}): Express {
  const provider =
    options.translationProvider ?? new GeminiTranslationProvider();
  const app = express();

  app.disable("x-powered-by");

  app.use((_req: Request, res: Response, next: NextFunction) => {
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("X-Frame-Options", "DENY");
    res.setHeader("Cache-Control", "no-store");
    next();
  });

  app.use(
    express.json({
      limit: JSON_BODY_LIMIT,
      strict: false
    })
  );

  app.get("/api/v1/health", (_req: Request, res: Response) => {
    res.status(200).json({
      status: "ok",
      configured: provider.isConfigured(),
      supportedLanguages: SUPPORTED_LANGUAGES
    });
  });

  app.post(
    "/api/v1/translate",
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        if (!req.is("application/json")) {
          throw new TranslationApiError(
            415,
            "UNSUPPORTED_MEDIA_TYPE",
            "Content-Type must be application/json.",
            false
          );
        }

        const payload = validateTranslationRequest(req.body);
        const result = await provider.translate(payload);

        res.status(200).json(result);
      } catch (err: unknown) {
        next(err);
      }
    }
  );

  app.use((_req: Request, _res: Response, next: NextFunction) => {
    next(
      new TranslationApiError(
        404,
        "NOT_FOUND",
        "Requested endpoint does not exist.",
        false
      )
    );
  });

  app.use(
    (err: unknown, _req: Request, res: Response, _next: NextFunction) => {
      if (err instanceof TranslationApiError) {
        res.status(err.statusCode).json(err.toResponseBody());
        return;
      }

      if (isBodyParserTooLargeError(err)) {
        const apiError = new TranslationApiError(
          413,
          "PAYLOAD_TOO_LARGE",
          `Request payload exceeds the ${JSON_BODY_LIMIT} limit.`,
          false
        );
        res.status(apiError.statusCode).json(apiError.toResponseBody());
        return;
      }

      if (isJsonSyntaxError(err)) {
        const apiError = new TranslationApiError(
          400,
          "INVALID_JSON",
          "Request body contains malformed JSON.",
          false
        );
        res.status(apiError.statusCode).json(apiError.toResponseBody());
        return;
      }

      const fallback = new TranslationApiError(
        500,
        "INTERNAL_ERROR",
        "An unexpected server error occurred.",
        true
      );
      res.status(fallback.statusCode).json(fallback.toResponseBody());
    }
  );

  return app;
}

function isBodyParserTooLargeError(err: unknown): boolean {
  if (typeof err !== "object" || err === null) {
    return false;
  }
  const record = err as Record<string, unknown>;
  return record.type === "entity.too.large" || record.status === 413;
}

function isJsonSyntaxError(err: unknown): boolean {
  if (!(err instanceof SyntaxError)) {
    return false;
  }
  const record = err as unknown as Record<string, unknown>;
  return record.status === 400 && "body" in record;
}
