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

The key is stored in app-private preferences on this device and is not included in the repository. For stronger at-rest protection, encrypted preferences will be added in the next hardening pass. Do not use a personal key on a rooted or untrusted device.

## Voice
The first version uses Android's installed speech-recognition service for microphone input and Android TextToSpeech for read-aloud. Groq Whisper transcription and Groq speech generation can be added as selectable voice providers in a follow-up.

## Security
No backend is used. API requests go directly from the device to Groq over HTTPS. The API key is exposed to the running app and could be extracted by someone with sufficient device access.
