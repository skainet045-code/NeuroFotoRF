# Stage 22: live current-tile clock

The processing screen now reports the elapsed time for the tile currently being inferred.

- The processor emits a tile-start callback immediately before creating the padded tile and invoking inference.
- The worker publishes the 1-based tile number, total tile count, and wall-clock start timestamp through WorkManager progress.
- Compose updates the elapsed duration locally once per second; it does not write progress to WorkManager every second.
- The display is diagnostic only. It is not an ETA, a timeout, or proof that inference is stuck.
- The existing completed-tile count and last/average completed-tile durations remain available.

This distinguishes a long-running individual inference from a workload consisting of many tiles. CI can validate compilation and unit tests, but physical-device timing still requires testing on a real Android phone.
