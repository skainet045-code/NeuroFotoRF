# Stage 21 — live tile latency diagnostics

- Measure each tile from before tile preparation/inference through blending and compositing.
- Publish the most recent tile duration and the arithmetic mean across completed tiles.
- Show both values beside the exact completed/total tile counter while processing is active.
- WorkManager progress remains throttled by percentage; the UI reads the latest published sample.

These are wall-clock timings for this run, not a benchmark or ETA. They help distinguish a slow inference path from a large tile workload. Physical-device validation is still required.