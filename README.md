# MITRA v0.1

MITRA is a native Android assistant focused on private text and voice help on mid-range devices. The app uses Kotlin and Jetpack Compose, with model management separated from inference, speech contracts, and the encrypted local vault.

## Project status

The repository is a v0.1 foundation, not a feature-complete assistant yet:

- Compose chat supports summarize, proofread, draft-reply, and simplify task chips; the Android Sharesheet can open shared `text/plain` content in the composer.
- Chat history is stored in Room encrypted with SQLCipher. A one-tap wipe clears messages, pinned notes, and preferences.
- Device RAM/free storage profiling, verified unmetered-network model downloads, and local GGUF import are isolated in `:core:modelmanager`.
- `:core:inference` uses a pinned llama.cpp CPU backend through JNI and streams generated text through Kotlin Flow. Import a compatible GGUF model to use it.
- `:core:speech` contains offline STT/TTS contracts and a 16 kHz PCM push-to-talk recorder. Sherpa-ONNX STT/TTS adapters and read-aloud are not implemented.
- No accessibility service, notification listener, document indexing, or wake-word listener is included.

llama.cpp source is fetched by CMake at build time from the `v1.1.0` tag; the installed app does not fetch runtime code. No model weights are bundled. Provide a compatible GGUF model locally or through the model-manager download flow. Voice support and physical-device performance remain unimplemented/unvalidated.

## Build

Open the project in Android Studio with JDK 21, Android SDK 35, NDK, and CMake 3.22.1 installed, or run:

```shell
./gradlew :app:assembleDebug
```

See [ARCHITECTURE.md](./ARCHITECTURE.md), [docs/mvp-scope.md](./docs/mvp-scope.md), and [docs/dpdp-privacy-design.md](./docs/dpdp-privacy-design.md) for module boundaries, acceptance targets, and privacy guarantees.
