# Stage 18 — live tile progress

The processing screen now reports completed tiles against the total tile count while the enhancement job runs.

- The worker publishes tile counts through WorkManager progress data.
- The Compose screen displays the latest completed/total count beneath the progress bar.
- Progress updates remain throttled to percentage changes to avoid posting a WorkManager update for every tile on very large images.
- The count is a live work-progress indicator, not an ETA or a device-performance benchmark.

No photo data leaves the device.
