# Stage 13 — visible processing diagnostics

The worker already emits coarse stage timings. This stage displays those timings
beneath the result status so a user can distinguish slow model startup from slow
per-tile inference or file encoding without connecting Logcat.

Displayed stages are decode, model startup, tiled processing, JPEG encoding,
source archival, and optional LaMa repair. The formatter ignores unknown or
malformed fields and displays a total only from valid non-negative durations.

This is diagnostic transparency, not a performance benchmark or a promise of
target-device speed. Timings are wall-clock measurements from the current job.
