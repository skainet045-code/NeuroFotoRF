# ONNX model integration

## Candidate: Real-ESRGAN x4plus

The app's first general-photo super-resolution candidate is **Real-ESRGAN x4plus**
(RRDBNet, 23 residual-in-residual dense blocks).

- Upstream implementation and model: https://github.com/xinntao/Real-ESRGAN
- Upstream project license: BSD-3-Clause.
- ONNX conversion/model card: https://huggingface.co/skillsafe-ai/realesrgan-x4plus
- Model artifact: `model.onnx` (about 63.95 MB).
- Download URL:
  `https://huggingface.co/skillsafe-ai/realesrgan-x4plus/resolve/107475e49b7d46412cc966481efccc3500955801/model.onnx`
- SHA-256 recorded by the model card:
  `4851ec156207d271f5328605d0582eeb851e656227da8aca093ced9e60789291`
- ONNX opset: 17.
- Third-party license text is included at [licenses/REAL-ESRGAN-BSD-3-Clause.txt](../licenses/REAL-ESRGAN-BSD-3-Clause.txt).
- Declared tensor contract: `input`, float32 `[1, 3, H, W]` →
  `output`, float32 `[1, 3, H*4, W*4]`; dynamic spatial dimensions.

The ONNX model card reports CPU parity checks against its PyTorch reference
for two non-square and square test inputs. It also describes the FP16 variant,
but the FP32 artifact is preferred as the initial Android candidate.

## Integration status

This is the pinned model used by the app's **optional, user-triggered download
and activation flow**. The ONNX binary is not committed to this repository and
is never downloaded automatically. The app verifies the SHA-256 before opening
the session and checks tensor names, data types, rank and RGB channel count.

A real-device/model smoke test is still required: run a small input on Android,
check the x4 output dimensions, compare a sample output with the reference
implementation and measure peak memory/runtime on representative phones.

The app-side adapter currently uses RGB channel order, float values scaled to
0..1, and clamps output values to 8-bit RGB. This preprocessing/output mapping
must be checked against the exact published artifact during that smoke test.

The tiled compositor supports integer model scales, clips padded edge tiles,
feathers tile overlaps at model resolution and caps the assembled output bitmap
at 24 megapixels by resizing tiles during composition when necessary.

Do not describe the app as performing AI restoration until the model is loaded
and the end-to-end inference path has been verified on Android.
