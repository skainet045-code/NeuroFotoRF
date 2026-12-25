# Stage 24: long-running tile warning

- The processing screen displays a non-blocking warning after the current inference/compositing tile has been active for 180 seconds.
- The warning explains that the user can cancel if progress is not changing.
- It does not automatically cancel, restart, or classify a tile as hung: a slow CPU/NNAPI inference can still be making progress.
- The existing Cancel action remains the user's explicit control. The worker checks coroutine cancellation between tiles and cleans up partial output.

The threshold is a user-facing diagnostic, not a performance target or ETA. Validate wording and false-positive rate on physical Android devices before treating it as a product-level hang detector.
