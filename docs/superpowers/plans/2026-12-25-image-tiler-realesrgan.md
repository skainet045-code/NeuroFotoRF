# ImageTiler and Real-ESRGAN ONNX Implementation Plan

> For agentic workers: use superpowers:executing-plans. Steps use checkbox syntax for tracking.

**Goal:** Make tiled Real-ESRGAN x4 inference memory-efficient and deterministic on Android, with safe NNAPI/XNNPACK/CPU session fallback.

**Architecture:** Extract pure image tiling and NCHW tensor conversion helpers, then route the existing processor and ONNX adapter through them. Add a sequential provider-attempt helper that closes failed sessions before opening the next provider.

**Tech Stack:** Kotlin 2.1, Android Bitmap, WorkManager, ONNX Runtime Android 1.20.0, JUnit 4.

**Spec:** docs/superpowers/specs/2026-12-25-image-tiler-realesrgan-design.md

## Global Constraints

- minSdk 26, compileSdk/targetSdk 35, JDK 21 in CI.
- Keep all heavy inference inside the existing CoroutineWorker.
- Never have more than one OrtSession alive at a time.
- Input is RGB NCHW float32 in [0,1]; Real-ESRGAN output is x4 RGB NCHW float32.
- Preserve current output pixel budget and cancellation behavior.
- No model weights in the APK.

## Review Focus

- Extremely narrow or short source images and tiles smaller than the configured tile size.
- Large image dimensions causing integer overflow in tensor byte counts.
- Model outputs containing NaN/Infinity or wrong tensor shape.
- Provider setup or smoke-test failure while a session is open.
- Cancellation/filter exceptions while output tile bitmaps are allocated.

---

### Task 1: Pure NCHW tensor conversion

Files:
- Create app/src/main/java/com/neurofotorf/image/RgbNchwTensor.kt
- Create app/src/test/java/com/neurofotorf/image/RgbNchwTensorTest.kt
- Modify app/src/main/java/com/neurofotorf/image/OnnxTileInference.kt

Interfaces:
- RgbNchwTensor.toInputBuffer(pixels: IntArray): FloatBuffer
- RgbNchwTensor.toArgbPixels(buffer: FloatBuffer, width: Int, height: Int): IntArray

- [x] Write tests for planar RGB order, normalization, clamping, invalid buffer length, and non-finite output.
- [x] Run the new tests and confirm they fail because the converter does not exist.
- [x] Implement the converter using checked arithmetic and a direct input buffer.
- [x] Replace nested output arrays in OnnxTileInference with flat FloatBuffer conversion; close input tensor and result with use.
- [x] Run all unit tests, build debug APK, and lint.
- [x] Commit the task.

### Task 2: Extract ImageTiler

Files:
- Modify app/src/main/java/com/neurofotorf/image/TileGeometry.kt
- Modify app/src/main/java/com/neurofotorf/image/TiledOnnxProcessor.kt
- Create app/src/test/java/com/neurofotorf/image/ImageTilerTest.kt

Interfaces:
- ImageTiler.createTiles(width: Int, height: Int, tileSize: Int = 256, overlap: Int = 16): List<Tile>
- ImageTiler.padTilePixels(pixels: IntArray, width: Int, height: Int, tileSize: Int): IntArray
- ImageTiler.applyFeatherAlpha(pixels: IntArray, width: Int, height: Int, overlap: Int, hasLeftNeighbor: Boolean, hasTopNeighbor: Boolean)

- [ ] Write tests for full coverage, exact overlap/stride, edge replication, and opaque first-tile/feathered incoming edges.
- [ ] Run tests and confirm the new ImageTiler API is missing.
- [ ] Implement pure helpers; keep TileGeometry.create as a compatibility delegate.
- [ ] Refactor TiledOnnxProcessor to delegate tile planning, edge padding, and alpha feathering.
- [ ] Run all unit tests, build debug APK, and lint.
- [ ] Commit the task.

### Task 3: Sequential ONNX provider fallback

Files:
- Create app/src/main/java/com/neurofotorf/model/OrtSessionProviderFallback.kt
- Modify app/src/main/java/com/neurofotorf/model/RealEsrganModel.kt
- Create app/src/test/java/com/neurofotorf/model/OrtSessionProviderFallbackTest.kt

Interfaces:
- enum class OrtExecutionProvider { NNAPI, XNNPACK, CPU }
- OrtSessionProviderFallback.open(providers, openSession, validateSession): T for T : AutoCloseable.

- [x] Write tests proving order and that a failed session closes before the next provider opens.
- [x] Run tests and confirm they fail because the helper does not exist.
- [x] Implement sequential attempts with best-effort close and CPU fallback.
- [x] Configure Real-ESRGAN attempts: NNAPI only on API 27+, then XNNPACK, then CPU. Validate metadata and run the existing 128×128 smoke inference for each candidate.
- [x] Run all unit tests, build debug APK, and lint.
- [x] Commit the task.

### Final verification

- [x] Run the full CI workflow and inspect every step and uploaded APK artifact.
- [x] Review the changed files against the Stage 2 spec.
- [x] Record that physical-device provider performance and RAM profiling remain unverified without an Android device.

## Verification result

- Final code verification commit: `e0cc0b957e8a2cd6159f7e168ccb3bc30e0bf0a7`.
- GitHub Actions run: https://github.com/skainet045-code/NeuroFotoRF/actions/runs/51755920261
- Debug APK build: passed.
- Unit tests: passed (71 tests, 0 failures).
- Android lint: passed.
- Source ZIP and debug APK artifacts: uploaded.
- Provider selection order and close-before-open behavior are covered by unit tests; actual NNAPI/XNNPACK availability and performance still require physical Android devices.
- No Android device was connected, so no claim is made about real-device latency, thermal behavior, or peak RSS/native heap.
