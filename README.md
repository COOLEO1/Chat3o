# Chat3O

Personal Groq-powered Android assistant for Leon Mapelera.

## Features
- Native Kotlin + Jetpack Compose interface
- Groq chat completions with configurable model and API key
- Local chat session during app use
- Android speech input and text-to-speech playback
- GitHub Actions debug APK build
- Android 10 (API 29) minimum

## Build
Open in Android Studio or run:

```bash
gradle assembleDebug
```

GitHub Actions builds the APK on pushes to `main` and manual workflow dispatch. Download it from the workflow run's Artifacts section.

## Configure
Open Settings in Chat3O, enter your Groq API key and the exact chat model ID enabled for your account, then save.

The key is stored using AndroidX Security EncryptedSharedPreferences backed by Android Keystore on this device. It is never included in the repository. No local-only storage can guarantee protection against a fully compromised/rooted device. Do not use a personal key on a rooted or untrusted device.

## Voice
The first version uses Android's installed speech-recognition service for microphone input and Android TextToSpeech for read-aloud. This is independent of Groq's audio endpoints; selectable Groq Whisper transcription and Groq TTS are planned for a follow-up.

## Security
No backend is used. API requests go directly from the device to Groq over HTTPS. The API key is exposed to the running app and could be extracted by someone with sufficient device access.
