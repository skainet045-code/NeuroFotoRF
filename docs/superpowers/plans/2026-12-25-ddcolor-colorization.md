# Stage 6 implementation plan — DDColor-Tiny

Spec: docs/superpowers/specs/2026-12-25-ddcolor-colorization-design.md

## Global constraints
- Work only on `stage-6-ddcolor-integration`; do not merge or modify main.
- No model weights in APK. Use the pinned 135 MB ONNX file and published SHA-256.
- No simultaneous ONNX sessions: LaMa -> close -> DDColor -> close -> Real-ESRGAN -> close.
- DDColor input [1,3,512,512] float32 RGB NCHW [0,1]; output [1,2,512,512] float32 Lab a/b.
- Preserve source full-resolution L*. Avoid full-resolution duplicate chroma planes where possible.
- Model card metadata does not settle ImageNet dataset licensing; document this as a release gate.
- Do not claim physical-device inference/performance tests.

## Task 1 — Catalog and model loader
- Add COLORIZATION model task and pinned DDColor artifact metadata.
- Add DDColorModel with checksum, session tensor contract validation, sequential NNAPI/XNNPACK/CPU provider fallback.
- Tests first: catalog membership, revision, checksum, URL, file size limit, tensor shapes/names.
- Expected: model catalog unit tests pass; no model binary is bundled.

## Task 2 — Lab preprocessing and postprocessing
- Add neutral-gray model-input conversion from L*.
- Add bilinear chroma resampling and full-resolution L* reconstruction.
- Tests first: neutral gray conversion, dimensions, interpolation, grayscale preservation, non-finite chroma handling.
- Expected: deterministic pure JVM unit tests pass.

## Task 3 — ONNX inference adapter and worker integration
- Add DDColorColorizer to run fixed 512x512 inference and produce full-resolution ARGB bitmap.
- Add worker input flag to run colorization before optional Real-ESRGAN; ensure every session closes before the next session opens.
- Tests first: testable tensor conversion/shape validation helpers and processing-mode selection.
- Expected: unit tests pass; coroutine cancellation and cleanup remain intact.

## Task 4 — Compose model management and user flow
- Add DDColor download status, progress, cancel, and installed state.
- Add an explicit colorization toggle; block starting colorization when the model is absent or downloading.
- Keep existing enhancement modes and LaMa behavior unchanged.
- Expected: Android debug build and lint pass in CI.

## Task 5 — Documentation and verification
- Update model license notice, stage documentation, and user-facing model size/limitations.
- Run full CI: assembleDebug, testDebugUnitTest, lintDebug.
- Inspect workflow run and artifact; open a draft PR against main.
- Expected: all CI jobs green. Runtime visual quality, device memory and latency remain unverified without a physical Android device.
