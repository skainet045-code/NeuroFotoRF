# DDColor-Tiny on-device colorization design

## Intent
Add optional AI colorization for monochrome photographs to NeuroFotoRF. The model is downloaded only after an explicit user action, stored in private app storage, checksum-verified, and executed locally in a WorkManager photo-processing job.

## Goals
- Add a pinned DDColor-Tiny ONNX artifact and its SHA-256, provenance, Apache-2.0 notice, and tensor contract to the model catalog.
- Prepare a 512x512 neutral-gray RGB input from CIE Lab L*, infer a/b chroma, resize chroma to the source dimensions, and reconstruct RGB using the source's full-resolution luminance.
- Run DDColor and any other ONNX model sequentially; close sessions and tensors deterministically.
- Expose download/progress/cancel and a colorize option in Compose.
- Add unit tests for model metadata, tensor contract, preprocessing, chroma interpolation, and output reconstruction.

## Non-goals
- No cloud inference, bundled model weights, automatic photo upload, or automatic colorization without user selection.
- No promise that generated colors reproduce historical truth.
- No training or model fine-tuning.

## Approaches considered
1. Use a pinned third-party fp16 ONNX export with published SHA-256 and documented provenance — selected for a practical mobile footprint and direct ONNX Runtime integration.
2. Re-export from official PyTorch weights — stronger control over the export process but requires a separate pinned toolchain and substantially more build infrastructure.
3. Use a full-precision ONNX artifact — larger download and higher storage cost without a demonstrated user-visible benefit for this first integration.

## Selected artifact
- Publisher: edgetools/ddcolor, pinned repository revision `c4c98361d19eda29908cc960be39e8eeb44fc530`.
- File: `ddcolor-tiny-fp16.onnx`, 135 MB.
- SHA-256: `2653da00dc15e54a45e5200b61dbf82ee9ceaf56b02bb9b9657569ac775e82e6`.
- Tensor input: float32 RGB NCHW [1,3,512,512], values [0,1].
- Tensor output: float32 [1,2,512,512], CIE Lab a/b channels.
- Upstream code and weights: piddnad/DDColor, Apache-2.0. The upstream weights were trained on ImageNet; dataset access terms and downstream weight rights require a separate release/legal review. Do not describe Apache metadata as a complete legal clearance.

## Implementation calls
- Keep model download in the existing resumable, HTTPS-only, checksum-verified ModelDownloadWorker.
- Add DDColor as ModelTask.COLORIZATION, but do not include its binary in the APK.
- Run colorization first in PhotoEnhancementWorker, then optional Real-ESRGAN tiling. LaMa, DDColor, and Real-ESRGAN sessions must never overlap.
- Use the original photo's L* at full resolution and bilinear interpolation for the model's a/b channels.
- Add conservative memory handling and release all intermediate bitmaps, tensors, buffers, and sessions.
- Report progress through the existing foreground WorkManager path.
- Keep all changes on this feature branch and create a draft PR; do not merge to main.
