# Stage 7 — automatic damage suggestions

## Implemented

- Added a local, deterministic classical image heuristic for candidate scratches and crease-like linear marks.
- Analysis is downscaled to a maximum side of 768 pixels to bound CPU and memory cost.
- The detector looks for narrow local contrast against similar neighboring samples in four orientations and removes isolated responses.
- The editor displays candidates as a red overlay. The user can inspect the mask, add brush strokes, or clear the selection.
- Suggested mask and manual strokes are merged into one LaMa mask. LaMa remains opt-in and must already be installed.
- The detector runs locally on a background dispatcher; no photo or mask is uploaded.

## Deliberate limitations

This is **not an AI damage detector** and is not a complete automatic restoration feature. It is a conservative heuristic that can miss faded, wide, irregular or low-contrast defects and can mark real image detail, film grain, text or edges. It only proposes narrow line-like candidates; it does not reliably identify tears, missing paper, large stains or missing image content.

The red overlay is a suggestion, not a verified defect map. Users must review it and may clear it or supplement it with the manual brush before running LaMa. False-positive and false-negative rates have not been measured on a representative photo-restoration dataset.

## Verification

JVM tests cover synthetic horizontal/vertical scratches, clean uniform input, isolated noise, invalid buffer sizes and tiny images. The analysis deliberately caps its working image at 768px on the long edge. CI build/tests/lint do not establish real-photo accuracy or device performance. No physical Android device testing has been performed.
