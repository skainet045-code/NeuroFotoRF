# Stage 7 — local damage suggestions

## Scope
Adds a conservative, offline heuristic that proposes thin scratches and crease-like marks in a downscaled image. It is not a neural network, does not identify all forms of photo damage, and may miss cracks, stains, faded areas, tears, or missing image regions.

## Safety and UX contract
- The output is a proposal mask, never an automatically accepted repair.
- The user must inspect and edit the red overlay before submitting any inpainting job.
- Dense texture and masks covering more than 12% of the analysis image are rejected rather than presented as confident damage.
- Analysis is capped at a 768-pixel longest side to bound CPU and memory use.
- The detector does not open ONNX Runtime, download models, or modify the source bitmap.

## Validation
JVM tests cover horizontal and vertical scratches, uniform images, isolated noise, dense repeated lines, tiny images, and invalid pixel-buffer dimensions.

## Limitations
This is classical local-contrast image processing. A scratch-like edge can be ordinary image content, while subtle damage may not be detected. The detector is only a convenience for preparing a mask; manual review remains mandatory. LaMa remains a disabled candidate until its exact model artifact is validated.

CI validates compilation, JVM tests and lint only. No physical-device latency or visual-quality claim is made.
