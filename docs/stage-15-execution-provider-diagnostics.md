# Stage 15 — report the selected ONNX execution provider

## Goal

Expose which ONNX Runtime execution provider actually passed the model smoke test and was retained for photo processing. A successful session can run through NNAPI, XNNPACK, or CPU fallback; without this information a slow CPU fallback is difficult to distinguish from slow accelerated inference.

## Changes

- Record the provider only after session creation, tensor-contract validation, and smoke inference all succeed.
- Preserve the one-session-at-a-time fallback behavior: rejected candidates are closed before the next provider is attempted.
- Include the selected provider in WorkManager success output and the Russian processing summary.
- Add unit coverage for provider selection and presentation.

## Interpretation

NNAPI selection means the NNAPI session passed the smoke test; it does not prove that every graph operation runs on a hardware accelerator. Some operations may still be delegated by ONNX Runtime. XNNPACK is CPU execution with optimized kernels, not a GPU. The reported provider is diagnostic evidence, not a speed benchmark.

## Validation

CI unit tests, Android debug APK build, and lint. No physical-device Galaxy A15 test is claimed.
