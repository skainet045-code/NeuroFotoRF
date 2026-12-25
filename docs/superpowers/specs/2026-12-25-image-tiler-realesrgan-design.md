# ImageTiler and Real-ESRGAN ONNX execution design

**Date:** 2026-12-25
**Scope:** Stage 2 of NeuroFotoRF restoration roadmap.

## Intent

Provide predictable x4 Real-ESRGAN inference for large Android photos without allocating a full-resolution model tensor. Keep peak inference working-set bounded by one padded tile and one model output tile, then assemble the final image within the app's existing heap-derived output-pixel budget.

## Current state

The repository already has TileGeometry, TiledOnnxProcessor, OnnxTileInference, and RealEsrganModel. The tiled processor uses fixed-size padded tiles and alpha feathering, but the responsibilities are spread across files. The ONNX adapter materializes output as nested Array<Array<Array<FloatArray>>>, creating many Java arrays and extra memory pressure. Real-ESRGAN currently opens a CPU-only session.

## Design

### ImageTiler

Create a focused ImageTiler API that owns deterministic row-major tile planning with configurable tileSize and overlap; edge padding by replicating the last valid pixel and row; and incoming-tile feather alpha on left/top overlap only, preserving opaque coverage and avoiding transparent trailing seams.

Defaults remain 256×256 tiles and 16px overlap. Existing worker memory policy may select 128/192/256 tile sizes. Every model input is a full square tile, including image-edge tiles. The compositor clips each model output to the valid source region multiplied by model scale.

### RGB NCHW conversion

Extract pure Kotlin conversion helpers: ARGB integer pixels to a direct FloatBuffer in planar RGB NCHW order, normalized to [0,1]; and model output FloatBuffer in planar RGB NCHW order to ARGB pixels, checking exact element count, finite values, and clamping [0,1].

Use checked arithmetic for tensor dimensions/byte sizes. Do not call OnnxTensor.getValue() for image output; that expands a large tensor into nested Java arrays. Use the ORT 1.20.0 OnnxTensor.getFloatBuffer() API and read the flat buffer.

### Real-ESRGAN session

Validate file SHA-256, input/output names, tensor type and rank, RGB channel count, and x4 output shape. Run a 128×128 smoke inference before accepting a provider.

Try providers sequentially, never concurrently: NNAPI on Android API 27+, XNNPACK, then CPU. Each attempt creates its own SessionOptions and OrtSession. If provider registration, session creation, metadata validation, or smoke inference fails, close the failed session before attempting the next provider. The selected session is owned by OnnxTileInference and closed by the worker in its existing finally block. A successful session is reused sequentially for all tiles in that one photo job.

### Memory and cancellation

Only one input tile, input tensor, inference result, output tensor view/copy, and output tile bitmap are live at a time. Always close tensor, OrtSession.Result, and session resources in use/finally blocks. Recycle intermediate bitmaps even if cancellation or a filter failure occurs. The final output remains bounded by TiledOutputSize.maxOutputPixelsForMemoryClass.

The final image may be downscaled after x4 inference when the configured output-pixel budget is lower than the full x4 dimensions. This is an intentional memory safety limit, not a claim that the saved file is always 4× the source dimensions.

## Non-goals for Stage 2

- No scratch/tear detection or inpainting.
- No face detection/restoration or colorization.
- No automatic multi-model pipeline.
- No claim that NNAPI or XNNPACK is faster on every chipset; provider success is verified by smoke inference and device benchmarking remains outstanding.

## Acceptance criteria

- Tile plan covers every source pixel, never exceeds tile size, and overlap is exact.
- Padded edge tiles extend edge pixels without black/transparent padding.
- Feather masks fade only incoming left/top edges and never make final canvas coverage transparent.
- RGB conversion is NCHW, planar RGB, float32, normalized correctly.
- Output conversion rejects wrong element counts and non-finite values and clamps values to [0,1].
- Real-ESRGAN validates and smoke-tests a candidate session before use.
- Provider attempts are sequential and failed sessions are closed before the next attempt.
- Debug APK, unit tests, and lint pass in CI.