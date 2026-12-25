# Stage 3 implementation plan — LaMa inpainting

1. Add pure mask/crop geometry and tests first: mask bounds, context padding, clamping, empty mask, full-frame mask.
2. Add LaMa model catalog metadata, pinned HTTPS download and SHA-256 verification tests.
3. Add LaMa ONNX adapter: validate named FLOAT32 inputs/output and fixed dimensions, CPU session, RGB NCHW and mask NCHW tensors, composite only selected pixels.
4. Add Compose brush editor with Fit coordinate mapping, brush-size control, undo, clear and visible mask.
5. Extend the existing foreground worker to process a supplied mask with LaMa, close that session, then optionally run Real-ESRGAN sequentially.
6. Add explicit LaMa model download UI and restore action; persist only temporary mask file for worker handoff.
7. Update documentation, run unit tests, Android lint and debug APK CI. Physical Android testing is unavailable and must be reported as not performed.

## Global constraints
No concurrent OrtSessions. No model binaries in APK. Original photo is not modified. Do not report success until CI is green. If the ONNX graph fails to load under ONNX Runtime 1.20.0, do not substitute an incompatible graph or claim LaMa works.
