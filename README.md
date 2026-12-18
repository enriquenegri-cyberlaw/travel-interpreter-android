# Travel Interpreter

**[English](#english) · [Español](#español)**

---

<a id="english"></a>

## English — Native Android App & Secure Gemini Translation Backend

**Travel Interpreter** is a native **Kotlin** Android application built with **Jetpack Compose** and **Material 3** for live, two-way spoken travel conversations across 11 languages, paired with a secure server-side **TypeScript** translation API powered by the official **Google Gen AI SDK (`@google/genai`)**.

It is engineered as a genuine native Android Studio project (`:app`) using Android's platform `SpeechRecognizer` and `TextToSpeech` APIs—never a WebView wrapper, PWA, or hybrid app.

### System Architecture

```mermaid
flowchart LR
    subgraph Android["Native Android App (Kotlin / Jetpack Compose)"]
        UI["TravelInterpreterScreen\n(Material 3 + TalkBack Live Regions)"]
        VM["ConversationViewModel\n(Unidirectional StateFlow)"]
        SR["AndroidSpeechRecognizerController\n(Platform SpeechRecognizer)"]
        TTS["AndroidTextToSpeechController\n(Platform TextToSpeech)"]
        REPO["BackendTranslationRepository\n(OkHttp HTTPS Client)"]
        UI <--> VM
        VM <--> SR
        VM <--> TTS
        VM --> REPO
    end

    subgraph Server["Translation Backend (Node.js / TypeScript)"]
        API["Express JSON API\nPOST /api/v1/translate"]
        VAL["Strict Payload & Language Validator"]
        GEN["GeminiTranslationProvider\n(@google/genai SDK)"]
        API --> VAL --> GEN
    end

    Gemini["Gemini API\n(gemini-3.5-flash-lite)"]

    REPO -- "HTTPS JSON\n(text, sourceLanguage, targetLanguage)" --> API
    GEN -- "Server-side GEMINI_API_KEY" --> Gemini
```

### How the App Was Designed & Engineered

1. **Zero Client-Side Secrets (Security-by-Design):**
   - `GEMINI_API_KEY` lives exclusively on the server environment and is never embedded in the APK, Kotlin code, `BuildConfig`, Android resources, `SharedPreferences`, or logs.
   - As an automated safeguard, `app/build.gradle.kts` fails the Gradle build immediately if `GEMINI_API_KEY` is accidentally placed in `local.properties` or Gradle properties, and rejects any non-`https://` backend URL.
   - Production Android builds enforce strict HTTPS with system certificate authorities (`android:usesCleartextTraffic="false"` and `network_security_config.xml`).
2. **Lifecycle-Safe Native Speech & Audio Architecture:**
   - Speech capture, network translation, and speech synthesis are isolated behind testable Kotlin interfaces (`SpeechRecognizerController`, `TranslationRepository`, `TextToSpeechController`).
   - **Duplicate-final protection:** Each recognition turn receives a unique session ID; partial results update only a live preview (never creating transcript entries), while finalized utterances are fenced so duplicate OEM `onResults` callbacks are processed at most once.
   - **Immutable direction snapshots:** Each utterance captures a `LanguageDirection` snapshot when listening starts. Swapping or changing language selectors affects future turns only, preserving historical captions, retry directions, and TTS replay locales.
   - **Non-overlapping TTS with graceful fallback:** `AndroidTextToSpeechController` flushes prior playback (`QUEUE_FLUSH`) before speaking, selects the best installed target voice (or compatible regional fallback), and surfaces a non-blocking warning while preserving captions if voice data is missing or audio is muted.
   - Moving the app to the background (`ON_STOP`) cleanly cancels active microphone capture and stops ongoing TTS playback.
3. **Accessibility & Travel Ergonomics:**
   - High-contrast light/dark Material 3 themes, >= `48dp` touch targets (`62dp` primary dual Speak controls), adaptive layouts for narrow portrait phones and scaled system fonts, and explicit TalkBack live-region announcements.
4. **Ephemeral Privacy:**
   - Transcripts exist strictly in memory for the active session. Android cloud backup and device-to-device extraction are disabled (`android:allowBackup="false"` and `data_extraction_rules.xml`), and backend responses send `Cache-Control: no-store` without logging conversation text.

### Project Structure

```text
travel-interpreter/
├── app/                                # Native Kotlin Android application (:app)
│   ├── build.gradle.kts                # Enforces https:// endpoint & blocks client GEMINI_API_KEY
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml     # RECORD_AUDIO, INTERNET, HTTPS-only, Speech/TTS <queries>
│       │   ├── java/com/travelinterpreter/app/
│       │   │   ├── MainActivity.kt
│       │   │   ├── model/              # TravelLanguage (11 languages), LanguageDirection, TranscriptEntry
│       │   │   ├── speech/             # SpeechRecognizerController & AndroidSpeechRecognizerController
│       │   │   ├── translation/        # TranslationRepository & BackendTranslationRepository
│       │   │   ├── tts/                # TextToSpeechController & AndroidTextToSpeechController
│       │   │   └── ui/                 # ConversationViewModel, TravelInterpreterScreen, Theme
│       │   └── res/                    # Network security config, adaptive vector launcher icon, strings
│       ├── debug/res/xml/              # Debug-only CA trust anchor for local mkcert HTTPS testing
│       └── test/                       # JUnit 4 + Coroutines + MockWebServer unit tests
├── backend/                            # Server-side translation API (Node.js + TypeScript)
│   ├── Dockerfile                      # Multi-stage container build (Cloud Run / Docker)
│   ├── .env.example                    # Environment variable template (no real credentials)
│   ├── src/
│   │   ├── config.ts                   # Single authoritative Gemini model ID (gemini-3.5-flash-lite) & limits
│   │   ├── validation.ts               # Strict payload & language validation + safe error codes
│   │   ├── translator.ts               # @google/genai integration, timeout & provider error mapping
│   │   ├── app.ts                      # Express JSON API + security headers
│   │   └── server.ts                   # HTTP (behind cloud TLS) or direct local HTTPS server
│   └── test/translate.test.ts          # Vitest + Supertest validation & security suite
├── render.yaml                         # One-click Render Blueprint for free HTTPS deployment
├── gradle/libs.versions.toml           # Centralized Gradle Version Catalog
└── .env.example
```

### Selected Toolchain & Versions

| Component | Version | Notes |
| --- | --- | --- |
| **Gradle Wrapper** | `8.11.1` | Compatible with Android Studio & JDK 17/21 |
| **Android Gradle Plugin (AGP)** | `8.9.3` | Stable AGP supporting SDK 35/36 |
| **Kotlin** | `2.1.21` | K2 compiler + Compose Compiler Gradle plugin |
| **Jetpack Compose BOM** | `2025.12.01` | Material 3 (`1.4.0`) + accessibility semantics |
| **`minSdk` / `targetSdk` / `compileSdk`** | `26` / `35` / `36` | Android 8.0+ coverage with modern runtime permissions & package visibility |
| **Application ID** | `com.travelinterpreter.app` | Installable package with adaptive vector launcher icon |
| **Backend Runtime & SDK** | Node.js `>=20` (`22` LTS), TypeScript `5.7`, `@google/genai` `^3.11.1` | Official Google Gen AI SDK |
| **Gemini Model** | `gemini-3.5-flash-lite` (`backend/src/config.ts`) | Single server-side constant (`DEFAULT_GEMINI_MODEL`) |

### Supported Travel Languages (11)
`English` (`en-US`), `Spanish` (`es-ES`), `French` (`fr-FR`), `German` (`de-DE`), `Italian` (`it-IT`), `Portuguese` (`pt-BR`), `Japanese` (`ja-JP`), `Korean` (`ko-KR`), `Mandarin Chinese` (`zh-CN`), `Arabic` (`ar-SA`), and `Hindi` (`hi-IN`).

### HTTPS Translation API (`POST /api/v1/translate`)

- **Limits:** `Content-Type: application/json`, max body `16kb`, trimmed `text` length `1..1000` characters, only `text`, `sourceLanguage`, and `targetLanguage` allowed (`sourceLanguage !== targetLanguage`).

**Request:**
```json
{
  "text": "Excuse me, where is platform 4 for the train to Kyoto?",
  "sourceLanguage": "English",
  "targetLanguage": "Japanese"
}
```

**Response (`200 OK`):**
```json
{
  "translatedText": "すみません、京都行きの電車の4番ホームはどこですか？",
  "sourceLanguage": "English",
  "targetLanguage": "Japanese"
}
```

**Error Codes:** `INVALID_JSON` (`400`), `INVALID_REQUEST` (`400`), `EMPTY_TEXT` (`400`), `TEXT_TOO_LONG` (`400`), `UNSUPPORTED_LANGUAGE` (`400`), `SAME_LANGUAGE` (`400`), `PAYLOAD_TOO_LARGE` (`413`), `UNSUPPORTED_MEDIA_TYPE` (`415`), `RATE_LIMITED` (`429`), `EMPTY_TRANSLATION` (`502`), `UPSTREAM_ERROR` (`502`), `SERVER_MISCONFIGURED` (`503`), `TRANSLATION_TIMEOUT` (`504`), `INTERNAL_ERROR` (`500`).

### Backend Setup & Deployment

1. **Configure `GEMINI_API_KEY` on the server only:**
   - **Cloud Secrets (Cloud Run / Render / AI Studio server runtime):** Configure `GEMINI_API_KEY` as a secret environment variable in your hosting provider.
   - **Local `.env`:** Copy `backend/.env.example` to `backend/.env` and set `GEMINI_API_KEY=<your_key>`.
2. **Verify & Run:**
   ```bash
   cd backend
   npm install
   npm run lint && npm run typecheck && npm test && npm run build
   ```
   - **Cloud HTTPS Deployment:** Deploy via `render.yaml` Blueprint on Render or `gcloud run deploy --source backend` on Google Cloud Run to obtain a system-trusted `https://` endpoint.
   - **Local HTTPS Development:** Generate local certs with `mkcert` (`localhost 127.0.0.1 10.0.2.2`), install the `mkcert` root CA on your Android Emulator/test device, and run `HTTPS_CERT_PATH=./certs/localhost.pem HTTPS_KEY_PATH=./certs/localhost-key.pem PORT=8443 npm run dev`.

### Android Studio Setup, Testing & Debug APK Installation

1. Open the root directory in **Android Studio** and add your HTTPS backend URL to `local.properties`:
   ```properties
   translation.base.url=https://your-backend-service.example.com
   ```
   *(Defaults to `https://10.0.2.2:8443` when unset, or pass `-PtranslationBaseUrl=https://...` via CLI.)*
2. Sync Gradle, run unit tests, and build a debug APK:
   ```bash
   ./gradlew testDebugUnitTest lintDebug
   ./gradlew assembleDebug -PtranslationBaseUrl=https://your-backend-service.example.com
   ```
3. Install `app/build/outputs/apk/debug/app-debug.apk` on a USB-connected Android device or emulator:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
   *(Note: `app-debug.apk` is debug-signed for testing and is not Play Store-ready.)*

### Permissions & Platform Limitations
- **Permissions:** Declares only `RECORD_AUDIO` (requested at runtime solely after tapping a **Speak** button, with contextual rationale and App Settings recovery on permanent denial) and `INTERNET`, plus Android 11+ `<queries>` for `RecognitionService` and `TTS_SERVICE`.
- **Platform & Network Notes:** Active internet connectivity is required for Gemini translation and for speech recognition on most Android devices (no offline recognition or offline translation is claimed). Speech recognition behavior and TTS voice availability depend on the Android OS version, device manufacturer, installed recognition service (e.g., *Speech Recognition & Synthesis from Google*), and installed TTS voice data. Browser-only coding sandboxes (such as Google AI Studio web) cannot execute native Android APKs or hardware audio directly; live audio testing requires Android Studio Emulator or physical Android hardware.

---

<a id="español"></a>

## Español — App Nativa Android y Backend Seguro con Gemini

**Travel Interpreter** (*Intérprete de Viajes*) es una aplicación **nativa para Android** desarrollada en **Kotlin** con **Jetpack Compose** y **Material 3** para mantener conversaciones habladas bidireccionales en tiempo real entre 11 idiomas, acompañada de un servidor de traducción en **TypeScript** que utiliza el SDK oficial **Google Gen AI (`@google/genai`)**.

El proyecto es una aplicación Android genuina (`:app`) que utiliza las APIs nativas del sistema (`SpeechRecognizer` y `TextToSpeech`), sin depender de `WebView`, PWA ni tecnologías híbridas.

### Cómo se Desarrolló la Aplicación (Decisiones de Ingeniería)

1. **Seguridad por Diseño (Cero Credenciales en el Cliente):**
   - La clave `GEMINI_API_KEY` reside exclusivamente en las variables de entorno del servidor y jamás se incluye en el APK, código fuente, recursos, `BuildConfig`, preferencias ni registros (*logs*).
   - Como barrera preventiva adicional, `app/build.gradle.kts` detiene automáticamente la compilación si detecta `GEMINI_API_KEY` en `local.properties` o propiedades de Gradle, y exige obligatoriamente una URL con `https://`.
   - En producción, Android bloquea cualquier tráfico sin cifrar (`usesCleartextTraffic="false"` y `network_security_config.xml`).
2. **Arquitectura Limpia y Segura frente al Ciclo de Vida (MVVM + `StateFlow`):**
   - El reconocimiento de voz (`AndroidSpeechRecognizerController`), las llamadas HTTPS (`BackendTranslationRepository`) y la síntesis de voz (`AndroidTextToSpeechController`) están desacoplados mediante interfaces para facilitar el mantenimiento y las pruebas unitarias.
   - **Protección contra resultados duplicados:** Cada turno de voz genera un identificador de sesión único. El texto parcial solo actualiza la vista previa en vivo (nunca agrega entradas al historial), y cada frase finalizada se procesa como máximo una sola vez.
   - **Dirección de idioma inmutable por frase:** Al comenzar a hablar se captura una instantánea (`LanguageDirection`) con los idiomas y códigos regionales (`BCP-47`). Si luego el usuario intercambia o cambia los idiomas seleccionados, el historial conserva intactas sus etiquetas originales, su dirección de reintento y el idioma de reproducción de voz.
   - **Síntesis de voz sin superposición y tolerante a fallos:** Antes de hablar una nueva traducción se detiene cualquier audio previo (`QUEUE_FLUSH`). Si el teléfono no tiene instalado el paquete de voz de un idioma o el audio está silenciado, los subtítulos originales y traducidos permanecen siempre visibles con un aviso claro.
   - Si la aplicación pasa a segundo plano (`ON_STOP`), libera inmediatamente el micrófono y detiene la lectura en voz alta.
3. **Accesibilidad y Diseño Adaptable:**
   - Paleta Material 3 de alto contraste (modo claro y oscuro), botones táctiles amplios (>= `48dp`, controles principales de voz de `62dp`), adaptación automática a pantallas estrechas o tamaños de letra grandes del sistema, y anuncios dinámicos compatibles con el lector de pantalla **TalkBack**.
4. **Privacidad en Memoria:**
   - La conversación vive únicamente en la memoria RAM durante la sesión activa, sin cuentas de usuario, analíticas ni bases de datos. Se desactiva el respaldo automático en la nube (`allowBackup="false"`) y el servidor responde con `Cache-Control: no-store` sin registrar el texto de las conversaciones.
5. **Calidad Verificada con Pruebas Automatizadas:**
   - **Backend (`Vitest` + `Supertest`):** Valida los 11 idiomas soportados, límites de tamaño, manejo de errores (`400`, `413`, `415`, `429`, `502`, `503`, `504`), tiempos de espera (*timeouts*) y ausencia total de filtración de claves en errores.
   - **Android (`JUnit 4` + `Coroutines Test` + `MockWebServer`):** Verifica protección contra duplicados, preservación de dirección al intercambiar idiomas, reintentos sobre la misma tarjeta sin duplicarla, modo silencio vs. subtítulos, reproducción TTS con el idioma original grabado y flujos de permisos de micrófono.

### Configuración Rápida y Ejecución

1. **Configurar el Servidor (`backend/`):**
   - Copia `backend/.env.example` a `backend/.env` y define `GEMINI_API_KEY=<tu_clave>` únicamente en el servidor (o configúrala en el panel de variables secretas de Render / Google Cloud Run). El modelo estable utilizado se define en un único lugar: `DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"` en `backend/src/config.ts`.
   - Instala y verifica:
     ```bash
     cd backend
     npm install
     npm run lint && npm run typecheck && npm test && npm run build
     ```
   - Despliega con HTTPS automático usando `render.yaml` (Render Blueprint gratuito) o `backend/Dockerfile` en Google Cloud Run.
2. **Compilar e Instalar la App Android (`:app`):**
   - Abre la carpeta raíz en **Android Studio**, configura `translation.base.url=https://tu-servidor-https` en `local.properties` y sincroniza Gradle, o compila por consola:
     ```bash
     ./gradlew testDebugUnitTest lintDebug
     ./gradlew assembleDebug -PtranslationBaseUrl=https://tu-servidor-https
     ```
   - Instala el APK de prueba (`app/build/outputs/apk/debug/app-debug.apk`) mediante `adb install -r app/build/outputs/apk/debug/app-debug.apk` o descárgalo en tu dispositivo Android de prueba *(nota: un APK `debug` es exclusivamente para pruebas y desarrollo, no para publicar directamente en Google Play)*.

### Permisos y Limitaciones de Plataforma
- **Permisos:** Solo utiliza `RECORD_AUDIO` (solicitado únicamente cuando el usuario toca un botón **Speak**, con explicación contextual y acceso a Ajustes si fue denegado permanentemente) e `INTERNET`.
- **Requisitos del dispositivo y red:** Tanto la traducción con Gemini como el reconocimiento de voz en la mayoría de dispositivos Android requieren conexión a internet activa (no se promete reconocimiento ni traducción sin conexión). El comportamiento del micrófono y las voces disponibles dependen de la versión de Android, el fabricante, el servicio de voz instalado (p. ej., *Reconocimiento y síntesis de voz de Google*) y los paquetes de idioma descargados en el teléfono.
