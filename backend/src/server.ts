import fs from "node:fs";
import http from "node:http";
import https from "node:https";
import path from "node:path";
import { fileURLToPath } from "node:url";
import dotenv from "dotenv";
import { createApp } from "./app.js";
import { getConfiguredGeminiModel } from "./config.js";
import { GeminiTranslationProvider } from "./translator.js";

const currentDir = path.dirname(fileURLToPath(import.meta.url));
const localEnvPath = path.resolve(currentDir, "../.env");
const rootEnvPath = path.resolve(currentDir, "../../.env");

if (fs.existsSync(localEnvPath)) {
  dotenv.config({ path: localEnvPath });
} else if (fs.existsSync(rootEnvPath)) {
  dotenv.config({ path: rootEnvPath });
}

const certPath = process.env.HTTPS_CERT_PATH?.trim();
const keyPath = process.env.HTTPS_KEY_PATH?.trim();
const useDirectTls = Boolean(certPath && keyPath);

const defaultPort = useDirectTls ? 8443 : 3000;
const parsedPort = Number.parseInt(process.env.PORT ?? "", 10);
const port =
  Number.isFinite(parsedPort) && parsedPort > 0 && parsedPort <= 65535
    ? parsedPort
    : defaultPort;

const provider = new GeminiTranslationProvider();
const app = createApp({ translationProvider: provider });

const server = useDirectTls
  ? https.createServer(
      {
        cert: fs.readFileSync(path.resolve(certPath!)),
        key: fs.readFileSync(path.resolve(keyPath!))
      },
      app
    )
  : http.createServer(app);

server.listen(port, "0.0.0.0", () => {
  const protocol = useDirectTls ? "https" : "http";
  const model = getConfiguredGeminiModel();
  const configured = provider.isConfigured();
  // Safe operational startup log only: never logs GEMINI_API_KEY or user data.
  console.log(
    `[travel-interpreter-backend] Listening on ${protocol}://0.0.0.0:${port} (model=${model}, geminiKeyConfigured=${configured})`
  );
});
