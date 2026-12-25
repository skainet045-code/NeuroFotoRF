# Stage 8 — Large missing-fragment repair

## Intent
Make the existing LaMa brush editor practical for filling large missing areas in damaged photographs while remaining fully offline and reusing the already downloaded LaMa model.

## Approaches
- Keep the current single brush width and fixed crop context: simplest, but awkward for large gaps and wastes some model resolution on context.
- Add a separate generative model: potentially better on complex scenes, but adds another large download, runtime and license review.
- **Selected: two brush presets plus adaptive LaMa crop context.** This builds on the installed model, adds no new model or service, and spends a larger share of the fixed 512×512 input on broad damaged regions.

## User experience
The repair editor offers two presets: Scratches and Missing area. Scratches start with a narrow brush (0.006–0.06 of the displayed photo's shorter side; default 0.025). Missing area starts wider (0.035–0.22; default 0.12). The user paints the missing region, reviews the red mask, and starts the same foreground WorkManager repair flow.

## Processing
LaMa still receives one 512×512 RGB image tensor and one 512×512 mask tensor. The crop context is chosen from the mask bounds: retain the existing 1.5× context for small defects, and use 1.15× for a large damaged region occupying at least 45% of the shorter image dimension. The crop always contains the complete mask. Generated pixels are composited only through the user mask; pixels outside it remain unchanged.

## Non-goals and limitations
No automatic segmentation of missing paper, no tiled multi-pass LaMa inference, no new model, no face identity reconstruction, and no claim that generated content matches the historical original. LaMa's fixed 512×512 input can still blur or invent detail for very large gaps. Physical-device memory, speed and visual quality require later testing.

## Constraints
No photo uploads or network inference. Keep sequential ONNX session lifecycle and existing worker pipeline. Do not merge this stage into main automatically.