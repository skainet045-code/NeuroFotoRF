# Stage 8 — old-photo repair workflow

This stage connects the Stage 7 local damage-candidate heuristic to the existing Compose brush editor and the WorkManager repair request.

## User flow

1. The user selects a photo.
2. **Find damage** runs `DamageCandidateDetector` on `Dispatchers.Default`. The detector downsamples to at most 768 pixels on the longest side and returns candidate pixels.
3. Candidate pixels are converted into a transparent ARGB mask and shown as a red overlay in `DamageBrushEditor`.
4. The user reviews the proposal, adds or removes manual brush strokes, or clears the selection. The UI explicitly says the detector is a classical heuristic, not an ML classifier, and may miss damage.
5. The suggested mask and manual strokes are rasterized together at the decoded photo dimensions and passed to `PhotoEnhancementWorker` as one mask file.
6. A repair request remains disabled unless LaMa is reported installed. The LaMa download control remains disabled pending model artifact, ONNX runtime, memory, performance, visual-quality and redistribution-rights validation.

## Resource and execution notes

- Detection runs off the main thread.
- The analysis bitmap is bounded by the detector's 768-pixel maximum side.
- The preview mask is released with a Compose `DisposableEffect` when replaced or removed.
- The merged full-resolution mask is created on IO, persisted as a temporary PNG, and consumed by the existing foreground worker.
- The existing worker owns LaMa inference and closes its ONNX session before any later Real-ESRGAN session is opened.
- Selecting another photo and running detection are mutually guarded to avoid recycling a bitmap while it is being analyzed.

## Scope and limitations

This stage wires a usable old-photo selection workflow; it does not make the heuristic a reliable damage classifier and does not activate or download LaMa. Red areas are suggestions, not guaranteed defects. The user must inspect them. If LaMa is unavailable, the UI allows inspection and editing but does not submit a repair request.

CI can verify compilation, JVM unit tests and lint. No physical Android device is available in this workflow, so touch behavior, memory pressure and visual restoration quality remain unverified on-device.
