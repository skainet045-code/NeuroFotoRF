# Stage 11 — processing performance profiling

## Purpose

Add per-job timing data before changing image quality, model settings, or memory
limits. The worker records wall-clock time for decode, LaMa repair, Real-ESRGAN
session startup (including its validation smoke inference), tiled processing,
JPEG encoding, and source archival.

The summary is returned in WorkManager output as `performance_summary` and
written to Logcat with the worker ID. Values are milliseconds. A missing stage
means that stage was not run (for example, LaMa on a normal enhancement job).

## Why measure first

The current worker selects 128/192/256-pixel tiles based on heap class. A
4096-pixel-wide source can therefore require many separate ONNX invocations.
The Real-ESRGAN session startup also performs checksum validation and a smoke
inference. The tile adapter then converts each input to planar float32 NCHW,
runs ONNX, converts output back to ARGB, and applies the selected CPU pixel
operation. These are plausible costs, not measured bottlenecks yet.

## Scope and limits

- No model, provider, tile size, overlap, output resolution, or enhancement
  quality setting is changed in this stage.
- Timing uses elapsed wall-clock time around coarse stages only; it does not
  add callbacks or clock reads inside per-pixel loops.
- Session startup includes model verification and smoke inference.
- Tiled processing includes all tile preparation, ONNX calls, postprocessing,
  and final bitmap composition.
- CI can verify instrumentation and tests, but cannot provide representative
  Android device latency or thermal-throttling measurements.
- The next optimization should be selected from measurements on real devices
  at multiple source resolutions and heap classes.
