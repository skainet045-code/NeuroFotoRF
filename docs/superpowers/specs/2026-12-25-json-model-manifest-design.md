# NeuroFotoRF Stage 1 — JSON model manifest and safe downloads

**Status:** implementation specification for the Stage 1-only branch.

## Goal

Make model metadata declarative and reviewable in a versioned JSON asset, while preserving the working Android download flow: user-initiated WorkManager download, HTTPS mirrors, resumable transfer, SHA-256 verification, atomic activation and ONNX metadata/smoke validation. Model weights stay outside the APK.

## Approaches considered

1. **Keep the Kotlin-only catalogue.** Lowest change, but does not satisfy the requested JSON manifest and duplicates model metadata across code and documentation.
2. **Remote JSON manifest fetched at startup.** Easy to update model URLs, but adds an unauthenticated remote control plane to a fully offline-first app and makes model selection vulnerable to stale or compromised metadata.
3. **APK-pinned JSON manifest + strict parser + compatibility facade.** Chosen. Manifest updates ship as reviewed app updates; binary weights remain downloadable. Kotlin static constants used by the current UI/runtime stay source-compatible and are checked against the manifest in tests. This gives JSON-based metadata without trusting a remote manifest.

## Scope and constraints

- Only Stage 1: manifest, catalogue parsing/validation, download transport hardening, tests, and docs.
- Do not implement image tiling, restoration algorithms, animation rendering, or a unified restoration worker.
- Keep package namespace `com.neurofotorf`, Kotlin 2.1, minSdk 26, Android SDK 35, WorkManager 2.10.0, ONNX Runtime Android 1.20.0.
- Keep model files in `filesDir/models`; do not place weights in assets, APK, cacheDir, or Git.
- The manifest is packaged at `app/src/main/assets/models-manifest.json`; it is not downloaded from a server.
- Downloader must not create OrtSession. The existing ONNX model validator remains responsible for model metadata and smoke inference after install; close that session before any later inference stage.
- Keep only exact artifacts whose metadata, checksum, licence and current app integration have been reviewed as downloadable. A candidate is not an entitlement to ship it.
- Primary Yandex Object Storage URL is a nullable configuration slot until the owner supplies the real public bucket and object key. Do not invent a bucket URL. Existing immutable HTTPS mirrors remain fallbacks. GitHub Releases/GitFlic entries remain unconfigured until the actual ONNX binary is published there.
- A public Yandex Object Storage URL is typically `https://<bucket>.storage.yandexcloud.net/<key>` or `https://storage.yandexcloud.net/<bucket>/<key>`; replace the manifest null only with a real object URL and verify it is publicly readable over HTTPS.
- Preserve old model download behaviour for existing UI callers. The single active catalogue entry remains Real-ESRGAN x4plus. No candidate model becomes downloadable by default.

## Manifest schema

Top-level fields:
- `schemaVersion`: integer schema revision, initially 1.
- `catalogVersion`: human-readable catalogue revision.
- `models`: unique array of model records.

Each model record:
- `id`, `name`, `modelVersion`, `fileName`, `task`, `status` (ACTIVE or CANDIDATE), and `downloadable`.
- `sizeLabel` is display-only; `expectedSizeBytes` is an exact byte count only when verified; `maxBytes` is the hard transfer cap.
- `sha256` is the expected final file digest.
- `mirrors.primary` contains Yandex metadata and nullable URL; `mirrors.fallbacks` is an ordered list of explicitly identified HTTPS sources.
- `tensors.inputs` and `tensors.outputs` declare tensor name, element type, shape, layout, colour order and numeric range.
- `licence` and `provenance` identify the source and rights review. `activationBlocker` explains why a candidate is not enabled.

A model is downloadable only if it is ACTIVE, has a valid SHA-256, valid tensor contracts, and at least one usable HTTPS URL. The Yandex URL being null does not block use of the fallback chain.

## Active model

Real-ESRGAN x4plus:
- File `realesrgan-x4plus.onnx`, size display label ~63.95 MB, current verified SHA-256 `4851ec156207d271f5328605d0582eeb851e656227da8aca093ced9e60789291`.
- Input `input`: FLOAT32 [1,3,H,W], RGB, NCHW, range [0,1].
- Output `output`: FLOAT32 [1,3,4H,4W], RGB, NCHW, range [0,1].
- Model revision is pinned to the immutable upstream conversion commit.
- No exact expected byte count is asserted until we have an independently verified exact Content-Length; sizeLabel is not used as a byte-count check.
- Yandex primary URL is intentionally null; fallback order retains the existing pinned Hugging Face URL then the immutable SkillSafe mirror.

## Candidate models (not activated)

- Real-ESRGAN general x4v3: candidate lightweight SR model. FLOAT32 input [1,3,H,W], RGB NCHW [0,1]; FLOAT32 output [1,3,4H,4W], RGB NCHW [0,1]. It must be benchmarked and validated against current Android ORT before it replaces or joins the active catalogue.
- LaMa FP32: inpainting candidate, ~208 MB. Inputs: `image` FLOAT32 [1,3,512,512], RGB NCHW [0,1]; `mask` FLOAT32 [1,1,512,512], 1=repair, 0=preserve. Output `output` FLOAT32 [1,3,512,512], RGB NCHW [0,255] for the referenced export. Model size and operator support mean this is not accurately described as a lightweight model; it is not a scratch detector.
- DDColor-Tiny INT8: colorization candidate. Input `input` FLOAT32 [1,3,512,512], RGB NCHW [0,1] with L-only input preparation; output `output` FLOAT32 [1,2,512,512] representing Lab a/b values (export-specific approximate range −128..127). Weight quantization does not make model I/O INT8. ImageNet training data rights are not yet cleared for commercial distribution.
- GFPGAN v1.4 INT8: face-restoration candidate. Input/output FLOAT32 [1,3,512,512], RGB NCHW [−1,1] on an aligned face crop. Detection, 5-point alignment and blending are separate operations. FFHQ training-data rights for a specific checkpoint require legal clearance; source-code license alone is insufficient.
- LivePortrait: animation candidate, not a single small ONNX file. The reference pipeline is multi-model (appearance feature extractor, motion extractor, warping/spade generator, stitching) and may include a landmark detector. Expected model-specific shapes include a 256×256 image input and keypoint/feature tensors, but exact tensor names/shapes must be read from each chosen ONNX export's graph metadata. No candidate is downloadable until all graph exports, licences, model sizes, runtime operators and quality gate are validated. The bundled InsightFace detector used by some examples has separate commercial restrictions; use a separately cleared detector for commercial distribution.

## Download and activation protocol

1. User initiates a per-model unique WorkManager request.
2. Worker resolves the model by ID through the APK manifest repository; unknown/disabled candidates fail before network access.
3. Downloader writes one `.part` and sidecar `.resume` per exact mirror URL; partial bytes from different mirrors are never concatenated.
4. Resume uses Range and, when available, If-Range with ETag/Last-Modified. Accept HTTP 206 only when Content-Range starts at exactly the requested offset and its declared length is internally consistent. If HTTP 200 is returned to a Range request, discard the prefix and restart from byte zero. Handle 416 by discarding a stale partial and letting WorkManager retry.
5. Apply timeouts, redirect cap, HTTPS-only redirects, overflow-safe byte limits, exact known byte count where present, and maximum model size.
6. Flush and fsync progress chunks; coroutine cancellation propagates and leaves a valid mirror-specific partial for retry.
7. Compute full SHA-256 of the completed artifact. A mismatch never replaces the existing model.
8. Install in the same private directory using a same-filesystem temporary rename and backup rollback. A verified artifact alone can become the target file.
9. Existing ONNX metadata validation and smoke inference run after download; failed validation blocks activation and preserves the previous known-good model. The manager itself opens no OrtSession.

## Package layout

- `model/ModelCatalog.kt`: compatibility facade and trusted active record constants.
- `model/ModelManifest.kt`: schema types and strict JSON parser.
- `model/ModelManifestRepository.kt`: reads APK asset, exposes validated downloadable records.
- `model/ModelDownloadManager.kt`: HTTPS, mirror failover, resume, limits, checksum and atomic install.
- `model/ModelDownloadWorker.kt`: foreground WorkManager transport, progress and retries.
- `app/src/main/assets/models-manifest.json`: APK-pinned model manifest.
- `app/src/test/java/com/neurofotorf/model`: schema, catalog parity, transport and regression tests.

## Acceptance criteria

- Manifest parses from assets and malformed JSON / unsupported schema / duplicate IDs / invalid SHA / invalid tensor shapes / non-HTTPS fallback are rejected.
- Only the active Real-ESRGAN entry is downloadable; candidates are represented as metadata but are not accepted by the worker.
- Existing UI/runtime static catalogue references remain compatible and are asserted equal to the manifest entry in tests.
- Primary Yandex slot is clearly marked unconfigured rather than a fabricated URL; working fallback list still downloads.
- Safe Range/If-Range, per-mirror partials, 200 restart, retryable failures, size limits, SHA validation and rollback continue to work.
- Long arithmetic at range/content-length boundaries is overflow-safe.
- Debug build, unit tests and lint pass in GitHub Actions. Physical device/CDN/provider validation remains explicitly unclaimed.
