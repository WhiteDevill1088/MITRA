# MITRA architecture

## Modules

```text
:app
├── :feature:chat ─────┬── :core:inference ── :core:vault
│                      ├── :core:modelmanager
│                      ├── :core:speech
│                      └── :core:vault
├── :feature:onboarding ── :core:modelmanager
├── :feature:settings ──── :core:modelmanager, :core:vault
├── :core:modelmanager
└── :core:vault
```

- `:app` owns the launcher activity and Android Sharesheet entry point.
- `:feature:chat` owns the Compose conversation UI and view model. It uses `:core:modelmanager` only to resolve the selected private model path; its inference interface remains backend-independent.
- `:feature:onboarding` presents device capacity and imports a user-selected GGUF file.
- `:feature:settings` exposes device profile, model setup, and one-tap vault wipe.
- `:core:inference` owns prompt orchestration and the C++/JNI seam. It has no HTTP client or network permission.
- `:core:speech` defines local STT/TTS interfaces and a push-to-talk PCM recorder. It has no Sherpa-ONNX adapter or online speech fallback.
- `:core:vault` owns SQLCipher Room entities, DAOs, and Android Keystore key wrapping.
- `:core:modelmanager` is the only module with WorkManager/OkHttp dependencies. Its worker requires an unmetered network and checks the expected file size and SHA-256 before promoting a download.

The app merges the model manager's `INTERNET` permission, so the boundary is architectural rather than an OS-enforced per-module sandbox. Keep HTTP clients and network calls out of every module except `:core:modelmanager`; verify that rule in dependency and manifest review.

## Current runtime gap

The inference module builds a CPU llama.cpp backend from the pinned `v1.1.0` source tag. CMake fetches that source at build time; it does not add network access to the installed inference module. The app does not bundle model weights, and users must provide a compatible GGUF model. Sherpa-ONNX adapters, voice capture, a curated model catalog, and physical-device performance validation remain outstanding. Do not interpret the offline badge as evidence that inference quality or performance has been validated.
