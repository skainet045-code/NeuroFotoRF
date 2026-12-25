# Stage 12 — prevent slow fallback and reduce tile overhead

## Changes

- AI modes (PORTRAIT and SUPER_SHARP_X2) now fail clearly if the pinned
  Real-ESRGAN model is missing or fails validation. They no longer silently
  process a large photo with the much slower Kotlin CPU fallback.
- The worker returns a user-readable model error through WorkManager output.
- The 128px tile size is now reserved for very small app heap classes. A
  256MB heap class uses 192px tiles, reducing tile count by roughly 2.25x
  compared with 128px tiles for large images. 512MB and larger retain 256px.
- Real-ESRGAN AI modes skip the extra CPU 3x3 sharpening pass after inference.
  The neural model already reconstructs detail; repeating a per-pixel
  neighborhood filter on each 4x output tile adds substantial CPU work.

## Tests

Unit tests cover tile-size policy, AI model requirements, and post-filter
selection. CI validates compilation, JVM unit tests, lint, and APK packaging.

## Limits

- No physical Samsung Galaxy A15 is connected to CI. The changes are not a
  measured benchmark and do not establish an exact processing time.
- Actual NNAPI/XNNPACK/CPU provider behavior, thermal throttling, and visual
  output quality must still be checked on the target phone.
- Non-AI filter modes retain the Kotlin fallback. They are not represented as
  neural restoration.
