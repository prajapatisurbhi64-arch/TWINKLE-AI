# TWINKLE

TWINKLE is a pair of native personal-assistant clients: an Android app and a Windows desktop app. The clients keep settings and opted-in memory on the device/account; they do not have a shared account, backend, or automatic data sync.

## What works today

- Animated blue/cyan assistant interface with dark/light themes.
- Text chat with English/Hindi/Hinglish detection. Generative conversation, coding help, and image analysis use the model endpoint you configure; no model weights or API keys are bundled.
- Offline quick replies for a few simple interactions. For open-source generative AI, connect a local Ollama-compatible OpenAI chat-completions endpoint. A remote OpenAI-compatible HTTPS endpoint is also supported.
- Optional Android “Hey Twinkle” recognition while the app is visible, after microphone permission and opt-in. The wake phrase turns itself off after activation. Windows voice dictation uses Windows Voice Typing (`Win+H`). Neither app runs an always-on background microphone service.
- Android system text-to-speech and Windows SAPI speech output. Windows prefers an installed female voice and the requested language when available; Android prefers an installed voice whose name indicates female, otherwise uses the device default. Voice availability, accent, and gender cannot be guaranteed by the app.
- “research [topic]” queries the public Wikipedia search API and shows links to the returned source pages. This is a cited Wikipedia lookup, not a general web crawler.
- TXT, CSV, DOCX and XLSX text extraction. Image analysis sends the selected image only when you submit it to a configured vision-capable model. PDF text extraction is not included.
- Memory is off by default. When enabled in Settings, `remember [note]` stores notes encrypted locally; `forget everything` clears them. Sharing saved notes with a configured model requires a separate explicit opt-in. Android uses Android Keystore-backed AES-GCM; Windows uses Windows DPAPI for the current Windows account.
- Files and memory are not uploaded unless you deliberately submit a file or separately allow saved notes to be shared in chat. A model provider may retain requests according to its own policy.

## Honest limitations

This repository does not bundle an on-device generative model, so useful general conversation requires a model endpoint; offline mode is limited to simple quick replies. Local and cloud model endpoints are configured one at a time, not automatically orchestrated together. Android and Windows do not currently implement arbitrary device-control actions; there is no silent execution of commands. PDF parsing, always-on/background wake-word listening, an installer/signing identity, and app-level family accounts/cloud sync are not implemented. Install each app under separate Android user profiles or Windows accounts to keep local data separate. Android's speech recognition locale and TTS voice are provided by the system and may use system services.

## Android

Requirements: JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. The Gradle 8.10.2 wrapper is included and verifies its distribution checksum.

```bash
cd android
./gradlew assembleDebug
```

Install the debug APK on a compatible Android 8.0+ phone with `adb install app/build/outputs/apk/debug/app-debug.apk`, or copy that APK to another phone. Android may ask the recipient to allow installation from the file/browser app. A debug APK is suitable for testing and small private sharing; use your own signing key and a release signing configuration before public distribution. Never share that signing key.

### Download the APK from GitHub Actions

The `Android debug APK` workflow runs on pushes, pull requests, and manual dispatch. After the run succeeds:

1. Open the repository on GitHub and select **Actions** → **Android debug APK**.
2. Select the successful run for the commit you want, then download **twinkle-android-debug-apk** from **Artifacts**. GitHub downloads a ZIP containing `app-debug.apk`.
3. Extract the ZIP. To install with USB debugging enabled, run `adb install app-debug.apk`; if an earlier CI build is already installed with a different temporary debug signature, uninstall the old app first (`adb uninstall ai.twinkle.android`) and then install. Alternatively, copy the APK to the phone, open it, and allow installs from that file/browser app when Android prompts.

Artifacts are retained for 14 days. They are debug-signed, intended for testing/private sharing, and are not a Play Store release.

For local AI on a PC, configure an OpenAI-compatible endpoint in Settings. Android must be able to reach the PC over a trusted private network. The app allows HTTP only for local/private hosts without an API key; use HTTPS for remote endpoints or any endpoint using a key.

## Windows

Build and publish on a Windows machine with the .NET 8 SDK:

```powershell
.\scripts\build-windows.ps1
```

The script publishes a self-contained `win-x64` app and creates `publish\TWINKLE-Windows-win-x64.zip`. Extract the ZIP and run `Twinkle.Windows.exe`. Share the ZIP rather than the build folder. This is a portable app, not a signed MSI installer.

## Configure a model

In Settings, enter a model name and an OpenAI-compatible `/v1/chat/completions` URL. For example, an Ollama server on the same PC can use a local endpoint such as `http://localhost:11434/v1/chat/completions`; Android on a phone needs a reachable private-network address instead. Model names and vision support depend on the service you run. Do not expose an unauthenticated local model server to public or untrusted networks. Remote endpoints must use HTTPS. API keys are encrypted at rest and are never included in the repository.

## Tests

Run the dependency-free extraction/language smoke tests with the .NET 8 SDK:

```bash
dotnet run --project tests/Twinkle.Core.SmokeTests/Twinkle.Core.SmokeTests.csproj
```

The Android APK and Windows UI need their platform SDKs/OS to run. The smoke tests cover the shared Windows-core language detection, TXT/CSV, DOCX/XLSX extraction, size limits, and the explicit PDF-not-supported behavior.
