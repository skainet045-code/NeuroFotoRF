# NeuroFotoRF JSON Model Manifest Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Replace duplicated model metadata with an APK-pinned, strict JSON manifest while preserving the existing model download API and hardening range/size arithmetic.

**Architecture:** Add typed kotlinx.serialization manifest records and a strict parser/repository that reads the manifest from app assets. Keep `ModelCatalog` as a compatibility facade for current UI/inference constants, with a parity test that makes the JSON manifest the runtime source of truth for Worker downloads. Keep the existing mirror-specific resumable downloader and add overflow-safe validation.

**Tech Stack:** Kotlin 2.1.0, kotlinx.serialization JSON 1.8.0, Android SDK 35, WorkManager 2.10.0, ONNX Runtime Android 1.20.0, JUnit 4.13.2.

**Spec:** `docs/superpowers/specs/2026-12-25-json-model-manifest-design.md`

## Global Constraints
- minSdk 26; targetSdk/compileSdk 35; Kotlin 2.1.0; JVM target 17.
- Do not bundle ONNX weights in APK or Git.
- Store model files and mirror-specific partials under `filesDir/models`.
- JSON manifest is APK-pinned; no manifest network request.
- Only ACTIVE models with valid metadata and usable HTTPS URL are downloadable.
- Yandex primary URL stays null until user provides the actual public bucket object URL; preserve existing HTTPS fallback mirrors.
- Preserve `ModelCatalog.FILE_NAME`, `DOWNLOAD_URL`, `MIRROR_URL`, `SHA256`, `INPUT_NAME`, `OUTPUT_NAME`, `SCALE_FACTOR`, `REAL_ESRGAN_X4PLUS`, `find(id)`, and `file(context)`.
- Manager does not own ONNX sessions and must not change inference-stage session lifetime.

## Review Focus
- Missing, unknown or null required JSON fields must not silently become default metadata.
- Duplicate model ids and candidate model IDs passed to Worker must fail before network I/O.
- Relative, HTTP and malformed mirror URLs must never be treated as valid download sources.
- Very large Content-Range numbers / Content-Length values must not overflow during arithmetic.
- Mirror partials with different URLs, SHA-256 or model revisions must never be appended together.
- A failed checksum or activation must preserve the previous model file.

---

### Task 1: Manifest schema, parser and asset

**Files:**
- Create: `app/src/main/java/com/neurofotorf/model/ModelManifest.kt`
- Create: `app/src/main/java/com/neurofotorf/model/ModelManifestRepository.kt`
- Create: `app/src/main/assets/models-manifest.json`
- Create: `app/src/test/java/com/neurofotorf/model/ModelManifestParserTest.kt`
- Modify: `build.gradle.kts`, `app/build.gradle.kts`

**Interfaces:**
- `ModelManifestParser.parse(json: String): ModelManifest`
- `ModelManifestRepository.load(context): ModelManifest`
- `ModelManifestRepository.findDownloadable(context, modelId): ModelDefinition?`
- Typed records preserve mirror priority and tensor metadata; unsupported schema versions reject.

- [x] Add parser tests for the active record, nullable Yandex URL with usable fallbacks, malformed JSON, unsupported schema version, duplicate IDs, invalid SHA, unsafe HTTP URL, and invalid tensor shape.
- [x] Add serialization plugin/runtime dependency and implement strict parser plus asset.
- [x] Run parser tests and full local/CI verification.

### Task 2: Make JSON the Worker's runtime catalogue

**Files:**
- Modify: `app/src/main/java/com/neurofotorf/model/ModelCatalog.kt`
- Modify: `app/src/main/java/com/neurofotorf/model/ModelDownloadWorker.kt`
- Modify: `app/src/test/java/com/neurofotorf/model/ModelCatalogTest.kt`

**Interfaces:**
- Keep all existing static constants/API source-compatible.
- Worker resolves ID through `ModelManifestRepository.findDownloadable(applicationContext, modelId)`.
- Manifest/catalog parity test asserts id, revision, filename, digest, mirrors and input/output tensors match the ONNX inference constants.
- Candidate entries remain visible in manifest but never become download requests.

- [x] Write worker/catalog behaviour tests first where existing test harness permits.
- [x] Wire worker to the asset manifest, retaining static runtime constants.
- [x] Run focused and full unit tests.

### Task 3: Harden transfer arithmetic

**Files:**
- Modify: `app/src/main/java/com/neurofotorf/model/ModelDownloadManager.kt`
- Modify: `app/src/test/java/com/neurofotorf/model/ModelDownloadManagerTest.kt`
- Modify: `app/src/test/java/com/neurofotorf/model/ModelDownloadManagerIntegrationTest.kt`

**Interfaces:**
- Existing public downloader interfaces and progress contract remain unchanged.
- Content-Range length and offset/Content-Length bounds use overflow-safe subtraction-based checks.

- [x] Add RED tests for overflowing Content-Range bounds and offset-plus-length overflow.
- [x] Implement overflow-safe parser and size checks.
- [x] Run transport tests, full unit tests, debug build and lint.

### Task 4: Documentation and final audit

**Files:**
- Modify: `docs/onnx-model-integration.md`
- Create: `docs/superpowers/plans/2026-12-25-json-model-manifest.md` (this plan)
- Modify: this plan's checkboxes and verification ledger.

- [x] Document manifest fields, active vs candidate models, exact tensor contracts, licensing gates, Yandex URL setup, mirror precedence and offline privacy boundary.
- [x] Inspect final diff for unrelated files and model binaries.
- [x] Verify CI results and report any work still requiring a physical Android device.
- [x] Final self-review (no subagent tool available in this harness).

## Verification Result

- Final verified implementation commit: `34e5bae2954f9b1b09ab80c02d7dda1ba5548e08`.
- GitHub Actions run: https://github.com/skainet045-code/NeuroFotoRF/actions/runs/51782829492
- `assembleDebug`: passed.
- `testDebugUnitTest`: passed (82 tests at this run).
- `lintDebug`: passed.
- The debug APK artifact was uploaded by CI.
- No ONNX model binaries were added to the APK or repository; downloads remain explicit and verified.
- No physical Android device was available; CDN range-resume against real hosting, NNAPI/XNNPACK runtime coverage, speed and RAM still require device verification.
- Yandex, GitHub Releases and GitFlic primary/fallback slots remain deliberately unconfigured until the actual bucket/object URL and release artifacts exist.

## Execution Ledger

- Branch: `stage-1-json-model-manifest`
- Base: `25c6b8a84406e7a5c421a0ac0c26ac6ac219141e`
- PR #10 remains draft and unmerged.
- No code changes are merged to `main`.
