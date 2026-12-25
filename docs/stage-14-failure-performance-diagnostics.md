# Stage 14 — diagnostics for failed processing jobs

## Goal

Keep useful timing evidence when a photo job fails before producing an output image. Previously, the worker returned an error message but discarded the timings already collected, and the result screen cleared the timing panel.

## Changes

- Record the Real-ESRGAN model startup attempt even when opening the model fails.
- Include the partial `performance_summary` in WorkManager failure output for model-unavailable and processing-exception paths.
- Show any available partial timings alongside the error message in the result screen.
- Keep missing timing data harmless: early validation failures still show only their error message.

## Interpretation

These are per-job wall-clock stage durations. A failed job may have only decode and model-startup timings; it does not imply that tile processing began. A job cancelled by the user may not have a final output summary. This change adds observability only and does not claim to improve processing speed or image quality.

## Validation

CI unit tests, Android debug APK build, and lint. No physical-device test is claimed.
