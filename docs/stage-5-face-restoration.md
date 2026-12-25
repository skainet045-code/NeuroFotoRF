# Stage 5 — face restoration foundation

This stage adds model-independent face ROI geometry and seamless crop
compositing primitives. It does not claim face detection or neural face
restoration: a reviewed detector and a separately licensed restoration model
are still required before an end-to-end feature can be enabled.

## Implemented

- Expand a supplied face bounding box into a context crop while clamping to
  image bounds.
- Feather-composite a restored crop over its source using a smooth distance
  falloff outside the face box.
- Preserve source pixels outside the feather radius and validate all inputs.
- Keep detector, landmarks, alignment, ONNX tensor normalization and model
  lifecycle out of this pure geometry layer.

## Model and legal gate

GFPGAN/CodeFormer are not activated. Existing research candidates mention
FFHQ training data and unresolved non-commercial dataset restrictions; a
code/weight license alone is not treated as sufficient proof of rights for
commercial redistribution. No detector/model weights are added to the APK,
catalog or runtime.

## Validation boundary

JVM tests cover crop bounds, narrow-image behavior, feather compositing and
invalid inputs. These tests do not validate face detection, landmark
alignment, ONNX inference, or visual restoration quality. No physical Android
device is available for runtime or performance validation.
