# Stage 20 — exact tile progress

- `TiledOnnxProcessor.processToBitmap` reports the exact completed tile count and total tile count after each completed tile.
- The worker publishes those integer values directly instead of reconstructing a count from a floating-point fraction.
- The progress callback still fires only after inference and compositing for a tile have completed.
- WorkManager updates remain throttled to percentage changes.

This counter reports completed tile work, not an ETA or a device benchmark. Physical-device validation is still required.