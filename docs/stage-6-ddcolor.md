# Stage 6 — DDColor-Tiny AI colorization

## What is implemented
- Optional DDColor-Tiny ONNX model, downloaded only after an explicit user action.
- HTTPS-only resumable download through the existing model manager, with SHA-256 verification and atomic installation in private app storage.
- A Compose control to download/cancel the model and explicitly enable colorization.
- A fixed 512×512 inference adapter with runtime validation of tensor types and shapes.
- CIE Lab preprocessing: convert the source to L*, construct a neutral-gray RGB model input, predict a/b chroma, bilinearly resize chroma, and reconstruct RGB using the original full-resolution L*.
- WorkManager integration and sequential session ownership. LaMa closes before DDColor opens; DDColor closes before Real-ESRGAN opens.
- Intermediate scaled bitmaps, ONNX tensors/results and model sessions are closed/recycled.

## Pinned artifact
- Publisher: `edgetools/ddcolor`
- Repository revision: `c4c98361d19eda29908cc960be39e8eeb44fc530`
- File: `ddcolor-tiny-fp16.onnx` (~135 MB)
- SHA-256: `2653da00dc15e54a45e5200b61dbf82ee9ceaf56b02bb9b9657569ac775e82e6`
- Declared license: Apache-2.0
- Input: float32 RGB NCHW `[1,3,512,512]`, range [0,1]
- Output: float32 Lab chroma `[1,2,512,512]`, a and b channels
- Provenance: upstream piddnad/DDColor code and `ddcolor_paper_tiny` weights.

## Important limitations and release gate
- Colorization estimates plausible colors; it cannot recover the historically correct colors from a grayscale image.
- The model is 135 MB and can require substantial additional RAM for ONNX Runtime. No device-specific memory, latency, NNAPI compatibility or visual-quality claim is made.
- The model card declares Apache-2.0. The upstream checkpoint was trained on ImageNet; the [official ImageNet access agreement](https://image-net.org/accessagreement) limits dataset use to non-commercial research and education. Whether those terms extend to trained weights is not settled here. Obtain a separate legal review before any commercial or public-store release.
- CI does not download the 135 MB model, so CI verifies app compilation, unit tests and lint, not model inference.
- No physical Android device was available for runtime testing.

## Verification scope
CI covers the Android debug build, JVM unit tests and Android lint. A real-device test with the downloaded artifact is still required to validate memory use, execution-provider fallback, latency and visual output.
