# Stage 6 — DDColor-Tiny integration (gated)

## Implemented in this stage
- Float32 RGB NCHW input adapter and two-plane Lab a/b output decoder.
- ONNX session factory with NNAPI → XNNPACK → CPU fallback, tensor metadata validation and smoke inference.
- Sequential WorkManager integration: LaMa session is closed before DDColor opens; DDColor is closed before Real-ESRGAN opens.
- Full-resolution source L* is retained while predicted chroma is resized row-by-row and composited, avoiding a full-frame L*/chroma scratch allocation.
- Cancellation checks during row-wise output and deterministic recycling/closing of temporary bitmaps, tensors, results and sessions.
- JVM tests for planar input layout, output channel split, invalid dimensions and unexpected tensor length.

## Deliberate activation gate
The APK-pinned models-manifest.json currently lists ddcolor-paper-tiny-int8 as CANDIDATE, downloadable=false. Its activation blocker states that commercial rights for the weights and ImageNet training data have not been confirmed. DdColorModel reads the trusted manifest and refuses both installation checks and inference until the exact entry is promoted to ACTIVE and downloadable. The model downloader independently applies the same gate. No model weights are bundled or fetched by CI.

The adapter targets the manifest's current candidate contract: float32 RGB NCHW [1,3,512,512] input and float32 Lab chroma [1,2,512,512] output. This is a contract-level integration, not evidence that the candidate artifact has passed Android runtime or visual-quality validation.

## Validation limits
- CI can verify compilation, JVM tests and lint only; it does not download the candidate model.
- No physical Android device is available, so NNAPI/XNNPACK compatibility, RAM use, latency and visual quality remain unverified.
- Colorization predicts plausible colors; it cannot recover historically certain colors from grayscale input.
- Public-store/commercial activation requires legal review of the exact model weights and training-data terms, followed by device inference and visual-quality testing.
