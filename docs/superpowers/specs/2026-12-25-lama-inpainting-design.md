# Stage 3 — LaMa inpainting design

## Intent
Add a fully local repair workflow for scratches and torn regions selected by the user. The original photo remains immutable; the user paints a mask, reviews the generated result, and can save or share it.

## Chosen approach
Use a Compose brush overlay and LaMa ONNX on a square crop around the mask. The crop includes context around selected damage, is resized to fixed 512×512 input, and mapped back to original dimensions. Only painted pixels are composited from model output; unmasked pixels are copied from source exactly.

Alternative A: run LaMa on the entire photo in 512×512 tiles. Rejected for this stage because Fourier convolutions are intended to see global crop context and seams between independent tiles can be visible.
Alternative B: use a classical inpainting filter. Rejected because it is not LaMa and cannot meet the requested neural restoration behavior.

## Model provenance and contract
Pin Apache-2.0 lama_fp32.onnx mirrored by gumka/lama-onnx at immutable revision d979e5c755d09d8b146fc977c78ec3ea9cdc72ed. The file is an unchanged copy of Carve/LaMa-ONNX at source revision c3c0c9e46893, SHA-256 1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6, 208,044,816 bytes. Inputs: image FLOAT32 [1,3,512,512], RGB [0,1]; mask FLOAT32 [1,1,512,512], 1=fill; output FLOAT32 [1,3,512,512], RGB [0,255]. Attribution to LaMa/Carve and Places2 CC-BY 4.0 is retained in app documentation.

## Runtime and lifecycle
- Download only after explicit user action; private storage, HTTPS, checksum verification, atomic installation.
- CPU execution provider initially: Fourier-heavy graph compatibility is preferred over optimistic accelerator selection.
- A single OrtSession at a time. LaMa session closes before Real-ESRGAN is opened.
- All inference runs inside the existing foreground CoroutineWorker. Cancellation is propagated; sessions, tensors, bitmaps, and temporary mask files are closed/recycled/removed.
- Model file is 208 MB; devices with insufficient memory may fail. UI must explain this and never claim device performance without device testing.

## UI
When a photo is selected, show a fit-aligned brush overlay, adjustable brush size, undo, and clear. Brush paths are normalized to the displayed image rectangle and rasterized to a bitmap-sized grayscale mask. Show the mask in a contrasting overlay. A dedicated restore action requires a non-empty mask and downloaded LaMa model.

## Non-goals
Automatic damage detection, face restoration, colorization, and full-resolution tiled LaMa are not part of Stage 3. No cloud processing or fake fallback restoration.
