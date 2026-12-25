# NeuroFotoRF Model Catalog and Download Manager Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** Create a pinned model registry and resilient WorkManager-backed ONNX download path with resumable HTTPS downloads and SHA-256 verification.

**Architecture:** Keep trusted model metadata and checksums in the APK. Run downloads in a dedicated foreground CoroutineWorker; use a transport manager for mirror failover, HTTP Range/If-Range, per-source partial files, verification and atomic installation. Observe WorkInfo from Compose.

**Tech Stack:** Kotlin, Android SDK 35, Jetpack Compose, WorkManager 2.10.0, ONNX Runtime Android 1.20.0, Java HTTPS and SHA-256 APIs.

**Spec:** docs/superpowers/specs/2026-12-25-model-management-design.md

## Global Constraints

- minSdk 26; targetSdk/compileSdk 35; Kotlin 2.1; JVM target 17.
- Do not bundle ONNX weight files in APK.
- Store installed and partial models under filesDir/models.
- Only HTTPS URLs and HTTPS redirects.
- SHA-256 must match the pinned model definition before installation.
- Preserve the previous working model if installation fails.
- Keep model download separate from photo-inference sessions.
- Do not register GFPGAN/DDColor/LaMa as downloadable in-app models until their exact artifacts and commercial licensing are approved.
- No automatic network transfer on app startup; require explicit user action.

## Review Focus

- Server ignores Range and returns 200: discard the partial prefix and restart, never append the full response.
- Server returns malformed or wrong Content-Range: reject the response and retain the last valid model.
- Mirror changes bytes or ETag: do not combine partial files across sources; final SHA must reject mismatches.
- Network drops or Android kills the worker: flush and preserve the partial file for WorkManager retry.
- Existing model file is present but invalid: failed download/install must not remove it; post-install verification controls activation.

---

### Task 1: Define model metadata and registry

**Files:**
- Modify: app/src/main/java/com/neurofotorf/model/ModelCatalog.kt
- Create: docs/onnx-model-integration.md

**Interfaces:**
- ModelDefinition: stable id, title, file name, pinned mirror URLs, SHA-256, maximum bytes, task, SPDX license, provenance, input/output tensor specs.
- ModelCatalog.find(id): ModelDefinition?
- Keep existing FILE_NAME, DOWNLOAD_URL, SHA256, INPUT_NAME, OUTPUT_NAME, SCALE_FACTOR, and file(context) references source-compatible.

- [x] Add metadata assertions for the registered Real-ESRGAN model.
- [x] Keep only the pinned and already smoke-tested model active.
- [x] Document future model candidates, exact tensor contracts and licensing risks.
- [x] Run unit tests and review metadata against source model cards.

### Task 2: Resumable transport manager

**Files:**
- Create: app/src/main/java/com/neurofotorf/model/ModelDownloadManager.kt
- Create: app/src/test/java/com/neurofotorf/model/ModelDownloadManagerTest.kt

**Interfaces:**
- ModelDownloadManager.download(model): Flow<ModelDownloadProgress>
- parseContentRange(header): ContentRange
- resolveDownloadResponseMode(statusCode, requestedOffset, contentRangeHeader): DownloadResponseMode

- [x] Test valid Content-Range parsing, exact offset append, 200 restart, wrong range rejection and malformed range rejection.
- [x] Run the new test and confirm it fails because the production API is absent.
- [x] Implement HTTPS redirect handling, Range/If-Range, per-source partials, progress, size caps and checksum verification.
- [x] Install the verified file via the existing backup/rollback helper.
- [x] Run the downloader unit tests and full unit suite.

### Task 3: WorkManager background download

**Files:**
- Create: app/src/main/java/com/neurofotorf/model/ModelDownloadWorker.kt
- Modify: app/src/main/AndroidManifest.xml only if the existing dataSync foreground declaration is insufficient.

**Interfaces:**
- Worker input: KEY_MODEL_ID.
- Progress output: downloaded bytes, optional total bytes and fraction.
- Result output: model id or a human-readable error.
- Unique work name: per-model, to prevent duplicate model downloads.

- [x] Set foreground notification before network transfer.
- [x] Propagate Coroutine cancellation so partial data remains resumable.
- [x] Return retry for transient IO errors; fail permanent validation/checksum errors.
- [x] Verify worker uses no OrtSession.

### Task 4: Compose download experience

**Files:**
- Modify: app/src/main/java/com/neurofotorf/MainActivity.kt

- [x] Enqueue unique ModelDownloadWorker on explicit user action.
- [x] Observe WorkInfo and restore model progress after Activity/process recreation.
- [x] Show determinate/indeterminate progress, status and cancel action.
- [x] After success run the existing ONNX smoke-test validation and close its session.
- [x] Keep photo processing disabled while model validation/download is active.

### Task 5: Verify and document

**Files:**
- Modify: docs/onnx-model-integration.md
- Modify: this plan only to mark verified tasks.

- [x] Run gradle assembleDebug.
- [x] Run gradle testDebugUnitTest.
- [x] Run gradle lintDebug.
- [x] Inspect the final diff and latest CI run; do not claim physical-device validation.
- [x] Ensure no model binary was added to the repository or APK.



## Verification result

- Latest code verification commit: `370e5556c5c1f9fc534b950bbe8237f75431f7f4`.
- GitHub Actions run: https://github.com/skainet045-code/NeuroFotoRF/actions/runs/51750883520
- Debug APK build: passed.
- Unit tests: passed, including transport tests for full download, Range resume, server 200 restart, wrong Content-Range, Content-Length/Content-Range mismatch, checksum mismatch and installed-file preservation.
- Lint: passed.
- Source ZIP and debug APK artifacts: uploaded by CI.
- Repository tree contains no ONNX weight binaries. Model files are downloaded after explicit user action.
- Physical-device checks for actual CDN resume behavior, NNAPI/XNNPACK operator coverage, processing speed and RAM remain unperformed because no Android device was connected.
