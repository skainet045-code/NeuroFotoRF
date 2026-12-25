# Stage 6 — DDColor-Tiny integration gate

## This change
- Adds a small, testable float32 NCHW codec for the proposed DDColor graph.
- Encodes input through the existing RGB planar tensor converter.
- Splits output into separate Lab a*/b* planes, validates dimensions and rejects non-finite values.
- Adds JVM tests for RGB channel order, chroma plane order, buffer position preservation and invalid output.

## Not enabled
The DDColor entry in `models-manifest.json` remains `CANDIDATE` and `downloadable: false`. No model is downloaded, no model URL is activated and no new ONNX session is opened by this stage.

The manifest currently records an INT8 candidate with float32 I/O and an unresolved commercial training-data review. A separate older proposed export uses different provenance, file size, checksum and tensor assumptions. Those artifacts are not interchangeable. Do not copy a checksum or graph contract from one export to another.

## Required before real inference
1. Select one exact ONNX artifact and verify its publisher, immutable revision, SHA-256, license and training-data terms.
2. Inspect the artifact's actual graph input/output names, element types and dimensions; do not rely on a model-card description alone.
3. Run a smoke inference using Android ONNX Runtime, including CPU fallback; measure peak native/Java memory and latency on representative devices.
4. Implement model-specific preprocessing and chroma resize/reconstruction only after confirming the actual output encoding and numeric range.
5. Keep the candidate disabled until commercial redistribution rights are documented.

CI validates only source compilation, JVM tests and lint. It does not download model weights or prove Android inference quality. No physical Android device was available for this stage.
