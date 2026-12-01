# v0.1 scope and acceptance plan

## Included foundations

- Text tasks: summarize, proofread, draft reply, simplify, and general prompt entry.
- Android Sharesheet target for shared `text/plain` content.
- Compose chat backed by an encrypted local history, with one-tap vault wipe.
- Device RAM/free-space profile, GGUF file import, and unmetered model-download worker with size and SHA-256 verification.
- CPU llama.cpp offline text inference through JNI, with model loading and token streaming.
- Offline speech interfaces that do not call cloud APIs.

## Still required before v0.1 is feature-complete

- A curated registry of models with verified URLs, expected sizes, and SHA-256 values.
- A Sherpa-ONNX push-to-talk STT adapter and optional offline TTS adapter.
- Runtime/model selection, thermal/memory handling, and end-to-end hardware tests. Push-to-talk PCM microphone capture is implemented, but transcription remains deferred.
- Error/recovery UX and telemetry-free performance measurements on real devices.

## Deferred

Multi-document RAG, background notification/accessibility services, wake-word activation, multi-model routing, LoRA adapters, biometric lock, and encrypted export/backup.

## Proposed device acceptance gates

These are initial targets to measure and adjust on representative release builds, not current benchmark results:

| Metric | 4–6 GB RAM / 1B–2B model | 8+ GB RAM / 3B–4B model |
|---|---:|---:|
| Warm first token | ≤ 2.5 s | ≤ 4 s |
| Sustained generation | ≥ 8 tokens/s | ≥ 5 tokens/s |
| Peak app PSS during inference | ≤ 2.5 GiB | ≤ 4.5 GiB |
| Repeated 10-minute run | No OOM; report thermal throttling | No OOM; report thermal throttling |

For voice, measure end-of-utterance-to-final-transcript latency and real-time factor (processing duration divided by audio duration); require RTF ≤ 1 on each target device. Record the model hash, device/SoC, Android version, quantization, thread count, and thermal state with every measurement.

## 4–6 week delivery sequence

1. Establish build, module dependency boundaries, storage encryption, and test fixtures.
2. Connect one runtime/model pair; validate RAM, latency, and token streaming on low/mid-range devices.
3. Implement guarded model setup/download and import, including checksum failure and low-storage paths.
4. Add and benchmark push-to-talk STT; add TTS only after STT reliability is established.
5. Validate share entry, wipe behavior, offline network traces, thermal runs, and release APK on physical devices.

The timeline depends on selecting compatible model artifacts and access to representative Android hardware.
