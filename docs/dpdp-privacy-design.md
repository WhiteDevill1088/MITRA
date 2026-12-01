# Privacy and data-flow design

This is an engineering design note, not a legal compliance opinion.

## Data flow

1. User-entered or shared text enters the app process and is saved in the local SQLCipher Room database.
2. The chat feature sends the prompt and bounded recent context through `:core:inference`; this module has no HTTP dependency.
3. An optional model setup flow can import a user-selected GGUF file into app-private storage. The model manager can download only over an unmetered network and verifies size and SHA-256 before making a file available.
4. No conversation text is sent to the model downloader. Model download metadata is separate from chat and user preference tables.

## Storage and deletion

- SQLCipher encrypts Room data. A random database passphrase is wrapped using AES-GCM with a key stored in Android Keystore.
- Android backup is disabled for the application.
- Wipe History deletes chat messages, pinned notes, and user preferences in one database transaction. Imported/downloaded model files are intentionally retained by that action.
- GGUF imports use Android's document picker; the app does not request broad external-storage access.

## Network and permissions

- `INTERNET` and `ACCESS_NETWORK_STATE` are declared only by `:core:modelmanager`; because Android permissions are merged at install time, this is a code/dependency boundary, not a process-level network sandbox.
- Downloads require HTTPS, an unmetered WorkManager network constraint, expected size, and a matching SHA-256. A vetted production model registry must supply trusted hashes.
- Inference and vault modules must not add network libraries or make network calls. There is no cloud inference or online speech fallback.
- llama.cpp source is fetched by CMake during development/build; this is separate from application runtime traffic and does not add a network client to the installed inference module.
- Push-to-talk records mono 16 kHz PCM only while the in-app microphone action is active; permission is requested at runtime. No Sherpa-ONNX STT/TTS processing or network fallback is installed. Accessibility and notification-listener permissions are out of v0.1 scope.

## Audit checks

- Inspect the merged release manifest and confirm no permissions beyond the intended model-download network permission.
- Review the dependency graph so HTTP clients remain confined to `:core:modelmanager`.
- Capture network traces during chat and inference with a model installed; expect no requests. Separately test a model download over metered and unmetered connections.
- Test that wiping history removes vault rows and that backup/export paths do not expose the database key or plaintext passphrase.
