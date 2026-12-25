# Stage 5 — face restoration foundation

This stage adds model-independent face-region crop geometry and feathered
compositing. It is a preparation layer, not a complete face-restoration
feature.

## Implemented

- Expand a validated face bounding box to include surrounding context.
- Clamp the crop to image bounds without clipping the supplied face region.
- Feather-composite a future restored crop over its source crop.
- Preserve pixels outside the feather radius and validate array dimensions,
  bounds, and numeric parameters.
- Keep detection, landmarks, alignment, ONNX inference, and model lifecycle
  outside this pure geometry layer.

## Not enabled

No face-restoration neural model is downloaded, bundled, or activated.
GFPGAN/CodeFormer weights require exact artifact, tensor-contract, Android
ONNX Runtime, memory/runtime, image-quality, and redistribution-rights
validation. A code license alone does not establish rights for model weights
or training datasets.

## Validation boundary

JVM tests cover crop geometry, image-edge clamping, feather blending, and
invalid inputs. They do not validate face detection, landmark alignment,
neural inference, or visual restoration quality. No physical Android device
is available for runtime or performance validation.
