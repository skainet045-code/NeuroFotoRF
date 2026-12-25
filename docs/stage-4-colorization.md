# Stage 4 — colorization foundation

> Historical stage note: DDColor was deliberately deferred at Stage 4. It was subsequently integrated as an optional downloaded model in [Stage 6](stage-6-ddcolor.md); this document describes the foundation-only state at the end of Stage 4.

This stage adds a model-independent CIE Lab color pipeline foundation. It does
not activate DDColor or claim AI colorization until a model artifact has a
reviewed redistribution/commercial-use position and a verified ONNX tensor
contract.

## Implemented foundation

- Extract CIE L* from the original sRGB image using the D65 reference white.
- Preserve source luminance and reconstruct sRGB from predicted Lab a*/b*.
- Clamp chroma to the conventional Lab range; replace non-finite predictions
  with neutral chroma to prevent NaN/Infinity from contaminating output.
- Validate image/channel dimensions before conversion.
- Keep inference, model-specific normalization, resizing and tensor names out
  of this generic color-space layer. A future approved model adapter must
  specify these explicitly.

## Model/legal gate

DDColor-Tiny from the existing research shortlist remains inactive. Its model
card declares Apache-2.0 for code/weights but identifies ImageNet training
data with non-commercial restrictions. The implications for redistribution
of trained weights are unresolved. No DDColor artifact is added to the
download catalog, APK, or runtime. Existing COLOR local enhancement mode
must not be described as neural colorization.

## Validation boundary

Unit tests cover neutral grayscale round-trip, chroma application, invalid
dimensions and non-finite predictions. CI build/tests/lint validate source
integration. They do not validate model inference or visual colorization
quality; no approved model is currently enabled.

This pull request is based on the Stage 3 branch and targets main so the CI run validates the complete cumulative application state (Stages 1–4). Stage 3 remains separately reviewable in PR #3; neither pull request is merged automatically.
